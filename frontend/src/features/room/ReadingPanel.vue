<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, shallowRef, watch } from 'vue'
import { activitiesApi, readingApi } from '@/api/activities'
import type { Book, ReadingActivity, ReadingBookmark, ReadingPosition, ReadingQuestion, ReadingScene } from '@/api/activities'
import { ApiError } from '@/api/http'
import AppButton from '@/components/ui/AppButton.vue'
import AppDrawer from '@/components/ui/AppDrawer.vue'
import PixelMatrixLoader from '@/components/ui/PixelMatrixLoader.vue'
import { useTtsQueue } from './useTtsQueue'
import { activityErrorCode, activityErrorFrom, activityErrorMessage, isActivityQuotaCode } from './activityError'
import { createVisualThrottle } from './visualThrottle'

const props = defineProps<{ scene: ReadingScene; ready: boolean }>()
const open = defineModel<boolean>('open', { default: false })
const emit = defineEmits<{ visual: [ReadingScene | null, string | null, boolean]; saved: [] }>()
const tts = useTtsQueue()
const { state: ttsState, source: ttsSource, error: ttsError } = tts
const books = ref<Book[]>([])
const selected = shallowRef<Book | null>(null)
const bookmark = shallowRef<ReadingBookmark | null>(null)
const session = shallowRef<ReadingActivity | null>(null)
const reader = ref<HTMLElement | null>(null)
const shelf = ref(true)
const paragraph = ref(0)
const reachedEnd = ref(false)
const busy = ref(false)
const otherActive = ref(false)
const ended = ref(false)
const savingReflection = ref(false)
const reflection = ref('')
const reflectionError = ref('')
const reflectionErrorCode = ref<number | null>(null)
const error = ref('')
const errorCode = ref<number | null>(null)
const positionError = ref('')
const modelNotice = ref('')
const question = ref('')
const answer = ref('')
const askError = ref('')
const askErrorCode = ref<number | null>(null)
const asking = ref(false)
const restoreNotice = ref('')
const history = ref<{ question: string; answer: string }[]>([])
const chapter = computed(() => session.value?.reading.chapter)
const nextChapter = computed(() => session.value?.reading.book.chapters.find(item => item.index === (chapter.value?.index ?? -1) + 1))
const resumeChapter = computed(() => {
  const saved = bookmark.value
  if (!saved) return
  const index = saved.chapterIndex + (saved.state === 'ENDED' ? 1 : 0)
  return selected.value?.chapters.find(item => item.index === index)
})
const working = computed(() => busy.value || savingReflection.value)
const activityState = computed<'RUNNING' | 'ENDED' | 'CANCELLED'>(() =>
  ended.value ? 'ENDED' : session.value ? 'RUNNING' : 'CANCELLED',
)
let lastQuestion: ReadingQuestion | null = null
let askRequest: AbortController | null = null
let lastSave = 0
let started = 0
let heartbeat: number | undefined
let delayedSave: number | undefined
let frame = 0
let savingPosition: Promise<void> | undefined
let finishPosition: ReadingPosition | null = null
let disposed = false
let restoring = false
const RELOAD_KEY = 'pixroom.reading.reload'
type Reload = { id: number; bookId: number; scene: ReadingScene; position: ReadingPosition }
const reload = shallowRef<Reload | null>(null)

const visual = createVisualThrottle(() => {
  emit('visual', session.value && !ended.value ? session.value.reading.scene : null,
    asking.value ? '· · ·' : answer.value || reflection.value || null, ttsState.value === 'speaking')
})
watch([session, ended, asking, answer, reflection, ttsState], () => visual.push(), { flush: 'post' })

async function loadShelf() {
  error.value = ''
  try {
    const [list, active] = await Promise.all([readingApi.books(), activitiesApi.active()])
    books.value = list
    otherActive.value = Boolean(active && active.activityId !== session.value?.activityId && active.activityId !== reload.value?.id)
  } catch (e) {
    errorCode.value = activityErrorCode(e)
    error.value = activityErrorFrom(e)
  }
}

watch(open, visible => { if (visible && !restoring) void loadShelf() })
watch([reload, () => props.ready], ([pending, ready]) => {
  if (pending && ready && !restoring) void restore(pending)
})

async function select(book: Book) {
  selected.value = book
  bookmark.value = null
  try {
    const result = await readingApi.bookmark(book.bookId)
    if (selected.value === book) bookmark.value = result
  } catch (e) {
    if (selected.value === book) {
      errorCode.value = activityErrorCode(e)
      error.value = activityErrorFrom(e)
    }
  }
}

