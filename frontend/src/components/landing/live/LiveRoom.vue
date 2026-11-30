<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import LiveBubble from './LiveBubble.vue'
import LivePet from './LivePet.vue'
import {
  HERO_LINES,
  PHASE_LINES,
  sceneSrc,
  phaseLabel,
  type PetClipName,
  type PetKind,
  type PhaseId,
  type WorldId,
} from './liveData'
import { prefersReducedMotion } from '@/motion'

/**
 * 首页 / 登录页的「活的房间」：
 * - 背景是真实的房间合成图（384×256，按时段交叉淡入淡出），不是截图拼贴；
 * - 宠物走的是房间页同一张精灵表，clip 定时切换（idle → walk → talk → wave）；
 * - 灯光呼吸、灯串闪烁、浮尘、雨天覆盖层全部是 CSS，只动 transform/opacity；
 * - 尺寸用容器查询单位：--px = 一个原始像素，宠物与粒子随舞台等比缩放；
 * - 离屏（IntersectionObserver）或标签页隐藏时不推进状态，省 CPU。
 */
const props = withDefaults(
  defineProps<{
    world?: WorldId
    /** 可切换的时段；固定夜景就传 ['night'] */
    phases?: PhaseId[]
    initialPhase?: PhaseId
    /** 自动轮播时段（reduced-motion 时关闭） */
    autoCycle?: boolean
    cycleMs?: number
    /** 舞台左下角显示时段按钮 */
    controls?: boolean
    pet?: PetKind | null
    /** 气泡轮播文案；空数组 = 不显示气泡 */
    bubbleLines?: readonly string[]
    /** 首屏图用 eager 加载（LCP），其它场景懒加载 */
    eager?: boolean
    /** 填满父容器（社区卡片里用），不锁定 3:2 比例 */
    fill?: boolean
  }>(),
  {
    world: 'home',
    phases: () => ['day', 'dusk', 'night', 'rain'],
    initialPhase: 'night',
    autoCycle: true,
    cycleMs: 7000,
    controls: false,
    pet: 'humanoid',
    bubbleLines: () => [...HERO_LINES],
    eager: false,
    fill: false,
  },
)

const emit = defineEmits<{ 'phase-change': [phase: PhaseId] }>()

const rootEl = ref<HTMLElement | null>(null)
const phase = ref<PhaseId>(props.initialPhase)
const phaseList = computed<PhaseId[]>(() => props.phases.slice())
const visible = ref(true)

const lines = computed<readonly string[]>(() => props.bubbleLines)
const lineIndex = ref(0)
const overrideLine = ref('')
const line = computed(() => {
  if (overrideLine.value) return overrideLine.value
  return lines.value.length > 0 ? (lines.value[lineIndex.value] ?? '') : ''
})

const clip = ref<PetClipName>('idle')
const walking = ref(false)

const reduced = prefersReducedMotion()
let phaseTimer: number | undefined
let petTimer: number | undefined
let walkTimer: number | undefined
let phaseLineTimer: number | undefined
let actionIndex = 0
const ACTIONS: PetClipName[] = ['talk', 'idle', 'walk', 'idle', 'wave', 'idle']

let observer: IntersectionObserver | undefined

/** 换时段时让小鲸先说一句这个时段的话，7 秒后回到轮播文案 */
function showPhaseLine(next: PhaseId): void {
  if (lines.value.length === 0) return
  overrideLine.value = PHASE_LINES[next]
  window.clearTimeout(phaseLineTimer)
  phaseLineTimer = window.setTimeout(() => {
    overrideLine.value = ''
  }, 7000)
}

/** 自动切换时段：只在可见 + 页面未隐藏时推进 */
function startPhaseCycle(): void {
  if (!props.autoCycle || reduced || phaseList.value.length < 2) return
  phaseTimer = window.setInterval(() => {
    if (!visible.value || document.hidden) return
    const current = phaseList.value.indexOf(phase.value)
    const next = phaseList.value[(current + 1) % phaseList.value.length]
    if (next) {
      phase.value = next
      showPhaseLine(next)
      emit('phase-change', next)
    }
  }, props.cycleMs)
}

/** 宠物动作循环：说完一句 → 走两步 → 挥手 → 停下 */
function startPetCycle(): void {
  if (reduced || !props.pet) return
  petTimer = window.setInterval(() => {
    if (!visible.value || document.hidden) return
    actionIndex = (actionIndex + 1) % ACTIONS.length
    const action = ACTIONS[actionIndex] ?? 'idle'
    clip.value = action
    walking.value = action === 'walk'
    if (walking.value) {
      window.clearTimeout(walkTimer)
      walkTimer = window.setTimeout(() => {
        walking.value = false
      }, 2400)
    }
    if (action === 'talk' && lines.value.length > 0) {
      lineIndex.value = (lineIndex.value + 1) % lines.value.length
    }
  }, 6200)
}

