<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref } from 'vue'
import DemoReel from '@/components/landing/live/DemoReel.vue'
import { prefersReducedMotion } from '@/motion'

/**
 * 实时演示 + 数据（替代原来的介绍视频）：
 * - 左：CRT 外框里的 DemoReel，四块屏（房间/对话/工坊/社区）自动轮播，可点页签；
 * - 右：三个数据 3 / 24×16 / 7，入视口时数字滚动 600ms steps(12)；
 *   复合值 24×16 直接揭示；reduced-motion 直接显示终值。
 * 数字都对得上当前实现：三处世界场景、24×16 房间网格、七种天气。
 */
interface IntroStat {
  key: string
  label: string
  target?: number
  display?: string
}

const stats: IntroStat[] = [
  { key: 'worlds', target: 3, label: '可切换的世界场景' },
  { key: 'grid', display: '24×16', label: '可编辑房间网格' },
  { key: 'weathers', target: 7, label: '种天气与时段' },
]

const sectionEl = ref<HTMLElement | null>(null)
const powered = ref(false)
const values = ref<Record<string, number>>({ worlds: 0, weathers: 0 })

let observer: IntersectionObserver | undefined
let rafId = 0

function setFinalValues(): void {
  const next: Record<string, number> = {}
  for (const stat of stats) {
    if (stat.target !== undefined) next[stat.key] = stat.target
  }
  values.value = next
}

/** 数字滚动：rAF 600ms，按 12 档量化（steps(12) 的手写版） */
function runCounters(): void {
  const start = performance.now()
  const duration = 600
  const step = (now: number): void => {
    const progress = Math.min(1, (now - start) / duration)
    const frame = Math.floor(progress * 12) / 12
    const next: Record<string, number> = {}
    for (const stat of stats) {
      if (stat.target !== undefined) next[stat.key] = Math.round(stat.target * frame)
    }
    values.value = next
    if (progress < 1) {
      rafId = requestAnimationFrame(step)
    } else {
      setFinalValues()
    }
  }
  rafId = requestAnimationFrame(step)
}

function statText(stat: IntroStat): string {
  if (stat.display !== undefined) return stat.display
  if (stat.target === undefined) return ''
  const current = values.value[stat.key]
  return String(current === undefined ? stat.target : current)
}

/** 进入视口：卷轴通电 + 数字滚动；只触发一次 */
function onEnterView(): void {
  if (powered.value) return
  powered.value = true
  if (prefersReducedMotion()) {
    setFinalValues()
    return
  }
  runCounters()
}

onMounted(() => {
  const prefersReduced = prefersReducedMotion()
  const el = sectionEl.value
  if (prefersReduced || typeof IntersectionObserver === 'undefined' || !el) {
    onEnterView()
    return
  }
  observer = new IntersectionObserver(
    (entries) => {
      for (const entry of entries) {
        if (entry.isIntersecting) {
          onEnterView()
          observer?.disconnect()
        }
      }
    },
    { threshold: 0.15 },
  )
  observer.observe(el)
})

onBeforeUnmount(() => {
  observer?.disconnect()
  cancelAnimationFrame(rafId)
})
</script>

<template>
  <section id="demo" ref="sectionEl" class="landing-section intro" aria-labelledby="intro-title">
    <header v-reveal class="landing-section__head">
      <p class="landing-section__eyebrow">LIVE DEMO</p>
      <h2 id="intro-title" class="landing-section__title">四块屏，讲完整个循环</h2>
      <p class="landing-section__desc">
        房间、对话、工坊、社区 —— 四块屏自动轮播，都是实时渲染的画面，不是录屏，也没有视频文件。
      </p>
    </header>

    <div class="intro__grid">
      <div v-reveal class="intro__crt">
        <DemoReel />
      </div>

      <div v-reveal="120" class="intro__side">
        <h3 class="intro__side-title">不只是房间编辑器</h3>
        <p class="intro__side-text">
          房间是舞台，宠物是关系：它会自己生活、记得你说过的话；工坊是内容来源，相机与社区把创作变成可以复用的东西。
        </p>

        <dl class="intro__stats">
          <div v-for="stat in stats" :key="stat.key" class="intro__stat">
            <dt class="intro__stat-value">{{ statText(stat) }}</dt>
            <dd class="intro__stat-label">{{ stat.label }}</dd>
          </div>
        </dl>

        <p class="intro__hint">想看哪一块就点页签；指针停在屏上会暂停轮播。</p>
      </div>
    </div>
  </section>
</template>

<style scoped>
.intro__grid {
  display: grid;
  /* 右侧数据卡在字号上调后需要更多宽度，否则「可编辑房间网格」会被挤成两行 */
  grid-template-columns: minmax(0, 1.3fr) minmax(0, 0.7fr);
  gap: var(--pr-space-5);
  align-items: start;
}

.intro__crt {
  min-width: 0;
}

.intro__side {
  padding: var(--pr-space-4);
  border: 2px solid var(--pr-line);
  background: var(--pr-surface);
  box-shadow: var(--pr-shadow-pixel);
}

.intro__side-title {
  color: var(--pr-lamp);
}

.intro__side-text {
  margin-top: var(--pr-space-2);
  color: var(--pr-muted);
  font-size: 14px;
  line-height: 1.7;
}

.intro__stats {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: var(--pr-space-2);
  margin-top: var(--pr-space-4);
}

.intro__stat {
  padding: 6px 4px;
  border: 1px solid var(--pr-line);
  background: var(--pr-bg-deep);
  text-align: center;
}

.intro__stat-value {
  font-family: var(--pr-font-display);
  font-size: 18px;
  line-height: 1.3;
  color: var(--pr-mint);
  font-variant-numeric: tabular-nums;
}

.intro__stat-label {
  font-size: 12px;
  color: var(--pr-muted-2);
}

.intro__hint {
  margin-top: var(--pr-space-3);
  padding-top: var(--pr-space-2);
  border-top: 1px dashed var(--pr-line-strong);
  color: var(--pr-muted-2);
  font-size: 12px;
}

@media (max-width: 900px) {
  .intro__grid {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 520px) {
  .intro__stats {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }

  .intro__stat-value {
    font-size: 16px;
  }
}
</style>
