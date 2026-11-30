<script setup lang="ts">
import { useStorage } from '@vueuse/core'
import { computed, nextTick, onBeforeUnmount, onMounted, ref, shallowRef, watch } from 'vue'
import AppButton from '@/components/ui/AppButton.vue'
import AppDialog from '@/components/ui/AppDialog.vue'
import PixelMatrixLoader from '@/components/ui/PixelMatrixLoader.vue'
import { ApiError } from '@/api/http'
import { activitiesApi } from '@/api/activities'
import type { AudioTrack, Cue, ListeningActivity, ListeningFinish, ListeningPosition, ListeningReply } from '@/api/activities'
import { activityErrorCode, activityErrorFrom, isActivityQuotaCode } from './activityError'
import { markCueSeen, nextCue, OPEN_GRACE_MS } from './cueSchedule'
import { createVisualThrottle } from './visualThrottle'
import { useAuthStore } from '@/stores/auth'
import { useTtsQueue } from './useTtsQueue'
import type { ListeningVisual } from './listeningVisual'

const props = defineProps<{ snapshot: () => Promise<string | undefined> }>()
const auth = useAuthStore()
const shareOpeningSnapshot = useStorage(computed(() => 'pixroom.listening.shareOpeningSnapshot.' + auth.user?.id), true)
const snapshotPrivacySeen = useStorage(computed(() => 'pixroom.listening.snapshotPrivacy.' + auth.user?.id), false)
const library = defineModel<boolean>('open', { default: false })
const emit = defineEmits<{ visual: [ListeningVisual]; saved: [] }>()
const player = ref<HTMLAudioElement | null>(null)
const tracks = ref<AudioTrack[]>([])
const session = shallowRef<ListeningActivity | null>(null)
const resume = shallowRef<ListeningActivity | null>(null)
const otherActive = ref(false)
const libraryError = ref('')
const error = ref('')
const notice = ref('')
const busy = ref(false)
const playing = ref(false)
const ended = ref(false)
const finishing = ref(false)
const position = ref(0)
const elapsed = ref(0)
const speech = ref<string | null>(null)
const reflection = ref<string | null>(null)
const pending = ref(0)
const title = ref('')
const energy = ref(0)
const tts = useTtsQueue()
const { state: ttsState, source: ttsSource, error: ttsError, notice: ttsNotice } = tts
watch(ttsState, (state) => {
  // 句间 loading 也保持 ducking，避免音乐音量在句子之间来回弹。
  if (player.value) player.value.volume = state === 'idle' ? 1 : 0.3
})
const reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)')
const failed = ref<Partial<Record<Cue, string>>>({})
const failedCodes = ref<Partial<Record<Cue, number | null>>>({})
const finishFailure = ref(false)
const finishCode = ref<number | null>(null)
const snapshotNotice = ref('')
const requests = new Map<Cue, ListeningPosition>()
const handled = new Set<Cue>()
const manual = new Map<Cue, number>()
let tail = Promise.resolve()
let finalRequest: ListeningFinish | null = null
let image: Promise<string | undefined> = Promise.resolve(undefined)
let lastSaved = 0
let heart: number | undefined
let openTimer: number | undefined
let analyser: AnalyserNode | undefined
let context: AudioContext | undefined
let meter: number | undefined
let playStartedAt = 0
let mounted = true
const TAB_ACTIVITY_KEY = 'pixroom.listening.activity'
const continued = shallowRef<ListeningActivity | null>(null)

function tabActivity(id?: number | null) {
  try {
    if (id === null) sessionStorage.removeItem(TAB_ACTIVITY_KEY)
    else if (id !== undefined) sessionStorage.setItem(TAB_ACTIVITY_KEY, String(id))
    return Number(sessionStorage.getItem(TAB_ACTIVITY_KEY))
  } catch {
    return 0
  }
}