function pickPhase(next: PhaseId): void {
  phase.value = next
  showPhaseLine(next)
  emit('phase-change', next)
}

onMounted(() => {
  if (typeof IntersectionObserver !== 'undefined' && rootEl.value) {
    observer = new IntersectionObserver(
      (entries) => {
        for (const entry of entries) visible.value = entry.isIntersecting
      },
      { threshold: 0 },
    )
    observer.observe(rootEl.value)
  }
  startPhaseCycle()
  startPetCycle()
})

onBeforeUnmount(() => {
  observer?.disconnect()
  window.clearInterval(phaseTimer)
  window.clearInterval(petTimer)
  window.clearTimeout(walkTimer)
  window.clearTimeout(phaseLineTimer)
})
</script>

<template>
  <div
    ref="rootEl"
    class="live-room"
    :class="{ 'is-rain': phase === 'rain', 'is-fill': fill }"
    :aria-label="`小鲸在像素房间里的实时画面，当前时段：${phaseLabel(phase)}`"
  >
    <img
      v-for="option in phaseList"
      :key="option"
      class="live-room__scene pixelated"
      :class="{ 'is-active': option === phase }"
      :src="sceneSrc(world, option)"
      alt=""
      aria-hidden="true"
      :loading="eager && option === initialPhase ? 'eager' : 'lazy'"
      decoding="async"
    />

    <span v-if="phase === 'rain'" class="live-room__rain" aria-hidden="true">
      <i v-for="n in 14" :key="'drop-' + n" class="live-room__drop" :style="{ '--i': n }" />
    </span>

    <span class="live-room__glow" aria-hidden="true" />

    <span
      v-for="n in 7"
      :key="'twinkle-' + n"
      class="live-room__twinkle"
      :style="{ '--i': n }"
      aria-hidden="true"
    />

    <span
      v-for="n in 5"
      :key="'dust-' + n"
      class="live-room__dust"
      :style="{ '--i': n }"
      aria-hidden="true"
    />

    <span class="live-room__scanlines" aria-hidden="true" />

    <div v-if="pet" class="live-room__pet" :class="{ 'is-walking': walking }">
      <LivePet :kind="pet" :clip="clip" />
    </div>

    <LiveBubble v-if="line" class="live-room__bubble" :text="line" label="小鲸" />

    <div v-if="controls" class="live-room__controls" role="group" aria-label="切换房间时段">
      <button
        v-for="option in phaseList"
        :key="option"
        type="button"
        class="live-room__phase"
        :class="{ 'is-active': option === phase }"
        :aria-pressed="option === phase"
        @click="pickPhase(option)"
      >
        {{ phaseLabel(option) }}
      </button>
    </div>
  </div>
</template>

<style scoped>
.live-room {
  position: relative;
  /* 容器查询：1 个原始像素 = 容器宽度的 1/384，宠物与粒子自动等比 */
  container-type: inline-size;
  --px: calc(100cqw / 384);
  aspect-ratio: 3 / 2;
  overflow: hidden;
  background: var(--pr-bg-deep);
  isolation: isolate;
}

.live-room.is-fill {
  aspect-ratio: auto;
  height: 100%;
}

.live-room__scene {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  object-fit: cover;
  opacity: 0;
  transition: opacity var(--pr-dur-slow) var(--pr-ease-out);
}

.live-room__scene.is-active {
  opacity: 1;
}

/* 窗光 / 台灯暖光：硬边径向渐变，steps 呼吸 */
.live-room__glow {
  position: absolute;
  inset: 0;
  z-index: 2;
  background: radial-gradient(
    closest-side at 76% 62%,
    color-mix(in srgb, var(--pr-lamp) 22%, transparent),
    transparent 72%
  );
  mix-blend-mode: screen;
  animation: live-room-breathe 4.4s steps(2, end) infinite;
  pointer-events: none;
}

/* 灯串：7 个 2×2 像素亮点错峰闪烁 */
.live-room__twinkle {
  position: absolute;
  z-index: 2;
  left: calc(6% + var(--i) * 13%);
  top: calc(10% + var(--i) * 3.6%);
  width: calc(var(--px) * 2);
  height: calc(var(--px) * 2);
  background: var(--pr-lamp-soft);
  box-shadow: 0 0 calc(var(--px) * 4) color-mix(in srgb, var(--pr-lamp) 70%, transparent);
  animation: live-room-twinkle 2.6s steps(2, end) infinite;
  animation-delay: calc(var(--i) * -0.34s);
  pointer-events: none;
}