async function upload(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file) return
  busy.value = true
  error.value = ''
  try {
    const book = await readingApi.upload(file)
    books.value = [book, ...books.value]
    await select(book)
  } catch (e) {
    errorCode.value = activityErrorCode(e)
    error.value = activityErrorFrom(e)
  } finally {
    busy.value = false
  }
}

async function remove(book: Book) {
  busy.value = true
  error.value = ''
  try {
    if (session.value?.reading.book.bookId === book.bookId) await stop()
    await activitiesApi.remove(book.bookId)
    books.value = books.value.filter(item => item.bookId !== book.bookId)
    if (selected.value?.bookId === book.bookId) selected.value = null
    await loadShelf()
  } catch (e) {
    errorCode.value = activityErrorCode(e)
    error.value = activityErrorFrom(e)
  } finally {
    busy.value = false
  }
}

function progress(): ReadingPosition {
  return { chapterIndex: chapter.value?.index ?? 0, paragraphIndex: paragraph.value, elapsedMs: Date.now() - started }
}

function clearTimers() {
  window.clearInterval(heartbeat)
  window.clearTimeout(delayedSave)
  window.cancelAnimationFrame(frame)
  frame = 0
}

function savePosition() {
  const row = session.value
  if (!row || ended.value || savingReflection.value || savingPosition) return
  window.clearTimeout(delayedSave)
  const data = progress()
  lastSave = Date.now()
  savingPosition = readingApi.position(row.activityId, data).then(() => {
    positionError.value = ''
  }).catch(e => {
    positionError.value = activityErrorFrom(e)
  }).finally(() => {
    savingPosition = undefined
    if (session.value === row && paragraph.value !== data.paragraphIndex && !ended.value) schedulePosition()
  })
}

function schedulePosition() {
  window.clearTimeout(delayedSave)
  delayedSave = window.setTimeout(savePosition, Math.max(0, 5000 - (Date.now() - lastSave)))
}

function startTimers(row: ReadingActivity) {
  heartbeat = window.setInterval(async () => {
    if (session.value !== row || ended.value || savingReflection.value) return
    savePosition()
    try {
      await activitiesApi.heartbeat(row.activityId)
    } catch (e) {
      if (session.value === row && e instanceof ApiError && e.code === 40901) {
        clearSession()
        shelf.value = true
        errorCode.value = e.code
        error.value = activityErrorFrom(e)
      }
    }
  }, 30_000)
}

function scrollReader() {
  if (frame || ended.value || savingReflection.value) return
  frame = window.requestAnimationFrame(() => {
    frame = 0
    const area = reader.value
    const items = area?.querySelectorAll<HTMLElement>('[data-paragraph]')
    if (!area || !items?.length) return
    const line = area.scrollTop + area.clientHeight * 0.35
    let left = 0, right = items.length - 1
    while (left < right) {
      const middle = Math.floor((left + right) / 2)
      if (items[middle + 1]!.offsetTop - line < line - items[middle]!.offsetTop) left = middle + 1
      else right = middle
    }
    if (left !== paragraph.value) {
      paragraph.value = left
      schedulePosition()
    }
    if (left === items.length - 1) reachedEnd.value = true
  })
}

async function showReader() {
  shelf.value = false
  await nextTick()
  const area = reader.value
  const item = area?.querySelector<HTMLElement>('[data-paragraph="' + paragraph.value + '"]')
  if (area && item) area.scrollTop = item.offsetTop - area.clientHeight * 0.35
}

function clearSession() {
  clearTimers()
  askRequest?.abort()
  askRequest = null
  tts.cancel()
  session.value = null
  ended.value = false
  answer.value = question.value = askError.value = reflection.value = reflectionError.value = positionError.value = ''
  askErrorCode.value = reflectionErrorCode.value = errorCode.value = null
  restoreNotice.value = ''
  history.value = []
  asking.value = false
  lastQuestion = finishPosition = null
}

async function stop() {
  const row = session.value
  if (row && !ended.value) {
    window.clearTimeout(delayedSave)
    await savingPosition
    try {
      await readingApi.cancel(row.activityId, progress())
    } catch (e) {
      if (!(e instanceof ApiError && e.code === 40901)) throw e
    }
  }
  clearSession()
}

