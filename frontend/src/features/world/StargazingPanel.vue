<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, shallowRef, watch } from 'vue'
import { activitiesApi, starApi, type StargazingActivity, type StarStory } from '@/api/activities'
import AppButton from '@/components/ui/AppButton.vue'
import AppDialog from '@/components/ui/AppDialog.vue'
import { useSpeechEnabled, useTtsQueue } from '@/features/room/useTtsQueue'
import { activityErrorCode, activityErrorFrom, activityErrorMessage, isActivityQuotaCode } from '@/features/room/activityError'

const open = defineModel<boolean>('open', { required: true })
const emit = defineEmits<{ active: [boolean]; saved: [] }>()
const tts = useTtsQueue()
const { state: ttsState, source: ttsSource, error: ttsError, notice: ttsNotice } = tts
const speechEnabled = useSpeechEnabled()
const activity = shallowRef<StargazingActivity | null>(null)
const story = shallowRef<StarStory | null>(null)
const status = ref<'idle' | 'starting' | 'telling' | 'saving' | 'saved'>('idle')
const error = ref('')
const errorCode = ref<number | null>(null)
const saveFailed = ref(false)
let generation = 0
let timer: number | undefined
let saveAfterSpeech = false

const chart: Record<string, number[][][]> = {
  仙后座: [[[56, 77], [95, 56], [134, 81], [177, 38], [224, 65]]],
  天鹅座: [[[143, 31], [142, 65], [138, 107]], [[67, 47], [107, 61], [142, 65], [186, 60], [218, 44]]],
  猎户座: [[[114, 33], [171, 41], [153, 71], [184, 108], [104, 103], [132, 66], [114, 33]], [[132, 66], [142, 69], [153, 71]]],
  小熊座: [[[61, 50], [104, 46], [143, 55], [161, 77], [202, 67], [217, 99], [176, 107], [161, 77]]],
  天琴座: [[[102, 35], [132, 52], [154, 63], [184, 92], [159, 111], [129, 82], [154, 63]]],
  天蝎座: [[[56, 45], [84, 66], [105, 62], [127, 73], [137, 99], [159, 112], [189, 106], [207, 80], [193, 65]], [[84, 48], [84, 66], [66, 85]]],
}
const weather: Record<string, string> = { CLEAR: '晴空', CLOUDY: '多云', RAIN: '夜雨', WIND: '起风', FOG: '薄雾', SNOW: '落雪', METEOR: '流星夜' }
const constellation = computed(() => activity.value?.sky.constellation ?? '')
const activityState = computed<'RUNNING' | 'ENDED' | 'CANCELLED'>(() => activity.value?.state ?? 'CANCELLED')
const lines = computed(() => chart[constellation.value] ?? [])
const points = computed(() => [...new Map(lines.value.flat().map(point => [point.join(','), point])).values()])
const sky = computed(() => {
  let seed = activity.value?.sky.seed ?? 17
  function random() { seed = (Math.imul(1664525, seed) + 1013904223) >>> 0; return seed / 2 ** 32 }
  return Array.from({ length: 40 }, () => ({ x: Math.floor(random() * 280), y: Math.floor(random() * 122), opacity: .2 + random() * .56 }))
})

function stopSpeech() {
  saveAfterSpeech = false
  tts.cancel()
}

function reset() {
  ++generation
  window.clearInterval(timer)
  stopSpeech()
  activity.value = null
  story.value = null
  status.value = 'idle'
  error.value = ''
  errorCode.value = null
  saveFailed.value = false
  emit('active', false)
}