.live-room__dust {
  position: absolute;
  z-index: 2;
  left: calc(9% + var(--i) * 17%);
  top: calc(42% + var(--i) * 9%);
  width: calc(var(--px) * 2);
  height: calc(var(--px) * 2);
  background: color-mix(in srgb, var(--pr-text) 46%, transparent);
  animation: live-room-dust calc(6s + var(--i) * 0.7s) steps(6, end) infinite;
  animation-delay: calc(var(--i) * -1.1s);
  pointer-events: none;
}

/* 雨天：斜向雨丝 + 压暗，覆盖在房间图上 */
.live-room__rain {
  position: absolute;
  inset: 0;
  z-index: 1;
  overflow: hidden;
  background: color-mix(in srgb, var(--pr-bg-deep) 32%, transparent);
  pointer-events: none;
}

.live-room__drop {
  position: absolute;
  left: calc(var(--i) * 7.4% - 4%);
  top: calc(var(--i) * 13% - 40%);
  width: max(1px, calc(var(--px) * 0.6));
  height: calc(var(--px) * 7);
  background: color-mix(in srgb, var(--pr-blue) 52%, transparent);
  animation: live-room-rain 0.72s steps(8, end) infinite;
  animation-delay: calc(var(--i) * -0.09s);
}

.live-room__scanlines {
  position: absolute;
  inset: 0;
  z-index: 3;
  background: repeating-linear-gradient(
    0deg,
    color-mix(in srgb, var(--pr-bg-deep) 62%, transparent) 0 1px,
    transparent 1px 3px
  );
  opacity: 0.07;
  pointer-events: none;
}

.live-room__pet {
  position: absolute;
  z-index: 4;
  left: 54%;
  bottom: 4%;
  pointer-events: none;
  filter: drop-shadow(0 calc(var(--px) * 2) calc(var(--px) * 3) rgba(0, 0, 0, 0.45));
}

.live-room__pet.is-walking {
  animation: live-room-stride 0.9s steps(6, end) infinite alternate;
}

.live-room__bubble {
  position: absolute;
  z-index: 5;
  left: 5%;
  top: 6%;
  width: min(48%, 240px);
}

.live-room__controls {
  position: absolute;
  z-index: 6;
  left: 8px;
  bottom: 8px;
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
}

.live-room__phase {
  padding: 3px 7px;
  border: 2px solid var(--pr-line-strong);
  border-radius: 0;
  background: color-mix(in srgb, var(--pr-bg-deep) 82%, transparent);
  color: var(--pr-muted);
  font-family: var(--pr-font-display);
  font-size: 11px;
  line-height: 1.4;
  cursor: pointer;
  transition:
    color var(--pr-dur-fast) var(--pr-ease-out),
    border-color var(--pr-dur-fast) var(--pr-ease-out);
}

.live-room__phase:hover {
  color: var(--pr-text);
  border-color: var(--pr-muted);
}

.live-room__phase.is-active {
  background: var(--pr-lamp);
  border-color: var(--pr-lamp);
  color: var(--pr-bg-deep);
}

.live-room__phase:focus-visible {
  outline: 2px solid var(--pr-mint);
  outline-offset: 2px;
}

@keyframes live-room-breathe {
  from {
    opacity: 0.72;
  }
  to {
    opacity: 1;
  }
}

@keyframes live-room-twinkle {
  0% {
    opacity: 1;
  }
  55% {
    opacity: 1;
  }
  100% {
    opacity: 0.18;
  }
}

@keyframes live-room-dust {
  from {
    transform: translate(0, 0);
    opacity: 0;
  }
  30% {
    opacity: 0.9;
  }
  to {
    transform: translate(calc(var(--px) * 4), calc(var(--px) * -14));
    opacity: 0;
  }
}

@keyframes live-room-rain {
  from {
    transform: translate(0, 0);
  }
  to {
    transform: translate(calc(var(--px) * -6), calc(var(--px) * 40));
  }
}

@keyframes live-room-stride {
  from {
    transform: translateX(calc(var(--px) * -9));
  }
  to {
    transform: translateX(calc(var(--px) * 9));
  }
}

@media (prefers-reduced-motion: reduce) {
  .live-room__glow,
  .live-room__twinkle,
  .live-room__dust,
  .live-room__drop,
  .live-room__pet.is-walking {
    animation: none !important;
  }
}
</style>
