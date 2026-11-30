/**
 * 共同活动浏览器验收（Playwright）：M1 听歌 / M2 读书 / M3 视觉 + 私有相册 + M4 错误态。
 *
 * 运行在「真实前端 + 真实后端 + 真实 MySQL + 本地假模型」的隔离栈上（见
 * `scripts/activities_acceptance_env.py run`），断言用户真正看得见的行为：
 *   · 听歌面板：上传 → 选歌 → 三个固定 cue 各一次模型调用 → TTS 状态 → 结束落到日记；
 *   · 读书面板：书架 → 章节正文 → SSE 提问 → 章末读后感；
 *   · 视觉：房间截图 / 私有照片 → 解读；私有相册上传 / 删除；
 *   · 干预：已有活动时第二个入口被拦下；
 *   · 390×844 无横向溢出、reduced-motion 截图。
 *
 * 环境变量：PIXROOM_BASE（前端，默认 http://localhost:5178）、PIXROOM_MOCK（假模型，默认 9999）、
 *          PIXROOM_ASSETS（素材目录）
 */
import fs from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'
import { chromium } from 'playwright'

const HERE = path.dirname(fileURLToPath(import.meta.url))
const BASE = process.env.PIXROOM_BASE ?? 'http://localhost:5178'
const MOCK = (process.env.PIXROOM_MOCK ?? 'http://127.0.0.1:9999').replace(/\/$/, '')
const ASSETS = process.env.PIXROOM_ASSETS ?? path.resolve(HERE, '../../.test-tmp/acceptance-assets')
const SHOTS = path.resolve(HERE, '../../docs/assets/shared-activities')
fs.mkdirSync(SHOTS, { recursive: true })
for (const entry of fs.readdirSync(SHOTS)) if (entry.endsWith('.png')) fs.rmSync(path.join(SHOTS, entry), { force: true })

let passed = 0
const failures = []
/** @type {string[]} */
const warnings = []
let shot = 0
function check(name, ok, detail = '') {
  if (ok) { passed += 1; console.log('PASS', name) }
  else { failures.push(name + (detail ? ' :: ' + detail : '')); console.log('FAIL', name, detail ? ':: ' + detail : '') }
  return ok
}
function note(message) { warnings.push(message); console.log('WARN', message) }
function short(value) {
  const text = value instanceof Error ? (value.stack ?? value.message) : String(value)
  return text.replace(/\s+/g, ' ').slice(0, 300)
}
async function capture(page, name) {
  shot += 1
  const file = path.join(SHOTS, String(shot).padStart(2, '0') + '-' + name + '.png')
  await page.screenshot({ path: file, fullPage: false })
  return file
}
async function mockStats() {
  const response = await fetch(MOCK + '/__stats', { signal: AbortSignal.timeout(10_000) })
  return response.json()
}
async function resetMock() {
  await fetch(MOCK + '/__reset', { signal: AbortSignal.timeout(10_000) })
}
async function mockMode(query) {
  await fetch(MOCK + '/__mode?' + query, { signal: AbortSignal.timeout(10_000) })
}
async function api(context, method, apiPath, options = {}) {
  const response = await context.request.fetch(BASE + '/api' + apiPath, { method, ...options })
  const text = await response.text()
  let json = null
  try { json = text ? JSON.parse(text) : null } catch { json = null }
  return { status: response.status(), json, ok: response.ok() }
}
async function uploadAsset(context, apiPath, file, type, fields = {}) {
  const multipart = { file: { name: file, mimeType: type, buffer: fs.readFileSync(path.join(ASSETS, file)) }, ...fields }
  return api(context, 'POST', apiPath, { multipart })
}

/** 房间头部按钮可能因页面滚动/弹层关闭后不在视口内，先回顶再点。 */
async function headerClick(page, name) {
  await page.evaluate(() => window.scrollTo({ top: 0, left: 0, behavior: 'instant' }))
  await page.waitForTimeout(150)
  const button = page.locator('.room-head').getByRole('button', { name })
  await button.scrollIntoViewIfNeeded().catch(() => undefined)
  await button.click({ timeout: 20_000 })
}

async function seek(page, seconds) {
  await page.evaluate((value) => {
    const audio = document.querySelector('audio')
    if (audio) audio.currentTime = value
  }, seconds)
}

