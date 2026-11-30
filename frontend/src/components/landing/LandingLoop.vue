<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { prefersReducedMotion } from '@/motion'

/**
 * 创作循环（计划 Task 11 / 设计稿 §7.2）：
 * 桌面横向 4 步、移动端纵向；一条 2px 像素进度线随区块滚动进度填充（量化 20 档），
 * 经过的节点点亮，当前节点轻微跳动一次（steps(3)）。
 * 滚动监听只在区块进入视口时挂载，离屏移除；reduced-motion 时直接显示完成态。
 */
interface LoopStep {
  step: string
  label: string
}

const steps: LoopStep[] = [
  { step: '01', label: '布置房间' },
  { step: '02', label: '和宠物互动' },
  { step: '03', label: '拍下瞬间' },
  { step: '04', label: '分享与复用' },
]

const sectionEl = ref<HTMLElement | null>(null)
const activeIndex = ref(-1)

let observer: IntersectionObserver | undefined
let rafId = 0
let listening = false

/** 按区块在视口中的位置算 0–1 进度，量化到 1/20 后写入 CSS 变量 */
function computeProgress(): void {
  rafId = 0
  const el = sectionEl.value
  if (!el) return
  const rect = el.getBoundingClientRect()
  const viewport = window.innerHeight
  const passed = viewport * 0.8 - rect.top
  const total = rect.height + viewport * 0.3
  const raw = total > 0 ? passed / total : 0
  const quantized = Math.min(1, Math.max(0, Math.round(raw * 20) / 20))
  el.style.setProperty('--loop-progress', String(quantized))
  activeIndex.value = Math.min(steps.length - 1, Math.floor(quantized * steps.length))
}

function onScroll(): void {
  if (rafId) return
  rafId = requestAnimationFrame(computeProgress)
}

function startListening(): void {
  if (listening) return
  listening = true
  window.addEventListener('scroll', onScroll, { passive: true })
  computeProgress()
}

function stopListening(): void {
  if (!listening) return
  listening = false
  window.removeEventListener('scroll', onScroll)
  cancelAnimationFrame(rafId)
  rafId = 0
}

/** 静态完成态：reduced-motion 下让内容和进度线立即可见 */
function showCompleted(): void {
  activeIndex.value = steps.length - 1
  sectionEl.value?.style.setProperty('--loop-progress', '1')
}

onMounted(() => {
  if (prefersReducedMotion()) {
    showCompleted()
    return
  }
  const el = sectionEl.value
  if (!el || typeof IntersectionObserver === 'undefined') {
    computeProgress()
    return
  }
  observer = new IntersectionObserver(
    (entries) => {
      for (const entry of entries) {
        if (entry.isIntersecting) startListening()
        else stopListening()
      }
    },
    { threshold: 0 },
  )
  observer.observe(el)
})

onBeforeUnmount(() => {
  observer?.disconnect()
  stopListening()
})
</script>

<template>
  <section id="loop" ref="sectionEl" class="landing-section loop" aria-labelledby="loop-title">
    <header v-reveal class="landing-section__head">
      <p class="landing-section__eyebrow">CORE LOOP</p>
      <h2 id="loop-title" class="landing-section__title">
        <span class="loop__title-line">
          <span class="loop__title-step">布置 →</span>
          <span class="loop__title-step">互动 →</span>
        </span>
        <span class="loop__title-line">
          <span class="loop__title-step">拍照 →</span>
          <span class="loop__title-step">分享 →</span>
          <span class="loop__title-step">复用</span>
        </span>
      </h2>
      <p class="landing-section__desc">
        每一步的产物，都会成为下一步的素材；小鲸自己也会在这条循环里生活、写日记。
      </p>
    </header>

    <div class="loop__track">
      <span class="loop__line" aria-hidden="true">
        <i class="loop__line-fill" />
      </span>

      <ol class="loop__steps">
        <li
          v-for="(item, index) in steps"
          :key="item.step"
          class="loop__step"
          :class="{ 'is-passed': index <= activeIndex, 'is-current': index === activeIndex }"
        >
          <span class="loop__node" aria-hidden="true" />
          <div class="loop__card">
            <span class="loop__num">{{ item.step }}</span>
            <span class="loop__label">{{ item.label }}</span>
          </div>
        </li>
      </ol>
    </div>
  </section>