const duration = computed(() => session.value?.song.durationMs ?? 1)
const activityState = computed<'RUNNING' | 'ENDED' | 'CANCELLED'>(() =>
  ended.value ? 'ENDED' : session.value ? 'RUNNING' : 'CANCELLED',
)
const visual = createVisualThrottle(() => emit('visual', {
  active: Boolean(session.value && !ended.value),
  playing: playing.value,
  speaking: ttsState.value === 'speaking',
  speech: pending.value ? '· · ·' : speech.value,
  energy: energy.value,
}))
watch([session, ended, playing, speech, energy, pending, ttsState], () => visual.push(), { flush: 'post' })

watch(library, async (open) => {
  if (!open) return
  libraryError.value = ''
  try {
    const [songs, active] = await Promise.all([activitiesApi.list(), activitiesApi.active()])
    tracks.value = songs
    continued.value = active?.kind === 'LISTEN' && active.activityId === tabActivity() && !session.value ? active : null
    otherActive.value = Boolean(active && !continued.value && active.activityId !== session.value?.activityId)
    resume.value = active ? null : await activitiesApi.resume()
  } catch (e) {
    libraryError.value = activityErrorFrom(e)
  }
})

function format(ms: number) {
  const seconds = Math.floor(ms / 1000)
  return Math.floor(seconds / 60) + ':' + String(seconds % 60).padStart(2, '0')
}

function metadata(file: File): Promise<number> {
  const url = URL.createObjectURL(file)
  return new Promise((resolve, reject) => {
    const media = new Audio()
    media.preload = 'metadata'
    const done = (valid: boolean) => {
      window.clearTimeout(timer)
      const seconds = media.duration
      media.removeAttribute('src')
      media.load()
      URL.revokeObjectURL(url)
      if (valid && Number.isFinite(seconds) && seconds > 0) resolve(seconds)
      else reject(new Error('浏览器无法读取这段音频，请检查文件格式'))
    }
    const timer = window.setTimeout(() => done(false), 5000)
    media.onloadedmetadata = () => done(true)
    media.onerror = () => done(false)
    media.src = url
  })
}

async function upload(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  if (!file) return
  busy.value = true
  libraryError.value = ''
  try {
    if (file.size > 30 * 1024 * 1024) throw new Error('音频不能超过 30MB')
    if (await metadata(file) > 900) throw new Error('音频不能超过 15 分钟')
    const song = await activitiesApi.upload(file, title.value)
    tracks.value = [song, ...tracks.value]
    title.value = ''
  } catch (e) {
    libraryError.value = activityErrorFrom(e)
  } finally {
    busy.value = false
    input.value = ''
  }
}

async function remove(song: AudioTrack) {
  busy.value = true
  libraryError.value = ''
  try {
    if (session.value?.song.id === song.id) await stop()
    await activitiesApi.remove(song.id)
    tracks.value = tracks.value.filter(track => track.id !== song.id)
    if (resume.value?.song.id === song.id) resume.value = null
  } catch (e) {
    libraryError.value = activityErrorFrom(e)
  } finally {
    busy.value = false
  }
}

async function prepareAudio() {
  if (!player.value || reducedMotion.matches) return
  try {
    if (!context) {
      context = new AudioContext()
      context.onstatechange = () => {
        if (!context) return
        if (context.state === 'suspended' && playing.value) void context.resume().catch(() => {})
        if (context.state === 'running') sampleEnergy()
        else {
          window.clearInterval(meter)
          energy.value = 0
        }
      }
    }
    if (context.state === 'suspended') await context.resume().catch(() => {})
  } catch {
    // Web Audio availability does not gate playback.
  }
}