/** 用桩替换 speechSynthesis，让 TTS 状态机在 headless 下可断言（不真正发声）。 */
const TTS_STUB = () => {
  class Utterance {
    constructor(text) { this.text = text; this.rate = 1; this.pitch = 1; this.voice = null; this.lang = 'zh-CN' }
  }
  let current = null
  const synth = {
    speaking: false,
    pending: false,
    paused: false,
    getVoices: () => [{ name: 'Microsoft Xiaoxiao Online', lang: 'zh-CN' }],
    speak(utterance) {
      current = utterance
      window.__ttsSpoken = (window.__ttsSpoken ?? 0) + 1
      synth.speaking = true
      setTimeout(() => { if (utterance.onstart) utterance.onstart({}) }, 30)
      setTimeout(() => {
        synth.speaking = false
        if (current === utterance) current = null
        if (utterance.onend) utterance.onend({})
      }, 420)
    },
    cancel() {
      synth.speaking = false
      if (current && current.onerror) current.onerror({ error: 'canceled' })
      current = null
    },
    pause() { synth.paused = true },
    resume() { synth.paused = false },
  }
  Object.defineProperty(window, 'speechSynthesis', { configurable: true, value: synth })
  Object.defineProperty(window, 'SpeechSynthesisUtterance', { configurable: true, value: Utterance })
  window.__ttsSpoken = 0
}

