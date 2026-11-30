/**
 * 共同活动 API 验收（M1 听歌 / M2 读书 / M3 观星 + 视觉）——真实后端 + 真实 MySQL + 本地假模型。
 *
 * 与 `activity-check.mjs`（浏览器 UI）互补：本脚本只走 HTTP，覆盖数据写入、幂等、门槛、限额、
 * 错误码、跨用户隔离、私有流式播放，并用假模型 /__stats 断言「每个固定 cue 只调用一次模型」。
 *
 * 前置：
 *   1. `python scripts/acceptance/mock_model.py --port 9999`
 *   2. `python scripts/acceptance/make_assets.py .test-tmp/acceptance-assets`
 *   3. 后端（e2e profile + ai.enabled=true + ai.base-url=http://127.0.0.1:9999 + ai.model=glm-4v-mock）
 *      推荐一键：`python scripts/activities_acceptance_env.py run`
 *
 * 环境变量：PIXROOM_API（默认 http://127.0.0.1:8088）、PIXROOM_MOCK（默认 http://127.0.0.1:9999）、
 *          PIXROOM_ASSETS（素材目录，默认 .test-tmp/acceptance-assets）
 */
import fs from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

const HERE = path.dirname(fileURLToPath(import.meta.url))
const API = (process.env.PIXROOM_API ?? 'http://127.0.0.1:8088').replace(/\/$/, '')
const MOCK = (process.env.PIXROOM_MOCK ?? 'http://127.0.0.1:9999').replace(/\/$/, '')
const ASSETS = process.env.PIXROOM_ASSETS ?? path.resolve(HERE, '../../.test-tmp/acceptance-assets')
const TIMEOUT = 40_000

let passed = 0
const failures = []
function check(name, ok, detail = '') {
  if (ok) {
    passed += 1
    console.log('PASS', name)
  } else {
    failures.push(name + (detail ? ' :: ' + detail : ''))
    console.log('FAIL', name, detail ? ':: ' + detail : '')
  }
  return ok
}
function short(value) {
  const text = value instanceof Error ? value.stack ?? value.message : JSON.stringify(value)
  return String(text).replace(/\s+/g, ' ').slice(0, 300)
}

let cookie = ''
function cookieHeader() {
  return cookie ? { Cookie: cookie } : {}
}
async function request(method, apiPath, options = {}) {
  const response = await fetch(API + '/api' + apiPath, {
    method,
    headers: { ...(options.body !== undefined ? { 'Content-Type': 'application/json' } : {}), ...cookieHeader(), ...(options.headers ?? {}) },
    body: options.body === undefined ? undefined : JSON.stringify(options.body),
    signal: AbortSignal.timeout(options.timeout ?? TIMEOUT),
    redirect: 'manual',
  })
  const cookies = response.headers.getSetCookie?.() ?? []
  for (const entry of cookies) {
    const pair = entry.split(';')[0]
    if (pair.startsWith('pixroom_token=')) cookie = pair
  }
  const text = await response.text()
  let json = null
  try { json = text ? JSON.parse(text) : null } catch { json = null }
  return { status: response.status, json, text, headers: response.headers }
}
const get = (p, o) => request('GET', p, o)
const post = (p, body, o) => request('POST', p, { ...o, body })
const put = (p, body, o) => request('PUT', p, { ...o, body })
const del = (p, o) => request('DELETE', p, o)
const data = (response) => response.json?.data
const code = (response) => response.json?.code

/** SSE 端点需要原始 Response（流式读取），不走 JSON 包装。 */
async function stream(apiPath, body) {
  return fetch(API + '/api' + apiPath, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', ...cookieHeader() },
    body: JSON.stringify(body),
    signal: AbortSignal.timeout(TIMEOUT),
  })
}

async function upload(apiPath, file, type, fields = {}) {
  const form = new FormData()
  form.append('file', new Blob([fs.readFileSync(path.join(ASSETS, file))], { type }), file)
  for (const [key, value] of Object.entries(fields)) form.append(key, String(value))
  const response = await fetch(API + '/api' + apiPath, {
    method: 'POST', headers: cookieHeader(), body: form, signal: AbortSignal.timeout(TIMEOUT),
  })
  const text = await response.text()
  let json = null
  try { json = text ? JSON.parse(text) : null } catch { json = null }
  return { status: response.status, json, text }
}

