<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { sceneSrc, type PhaseId, type WorldId } from './liveData'
import { prefersReducedMotion } from '@/motion'

/**
 * 「拍下瞬间」实时卡：取景器 → 闪光 → 拍立得吐出照片，循环播放。
 * - 纯 CSS 动画 + 一个可见性驱动的时间器，没有任何视频/大图；
 * - reduced-motion 直接停在「已拍好」的终态；
 * - 只做展示，不含可聚焦元素（外层的社区卡片负责跳转）。
 */
const props = withDefaults(
  defineProps<{
    world?: WorldId
    phase?: PhaseId
    title?: string
    time?: string
  }>(),
  {
    world: 'home',
    phase: 'night',
    title: '今晚的月光',
    time: '22:41',
  },
)

const snapping = ref(false)
const reduced = prefersReducedMotion()

let timer: number | undefined
let flashTimer: number | undefined
let observer: IntersectionObserver | undefined
const rootEl = ref<HTMLElement | null>(null)
const visible = ref(true)

function runLoop(): void {
  timer = window.setInterval(() => {
    if (!visible.value || document.hidden) return
    snapping.value = false
    window.clearTimeout(flashTimer)
    flashTimer = window.setTimeout(() => {
      snapping.value = true
    }, 900)
  }, 5600)
}

onMounted(() => {
  if (reduced) {
    snapping.value = true
    return
  }
  if (typeof IntersectionObserver !== 'undefined' && rootEl.value) {
    observer = new IntersectionObserver(
      (entries) => {
        for (const entry of entries) visible.value = entry.isIntersecting
      },
      { threshold: 0 },
    )
    observer.observe(rootEl.value)
  }
  runLoop()
})

onBeforeUnmount(() => {
  observer?.disconnect()
  window.clearInterval(timer)
  window.clearTimeout(flashTimer)
})
</script>

<template>
  <div ref="rootEl" class="shoot-card" :class="{ 'is-snapped': snapping }" aria-hidden="true">
    <img class="shoot-card__view pixelated" :src="sceneSrc(props.world, props.phase)" alt="" />

    <span class="shoot-card__hud">REC 00:03</span>
    <span class="shoot-card__hud shoot-card__hud--right">1×</span>

    <span class="shoot-card__corner shoot-card__corner--tl" />
    <span class="shoot-card__corner shoot-card__corner--tr" />
    <span class="shoot-card__corner shoot-card__corner--bl" />
    <span class="shoot-card__corner shoot-card__corner--br" />

    <div class="shoot-card__shutter">
      <i />
      <span>轻按快门</span>
    </div>

    <figure class="shoot-card__print">
      <img class="pixelated" :src="sceneSrc(props.world, props.phase)" alt="" />
      <figcaption>
        {{ props.title }}
        <span>{{ props.time }}</span>
      </figcaption>
    </figure>

    <span class="shoot-card__flash" />
  </div>
</template>

<style scoped>
.shoot-card {
  position: relative;
  height: 100%;
  width: 100%;
  overflow: hidden;
  background: var(--pr-bg-deep);
}

.shoot-card__view {
  width: 100%;
  height: 100%;
  object-fit: cover;
  transform: scale(1.06);
  animation: shoot-card-drift 8s steps(8, end) infinite alternate;
}

.shoot-card__hud {
  position: absolute;
  top: 8px;
  left: 8px;
  padding: 1px 5px;
  background: color-mix(in srgb, var(--pr-bg-deep) 78%, transparent);
  color: var(--pr-coral);
  font-family: var(--pr-font-display);
  font-size: 10px;
  letter-spacing: 0.12em;
}

.shoot-card__hud--right {
  left: auto;
  right: 8px;
  color: var(--pr-mint);
}

.shoot-card__corner {
  position: absolute;
  width: 14px;
  height: 14px;
  border: 2px solid var(--pr-mint);
  opacity: 0.75;
  animation: shoot-card-focus 2.4s steps(2, end) infinite;
}

.shoot-card__corner--tl {
  top: 26px;
  left: 26px;
  border-right: 0;
  border-bottom: 0;
}

.shoot-card__corner--tr {
  top: 26px;
  right: 26px;
  border-left: 0;
  border-bottom: 0;
}

.shoot-card__corner--bl {
  bottom: 26px;
  left: 26px;
  border-right: 0;
  border-top: 0;
}

.shoot-card__corner--br {
  bottom: 26px;
  right: 26px;
  border-left: 0;
  border-top: 0;
}

.shoot-card__shutter {
  position: absolute;
  left: 50%;
  bottom: 14px;
  transform: translateX(-50%);
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 3px 8px;
  border: 2px solid var(--pr-line-strong);
  background: color-mix(in srgb, var(--pr-bg-deep) 82%, transparent);
  color: var(--pr-muted);
  font-size: 11px;
  white-space: nowrap;
}

.shoot-card__shutter i {
  width: 8px;
  height: 8px;
  border: 2px solid var(--pr-text);
}

.shoot-card.is-snapped .shoot-card__shutter i {
  background: var(--pr-lamp);
  border-color: var(--pr-lamp);
}

.shoot-card__print {
  position: absolute;
  left: 14px;
  bottom: 10px;
  width: clamp(84px, 42%, 160px);
  margin: 0;
  padding: 5px 5px 0;
  background: #f4f1e8;
  box-shadow: 4px 4px 0 rgba(0, 0, 0, 0.4);
  transform: translateY(105%);
  transition: transform 420ms var(--pr-ease-step-6);
}

.shoot-card.is-snapped .shoot-card__print {
  transform: translateY(0);
}

.shoot-card__print img {
  display: block;
  width: 100%;
  aspect-ratio: 4 / 3;
  object-fit: cover;
}

.shoot-card__print figcaption {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 4px;
  padding: 3px 0 5px;
  color: #2b2f3a;
  font-family: var(--pr-font-display);
  font-size: 10px;
}

.shoot-card__print figcaption span {
  color: #6b7280;
}

.shoot-card__flash {
  position: absolute;
  inset: 0;
  background: var(--pr-text);
  opacity: 0;
  pointer-events: none;
}

.shoot-card.is-snapped .shoot-card__flash {
  animation: shoot-card-flash 340ms steps(3, end) both;
}

@keyframes shoot-card-flash {
  0% {
    opacity: 0;
  }
  20% {
    opacity: 0.92;
  }
  100% {
    opacity: 0;
  }
}

@keyframes shoot-card-focus {
  from {
    opacity: 0.35;
  }
  to {
    opacity: 0.8;
  }
}

@keyframes shoot-card-drift {
  from {
    transform: scale(1.04) translateY(0);
  }
  to {
    transform: scale(1.1) translateY(-2%);
  }
}

@media (prefers-reduced-motion: reduce) {
  .shoot-card__view,
  .shoot-card__corner,
  .shoot-card.is-snapped .shoot-card__flash {
    animation: none !important;
  }
}
</style>