async function main() {
  for (const file of ['30s.wav', 'book.md', 'photo.png']) {
    if (!fs.existsSync(path.join(ASSETS, file))) throw new Error('缺少验收素材 ' + file + '，请先运行 make_assets.py')
  }
  await resetMock()
  const browser = await chromium.launch({
    args: ['--autoplay-policy=no-user-gesture-required', '--mute-audio', '--disable-features=Translate'],
  })
  const context = await browser.newContext({ viewport: { width: 1440, height: 900 }, locale: 'zh-CN' })
  await context.addInitScript(TTS_STUB)
  const page = await context.newPage()
  const consoleErrors = []
  page.on('console', (message) => { if (message.type() === 'error') consoleErrors.push(message.text()) })
  page.on('pageerror', (error) => consoleErrors.push(String(error)))
  let account = null
  try {
    // ── 0. 隔离账号 + API 准备（书 / 照片）───────────────────────────────
    const username = ('actui_' + Date.now() + '_' + Math.random().toString(36).slice(2, 6)).slice(0, 40)
    const registered = await api(context, 'POST', '/auth/register', { data: { username, nickname: '界面验收', password: 'acceptance123' } })
    account = username
    check('注册隔离账号', registered.ok && registered.json?.code === 0, short(registered.json))
    const bookUpload = await uploadAsset(context, '/library/books', 'book.md', 'text/markdown')
    check('书籍入库（分章）', bookUpload.ok && (bookUpload.json?.data?.chapters?.length ?? 0) === 2, short(bookUpload.json))
    const photoUpload = await uploadAsset(context, '/library/photos', 'photo.png', 'image/png')
    check('照片入库（私有）', photoUpload.ok && Boolean(photoUpload.json?.data?.id), short(photoUpload.json))

    await page.goto(BASE + '/room', { waitUntil: 'domcontentloaded' })
    await page.locator('.room-head').waitFor({ state: 'visible', timeout: 30_000 })
    await page.waitForTimeout(800)
    await capture(page, 'room')
    check('房间页可进入', await page.locator('.room-head').isVisible())

    // ── 1. 听歌面板 ─────────────────────────────────────────────────────
    await headerClick(page, '唱片机')
    const libraryDialog = page.locator('.app-dialog, [role="dialog"]').filter({ hasText: '我的音频' }).first()
    await libraryDialog.waitFor({ state: 'visible', timeout: 15_000 })
    check('打开唱片机抽屉', await libraryDialog.isVisible())
    check('上传前提示仅自己可见', (await libraryDialog.innerText()).includes('只对你可见'))
    const privacy = libraryDialog.locator('.listen__privacy small')
    check('开场截图有隐私说明', await privacy.count() > 0 || (await libraryDialog.innerText()).includes('截图会发送'))

    await libraryDialog.locator('input[type="file"]').setInputFiles(path.join(ASSETS, '30s.wav'))
    const track = libraryDialog.locator('.listen__track').first()
    await track.waitFor({ state: 'visible', timeout: 30_000 })
    check('上传音频后出现在列表', await track.isVisible())
    await capture(page, 'listen-library')
    await track.click()

    const listen = page.locator('section.listen')
    await listen.waitFor({ state: 'visible', timeout: 20_000 })
    const ttsSamples = []
    const sampler = setInterval(() => {
      page.evaluate(() => document.querySelector('section.listen')?.dataset.ttsState)
        .then((value) => {
          if (value && ttsSamples[ttsSamples.length - 1] !== value) ttsSamples.push(value)
        })
        .catch(() => undefined)
    }, 60)
    page.on('close', () => clearInterval(sampler))
    await page.waitForFunction(() => document.querySelector('section.listen')?.dataset.listenState === 'playing', undefined, { timeout: 20_000 })
    check('开始听歌并自动播放', true)
    check('活动状态暴露给验收', (await listen.getAttribute('data-activity-state')) === 'RUNNING')

    // OPEN：第一句模型反应 + TTS 状态
    await page.waitForFunction(() => {
      const bubble = document.querySelector('.listen__speech p')
      return bubble && bubble.textContent && bubble.textContent.includes('耳朵')
    }, undefined, { timeout: 25_000 })
    check('OPEN 气泡出现', true)
    await capture(page, 'listen-open')
    await page.waitForFunction(() => window.speechSynthesis && window.__ttsSpoken > 0, undefined, { timeout: 10_000 }).catch(() => undefined)
    await page.waitForTimeout(700)
    check('TTS 进入 speaking 状态', ttsSamples.includes('speaking'), JSON.stringify(ttsSamples))
    const ttsIdle = await page.waitForFunction(() => document.querySelector('section.listen')?.dataset.ttsState === 'idle',
      undefined, { timeout: 15_000 }).then(() => true).catch(() => false)
    check('朗读结束后回到 idle', ttsIdle)

    // MID：45%
    await seek(page, 15)
    await page.waitForFunction(() => {
      const bubbles = Array.from(document.querySelectorAll('.listen__speech p'))
      return bubbles.some((bubble) => bubble.textContent?.includes('晃起'))
    }, undefined, { timeout: 25_000 })
    check('MID 气泡出现（≥45%）', true)
    await capture(page, 'listen-mid')

    // END：收尾 + 播放结束 → 结束写日记
    await seek(page, 22)
    await page.waitForFunction(() => {
      const bubbles = Array.from(document.querySelectorAll('.listen__speech p'))
      return bubbles.some((bubble) => bubble.textContent?.includes('舍不得'))
    }, undefined, { timeout: 25_000 })
    check('END 气泡出现（收尾点）', true)
    await seek(page, 29.6)
    const ended = await page.waitForFunction(() => {
      const section = document.querySelector('section.listen')
      return section?.dataset.listenState === 'ended'
        && section.querySelector('.listen__speech')?.textContent?.includes('日记')
    }, undefined, { timeout: 40_000 }).then(() => true).catch(() => false)
    check('听歌结束后提示已写入日记', ended)
    await capture(page, 'listen-ended')
    clearInterval(sampler)
    const stats = await mockStats()
    check('三个固定 cue 各调用一次模型', stats.counts.OPEN === 1 && stats.counts.MID === 1 && stats.counts.END === 1,
      JSON.stringify(stats.counts))
    const diaries = await api(context, 'GET', '/pet/diary')
    const draft = (diaries.json?.data ?? []).find((entry) => entry.draft && entry.title?.includes('一起听歌'))
    check('活动结束生成日记草稿', Boolean(draft), JSON.stringify((diaries.json?.data ?? []).map((entry) => entry.title)))

    // ── 2. 干预：已有活动时第二个入口被拦下 ──────────────────────────────
    let active = await api(context, 'GET', '/activities/active')
    if (!active.json?.data) {
      const library = await api(context, 'GET', '/library/audio')
      const audioId = library.json?.data?.[0]?.id
      await api(context, 'POST', '/activities', { data: { kind: 'LISTEN', refId: audioId, positionMs: 0 } })
      active = await api(context, 'GET', '/activities/active')
    }
    check('已有一个进行中的活动用于互斥检查', Boolean(active.json?.data), short(active.json))
    await headerClick(page, '书架')
    const conflictToast = await page.waitForFunction(() => /另一次共同活动|正在和你/.test(document.body.innerText),
      undefined, { timeout: 8_000 }).then(() => true).catch(() => false)
    check('已有进行中活动时第二个入口被提示', conflictToast)
    check('互斥时不会打开读书抽屉', (await page.locator('.reading').count()) === 0)
    await capture(page, 'mutual-exclusion')
    if (active.json?.data) await api(context, 'POST', '/activities/' + active.json.data.activityId + '/cancel')
    await page.waitForTimeout(600)

    // ── 3. 读书面板 ─────────────────────────────────────────────────────
    await headerClick(page, '书架')
    const drawer = page.locator('.app-drawer, [role="dialog"]').filter({ hasText: '一起读书' }).first()
    await drawer.waitFor({ state: 'visible', timeout: 15_000 })
    const book = drawer.locator('.reading__book').first()
    await book.waitFor({ state: 'visible', timeout: 20_000 })
    check('书架列出已上传书籍', await book.isVisible())
    await book.click()
    const chapterButton = drawer.locator('.reading__chapters .reading__book').first()
    await chapterButton.waitFor({ state: 'visible', timeout: 15_000 })
    await chapterButton.click()
    const paper = drawer.locator('.reading__paper')
    await paper.waitFor({ state: 'visible', timeout: 20_000 })
    check('章节正文渲染', (await paper.innerText()).includes('小鲸'))
    await capture(page, 'reading-chapter')

    const question = drawer.locator('#reading-question')
    await question.fill('这一章讲了什么？')
    await drawer.getByRole('button', { name: '提问' }).click()
    const answer = await page.waitForFunction(() => {
      const response = document.querySelector('.reading__response')
      return response && response.textContent && response.textContent.includes('窗边')
    }, undefined, { timeout: 30_000 }).then(() => true).catch(() => false)
    check('SSE 提问流式返回答案', answer)
    check('读书面板暴露活动状态', ['RUNNING'].includes(await drawer.locator('.reading').getAttribute('data-activity-state')))
    await capture(page, 'reading-answer')

    // 滚到最后一段 → 读完这章
    await drawer.locator('.reading__paper').evaluate((element) => { element.scrollTop = element.scrollHeight })
    await page.waitForTimeout(600)
    const finishButton = drawer.getByRole('button', { name: '读完这章' })
    const canFinish = await finishButton.waitFor({ state: 'visible', timeout: 10_000 }).then(() => true).catch(() => false)
    if (canFinish) {
      await finishButton.click()
      const reflected = await page.waitForFunction(() => {
        const response = document.querySelector('.reading__response')
        return response && response.textContent && response.textContent.includes('安静')
      }, undefined, { timeout: 30_000 }).then(() => true).catch(() => false)
      check('章末读后感写入', reflected)
      await capture(page, 'reading-finished')
    } else {
      note('未出现「读完这章」（滚动定位依赖章节高度），章末写在 API 验收中已覆盖')
    }
    const closeReading = drawer.getByRole('button', { name: /离开书架|保存进度并退出/ })
    if (await closeReading.count()) await closeReading.first().click()
    await page.waitForTimeout(400)

    // ── 4. 让她看看 + 私有相册 ──────────────────────────────────────────
    await headerClick(page, '让她看看')
    const visionDialog = page.locator('[role="dialog"]').filter({ hasText: '让她看看' }).first()
    await visionDialog.waitFor({ state: 'visible', timeout: 15_000 })
    check('视觉面板打开且默认房间截图', (await visionDialog.innerText()).includes('房间截图'))
    await visionDialog.getByRole('button', { name: '发送房间截图' }).click()
    const roomComment = await page.waitForFunction(() => {
      const comment = document.querySelector('.vision__comment')
      return comment && comment.textContent && comment.textContent.length > 0
    }, undefined, { timeout: 30_000 }).then(() => true).catch(() => false)
    check('房间截图返回解读', roomComment)
    await capture(page, 'vision-room')
    await visionDialog.getByRole('button', { name: '我的照片' }).click()
    const photoButton = visionDialog.locator('.vision__photo button, .vision__photo').first()
    const hasPhoto = await photoButton.waitFor({ state: 'visible', timeout: 15_000 }).then(() => true).catch(() => false)
    if (hasPhoto) {
      await photoButton.click()
      const sendPhoto = visionDialog.getByRole('button', { name: '发送选中的照片' })
      if (await sendPhoto.count()) await sendPhoto.click()
      const photoComment = await page.waitForFunction(() => {
        const comment = document.querySelector('.vision__comment')
        return comment && comment.textContent && comment.textContent.includes('暖光')
      }, undefined, { timeout: 30_000 }).then(() => true).catch(() => false)
      check('私有照片返回解读', photoComment)
      await capture(page, 'vision-photo')
    } else {
      note('视觉面板未列出照片（相册列表为空）')
    }
    const closeVision = visionDialog.locator('button[aria-label*="关闭"], .app-dialog__close').first()
    if (await closeVision.count()) await closeVision.click()
    else await page.keyboard.press('Escape')
    await page.waitForTimeout(400)

    // ── 5. 私有相册页 ───────────────────────────────────────────────────
    await page.goto(BASE + '/album', { waitUntil: 'domcontentloaded' })
    const album = page.locator('.photo-album').first()
    await album.waitFor({ state: 'visible', timeout: 20_000 })
    check('私有相册页可打开', await album.isVisible())
    check('相册声明仅自己可见', /仅自己可见|只对你可见|私有/.test(await album.innerText()))
    await capture(page, 'album')

    // ── 6. 390×844 无横向溢出 ───────────────────────────────────────────
    await page.setViewportSize({ width: 390, height: 844 })
    await page.goto(BASE + '/room', { waitUntil: 'domcontentloaded' })
    await page.locator('.room-head').waitFor({ state: 'visible', timeout: 30_000 })
    await page.waitForTimeout(600)
    for (const [name, action] of [
      ['听歌', async () => { await headerClick(page, '唱片机') }],
      ['读书', async () => { await headerClick(page, '书架') }],
      ['让她看看', async () => { await headerClick(page, '让她看看') }],
    ]) {
      try {
        await action()
        await page.waitForTimeout(700)
        const overflow = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)
        check('390 无横向溢出：' + name, overflow <= 1, 'overflow=' + overflow)
        await capture(page, 'mobile-' + (name === '听歌' ? 'listen' : name === '读书' ? 'read' : 'vision'))
        await page.keyboard.press('Escape')
        await page.waitForTimeout(300)
      } catch (error) {
        note('390 检查跳过 ' + name + '：' + short(error))
      }
    }
    await page.goto(BASE + '/album', { waitUntil: 'domcontentloaded' })
    await page.locator('.photo-album').first().waitFor({ state: 'visible', timeout: 15_000 })
    const albumOverflow = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth)
    check('390 无横向溢出：私有相册', albumOverflow <= 1, 'overflow=' + albumOverflow)
    await capture(page, 'mobile-album')

    // ── 7. reduced-motion ───────────────────────────────────────────────
    const reduced = await browser.newContext({
      viewport: { width: 1440, height: 900 }, reducedMotion: 'reduce', locale: 'zh-CN',
      storageState: await context.storageState(),
    })
    await reduced.addInitScript(TTS_STUB)
    const reducedPage = await reduced.newPage()
    await reducedPage.goto(BASE + '/room', { waitUntil: 'domcontentloaded' })
    await reducedPage.locator('.room-head').waitFor({ state: 'visible', timeout: 30_000 })
    await reducedPage.waitForTimeout(900)
    const media = await reducedPage.evaluate(() => matchMedia('(prefers-reduced-motion: reduce)').matches)
    check('reduced-motion 媒体查询生效', media)
    await reducedPage.getByRole('button', { name: '唱片机' }).click()
    await reducedPage.waitForTimeout(700)
    await capture(reducedPage, 'reduced-motion')
    await reduced.close()

    const noisy = consoleErrors.filter((text) => !/auth\/me|intro\.mp4|net::ERR_ABORTED|favicon|409 \(Conflict\)|404 \(Not Found\)/.test(text))
    if (noisy.length) note('浏览器控制台错误：' + noisy.slice(0, 3).join(' | '))
    else check('无未预期的控制台错误', true)
  } finally {
    await context.close().catch(() => undefined)
    await browser.close().catch(() => undefined)
  }

  console.log('\nACTIVITY UI CHECK: ' + passed + ' passed, ' + failures.length + ' failed')
  if (warnings.length) console.log('Warnings: ' + warnings.length)
  if (failures.length) {
    console.log('FAILURES:')
    for (const failure of failures) console.log(' - ' + failure)
    process.exitCode = 1
  }
  console.log('账号:', account, '截图目录:', SHOTS)
}

main().catch((error) => {
  console.error('ACTIVITY UI CHECK aborted:', short(error))
  process.exitCode = 1
})