async function begin(previous?: StargazingActivity, same = false) {
  const ticket = ++generation
  status.value = 'starting'
  story.value = null
  error.value = ''
  errorCode.value = null
  saveFailed.value = false
  stopSpeech()
  window.clearInterval(timer)
  try {
    const active = await activitiesApi.active().catch(() => null)
    if (ticket !== generation) return
    if (active && active.kind !== 'STARGAZE') {
      errorCode.value = 40902
      error.value = activityErrorMessage(40902)
      status.value = 'idle'
      return
    }
    if (active?.kind === 'STARGAZE' && active.activityId !== previous?.activityId) {
      await starApi.cancel(active.activityId).catch(() => {})
      if (ticket !== generation) return
    }
    if (previous?.state === 'RUNNING') await starApi.cancel(previous.activityId)
    if (ticket !== generation) return
    const row = await starApi.start(previous?.activityId, same)
    if (ticket !== generation) { void starApi.cancel(row.activityId).catch(() => {}); return }
    activity.value = row
    story.value = null
    emit('active', true)
    timer = window.setInterval(() => void activitiesApi.heartbeat(row.activityId).catch(() => {}), 30_000)
    status.value = 'telling'
    const reply = await starApi.story(row.activityId, row.sky)
    if (ticket !== generation) return
    story.value = reply
    status.value = 'idle'
    saveAfterSpeech = speechEnabled.value
    tts.speak(reply.story, reply.tts)
  } catch (cause) {
    if (ticket !== generation) return
    errorCode.value = activityErrorCode(cause)
    error.value = activityErrorFrom(cause)
    status.value = 'idle'
  }
}

async function finish() {
  const row = activity.value
  if (!row || !story.value || status.value !== 'idle') return
  const ticket = generation
  stopSpeech()
  status.value = 'saving'
  error.value = ''
  saveFailed.value = false
  try {
    const result = await starApi.finish(row.activityId)
    if (ticket !== generation) return
    if (!result) throw new Error('这次观星已结束，请重新开始。')
    window.clearInterval(timer)
    activity.value = { ...row, state: 'ENDED' }
    status.value = 'saved'
    emit('active', false)
    emit('saved')
  } catch (cause) {
    if (ticket !== generation) return
    status.value = 'idle'
    saveFailed.value = true
    errorCode.value = activityErrorCode(cause)
    error.value = activityErrorFrom(cause)
  }
}

watch(tts.completed, () => {
  if (!saveAfterSpeech) return
  saveAfterSpeech = false
  void finish()
})

function leave(beacon = false) {
  const row = activity.value
  if (row?.state === 'RUNNING' && status.value !== 'saving') {
    if (!beacon || !navigator.sendBeacon('/api' + starApi.cancelPath(row.activityId))) {
      void starApi.cancel(row.activityId).catch(() => {})
    }
  }
  reset()
}

function pageHide() { leave(true); open.value = false }
watch(open, shown => { if (shown) void begin(); else leave() }, { flush: 'sync' })
onMounted(() => window.addEventListener('pagehide', pageHide))
onBeforeUnmount(() => { window.removeEventListener('pagehide', pageHide); leave() })
</script>