function sampleEnergy() {
  window.clearInterval(meter)
  if (!playing.value || !player.value || reducedMotion.matches || !context || context.state !== 'running') return
  try {
    if (!analyser) {
      analyser = context.createAnalyser()
      analyser.fftSize = 256
      context.createMediaElementSource(player.value).connect(analyser)
      analyser.connect(context.destination)
    }
    const node = analyser
    if (!node) return
    const samples = new Uint8Array(node.fftSize)
    meter = window.setInterval(() => {
      node.getByteTimeDomainData(samples)
      let power = 0
      for (const sample of samples) power += ((sample - 128) / 128) ** 2
      energy.value = reducedMotion.matches ? 0 : Math.min(1, Math.sqrt(power / samples.length) * 3)
    }, 100)
  } catch {
    // Web Audio availability does not gate playback.
  }
}

function addPlayedTime(stop = false) {
  if (!playStartedAt) return
  const now = performance.now()
  elapsed.value += Math.max(0, now - playStartedAt)
  playStartedAt = stop ? 0 : now
}

function progress(): ListeningPosition {
  return { positionMs: Math.round(position.value), elapsedMs: Math.round(elapsed.value), paused: !playing.value }
}

function savePosition() {
  const id = session.value?.activityId
  if (!id || ended.value) return
  lastSaved = Date.now()
  void activitiesApi.position(id, progress()).catch(e => {
    if (session.value?.activityId === id && !finishing.value) handleClosed(e)
  })
}

function handleClosed(e: unknown) {
  if (e instanceof ApiError && e.code === 40901 && !ended.value && session.value) {
    tabActivity(null)
    clear()
    error.value = activityErrorFrom(e)
  }
}

function clear() {
  session.value = null
  player.value?.pause()
  player.value?.removeAttribute('src')
  player.value?.load()
  playing.value = false
  ended.value = false
  finishing.value = false
  position.value = 0
  elapsed.value = 0
  playStartedAt = 0
  speech.value = null
  reflection.value = null
  pending.value = 0
  failed.value = {}
  failedCodes.value = {}
  finishFailure.value = false
  finishCode.value = null
  snapshotNotice.value = ''
  finalRequest = null
  requests.clear()
  handled.clear()
  manual.clear()
  tail = Promise.resolve()
  window.clearInterval(heart)
  window.clearInterval(meter)
  window.clearTimeout(openTimer)
  energy.value = 0
  tts.cancel()
}

/** 取消请求失败也必须清掉本地会话，否则用户会卡在不能退出/换歌的状态。 */
async function stop() {
  const row = session.value
  addPlayedTime(true)
  const current = progress()
  player.value?.pause()
  tts.cancel()
  let failure: unknown
  try {
    if (row && !ended.value) await activitiesApi.cancel(row.activityId, current)
  } catch (e) {
    failure = e
  } finally {
    if (row) tabActivity(null)
    if (session.value === row) clear()
  }
  if (failure && !(failure instanceof ApiError && failure.code === 40901)) {
    notice.value = '本地已停止播放；服务器稍后会自动结束这次听歌。'
  }
}

async function start(song: AudioTrack, from = 0, existing: ListeningActivity | null = null) {
  if (busy.value || finishing.value) return
  void prepareAudio()
  busy.value = true
  libraryError.value = ''
  error.value = ''
  try {
    await stop()
    const row = existing ?? await activitiesApi.start(song.id, from)
    if (!mounted) {
      navigator.sendBeacon('/api' + activitiesApi.cancelPath(row.activityId, progress()))
      return
    }
    const capture = Boolean(!row.modelNotice && auth.user && shareOpeningSnapshot.value)
    if (capture && !snapshotPrivacySeen.value) {
      snapshotPrivacySeen.value = true
      snapshotNotice.value = '第一次让小鲸看房间：截图会发送给你配置的模型服务，不会保存。可以在「我的音频」里关掉。'
    }
    image = capture ? props.snapshot().catch(() => undefined) : Promise.resolve(undefined)
    session.value = row
    tabActivity(row.activityId)
    position.value = row.positionMs
    elapsed.value = row.elapsedMs
    notice.value = row.modelNotice ?? snapshotNotice.value
    if (row.positionMs) markSkipped(0, row.positionMs)
    if (existing) markCueSeen(handled, 'OPEN')
    library.value = false
    await nextTick()
    const media = player.value
    if (!media) return
    media.src = activitiesApi.stream(song.id)
    if (row.positionMs) media.addEventListener('loadedmetadata', () => {
      if (session.value === row) media.currentTime = row.positionMs / 1000
    }, { once: true })
    heart = window.setInterval(() => {
      if (session.value === row && !ended.value) {
        void activitiesApi.heartbeat(row.activityId).catch(e => {
          if (session.value === row && !finishing.value && !finishFailure.value) handleClosed(e)
        })
      }
    }, 30_000)
    await play()
  } catch (e) {
    libraryError.value = activityErrorFrom(e)
  } finally {
    busy.value = false
  }
}