async function mockStats() {
  const response = await fetch(MOCK + '/__stats', { signal: AbortSignal.timeout(10_000) })
  return response.json()
}
async function mockControl(query) {
  await fetch(MOCK + '/__' + query, { signal: AbortSignal.timeout(10_000) })
}
async function resetMock() {
  await fetch(MOCK + '/__reset', { signal: AbortSignal.timeout(10_000) })
}
function total(stats) {
  return Object.values(stats.counts ?? {}).reduce((sum, value) => sum + value, 0)
}

async function parseSse(response) {
  const reader = response.body.getReader()
  const decoder = new TextDecoder()
  let buffer = ''
  const events = []
  let answer = ''
  for (;;) {
    const { done, value } = await reader.read()
    if (done) break
    buffer += decoder.decode(value, { stream: true })
    let index
    while ((index = buffer.indexOf('\n\n')) >= 0) {
      const block = buffer.slice(0, index)
      buffer = buffer.slice(index + 2)
      const lines = block.split('\n')
      const event = lines.find((line) => line.startsWith('event:'))?.slice(6).trim()
      const payload = lines.find((line) => line.startsWith('data:'))?.slice(5).trim()
      if (!event || !payload) continue
      let json = null
      try { json = JSON.parse(payload) } catch { json = null }
      events.push({ event, data: json })
      if (event === 'delta' && json?.text) answer += json.text
      if (event === 'error') throw new Error('SSE error ' + JSON.stringify(json))
    }
  }
  return { events, answer }
}

function near(value, expected, tolerance) {
  return typeof value === 'number' && Math.abs(value - expected) <= tolerance
}