function enter(row: ReadingActivity) {
  session.value = row
  const { chapter, paragraphIndex } = row.reading
  paragraph.value = paragraphIndex
  reachedEnd.value = paragraphIndex === chapter.paragraphs.length - 1
  modelNotice.value = row.modelNotice ?? ''
  started = Date.now() - row.elapsedMs
  lastSave = Date.now()
  startTimers(row)
  void showReader()
}

async function start(book: Book, index: number, scene = props.scene) {
  if (working.value) return
  busy.value = true
  error.value = ''
  try {
    await stop()
    const row = await readingApi.start(book.bookId, index, scene)
    if (disposed) {
      void readingApi.cancel(row.activityId, { chapterIndex: index, paragraphIndex: row.reading.paragraphIndex, elapsedMs: 0 }).catch(() => {})
      return
    }
    enter(row)
  } catch (e) {
    if (!session.value) shelf.value = true
    errorCode.value = activityErrorCode(e)
    error.value = activityErrorFrom(e)
  } finally {
    busy.value = false
  }
}

async function restore(pending: Reload) {
  restoring = true
  reload.value = null
  open.value = true
  try {
    const active = await activitiesApi.active()
    if (active?.kind === 'READ' && active.activityId === pending.id) {
      await readingApi.cancel(pending.id, pending.position)
    }
    await loadShelf()
    const book = books.value.find(item => item.bookId === pending.bookId)
    if (book && !otherActive.value && open.value && !disposed) {
      await start(book, pending.position.chapterIndex, pending.scene)
      if (session.value) restoreNotice.value = '刷新后已恢复上次阅读：章节和段落都接上了。'
    }
  } catch (e) {
    errorCode.value = activityErrorCode(e)
    error.value = activityErrorFrom(e)
  } finally {
    restoring = false
  }
}

async function close() {
  if (working.value || restoring) return
  busy.value = true
  try {
    await stop()
    shelf.value = true
    open.value = false
  } catch (e) {
    errorCode.value = activityErrorCode(e)
    error.value = activityErrorFrom(e)
  } finally {
    busy.value = false
  }
}

async function ask(retry = false) {
  const row = session.value
  if (!row || ended.value || asking.value || working.value || modelNotice.value) return
  const text = retry ? lastQuestion?.question : question.value.trim()
  if (!text) return
  const position = retry && lastQuestion ? lastQuestion : progress()
  const payload = { question: text, chapterIndex: position.chapterIndex, paragraphIndex: position.paragraphIndex,
    requestId: crypto.randomUUID() }
  lastQuestion = payload
  question.value = askError.value = answer.value = ''
  askErrorCode.value = null
  asking.value = true
  tts.cancel()
  const controller = new AbortController()
  askRequest = controller
  const timeout = window.setTimeout(() => controller.abort(), 25_000)
  try {
    const onDelta = (delta: string) => { if (askRequest === controller) answer.value += delta }
    let reply
    try {
      reply = await readingApi.ask(row.activityId, payload, onDelta, controller.signal)
    } catch (e) {
      if (e instanceof ApiError || controller.signal.aborted) throw e
      answer.value = ''
      reply = await readingApi.ask(row.activityId, payload, onDelta, controller.signal)
    }
    if (askRequest !== controller) return
    answer.value = reply.answer
    history.value = [...history.value, { question: text, answer: reply.answer }]
    tts.speak(reply.answer, reply.tts)
  } catch (e) {
    if (askRequest !== controller) return
    askError.value = controller.signal.aborted ? '问答连接超时，可以重试' : activityErrorFrom(e)
    askErrorCode.value = controller.signal.aborted ? 40801 : activityErrorCode(e)
    if (e instanceof ApiError && (e.code === 42901 || e.code === 42902)) modelNotice.value = activityErrorMessage(e.code, e.message)
  } finally {
    window.clearTimeout(timeout)
    if (askRequest === controller) {
      askRequest = null
      asking.value = false
    }
  }
}