async function play() {
  if (!player.value) return
  await prepareAudio()
  error.value = ''
  try {
    await player.value.play()
  } catch {
    error.value = '点「播放」继续，或检查浏览器是否支持这段音频。'
  }
}

async function onPlay() {
  playing.value = true
  playStartedAt = performance.now()
  await prepareAudio()
  if (!mounted || !session.value) return
  sampleEnergy()
  savePosition()
  window.clearTimeout(openTimer)
  openTimer = window.setTimeout(scheduleNextCue, 300)
}

function onPause() {
  if (!session.value) return
  addPlayedTime(true)
  playing.value = false
  energy.value = 0
  window.clearInterval(meter)
  window.clearTimeout(openTimer)
  elapsed.value = Math.max(elapsed.value, position.value)
  if (finishing.value || ended.value || player.value?.ended) return
  tts.cancel()
  savePosition()
}

function checkpoints(): [Cue, number][] {
  const measured = (player.value?.duration ?? 0) * 1000
  const ms = Number.isFinite(measured) && measured > 0 ? measured : duration.value
  const points: [Cue, number][] = [['MID', ms * .45], ['END', Math.max(0, ms - 10_500)]]
  return points.sort((a, b) => a[1] - b[1])
}

function markSkipped(before: number, after: number) {
  if (after <= before) return
  if (after > OPEN_GRACE_MS) handled.add('OPEN')
  for (const [cue, at] of checkpoints()) {
    if (at > before && at <= after) handled.add(cue)
  }
}

function scheduleNextCue() {
  const measured = (player.value?.duration ?? 0) * 1000
  const durationMs = Number.isFinite(measured) && measured > 0 ? measured : duration.value
  const cue = nextCue({ durationMs, positionMs: position.value, seen: handled })
  if (cue) scheduleCue(cue)
}

function seek(event: Event) {
  if (!player.value || ended.value) return
  const ms = Number((event.target as HTMLInputElement).value)
  markSkipped(position.value, ms)
  position.value = ms
  player.value.currentTime = ms / 1000
  savePosition()
}

function timeUpdate() {
  if (!session.value || !player.value || ended.value) return
  const now = player.value.currentTime * 1000
  position.value = now
  if (!player.value.seeking && playing.value && !player.value.paused) {
    addPlayedTime()
    scheduleNextCue()
  }
  if (Date.now() - lastSaved >= 5000) savePosition()
}

function react(reply: ListeningReply, withReflection = false) {
  speech.value = reply.speech
  if (playing.value || finishing.value || ended.value) tts.speak(reply.speech, reply.tts)
  if (withReflection && reply.reflection) tts.speak(reply.reflection, reply.tts)
}

