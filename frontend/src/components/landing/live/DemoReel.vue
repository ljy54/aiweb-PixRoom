<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import type { Component } from 'vue'
import DemoRoom from './screens/DemoRoom.vue'
import DemoChat from './screens/DemoChat.vue'
import DemoStudio from './screens/DemoStudio.vue'
import DemoCommunity from './screens/DemoCommunity.vue'
import { prefersReducedMotion } from '@/motion'

/**
 * 首页「实时演示」卷：用四块 CSS 屏替代原来的 30 秒介绍视频。
 * - 页签可点、可键盘操作（role=tablist），默认 4.8s 自动轮播；
 * - hover / 聚焦时暂停，离开继续；reduced-motion 不自动轮播；
 * - 进入视口才通电（CRT 扫线 + 计时），离屏停止推进，避免后台空转；
 * - 屏内的动画全是 CSS，组件本身不含任何视频/大图，也没有新增素材。
 */
interface Tab {
  id: string
  label: string
  caption: string
  component: Component
}

const tabs: Tab[] = [
  {
    id: 'room',
    label: '房间',
    caption: '点一下库存里的家具，它就落进 24×16 的房间；小鲸会自己走动、说话。',
    component: DemoRoom,
  },
  {
    id: 'chat',
    label: '对话',
    caption: '说一句「今天有点累」，小鲸先想一下，再回你一句，并把这件事记进长期记忆。',
    component: DemoChat,
  },
  {
    id: 'studio',
    label: '工坊',
    caption: '16×16 画布上画一盏夜灯，发布之后就能摆进自己的房间。',
    component: DemoStudio,
  },
  {
    id: 'community',
    label: '社区',
    caption: '探索页里别人的模板，一键使用就长在你的库存里。',
    component: DemoCommunity,
  },
]

const STEP_MS = 4800
const TICK_MS = 80

const index = ref(0)
const progress = ref(0)
const powered = ref(false)
const paused = ref(false)
const reduced = prefersReducedMotion()

const currentTab = computed<Tab>(() => tabs[index.value] ?? tabs[0]!)
const stepLabel = computed(() => String(index.value + 1).padStart(2, '0'))

const rootEl = ref<HTMLElement | null>(null)
let observer: IntersectionObserver | undefined
let ticker: number | undefined
let elapsed = 0

function startTicker(): void {
  if (ticker !== undefined || reduced) return
  ticker = window.setInterval(() => {
    if (paused.value || document.hidden) return
    elapsed += TICK_MS
    if (elapsed >= STEP_MS) {
      elapsed = 0
      index.value = (index.value + 1) % tabs.length
    }
    progress.value = Math.min(100, (elapsed / STEP_MS) * 100)
  }, TICK_MS)
}

function stopTicker(): void {
  if (ticker !== undefined) {
    window.clearInterval(ticker)
    ticker = undefined
  }
}

function select(next: number): void {
  if (next === index.value) return
  index.value = next
  elapsed = 0
  progress.value = 0
}

function onEnter(): void {
  paused.value = true
}

function onLeave(): void {
  paused.value = false
}

onMounted(() => {
  if (reduced || typeof IntersectionObserver === 'undefined' || !rootEl.value) {
    powered.value = true
    startTicker()
    return
  }
  observer = new IntersectionObserver(
    (entries) => {
      for (const entry of entries) {
        if (entry.isIntersecting && !powered.value) {
          powered.value = true
          startTicker()
        }
      }
    },
    { threshold: 0.2 },
  )
  observer.observe(rootEl.value)
})

onBeforeUnmount(() => {
  observer?.disconnect()
  stopTicker()
})
</script>

<template>
  <figure
    ref="rootEl"
    class="demo-reel"
    :class="{ 'is-powered': powered }"
    @pointerenter="onEnter"
    @pointerleave="onLeave"
    @focusin="onEnter"
    @focusout="onLeave"
  >
    <div class="demo-reel__bezel">
      <div class="demo-reel__nameplate">
        <span>PIXROOM</span>
        <span class="demo-reel__live"><i aria-hidden="true" />LIVE · 实时演示</span>
      </div>

      <div class="demo-reel__tabs" role="tablist" aria-label="切换演示内容">
        <button
          v-for="(tab, tabIndex) in tabs"
          :id="`demo-tab-${tab.id}`"
          :key="tab.id"
          type="button"
          role="tab"
          class="demo-reel__tab"
          :class="{ 'is-active': tabIndex === index }"
          :aria-selected="tabIndex === index"
          :aria-controls="`demo-panel-${tab.id}`"
          :tabindex="tabIndex === index ? 0 : -1"
          @click="select(tabIndex)"
        >
          {{ tab.label }}
        </button>
      </div>

      <div class="demo-reel__screen">
        <div
          v-for="(tab, tabIndex) in tabs"
          v-show="tabIndex === index"
          :id="`demo-panel-${tab.id}`"
          :key="tab.id"
          class="demo-reel__panel"
          role="tabpanel"
          :aria-labelledby="`demo-tab-${tab.id}`"
          :aria-hidden="tabIndex !== index"
        >
          <component :is="tab.component" />
        </div>

        <span class="demo-reel__scanlines" aria-hidden="true" />
        <span class="demo-reel__sweep" aria-hidden="true" />
      </div>

      <div class="demo-reel__progress" aria-hidden="true">
        <i :style="{ width: progress + '%' }" />
      </div>
    </div>

    <figcaption class="demo-reel__caption">
      <span class="demo-reel__step">{{ stepLabel }} / 04</span>
      <span class="demo-reel__text">{{ currentTab.caption }}</span>
    </figcaption>
  </figure>
