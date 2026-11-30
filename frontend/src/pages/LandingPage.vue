<script setup lang="ts">
import { onBeforeUnmount, onMounted } from 'vue'
import LandingNav from '@/components/landing/LandingNav.vue'
import LandingHero from '@/components/landing/LandingHero.vue'
import LandingIntro from '@/components/landing/LandingIntro.vue'
import LandingFeatures from '@/components/landing/LandingFeatures.vue'
import LandingShowcase from '@/components/landing/LandingShowcase.vue'
import LandingLoop from '@/components/landing/LandingLoop.vue'
import LandingCta from '@/components/landing/LandingCta.vue'
import { markMotionSettled } from '@/motion'

/**
 * 首页（设计稿 §7 / 计划 Task 11）：
 * 组合 components/landing/* 的纯展示区块，锚点 #features / #demo / #showcase / #loop。
 * 首屏与 #demo 区都是实时画面（CSS + 精灵表），不含视频与旧截图。
 * 首屏编排 ≤700ms，结束后补一次 settle 打标（App.vue 已有 260ms 兜底，这里保证首页编排完成）。
 * 页面根保留原有深色 + 极淡暖光背景，不新增渐变/模糊。
 */
const sections = [
  { id: 'demo', label: '实时演示' },
  { id: 'features', label: '玩法' },
  { id: 'showcase', label: '社区精选' },
  { id: 'loop', label: '创作循环' },
]

let settleTimer: ReturnType<typeof setTimeout> | undefined

onMounted(() => {
  // 首屏编排（hero 入场 700ms 内）结束后再打 settle 标记，供截图/验收等待
  settleTimer = setTimeout(() => {
    settleTimer = undefined
    markMotionSettled()
  }, 700)
})

onBeforeUnmount(() => {
  if (settleTimer !== undefined) clearTimeout(settleTimer)
})
</script>

<template>
  <div class="landing">
    <LandingNav :sections="sections" />

    <main>
      <LandingHero />
      <LandingIntro />
      <LandingFeatures />
      <LandingShowcase />
      <LandingLoop />
      <LandingCta />
    </main>
  </div>
</template>

<style scoped>
.landing {
  min-height: 100vh;
  background:
    radial-gradient(
      1200px 600px at 80% -10%,
      color-mix(in srgb, var(--pr-lamp) 8%, transparent),
      transparent 60%
    ),
    var(--pr-bg-deep);
}

/* 所有叙事区块共用：居中宽度、上下留白、2px 硬分隔线、锚点避让吸顶导航 */
.landing :deep(section[id]) {
  max-width: 1240px;
  margin: 0 auto;
  padding: var(--pr-space-7) var(--pr-space-6);
  border-top: 2px solid var(--pr-line);
  scroll-margin-top: 80px;
}

/* 区块标题排版：eyebrow / 标题 / 说明 */
.landing :deep(.landing-section__head) {
  margin-bottom: var(--pr-space-5);
}

.landing :deep(.landing-section__eyebrow) {
  font-family: var(--pr-font-display);
  font-size: 12px;
  color: var(--pr-mint);
  letter-spacing: 0.24em;
}

.landing :deep(.landing-section__title) {
  margin-top: var(--pr-space-3);
  font-size: clamp(24px, 2.6vw, 34px);
}

.landing :deep(.landing-section__desc) {
  margin-top: var(--pr-space-2);
  color: var(--pr-muted);
  font-size: 14px;
}

@media (max-width: 520px) {
  .landing :deep(section[id]) {
    padding-left: var(--pr-space-4);
    padding-right: var(--pr-space-4);
  }
}
</style>