function scheduleCue(cue: Cue, retry = false) {
  const row = session.value
  if (!row || (handled.has(cue) && !retry) || ended.value || finishing.value) return
  if (row.modelNotice && !retry) return
  markCueSeen(handled, cue)
  failed.value[cue] = undefined
  failedCodes.value[cue] = null
  const body = requests.get(cue) ?? progress()
  requests.set(cue, body)
  pending.value++
  tail = tail.then(async () => {
    if (session.value !== row) return
    try {
      const snapshot = cue === 'OPEN' ? await image : undefined
      let reply: ListeningReply | undefined
      for (let attempt = 0; attempt < (retry ? 1 : 2); attempt++) {
        try {
          reply = await activitiesApi.cue(row.activityId, cue, body, snapshot)
          break
        } catch (e) {
          if (session.value !== row) return
          if (attempt || retry || (e instanceof ApiError && [40901, 42401, 42901, 42902].includes(e.code))) throw e
        }
      }
      if (reply && session.value === row) react(reply)
    } catch (e) {
      if (session.value !== row) return
      handleClosed(e)
      if (session.value === row) {
        failed.value[cue] = activityErrorFrom(e)
        failedCodes.value[cue] = activityErrorCode(e)
      }
    } finally {
      if (session.value === row) pending.value--
    }
  })
}

function retryCue(cue: Cue) {
  const count = manual.get(cue) ?? 0
  if (count >= 2 || isActivityQuotaCode(failedCodes.value[cue])) return
  manual.set(cue, count + 1)
  scheduleCue(cue, true)
}

async function finish(completed = false) {
  const row = session.value
  if (!row || finishing.value) return
  if (!finalRequest) {
    // 先进入 finishing，避免 timeUpdate 抢在 /end 前再发一次 END cue（后端会返回缓存，但会重复占预算）。
    finishing.value = true
    addPlayedTime(true)
    if (player.value) position.value = player.value.currentTime * 1000
    if (completed) position.value = duration.value
    elapsed.value = Math.max(elapsed.value, position.value)
    player.value?.pause()
    playing.value = false
    finalRequest = { ...progress(), completed }
  }
  finishing.value = true
  finishFailure.value = false
  finishCode.value = null
  error.value = ''
  try {
    await tail
    if (session.value !== row) return
    const reply = await activitiesApi.finish(row.activityId, finalRequest)
    if (session.value !== row) return
    ended.value = true
    tabActivity(null)
    if (reply) {
      if (!requests.has('END') || failed.value.END) react(reply, true)
      else if (reply.reflection) tts.speak(reply.reflection, reply.tts)
      reflection.value = reply.reflection
      emit('saved')
    } else {
      notice.value = '这次听歌已结束，播放进度已保留。'
    }
    failed.value = {}
    failedCodes.value = {}
  } catch (e) {
    if (session.value !== row) return
    // A timeout or a still-running cue can happen before the server receives the end.
    if (!(e instanceof ApiError) || ![0, 40903].includes(e.code)) {
      ended.value = true
      tabActivity(null)
    }
    error.value = activityErrorFrom(e)
    finishCode.value = activityErrorCode(e)
    finishFailure.value = true
  } finally {
    if (session.value === row) {
      finishing.value = false
      if (ended.value) window.clearInterval(heart)
    }
  }
}

async function close() {
  await stop()
  library.value = false
}

function leave() {
  const row = session.value
  if (row && !ended.value) {
    const url = '/api' + activitiesApi.cancelPath(row.activityId, progress())
    if (!navigator.sendBeacon?.(url)) void fetch(url, { method: 'POST', keepalive: true }).catch(() => {})
  }
  clear()
}

onMounted(() => window.addEventListener('pagehide', leave))
onBeforeUnmount(() => {
  mounted = false
  window.removeEventListener('pagehide', leave)
  leave()
  visual.cancel()
  if (context) {
    context.onstatechange = null
    void context.close()
  }
})
</script>

