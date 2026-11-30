<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { RouterLink } from 'vue-router'
import AppButton from '@/components/ui/AppButton.vue'
import AppIcon from '@/components/ui/AppIcon.vue'
import LiveRoom from '@/components/landing/live/LiveRoom.vue'
import {
  HERO_LINES,
  WORLD_LABELS,
  phaseLabel,
  type PhaseId,
  type WorldId,
} from '@/components/landing/live/liveData'
import { prefersReducedMotion } from '@/motion'

/**
 * 首页首屏（升级后：静态插画 → 实时房间）：
 * - 左侧文案分步入场（≤700ms），右侧是真实房间素材 + 精灵表宠物跑出来的画面；
 * - 时段按钮在房间左下角，点了立即换光线，右下角的「TODAY'S ROOM」跟着换一句话；
 * - 指针视差只在桌面 fine pointer 且非 reduced-motion 下生效，最大 ±6px；
 * - 动效全部由子组件负责，这里只管编排与文案。
 */
const world: WorldId = 'home'
const lines = HERO_LINES

const badges = [
  { icon: 'grid', text: '24×16 像素房间' },
  { icon: 'whale', text: 'AI 宠物自主生活' },
  { icon: 'compass', text: '三处世界 · 七种天气' },
] as const

const PHASE_NOTES: Record<PhaseId, string> = {
  day: '阳光斜进来，木地板是暖的。',
  dusk: '天在变暗，灯串先亮了。',
  night: '夜灯、木地板和一只等你回家的鲸。',
  rain: '下雨了，窗玻璃上有一点水声。',
}

const currentPhase = ref<PhaseId>('night')
const noteText = computed(() => PHASE_NOTES[currentPhase.value])
const noteKey = computed(() => `${WORLD_LABELS[world]} · ${phaseLabel(currentPhase.value)}`)

const heroEl = ref<HTMLElement | null>(null)
const stageEl = ref<HTMLElement | null>(null)
const artEl = ref<HTMLElement | null>(null)

let finePointer = false
let parallaxRaf = 0
let pointer: { x: number; y: number } | null = null

function applyParallax(): void {
  parallaxRaf = 0
  const stage = stageEl.value
  const art = artEl.value
  if (!stage || !art || !pointer || !finePointer || prefersReducedMotion()) return
  const rect = stage.getBoundingClientRect()
  if (rect.width === 0 || rect.height === 0) return
  const nx = (pointer.x - rect.left) / rect.width - 0.5
  const ny = (pointer.y - rect.top) / rect.height - 0.5
  art.style.setProperty('--parallax-x', (nx * 10).toFixed(1) + 'px')
  art.style.setProperty('--parallax-y', (ny * 10).toFixed(1) + 'px')
}

function onPointerMove(event: PointerEvent): void {
  if (!finePointer || prefersReducedMotion()) return
  pointer = { x: event.clientX, y: event.clientY }
  if (parallaxRaf) return
  parallaxRaf = requestAnimationFrame(applyParallax)
}

function resetParallax(): void {
  pointer = null
  const art = artEl.value
  if (!art) return
  art.style.setProperty('--parallax-x', '0px')
  art.style.setProperty('--parallax-y', '0px')
}

function onPhaseChange(phase: PhaseId): void {
  currentPhase.value = phase
}

onMounted(() => {
  finePointer = window.matchMedia?.('(pointer: fine)').matches ?? false
})

onBeforeUnmount(() => {
  cancelAnimationFrame(parallaxRaf)
})
</script>

<template>
  <section ref="heroEl" class="hero" aria-labelledby="hero-title">
    <div class="hero__copy">
      <p class="hero__eyebrow hero__in" style="--hero-delay: 0ms">PIXEL ROOM · AI PET</p>

      <h1 id="hero-title" class="hero__title">
        <span class="hero__line hero__in" style="--hero-delay: 80ms">给 AI 宠物</span>
        <span class="hero__line hero__in" style="--hero-delay: 160ms">一间你亲手布置的</span>
        <span class="hero__line hero__in" style="--hero-delay: 240ms">
          <span class="hero__accent">像素房间</span>
        </span>
      </h1>

      <p class="hero__desc hero__in" style="--hero-delay: 320ms">
        摆上夜灯、唱片机和一张小床，再去海边、花园布置另外两处；小鲸会自己走动、自己发呆，
        也会记得你说过的话。你随时可以拍下它，把这一小块夜色分享给别人。
      </p>

      <div class="hero__actions hero__in" style="--hero-delay: 400ms">
        <RouterLink to="/register">
          <AppButton size="lg">创建我的房间</AppButton>
        </RouterLink>
        <RouterLink to="/login">
          <AppButton size="lg" variant="ghost">已有账号，登录</AppButton>
        </RouterLink>
      </div>

      <ul class="hero__badges">
        <li
          v-for="(badge, index) in badges"
          :key="badge.text"
          class="hero__in"
          :style="{ '--hero-delay': 480 + index * 60 + 'ms' }"
        >
          <AppIcon :name="badge.icon" :size="14" />
          {{ badge.text }}
        </li>
      </ul>
    </div>

    <div
      ref="stageEl"
      class="hero__stage"
      @pointermove="onPointerMove"
      @pointerleave="resetParallax"
    >
      <div ref="artEl" class="hero__art">
        <div class="hero__frame">
          <div class="hero__frame-head">
            <span class="hero__frame-title">MY PIXEL ROOM</span>
            <span class="hero__frame-live"><i aria-hidden="true" />LIVE</span>
          </div>

          <div class="hero__scene">
            <LiveRoom
              eager
              controls
              :world="world"
              :bubble-lines="lines"
              @phase-change="onPhaseChange"
            />
          </div>

          <div class="hero__note">
            <span class="hero__note-key">{{ noteKey }}</span>
            <span class="hero__note-text">{{ noteText }}</span>
          </div>
        </div>

        <p class="hero__hint">点左下角的时段，画面和台词都会跟着变。</p>
      </div>
    </div>
  </section>