</template>

<style scoped>
.demo-reel {
  margin: 0;
  border: 2px solid var(--pr-line-strong);
  background: var(--pr-surface-2);
  box-shadow: 6px 6px 0 rgba(0, 0, 0, 0.32);
}

.demo-reel__bezel {
  display: grid;
  gap: var(--pr-space-2);
  padding: var(--pr-space-3);
}

.demo-reel__nameplate {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--pr-space-2);
  padding-bottom: 6px;
  border-bottom: 2px solid var(--pr-line);
  color: var(--pr-muted-2);
  font-family: var(--pr-font-display);
  font-size: 12px;
  letter-spacing: 0.18em;
}

.demo-reel__live {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  color: var(--pr-mint);
}

.demo-reel__live i {
  width: 6px;
  height: 6px;
  background: var(--pr-coral);
  animation: demo-reel-live 1.2s steps(2, end) infinite;
}

.demo-reel__tabs {
  display: flex;
  gap: 4px;
  flex-wrap: wrap;
}

.demo-reel__tab {
  padding: 4px 10px;
  border: 2px solid var(--pr-line);
  border-radius: 0;
  background: var(--pr-bg-deep);
  color: var(--pr-muted);
  font-family: var(--pr-font-display);
  font-size: 12px;
  letter-spacing: 0.08em;
  cursor: pointer;
  transition:
    color var(--pr-dur-fast) var(--pr-ease-out),
    border-color var(--pr-dur-fast) var(--pr-ease-out),
    background var(--pr-dur-fast) var(--pr-ease-out);
}

.demo-reel__tab:hover {
  color: var(--pr-text);
  border-color: var(--pr-line-strong);
}

.demo-reel__tab.is-active {
  background: var(--pr-lamp);
  border-color: var(--pr-lamp);
  color: var(--pr-bg-deep);
}

.demo-reel__tab:focus-visible {
  outline: 2px solid var(--pr-mint);
  outline-offset: 2px;
}

.demo-reel__screen {
  position: relative;
  overflow: hidden;
  aspect-ratio: 16 / 9;
  border: 2px solid var(--pr-bg-deep);
  background: var(--pr-bg-deep);
}

.demo-reel__panel {
  position: absolute;
  inset: 0;
}

/* 屏内组件本身负责动效；这里只叠 CRT 质感 */
.demo-reel__scanlines {
  position: absolute;
  inset: 0;
  z-index: 2;
  background: repeating-linear-gradient(
    0deg,
    color-mix(in srgb, var(--pr-bg-deep) 66%, transparent) 0 1px,
    transparent 1px 3px
  );
  opacity: 0.09;
  pointer-events: none;
}

.demo-reel__sweep {
  position: absolute;
  inset: 0;
  z-index: 3;
  border-top: 3px solid color-mix(in srgb, var(--pr-mint) 75%, transparent);
  opacity: 0;
  pointer-events: none;
}

.demo-reel.is-powered .demo-reel__sweep {
  animation: demo-reel-sweep var(--pr-dur-reveal) var(--pr-ease-step-6) both;
}

.demo-reel__progress {
  height: 4px;
  background: var(--pr-bg-deep);
  border: 2px solid var(--pr-line);
}

.demo-reel__progress i {
  display: block;
  height: 100%;
  background: var(--pr-mint);
  transition: width 80ms linear;
}

.demo-reel__caption {
  display: flex;
  gap: var(--pr-space-3);
  align-items: baseline;
  padding: 8px 12px;
  border-top: 2px solid var(--pr-line);
  color: var(--pr-muted);
  font-size: 13px;
  min-height: 46px;
}

.demo-reel__step {
  flex: none;
  font-family: var(--pr-font-display);
  font-size: 12px;
  letter-spacing: 0.16em;
  color: var(--pr-mint);
}

@keyframes demo-reel-live {
  from {
    opacity: 1;
  }
  to {
    opacity: 0.15;
  }
}

@keyframes demo-reel-sweep {
  0% {
    transform: translateY(100%);
    opacity: 0.9;
  }
  85% {
    opacity: 0.9;
  }
  100% {
    transform: translateY(0);
    opacity: 0;
  }
}

@media (prefers-reduced-motion: reduce) {
  .demo-reel__live i,
  .demo-reel.is-powered .demo-reel__sweep {
    animation: none !important;
  }

  .demo-reel__sweep {
    opacity: 0;
  }

  .demo-reel__progress {
    display: none;
  }
}
</style>