<template>
  <audio ref="player" preload="metadata" @playing="onPlay" @pause="onPause"
    @timeupdate="timeUpdate" @ended="finish(true)"
    @error="session && (error = '音频加载失败，请重试播放或重新选择。')" />
  <section v-if="session || error" class="listen" aria-label="一起听歌"
    :data-tts-state="ttsState" :data-tts-source="ttsSource" :data-activity-state="activityState"
    :data-listen-state="ended ? 'ended' : playing ? 'playing' : 'paused'">
    <div class="listen__head">
      <span aria-hidden="true" class="listen__disc" :class="{ 'listen__disc--turning': playing }">✦</span>
      <div>
        <p class="listen__eyebrow">小鲸的唱片机</p>
        <h2>{{ session?.song.title ?? '一起听歌' }}</h2>
      </div>
    </div>
    <div v-if="session" class="listen__meter">
      <span>{{ format(position) }}</span>
      <input type="range" min="0" :max="duration" step="100" :value="position" :disabled="ended || finishing"
        aria-label="播放进度" @input="seek" />
      <span>{{ format(duration) }}</span>
    </div>
    <div v-if="pending || speech || reflection || finishing" class="listen__speech" aria-live="polite">
      <PixelMatrixLoader v-if="pending || finishing" label="小鲸正在想" />
      <p v-if="speech">{{ speech }}</p>
      <p v-if="reflection">{{ reflection }} <small>已放进今天的日记</small></p>
    </div>
    <p v-if="notice" class="listen__note">{{ notice }}</p>
    <p v-if="ttsError" class="listen__note">{{ ttsError }}</p>
    <p v-if="ttsNotice" class="listen__note">{{ ttsNotice }}</p>
    <p v-if="error" role="alert" class="listen__error">{{ error }}</p>
    <div v-for="(message, cue) in failed" v-show="message && !ended" :key="cue" class="listen__retry">
      <span>{{ message }}</span>
      <AppButton v-if="!isActivityQuotaCode(failedCodes[cue]) && (manual.get(cue) ?? 0) < 2" size="sm" variant="soft" :disabled="finishing" @click="retryCue(cue)">再试一次</AppButton>
    </div>
    <div class="listen__controls">
      <AppButton v-if="session && !ended" size="sm" variant="lamp" :disabled="finishing" @click="playing ? player?.pause() : play()">
        {{ playing ? '暂停' : '播放' }}
      </AppButton>
      <AppButton v-if="session && !ended && !finishFailure" size="sm" variant="soft" :disabled="finishing" @click="finish()">结束听歌</AppButton>
      <AppButton v-if="finishFailure && !isActivityQuotaCode(finishCode)" size="sm" variant="lamp" @click="finish()">重试听后感</AppButton>
      <AppButton v-if="ttsState !== 'idle'" size="sm" variant="soft" @click="tts.cancel">停止朗读</AppButton>
      <AppButton size="sm" variant="soft" :disabled="finishing" @click="library = true">{{ ended ? '选一首' : '换一首' }}</AppButton>
      <AppButton size="sm" variant="ghost" :disabled="finishing" @click="close">退出</AppButton>
    </div>
  </section>

  <AppDialog v-model:open="library" title="我的音频" description="只对你可见。选一首歌，和小鲸一起听。">
    <label class="listen__note listen__privacy">
      <input v-model="shareOpeningSnapshot" type="checkbox" />
      <span>开场时让小鲸看看房间 <small v-if="!snapshotPrivacySeen">截图会发送给你配置的模型服务，应用不会保存。</small></span>
    </label>
    <p v-if="otherActive" role="status" class="listen__error">小鲸正在参加另一次共同活动，请先结束那次活动。</p>
    <p v-if="libraryError" role="alert" class="listen__error">{{ libraryError }}</p>
    <label class="listen__upload">自定义标题（可选）
      <input v-model="title" type="text" maxlength="80" placeholder="默认使用文件名" />
    </label>
    <label class="listen__upload">上传音频 <small>MP3 / M4A / OGG / WAV · 30 MB · 15 分钟</small>
      <input type="file" accept=".mp3,.m4a,.ogg,.wav" :disabled="busy" @change="upload" />
    </label>
    <AppButton v-if="resume && !otherActive" size="sm" variant="lamp" :disabled="busy || finishing"
      @click="start(resume.song, resume.positionMs)">从 {{ format(resume.positionMs) }} 继续上次听歌</AppButton>
    <AppButton v-if="continued" size="sm" variant="lamp" :disabled="busy || finishing"
      @click="start(continued.song, continued.positionMs, continued)">继续当前听歌</AppButton>
    <p v-if="tracks.length === 0" class="listen__note">音频架还是空的。</p>
    <ul v-else class="listen__tracks">
      <li v-for="song in tracks" :key="song.id">
        <button type="button" class="listen__track" :disabled="busy || finishing || otherActive || !!continued" @click="start(song)">
          <strong>{{ song.title }}</strong>
          <small>{{ format(song.durationMs) }} · {{ (song.bytes / 1024 / 1024).toFixed(1) }} MB</small>
        </button>
        <AppButton size="sm" variant="ghost" :disabled="busy || finishing" :aria-label="'删除 ' + song.title" @click="remove(song)">删除</AppButton>
      </li>
    </ul>
  </AppDialog>