</template>

<style scoped>
.hero {
  display: grid;
  grid-template-columns: minmax(0, 1.02fr) minmax(0, 0.98fr);
  gap: var(--pr-space-6);
  max-width: 1240px;
  margin: 0 auto;
  padding: clamp(32px, 6vw, 72px) var(--pr-space-6) var(--pr-space-7);
  align-items: center;
}

.hero__eyebrow {
  font-family: var(--pr-font-display);
  font-size: 12px;
  letter-spacing: 0.24em;
  color: var(--pr-mint);
}

.hero__title {
  margin-top: var(--pr-space-3);
  font-size: clamp(30px, 4vw, 52px);
  line-height: 1.24;
}

.hero__line {
  display: block;
}

.hero__accent {
  color: var(--pr-lamp);
}

.hero__desc {
  margin-top: var(--pr-space-4);
  max-width: 46ch;
  color: var(--pr-muted);
  font-size: var(--pr-fs-base);
  line-height: 1.75;
}

.hero__actions {
  display: flex;
  flex-wrap: wrap;
  gap: var(--pr-space-3);
  margin-top: var(--pr-space-5);
}

.hero__badges {
  display: flex;
  flex-wrap: wrap;
  gap: var(--pr-space-3);
  margin: var(--pr-space-5) 0 0;
  padding: 0;
  list-style: none;
  color: var(--pr-muted-2);
  font-size: 12px;
}

.hero__badges li {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 3px 8px;
  border: 1px solid var(--pr-line);
  background: color-mix(in srgb, var(--pr-surface) 60%, transparent);
}

/* 首屏入场：只动 transform/opacity，位移用 steps() */
.hero__in {
  opacity: 0;
  transform: translateY(var(--pr-motion-reveal-y));
  animation: hero-in 420ms var(--pr-ease-step-6) both;
  animation-delay: var(--hero-delay, 0ms);
}

@keyframes hero-in {
  from {
    opacity: 0;
    transform: translateY(var(--pr-motion-reveal-y));
  }
  to {
    opacity: 1;
    transform: none;
  }
}

.hero__stage {
  position: relative;
  min-width: 0;
}

.hero__art {
  --parallax-x: 0px;
  --parallax-y: 0px;
  transform: translate(var(--parallax-x), var(--parallax-y));
  transition: transform 180ms var(--pr-ease-out);
}

.hero__frame {
  border: 2px solid var(--pr-line-strong);
  background: var(--pr-surface);
  box-shadow: 8px 8px 0 rgba(0, 0, 0, 0.34);
}

.hero__frame-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--pr-space-2);
  padding: 8px 12px;
  border-bottom: 2px solid var(--pr-line);
  color: var(--pr-muted-2);
  font-family: var(--pr-font-display);
  font-size: 12px;
  letter-spacing: 0.18em;
}

.hero__frame-live {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  color: var(--pr-coral);
}

.hero__frame-live i {
  width: 6px;
  height: 6px;
  background: var(--pr-coral);
  animation: hero-live 1.2s steps(2, end) infinite;
}

.hero__scene {
  border-bottom: 2px solid var(--pr-line);
  background: var(--pr-bg-deep);
}

.hero__note {
  display: flex;
  align-items: baseline;
  gap: var(--pr-space-3);
  padding: 8px 12px;
  min-height: 42px;
}

.hero__note-key {
  flex: none;
  font-family: var(--pr-font-display);
  font-size: 11px;
  letter-spacing: 0.16em;
  color: var(--pr-lamp);
}

.hero__note-text {
  color: var(--pr-text);
  font-size: 13px;
}

.hero__hint {
  margin-top: var(--pr-space-2);
  color: var(--pr-muted-2);
  font-size: 12px;
}

@keyframes hero-live {
  from {
    opacity: 1;
  }
  to {
    opacity: 0.15;
  }
}

@media (max-width: 980px) {
  .hero {
    grid-template-columns: 1fr;
    padding-top: var(--pr-space-6);
  }

  .hero__desc {
    max-width: none;
  }
}

@media (max-width: 520px) {
  .hero {
    padding-left: var(--pr-space-4);
    padding-right: var(--pr-space-4);
  }

  .hero__actions {
    flex-direction: column;
    align-items: stretch;
  }
}

@media (prefers-reduced-motion: reduce) {
  .hero__in {
    opacity: 1;
    transform: none;
    animation: none !important;
  }

  .hero__frame-live i {
    animation: none !important;
  }

  .hero__art {
    transition: none;
  }
}
</style>