async function finish() {
  const row = session.value
  const current = chapter.value
  if (!row || !current || working.value || asking.value) return
  finishPosition ??= { ...progress(), paragraphIndex: current.paragraphs.length - 1 }
  savingReflection.value = true
  reflectionError.value = ''
  reflectionErrorCode.value = null
  tts.cancel()
  try {
    await savingPosition
    const result = await readingApi.finish(row.activityId, finishPosition)
    if (disposed) return
    ended.value = true
    if (result?.reflection) {
      reflection.value = result.reflection
      tts.speak(result.reflection, result.tts)
      emit('saved')
    } else {
      reflectionError.value = '这次活动已经关闭，未能保存读后感。'
    }
  } catch (e) {
    if (disposed) return
    if (e instanceof ApiError && [40801, 42201, 42401, 42901, 42902].includes(e.code)) {
      ended.value = true
    } else {
      const current = await activitiesApi.get(row.activityId).catch(() => null)
      if (current) ended.value = current.state !== 'RUNNING'
    }
    reflectionErrorCode.value = activityErrorCode(e)
    reflectionError.value = activityErrorFrom(e)
  } finally {
    if (ended.value) clearTimers()
    savingReflection.value = false
  }
}

function escape(event: KeyboardEvent) {
  if (!open.value || event.key !== 'Escape' || (!asking.value && ttsState.value === 'idle')) return
  event.preventDefault()
  event.stopImmediatePropagation()
  tts.cancel()
}

function saveOnLeave(forReload: boolean) {
  const row = session.value
  if (!row || ended.value || savingReflection.value) return
  const position = progress()
  if (forReload) {
    try {
      sessionStorage.setItem(RELOAD_KEY, JSON.stringify({ id: row.activityId, bookId: row.reading.book.bookId, scene: row.reading.scene, position }))
    } catch { /* The server bookmark remains available. */ }
    const blob = new Blob([JSON.stringify(position)], { type: 'application/json' })
    navigator.sendBeacon?.('/api/activities/' + row.activityId + '/position', blob)
  }
  const url = '/api' + readingApi.cancelPath(row.activityId, position)
  if (!navigator.sendBeacon?.(url)) void fetch(url, { method: 'POST', keepalive: true }).catch(() => {})
}

function onPageHide() {
  saveOnLeave(true)
  clearSession()
  shelf.value = true
}

function readReload() {
  try {
    const value = sessionStorage.getItem(RELOAD_KEY)
    sessionStorage.removeItem(RELOAD_KEY)
    if (value) reload.value = JSON.parse(value) as Reload
  } catch { /* Reload recovery is optional if storage is unavailable. */ }
}

function onPageShow(event: PageTransitionEvent) {
  if (event.persisted) readReload()
}

onMounted(() => {
  document.addEventListener('keydown', escape, true)
  window.addEventListener('pagehide', onPageHide)
  window.addEventListener('pageshow', onPageShow)
  if ((performance.getEntriesByType('navigation')[0] as PerformanceNavigationTiming | undefined)?.type === 'reload') readReload()
  else {
    try { sessionStorage.removeItem(RELOAD_KEY) } catch { /* Storage is optional. */ }
  }
})

onBeforeUnmount(() => {
  disposed = true
  visual.cancel()
  document.removeEventListener('keydown', escape, true)
  window.removeEventListener('pagehide', onPageHide)
  window.removeEventListener('pageshow', onPageShow)
  saveOnLeave(false)
  clearSession()
})
</script>