<template>
  <AppDialog v-model:open="open" title="一起看星星" description="在花园的夜空下，听小鲸讲一个星座故事。" width="min(460px, 94vw)">
    <section class="star-note" :data-tts-state="ttsState" :data-tts-source="ttsSource" :data-activity-state="activityState">
      <figure class="star-map" :class="{ 'star-map--lit': story }">
        <svg viewBox="0 0 280 126" aria-hidden="true" shape-rendering="crispEdges">
          <path class="star-map__grid" d="M0 31H280M0 63H280M0 95H280M56 0V126M112 0V126M168 0V126M224 0V126" />
          <rect v-for="(dot, i) in sky" :key="i" :x="dot.x" :y="dot.y" width="1" height="1" fill="#c0e5ff" :opacity="dot.opacity" />
          <polyline v-for="(line, i) in lines" :key="i" :points="line.map(point => point.join(',')).join(' ')" />
          <path v-for="point in points" :key="point.join(',')" class="star-map__point"
            :d="`M${point[0]! - 3},${point[1]}h7m-4,-3v7`" />
        </svg>
        <figcaption><strong>{{ constellation || '花园星图' }}</strong><span>{{ weather[activity?.sky.weather ?? ''] || '夜色' }}</span></figcaption>
      </figure>
      <div class="star-note__body" aria-live="polite">
        <p v-if="story" class="star-note__story">{{ story.story }}</p>
        <p v-else-if="status === 'starting'">小鲸正往观星点走去…</p>
        <p v-else-if="status === 'telling'">小鲸抬起头，想了想…</p>
        <p v-else-if="error && activity">小鲸抬头看了看，一时没想出故事。</p>
        <p v-if="status === 'saved'" class="star-note__saved">已记进回忆和今天的日记。</p>
        <p v-if="story && (ttsError || ttsNotice)" class="star-note__muted">{{ ttsError || ttsNotice }}</p>
        <p v-if="error" class="star-note__error" role="alert">{{ error }}</p>
      </div>
      <div class="star-note__actions">
        <AppButton v-if="status === 'saved'" size="sm" variant="lamp" @click="begin(activity ?? undefined)">再讲一个</AppButton>
        <AppButton v-else-if="story && !isActivityQuotaCode(errorCode)" size="sm" variant="lamp" :loading="status === 'saving'" @click="finish">
          {{ saveFailed ? '重试保存' : '听完了，记下来' }}
        </AppButton>
        <template v-else-if="error && status === 'idle' && !isActivityQuotaCode(errorCode)">
          <AppButton size="sm" variant="lamp" @click="begin(activity ?? undefined, true)">再试一次</AppButton>
          <AppButton v-if="activity" size="sm" variant="soft" @click="begin(activity)">换个星座</AppButton>
        </template>
        <AppButton v-if="ttsState !== 'idle'" size="sm" variant="soft" @click="stopSpeech">停止朗读</AppButton>
        <AppButton size="sm" variant="ghost" @click="open = false">{{ status === 'saved' ? '收起星图' : '离开星空' }}</AppButton>
      </div>
    </section>
  </AppDialog>
</template>

<style scoped>
.star-note { display: grid; gap: 14px; min-width: 0; max-width: 100%; }
.star-map { margin: 0; padding: 8px; max-width: 100%; background: #111c35; border: 2px solid #4a6088; box-shadow: 3px 3px #0d1526; }
.star-map svg { display: block; width: 100%; max-width: 100%; background: linear-gradient(#131b35, #202b48); }
.star-map svg polyline { fill: none; stroke: #7088b5; stroke-width: 1; stroke-dasharray: 2 2; }
.star-map__grid { fill: none; stroke: #2e3b59; stroke-width: 1; }
.star-map__point { fill: none; stroke: #b4caed; }
.star-map--lit svg polyline { stroke: #83dadd; stroke-dasharray: none; animation: chart-glow 380ms steps(4) both; }
.star-map--lit .star-map__point { stroke: #fff0b1; }
.star-map figcaption { display: flex; justify-content: space-between; gap: 8px; padding: 8px 4px 2px; color: #f5e5ab; font: 14px var(--pr-font-display); }
.star-map figcaption span { color: #aec4e5; font-size: 13px; }
.star-note__body { display: grid; gap: 6px; min-width: 0; }
.star-note p { margin: 0; overflow-wrap: anywhere; }
.star-note__story { padding: 10px 12px; border-left: 3px solid var(--pr-mint); background: var(--pr-surface-2); line-height: 1.75; }
.star-note__muted, .star-note__error, .star-note__saved { font-size: 13px; }
.star-note__saved { color: var(--pr-mint); }
.star-note__error { color: var(--pr-coral); }
.star-note__muted { color: var(--pr-muted); }
.star-note__actions { display: flex; flex-wrap: wrap; gap: 8px; }
@keyframes chart-glow { from { opacity: .2; } to { opacity: 1; } }
@media (prefers-reduced-motion: reduce) { .star-map--lit svg polyline { animation: none; } }
</style>