</template>

<style scoped>
.listen {
  display: grid;
  gap: 10px;
  min-width: 0;
  max-width: 100%;
  padding: 12px 16px;
  border: 2px solid var(--pr-line-strong);
  background: var(--pr-bg-deep);
  box-shadow: inset 4px 0 var(--pr-lamp);
}
.listen__head, .listen__meter, .listen__controls, .listen__retry {
  display: flex;
  align-items: center;
  gap: 8px;
}
.listen__head > div { min-width: 0; }
.listen__head h2 { margin: 0; font-size: 17px; overflow-wrap: anywhere; }
.listen__eyebrow { margin: 0; color: var(--pr-lamp); font-size: 12px; letter-spacing: .1em; }
.listen__disc {
  display: grid;
  place-items: center;
  flex: 0 0 38px;
  height: 38px;
  border: 2px solid var(--pr-line-strong);
  border-radius: 50%;
  background: repeating-radial-gradient(var(--pr-surface-2) 0 2px, var(--pr-bg-deep) 2px 4px);
  color: var(--pr-lamp);
}
.listen__disc--turning { animation: spin-record 5s steps(24) infinite; }
@keyframes spin-record { to { transform: rotate(1turn); } }
.listen__meter { font: 13px var(--pr-font-mono, monospace); }
.listen__meter input { flex: 1; min-width: 0; accent-color: var(--pr-lamp); }
.listen__speech { padding: 8px 10px; background: var(--pr-surface); border-left: 2px solid var(--pr-mint); }
.listen__speech p { margin: 0; overflow-wrap: anywhere; }
.listen__speech small { display: block; color: var(--pr-mint); }
.listen__note, .listen__error { margin: 6px 0; font-size: 13px; overflow-wrap: anywhere; }
.listen__note { color: var(--pr-muted); }
/* 原生 small 默认会缩到约 11px，统一抬到 12px 的可读下限 */
.listen__privacy small,
.listen__upload small,
.listen__track small,
.listen__speech small { font-size: 12px; }
.listen__privacy { display: flex; align-items: flex-start; gap: 6px; }
.listen__privacy small { display: block; }
.listen__error { color: var(--pr-coral); }
.listen__controls, .listen__retry { flex-wrap: wrap; }
.listen__upload { display: grid; gap: 4px; margin: 10px 0; font-size: 14px; }
.listen__upload input { width: 100%; min-width: 0; color: var(--pr-text); background: var(--pr-bg-deep); padding: 6px; }
.listen__tracks { list-style: none; padding: 0; margin: 10px 0 0; }
.listen__tracks li { display: flex; align-items: center; gap: 4px; border-top: 1px solid var(--pr-line); }
.listen__track {
  flex: 1;
  min-width: 0;
  background: none;
  color: var(--pr-text);
  text-align: left;
  padding: 8px;
  overflow-wrap: anywhere;
}
.listen__track:hover:not(:disabled) { background: var(--pr-surface-2); color: var(--pr-lamp); }
.listen__track small { display: block; color: var(--pr-muted); }
@media (prefers-reduced-motion: reduce) { .listen__disc--turning { animation: none; } }
</style>