<template>
  <AppDrawer :open="open" width="min(550px, 100vw)" title="一起读书" :description="shelf ? '我的书架 · 仅自己可见' : '和小鲸一起，慢慢翻页'"
    @update:open="visible => { if (!visible) void close() }">
    <div class="reading" :data-tts-state="ttsState" :data-tts-source="ttsSource" :data-activity-state="activityState">
      <p v-if="error" class="reading__error" role="alert">{{ error }}</p>
      <template v-if="shelf">
        <p v-if="otherActive" class="reading__error" role="status">小鲸正在参加另一次共同活动，请先结束那次活动。</p>
        <label class="reading__upload">
          <span><strong>放一本书到架上</strong><small>TXT / Markdown · 2 MB 以内</small></span>
          <input type="file" accept=".txt,.md" :disabled="working" aria-label="上传书籍" @change="upload" />
        </label>
        <p v-if="!books.length" class="reading__muted">书架还是空的。</p>
        <ul v-else class="reading__list" aria-label="我的书架">
          <li v-for="book in books" :key="book.bookId">
            <button class="reading__book" type="button" :aria-pressed="selected?.bookId === book.bookId" :disabled="working" @click="select(book)">
              <strong>{{ book.title }}</strong>
              <small>{{ book.chapters.length }} 章 · {{ book.chapters.reduce((sum, item) => sum + item.charCount, 0).toLocaleString() }} 字</small>
            </button>
            <AppButton size="sm" variant="ghost" :disabled="working" :aria-label="'删除 ' + book.title" @click="remove(book)">删除</AppButton>
          </li>
        </ul>
        <div v-if="selected" class="reading__chapters">
          <h3>{{ selected.title }} · 目录</h3>
          <AppButton v-if="resumeChapter" size="sm" variant="lamp" :disabled="working || otherActive"
            @click="start(selected, resumeChapter.index)">
            {{ bookmark?.state === 'ENDED' ? '继续下一章' : '接着读 · 第 ' + ((bookmark?.paragraphIndex ?? 0) + 1) + ' 段' }}
          </AppButton>
          <ol class="reading__list">
            <li v-for="item in selected.chapters" :key="item.index">
              <button class="reading__book" type="button" :disabled="working || otherActive" @click="start(selected, item.index)">
                <strong>{{ item.title }}</strong><small>{{ item.charCount.toLocaleString() }} 字</small>
              </button>
            </li>
          </ol>
        </div>
        <AppButton v-if="session" size="sm" variant="soft" :disabled="working" @click="showReader">返回当前章节</AppButton>
      </template>
      <template v-else-if="session && chapter">
        <header class="reading__chapter">
          <small>{{ session.reading.book.title }} · {{ session.reading.scene === 'GARDEN' ? '花园阅读亭' : '小屋书架' }}</small>
          <h3>{{ chapter.title }}</h3>
          <span>第 {{ paragraph + 1 }} / {{ chapter.paragraphs.length }} 段</span>
        </header>
        <p v-if="chapter.charCount > 8000" class="reading__muted">这一章超过 8,000 字，可以随时退出，下次接着读。</p>
        <p v-if="restoreNotice" class="reading__muted" role="status">{{ restoreNotice }}</p>
        <div ref="reader" class="reading__paper" tabindex="0" aria-label="章节正文" @scroll.passive="scrollReader">
          <p v-for="(text, index) in chapter.paragraphs" :key="index" :data-paragraph="index"
            :aria-current="paragraph === index ? 'true' : undefined">{{ text }}</p>
        </div>
        <p v-if="positionError && !ended" role="status" class="reading__error">{{ positionError }}</p>
        <p v-if="modelNotice && !ended" class="reading__muted" role="status">今天她有点困，先安静看书。{{ modelNotice }}</p>
        <form v-if="!ended && !modelNotice" class="reading__ask" @submit.prevent="ask()">
          <label for="reading-question">问问小鲸这一段</label>
          <div>
            <input id="reading-question" v-model="question" maxlength="200" placeholder="这句话是什么意思？" :disabled="working || asking" />
            <AppButton type="submit" size="sm" variant="lamp" :disabled="!question.trim() || working || asking">提问</AppButton>
          </div>
          <small>提问时会发送当前段及前后各一段，章末会发送章节节选，用来写读后感。</small>
        </form>
        <div v-if="asking || savingReflection || answer || askError || reflection || reflectionError" class="reading__response" aria-live="polite">
          <PixelMatrixLoader v-if="asking || savingReflection" :label="asking ? '小鲸正在想' : '小鲸正在写读后感'" />
          <p v-if="answer && !ended">{{ answer }}</p>
          <p v-if="askError && !ended" role="alert" class="reading__error">{{ askError }}</p>
          <AppButton v-if="askError && !modelNotice && !ended && !isActivityQuotaCode(askErrorCode)" size="sm" variant="soft" :disabled="working || asking" @click="ask(true)">重试提问</AppButton>
          <template v-if="reflection"><p>{{ reflection }}</p><small>读后感已放进今天的日记</small></template>
          <p v-if="reflectionError" class="reading__error" role="alert">{{ reflectionError }}</p>
        </div>
        <details v-if="history.length" class="reading__history">
          <summary>本章问答 · {{ history.length }}</summary>
          <dl v-for="(item, index) in history" :key="index"><dt>{{ item.question }}</dt><dd>{{ item.answer }}</dd></dl>
        </details>
        <p v-if="ttsError" class="reading__muted">{{ ttsError }}</p>
        <div class="reading__actions">
          <AppButton v-if="!ended && reachedEnd && !reflectionError" size="sm" variant="lamp" :disabled="working || asking" @click="finish">读完这章</AppButton>
          <AppButton v-if="reflectionError && !isActivityQuotaCode(reflectionErrorCode)" size="sm" variant="lamp" :disabled="working || asking" @click="finish">重试读后感</AppButton>
          <AppButton v-if="ended && nextChapter" size="sm" variant="lamp" :disabled="working" @click="start(session.reading.book, nextChapter.index, session.reading.scene)">读下一章</AppButton>
          <AppButton v-if="ttsState !== 'idle'" size="sm" variant="soft" @click="tts.cancel">停止朗读</AppButton>
          <AppButton size="sm" variant="soft" :disabled="working" @click="shelf = true; select(session.reading.book); loadShelf()">换书 / 章节</AppButton>
          <AppButton size="sm" variant="ghost" :disabled="working" @click="close">{{ ended ? '离开书架' : '保存进度并退出' }}</AppButton>
        </div>
      </template>
    </div>
  </AppDrawer>