</template>

<style scoped>
/* 标题里的「动作 →」作为一个整体换行，避免窄屏时下一行以箭头开头 */
.loop__title-step {
  display: inline-block;
  white-space: nowrap;
}

/* 只在 390 档显式断成两行（2 + 3），避免最后只剩「复用」一个字独占一行 */
@media (max-width: 520px) {
  .loop__title-line {
    display: block;
  }
}

.loop__track {
  position: relative;
  padding-top: var(--pr-space-2);
}

/* 横向进度线：2px 实心，填充用 transform:scaleX，一格一格走 */
.loop__line {
  position: absolute;
  left: 12%;
  right: 12%;
  top: 13px;
  height: 2px;
  background: var(--pr-line);
  pointer-events: none;
}

.loop__line-fill {
  display: block;
  height: 100%;
  background: var(--pr-lamp);
  transform: scaleX(var(--loop-progress, 0));
  transform-origin: left center;
  transition: transform var(--pr-dur-fast) var(--pr-ease-step-2);
}

.loop__steps {
  position: relative;
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: var(--pr-space-3);
}

.loop__step {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: var(--pr-space-2);
  min-width: 0;
}

/* 节点方块：默认空心，经过后实心点亮；位于进度线上 */
.loop__node {
  width: 10px;
  height: 10px;
  border: 2px solid var(--pr-line-strong);
  background: var(--pr-bg-deep);
  box-sizing: border-box;
}

.loop__step.is-passed .loop__node {
  border-color: var(--pr-lamp-soft);
  background: var(--pr-lamp);
}

.loop__card {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: var(--pr-space-1);
  width: 100%;
  padding: var(--pr-space-4);
  border: 2px solid var(--pr-line);
  background: var(--pr-bg);
  text-align: center;
  transition:
    border-color var(--pr-dur-base) var(--pr-ease-step-2),
    box-shadow var(--pr-dur-base) var(--pr-ease-step-2);
}

.loop__step.is-passed .loop__card {
  border-color: var(--pr-line-strong);
}

.loop__num {
  font-family: var(--pr-font-display);
  font-size: 22px;
  color: var(--pr-coral);
  line-height: 1.2;
}

.loop__label {
  font-family: var(--pr-font-display);
  font-size: 15px;
  color: var(--pr-text);
}

/* 当前节点跳动一次（steps(3)），不循环 */
.loop__step.is-current .loop__node {
  animation: loop-node-jump 300ms var(--pr-ease-step-2) 1;
}

@keyframes loop-node-jump {
  0% {
    transform: translateY(0);
  }
  33% {
    transform: translateY(-4px);
  }
  66% {
    transform: translateY(1px);
  }
  100% {
    transform: translateY(0);
  }
}

@media (max-width: 900px) {
  .loop__steps {
    grid-template-columns: 1fr;
    gap: var(--pr-space-2);
  }

  /* 移动端：进度线改纵向，节点在卡片左侧 */
  .loop__line {
    left: 5px;
    right: auto;
    top: 19px;
    bottom: 19px;
    width: 2px;
    height: auto;
  }

  .loop__line-fill {
    transform: scaleY(var(--loop-progress, 0));
    transform-origin: top center;
  }

  .loop__step {
    flex-direction: row;
    align-items: flex-start;
    gap: var(--pr-space-3);
  }

  .loop__node {
    flex: none;
    margin-top: 14px;
  }

  .loop__card {
    flex: 1;
    flex-direction: row;
    align-items: center;
    justify-content: flex-start;
    gap: var(--pr-space-3);
    padding: var(--pr-space-3) var(--pr-space-4);
    text-align: left;
  }
}

@media (prefers-reduced-motion: reduce) {
  .loop__line-fill,
  .loop__card {
    transition: none !important;
  }

  .loop__step.is-current .loop__node {
    animation: none !important;
  }
}
</style>