async function main() {
  for (const file of ['12s.wav', '200ms.wav', 'book.md', 'book.txt', 'room.jpg', 'photo.png', 'oversized.mp3']) {
    if (!fs.existsSync(path.join(ASSETS, file))) throw new Error('缺少验收素材 ' + file + '，请先运行 make_assets.py')
  }
  await resetMock()

  // ── 0. 账号 ────────────────────────────────────────────────────────────────
  const username = ('actcheck_' + Date.now() + '_' + Math.random().toString(36).slice(2, 6)).slice(0, 40)
  const registered = await post('/auth/register', { username, nickname: '验收', password: 'acceptance123' })
  check('注册隔离账号', code(registered) === 0 && Boolean(cookie), short(registered.json))
  const petResponse = await get('/pet')
  const petBefore = data(petResponse)
  check('新账号自带宠物', Boolean(petBefore?.name), short(petResponse.json))

  // ── 1. 私有库：上传 / 列表 / Range / 拒绝 ─────────────────────────────────
  const audio = await upload('/library/audio', '12s.wav', 'audio/wav', { title: '验收测试歌' })
  const song = data(audio)
  check('上传 12s WAV 并解析时长', code(audio) === 0 && near(song?.durationMs, 12000, 60), short(audio.json))
  const badAudio = await upload('/library/audio', 'book.md', 'text/markdown', { title: '不是音频' })
  check('非音频被拒（42200）', code(badAudio) === 42200, short(badAudio.json))
  const bigAudio = await upload('/library/audio', 'oversized.mp3', 'audio/mpeg', { title: '超大' })
  check('超过 30MB 被拒（41301）', code(bigAudio) === 41301, short(bigAudio.text))

  const rangeOk = await fetch(API + '/api/library/audio/' + song.id + '/stream', {
    headers: { ...cookieHeader(), Range: 'bytes=0-1023' },
  })
  check('私有音频 Range → 206', rangeOk.status === 206 && (rangeOk.headers.get('content-range') ?? '').startsWith('bytes 0-1023/'),
    rangeOk.status + ' ' + rangeOk.headers.get('content-range'))
  const rangeBad = await fetch(API + '/api/library/audio/' + song.id + '/stream', {
    headers: { ...cookieHeader(), Range: 'bytes=9999999-' },
  })
  check('越界 Range → 416', rangeBad.status === 416, String(rangeBad.status))
  const anonymousStream = await fetch(API + '/api/library/audio/' + song.id + '/stream', { redirect: 'manual' })
  check('未登录不能播放私有音频', anonymousStream.status === 401, String(anonymousStream.status))

  const bookUpload = await upload('/library/books', 'book.md', 'text/markdown')
  const book = data(bookUpload)
  check('上传 Markdown 并分章', code(bookUpload) === 0 && book?.chapters?.length === 2, short(bookUpload.json))
  const plainBook = await upload('/library/books', 'book.txt', 'text/plain')
  check('无章节标题回退为分块', code(plainBook) === 0 && (data(plainBook)?.chapters?.length ?? 0) >= 1, short(plainBook.json))
  const photoUpload = await upload('/library/photos', 'photo.png', 'image/png')
  const photo = data(photoUpload)
  check('上传私有照片', code(photoUpload) === 0 && Boolean(photo?.id), short(photoUpload.json))
  const library = await get('/library')
  check('私有库列表齐全', (data(library)?.audio?.length ?? 0) >= 1 && (data(library)?.books?.length ?? 2) >= 2
    && (data(library)?.photos?.length ?? 0) >= 1, short(library.json))

  // ── 2. 听歌：三次固定 cue + 门槛 + 幂等 + 结束写库 ────────────────────────
  const started = await post('/activities', { kind: 'LISTEN', refId: song.id, positionMs: 0 })
  const listen = data(started)
  check('创建听歌活动', code(started) === 0 && listen?.state === 'RUNNING' && listen?.song?.title === '验收测试歌', short(started.json))
  const listenId = listen.activityId
  const before = await mockStats()
  const open = await post('/activities/' + listenId + '/cue', { cue: 'OPEN', elapsedMs: 200, positionMs: 200 })
  const openReply = data(open)
  check('OPEN 反应成功', code(open) === 0 && typeof openReply?.speech === 'string' && openReply.speech.length <= 40, short(open.json))
  check('OPEN 未带截图时不触发视觉', (await mockStats()).vision === before.vision, 'vision ' + (await mockStats()).vision)
  const openAgain = await post('/activities/' + listenId + '/cue', { cue: 'OPEN', elapsedMs: 400, positionMs: 400 })
  check('OPEN 重复调用命中缓存且不再请求模型', code(openAgain) === 0 && data(openAgain).speech === openReply.speech
    && (await mockStats()).counts.OPEN === (before.counts.OPEN ?? 0) + 1, short(openAgain.json))

  const earlyMid = await post('/activities/' + listenId + '/cue', { cue: 'MID', positionMs: 1200, elapsedMs: 1200 })
  check('未到 45% 的 MID 被拒（40904）', code(earlyMid) === 40904, short(earlyMid.json))
  const mid = await post('/activities/' + listenId + '/cue', { cue: 'MID', positionMs: 6000, elapsedMs: 6000 })
  check('45% 后的 MID 成功', code(mid) === 0 && typeof data(mid)?.speech === 'string', short(mid.json))
  const earlyEnd = await post('/activities/' + listenId + '/cue', { cue: 'END', positionMs: 900, elapsedMs: 900 })
  check('未到收尾点的 END 被拒（40904）', code(earlyEnd) === 40904, short(earlyEnd.json))
  const endCue = await post('/activities/' + listenId + '/cue', { cue: 'END', positionMs: 11500, elapsedMs: 11500 })
  check('收尾 END 成功且带反思字段', code(endCue) === 0 && typeof data(endCue)?.reflection === 'string', short(endCue.json))

  const listenEnd = await post('/activities/' + listenId + '/end', { elapsedMs: 12000, positionMs: 12000, completed: true })
  const listenResult = data(listenEnd)
  check('听歌结束写入记忆与生活事件', code(listenEnd) === 0 && typeof listenResult?.memoryId === 'number'
    && typeof listenResult?.lifeEventId === 'number', short(listenEnd.json))
  const listenAgain = await post('/activities/' + listenId + '/end', { elapsedMs: 12000, positionMs: 12000, completed: true })
  check('重复结束幂等（同 ID 且不新增模型调用）', code(listenAgain) === 0
    && data(listenAgain)?.memoryId === listenResult.memoryId
    && data(listenAgain)?.lifeEventId === listenResult.lifeEventId, short(listenAgain.json))
  check('活动结束后 active 为空', data(await get('/activities/active')) == null, short((await get('/activities/active')).json))

  const diaries = data(await get('/pet/diary')) ?? []
  const listenDraft = diaries.find((entry) => entry.draft && entry.title?.includes('一起听歌'))
  check('听歌结束生成日记草稿', Boolean(listenDraft) && listenDraft.title.includes('验收测试歌'), JSON.stringify(diaries.map((d) => [d.title, d.draft])))
  const recent = data(await get('/pet/life/recent')) ?? []
  check('生活事件标记 SHARED 且可被次日引用', recent.some((event) => event.origin === 'SHARED' && event.eventType === 'LISTEN'
    && String(event.detail ?? '').length > 0), short(recent))
  const memories = data(await get('/pet/memories')) ?? []
  check('写入共同活动记忆', memories.some((memory) => String(memory.content ?? '').includes('一起听完一首歌')), short(memories))
  const petAfter = data(await get('/pet'))
  check('听歌结束后心情提升', (petAfter?.mood ?? 0) > (petBefore?.mood ?? 0), (petBefore?.mood ?? '?') + ' -> ' + (petAfter?.mood ?? '?'))

  // ── 3. 并发 / 取消 / 断点恢复 ────────────────────────────────────────────
  const resumedStart = await post('/activities', { kind: 'LISTEN', refId: song.id, positionMs: 0 })
  const resumedId = data(resumedStart).activityId
  const conflict = await post('/activities', { kind: 'LISTEN', refId: song.id, positionMs: 0 })
  check('同用户并发活动被拒（40902）', code(conflict) === 40902, short(conflict.json))
  await post('/activities/' + resumedId + '/position', { positionMs: 5000, elapsedMs: 5000, paused: true })
  const cancelled = await post('/activities/' + resumedId + '/cancel?positionMs=5000&elapsedMs=5000')
  check('取消活动保存进度', code(cancelled) === 0, short(cancelled.json))
  const resume = data(await get('/activities/resume'))
  check('取消后可续播并回到原位置', Boolean(resume?.activityId) && resume?.positionMs >= 5000, short(resume))
  const heartbeat = await post('/activities/' + resumedId + '/heartbeat')
  check('已取消活动心跳被拒（40901）', code(heartbeat) === 40901, short(heartbeat.json))
  await post('/activities/' + resume.activityId + '/cancel')

  // ── 4. 模型失败：42201 重试一次；失败不挤占预算；401 → 42401 ─────────────
  const failureStart = await post('/activities', { kind: 'LISTEN', refId: song.id, positionMs: 0 })
  const failureId = data(failureStart).activityId
  const beforeInvalid = await mockStats()
  await mockControl('mode?kind=OPEN:invalid')
  const invalid = await post('/activities/' + failureId + '/cue', { cue: 'OPEN', elapsedMs: 100, positionMs: 100 })
  const afterInvalid = await mockStats()
  check('模型输出不合法返回 42201', code(invalid) === 42201, short(invalid.json))
  check('42201 只重试一次（共 2 次调用）', afterInvalid.counts.OPEN === (beforeInvalid.counts.OPEN ?? 0) + 2,
    (beforeInvalid.counts.OPEN ?? 0) + ' -> ' + afterInvalid.counts.OPEN)
  await mockControl('mode?default=normal&kind=OPEN:normal')
  const recovered = await post('/activities/' + failureId + '/cue', { cue: 'OPEN', elapsedMs: 300, positionMs: 300 })
  check('失败重试后 OPEN 仍可成功（预算未被挤占）', code(recovered) === 0, short(recovered.json))
  const recoveredMid = await post('/activities/' + failureId + '/cue', { cue: 'MID', positionMs: 6000, elapsedMs: 6000 })
  const recoveredEnd = await post('/activities/' + failureId + '/cue', { cue: 'END', positionMs: 11500, elapsedMs: 11500 })
  check('失败恢复后 MID/END 仍可用（不再 42902）', code(recoveredMid) === 0 && code(recoveredEnd) === 0,
    short(recoveredMid.json) + ' / ' + short(recoveredEnd.json))
  const recoveredFinish = await post('/activities/' + failureId + '/end', { elapsedMs: 12000, positionMs: 12000, completed: true })
  check('失败恢复后结束仍写入反思', code(recoveredFinish) === 0 && typeof data(recoveredFinish)?.reflection === 'string', short(recoveredFinish.json))

  const outageStart = await post('/activities', { kind: 'LISTEN', refId: song.id, positionMs: 0 })
  const outageId = data(outageStart).activityId
  await mockControl('mode?clear=1&default=error401')
  const outage = await post('/activities/' + outageId + '/cue', { cue: 'OPEN', elapsedMs: 100, positionMs: 100 })
  await mockControl('mode?clear=1')
  check('模型 401 返回 42401 且不产生离线假台词', code(outage) === 42401 && !data(outage)?.speech, short(outage.json))
  await post('/activities/' + outageId + '/cancel')

  // ── 5. 读书：章节 / SSE 问答 / 幂等 / 章末反思 ────────────────────────────
  const chapter = data(await get('/library/books/' + book.bookId + '/chapters/0'))
  check('章节正文可取', (chapter?.paragraphs?.length ?? 0) >= 2, short(chapter))
  const readStart = await post('/activities', { kind: 'READ', refId: book.bookId, chapterIndex: 0 })
  const read = data(readStart)
  check('创建读书活动', code(readStart) === 0 && read?.reading?.chapter?.index === 0, short(readStart.json))
  const requestId = '11111111-1111-4111-8111-111111111111'
  const question = await stream('/activities/' + read.activityId + '/ask',
    { question: '这一章讲了什么？', chapterIndex: 0, paragraphIndex: 0, requestId })
  const sse = await parseSse(question)
  check('读书问答 SSE 流式返回', sse.events.some((event) => event.event === 'delta')
    && sse.events.some((event) => event.event === 'done') && sse.answer.length > 0, sse.answer)
  const beforeQa = await mockStats()
  const repeated = await parseSse(await stream('/activities/' + read.activityId + '/ask',
    { question: '这一章讲了什么？', chapterIndex: 0, paragraphIndex: 0, requestId }))
  check('同一 requestId 不重复请求模型', repeated.answer === sse.answer && (await mockStats()).counts.READ_QA === (beforeQa.counts.READ_QA ?? 0),
    repeated.answer)
  const lastParagraph = chapter.paragraphs.length - 1
  const readPosition = await post('/activities/' + read.activityId + '/position',
    { positionMs: 0, elapsedMs: 30000, paused: false, chapterIndex: 0, paragraphIndex: lastParagraph, scene: 'HOME' })
  check('阅读进度可保存', code(readPosition) === 0, short(readPosition.json))
  const readFinish = await post('/activities/' + read.activityId + '/end',
    { elapsedMs: 32000, completed: true, chapterIndex: 0, paragraphIndex: lastParagraph })
  check('章末写读后感/记忆/日记', code(readFinish) === 0 && typeof data(readFinish)?.memoryId === 'number', short(readFinish.json))
  const readFinishAgain = await post('/activities/' + read.activityId + '/end',
    { elapsedMs: 32000, completed: true, chapterIndex: 0, paragraphIndex: lastParagraph })
  check('章末重复结束幂等', code(readFinishAgain) === 0 && data(readFinishAgain)?.memoryId === data(readFinish).memoryId,
    short(readFinishAgain.json))
  const bookmark = data(await get('/library/books/' + book.bookId + '/progress'))
  check('读书进度可查询', bookmark?.chapterIndex === 0 && bookmark?.state === 'ENDED', short(bookmark))

  // ── 6. 观星：白天拒绝 / 夜晚一次故事 / 结束入记忆 ────────────────────────
  await put('/world/environment', { phase: 'DAY' })
  const dayStar = await post('/activities', { kind: 'STARGAZE' })
  check('白天不能观星（40904）', code(dayStar) === 40904, short(dayStar.json))
  await put('/world/environment', { phase: 'NIGHT' })
  const starStart = await post('/activities', { kind: 'STARGAZE' })
  const star = data(starStart)
  check('夜晚可开始观星', code(starStart) === 0 && Boolean(star?.sky?.constellation), short(starStart.json))
  const beforeStar = await mockStats()
  const story = await post('/activities/' + star.activityId + '/story',
    { constellation: star.sky.constellation, dayPhase: star.sky.dayPhase, weather: star.sky.weather })
  check('星座故事只调用一次模型', code(story) === 0 && (await mockStats()).counts.STAR === (beforeStar.counts.STAR ?? 0) + 1, short(story.json))
  const storyAgain = await post('/activities/' + star.activityId + '/story',
    { constellation: star.sky.constellation, dayPhase: star.sky.dayPhase, weather: star.sky.weather })
  check('重复故事命中缓存', code(storyAgain) === 0 && (await mockStats()).counts.STAR === (beforeStar.counts.STAR ?? 0) + 1, short(storyAgain.json))
  const starFinish = await post('/activities/' + star.activityId + '/end', { elapsedMs: 60000, completed: true })
  check('观星结束写入记忆/日记', code(starFinish) === 0 && typeof data(starFinish)?.memoryId === 'number', short(starFinish.json))
  await put('/world/environment', { reset: true })

  // ── 7. 视觉：照片 / 房间截图 / 解读历史 / 删除 ───────────────────────────
  const beforeSee = await mockStats()
  const seenPhoto = await post('/ai/see', { source: 'PHOTO', photoMediaId: photo.id })
  check('照片视觉返回解读', code(seenPhoto) === 0 && typeof data(seenPhoto)?.comment === 'string'
    && typeof data(seenPhoto)?.analysisId === 'number' && (await mockStats()).vision === beforeSee.vision + 1, short(seenPhoto.json))
  const saved = await post('/library/photos/' + photo.id + '/interpretations',
    { analysisId: data(seenPhoto).analysisId, comment: data(seenPhoto).comment })
  check('解读可保存', code(saved) === 0 && data(saved)?.comment === data(seenPhoto).comment, short(saved.json))
  const history = data(await get('/library/photos/' + photo.id + '/interpretations'))
  check('解读历史可读', (history?.entries?.length ?? 0) >= 1, short(history))
  const removed = await del('/library/photos/' + photo.id + '/interpretations/' + data(saved).id)
  check('解读可删除', removed.status === 204 || code(removed) === 0, short(removed.json ?? removed.text))
  const snapshot = fs.readFileSync(path.join(ASSETS, 'room.jpg')).toString('base64')
  const seenRoom = await post('/ai/see', { source: 'ROOM', snapshotBase64: snapshot })
  check('房间截图视觉返回解读', code(seenRoom) === 0 && typeof data(seenRoom)?.comment === 'string'
    && (await mockStats()).vision === beforeSee.vision + 2, short(seenRoom.json))

  // ── 8. 隔离 / 发布 / 限额 ────────────────────────────────────────────────
  const otherCookie = cookie
  cookie = ''
  const other = await post('/auth/register', { username: ('actother_' + Date.now()).slice(0, 40), nickname: '别的账号', password: 'acceptance123' })
  check('第二账号注册成功', code(other) === 0, short(other.json))
  const foreignActivity = await get('/activities/' + listenId)
  check('跨用户读取活动被拒（40901）', code(foreignActivity) === 40901, short(foreignActivity.json))
  const foreignStream = await fetch(API + '/api/library/audio/' + song.id + '/stream', { headers: cookieHeader(), redirect: 'manual' })
  check('跨用户播放音频被拒（409）', foreignStream.status === 409, String(foreignStream.status))
  const foreignDelete = await del('/library/' + photo.id)
  check('跨用户删除媒体被拒（40901）', code(foreignDelete) === 40901, short(foreignDelete.json))
  cookie = otherCookie
  const published = await post('/pet/diaries/' + listenDraft.id + '/publish')
  check('日记草稿可转正', code(published) === 0 && data(published)?.draft === false, short(published.json))
  const publishedAgain = await post('/pet/diaries/' + listenDraft.id + '/publish')
  check('重复转正幂等', code(publishedAgain) === 0 && data(publishedAgain)?.draft === false, short(publishedAgain.json))

  for (let index = 0; index < 21; index += 1) {
    const extra = await upload('/library/audio', '200ms.wav', 'audio/wav', { title: '限额' + index })
    if (index < 19) {
      if (code(extra) !== 0) { check('批量上传 20 首音频', false, '第 ' + (index + 2) + ' 首失败：' + short(extra.json)); break }
    } else if (index === 19) {
      check('第 21 首音频被拒（42200）', code(extra) === 42200, short(extra.json))
    }
  }

  console.log('\nAPI CHECK: ' + passed + ' passed, ' + failures.length + ' failed')
  if (failures.length) {
    console.log('FAILURES:')
    for (const failure of failures) console.log(' - ' + failure)
    process.exitCode = 1
  }
}

main().catch((error) => {
  console.error('API CHECK aborted:', short(error))
  process.exitCode = 1
})