</template>

<style scoped>
.reading { display: grid; min-width: 0; max-width: 100%; gap: 12px; }
.reading p, .reading h3, .reading dl { margin: 0; overflow-wrap: anywhere; }
.reading small, .reading__muted { color: var(--pr-muted); font-size: 13px; }
.reading__error { color: var(--pr-danger, #ff9b91); font-size: 14px; }
.reading__upload {
  display: grid;
  gap: 8px;
  min-width: 0;
  padding: 12px;
  border: 1px dashed var(--pr-line-strong);
  background: var(--pr-bg-deep);
}
.reading__upload span, .reading__book { display: grid; gap: 4px; }
.reading__upload input { max-width: 100%; font-size: 13px; }
.reading__list { display: grid; gap: 5px; list-style: none; margin: 0; padding: 0; }
.reading__list li { display: flex; gap: 6px; min-width: 0; align-items: center; }
.reading__book {
  flex: 1;
  min-width: 0;
  padding: 8px 10px;
  border: 1px solid var(--pr-line-strong);
  border-inline-start: 4px solid var(--pr-line-strong);
  background: var(--pr-bg-deep);
  color: inherit;
  text-align: start;
  overflow-wrap: anywhere;
  cursor: pointer;
}
.reading__book[aria-pressed='true'], .reading__book:hover:not(:disabled) { border-inline-start-color: var(--pr-lamp); }
.reading__book:disabled { cursor: default; opacity: .65; }
.reading__chapters { display: grid; gap: 8px; justify-items: start; }
.reading__chapters .reading__list { width: 100%; }
.reading__chapter {
  display: grid;
  gap: 4px;
  padding-inline-start: 10px;
  border-inline-start: 4px solid var(--pr-lamp);
  overflow-wrap: anywhere;
}
.reading__chapter h3 { font-size: clamp(1.15rem, 3vw, 1.5rem); }
.reading__chapter span { color: var(--pr-lamp); font-size: 13px; }
.reading__paper {
  position: relative;
  container-type: size;
  width: 100%;
  max-width: 100%;
  height: clamp(10rem, 32vh, 22rem);
  overflow: auto;
  overscroll-behavior: contain;
  padding-inline: 8px;
  border: 1px solid var(--pr-line-strong);
  background: var(--pr-bg-deep);
  scrollbar-gutter: stable;
}
.reading__paper::before, .reading__paper::after { content: ''; display: block; }
.reading__paper::before { height: 35cqh; }
.reading__paper::after { height: 65cqh; }
.reading__paper p {
  padding: 6px 9px;
  border-inline-start: 2px solid transparent;
  font: 1rem/1.85 'Noto Serif SC', 'Songti SC', SimSun, serif;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}
.reading__paper [aria-current='true'] {
  border-color: var(--pr-lamp);
  background: color-mix(in srgb, var(--pr-lamp) 12%, var(--pr-bg-deep));
}
.reading__ask { display: grid; gap: 5px; min-width: 0; font-size: 14px; }
.reading__ask > div, .reading__actions { display: flex; gap: 6px; align-items: center; }
.reading__actions { flex-wrap: wrap; }
.reading__ask input {
  flex: 1;
  min-width: 0;
  padding: 7px;
  color: inherit;
  background: var(--pr-bg-deep);
  border: 1px solid var(--pr-line-strong);
}
.reading__response {
  display: grid;
  gap: 5px;
  padding: 8px 10px;
  border-inline-start: 3px solid var(--pr-lamp);
  background: var(--pr-bg-deep);
}
.reading__response small { color: var(--pr-lamp); }
.reading__history { font-size: 13px; overflow-wrap: anywhere; }
.reading__history dt { margin-top: 6px; }
.reading__history dd { margin-inline-start: 12px; color: var(--pr-muted); }
</style>
