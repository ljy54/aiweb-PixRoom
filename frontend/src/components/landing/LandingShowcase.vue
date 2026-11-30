<script setup lang="ts">
import { computed, ref } from 'vue'
import { RouterLink, useRouter } from 'vue-router'
import { prefersReducedMotion, useFlipMorph } from '@/motion'
import LiveRoom from '@/components/landing/live/LiveRoom.vue'
import ComponentCard from '@/components/landing/live/ComponentCard.vue'
import ShootCard from '@/components/landing/live/ShootCard.vue'

/**
 * 社区精选三视图（计划 Task 10 / 设计稿 §7.2）：
 * - 同一组 3 个 <article> 在 list / card / pack 三种布局间切换，DOM 身份保持不变
 *   （data-flip-key + data-showcase-id），切换时用 useFlipMorph 做 320ms steps(5) 连续形变；
 * - 切换期间锁 350ms，快速连点忽略；reduced-motion 或 <640px 直接切换（不做 FLIP）；
 * - 视图按钮用 aria-pressed 像素分段控件，键盘 Tab + Enter/Space 可操作；
 * - 图片全部 loading="lazy"、decoding="async"，单张 ≤60KB（脚本压缩产物）。
 * 内容为真实公开内容的示例截图（官方房间/组件/瞬间），文案标注「社区精选 · 示例内容」。
 */
type ViewMode = 'list' | 'card' | 'pack'

type ShowcaseLive = 'room' | 'studio' | 'shot'

interface ShowcaseItem {
  id: string
  title: string
  author: string
  tag: string
  meta: string
  /** 卡片里的实时演示：房间 / 工坊 / 相机瞬间 */
  live: ShowcaseLive
}

const viewOptions: { value: ViewMode; label: string }[] = [
  { value: 'list', label: '列表' },
  { value: 'card', label: '卡片' },
  { value: 'pack', label: '叠放' },
]

const items: ShowcaseItem[] = [
  {
    id: 'window-room',
    title: '窗边的小屋',
    author: '像素小屋官方',
    tag: '房间',
    meta: '24×16 房间 · 小鲸在屋里',
    live: 'room',
  },
  {
    id: 'night-lamp',
    title: '暖光夜灯',
    author: '像素小屋官方',
    tag: '组件',
    meta: '16×16 组件 · 当场画出来',
    live: 'studio',
  },
  {
    id: 'moonlight',
    title: '今晚的月光',
    author: '像素小屋官方',
    tag: '瞬间',
    meta: '房间瞬间 · 相机刚拍下',
    live: 'shot',
  },
]

const router = useRouter()
const stageEl = ref<HTMLElement | null>(null)
const view = ref<ViewMode>('card')
const switching = ref(false)
const raisedId = ref<string | null>(null)
const { capture, play } = useFlipMorph(stageEl)

const currentViewLabel = computed(
  () => viewOptions.find((option) => option.value === view.value)?.label ?? '卡片',
)

function isCompactViewport(): boolean {
  if (typeof window === 'undefined' || typeof window.matchMedia !== 'function') return false
  return window.matchMedia('(max-width: 639px)').matches
}

/** 切换视图：可 FLIP 时记录旧 rect → 切布局 → 播放形变；期间锁 350ms */
async function switchView(next: ViewMode): Promise<void> {
  if (next === view.value || switching.value) return

  // reduced-motion 或小屏：直接切换，不排队 FLIP
  if (prefersReducedMotion() || isCompactViewport()) {
    view.value = next
    return
  }

  switching.value = true
  const startedAt = performance.now()
  capture()
  view.value = next
  // try/finally：即使 WAAPI/HMR 中途异常也一定释放切换锁，避免按钮永久 aria-disabled
  try {
    await play()
  } finally {
    const remaining = Math.max(0, 350 - (performance.now() - startedAt))
    window.setTimeout(() => {
      switching.value = false
    }, remaining)
  }
}

/** 整卡点击：pack 视图先「置顶」，已置顶才跳注册；list/card 直接跳注册 */
function onArticleClick(event: MouseEvent, item: ShowcaseItem): void {
  // 切换锁期间一律不响应：FLIP 飞行中的卡片可能被快速点击误命中
  if (switching.value) return
  const target = event.target
  if (target instanceof Element && target.closest('a, button')) return
  if (view.value === 'pack' && raisedId.value !== item.id) {
    event.preventDefault()
    raisedId.value = item.id
    return
  }
  void router.push('/register')
}
</script>

<template>
  <section id="showcase" class="landing-section showcase" aria-labelledby="showcase-title">
    <header v-reveal class="landing-section__head showcase__head">
      <div>
        <p class="landing-section__eyebrow">SHOWCASE</p>
        <h2 id="showcase-title" class="landing-section__title">一件小物，长成一间房</h2>
        <p class="landing-section__desc">
          别人布置的房间、画的组件、拍下的瞬间，都可以一键复用 —— 下面每一张卡都在动。
        </p>
      </div>

      <div class="showcase__views" role="group" aria-label="切换精选视图">
        <button
          v-for="option in viewOptions"
          :key="option.value"
          type="button"
          class="showcase__view-btn"
          :class="{ 'is-active': view === option.value }"
          :aria-pressed="view === option.value"
          :aria-disabled="switching ? 'true' : undefined"
          @click="switchView(option.value)"
        >
          {{ option.label }}
        </button>
      </div>
    </header>

    <p class="sr-only" role="status">当前视图：{{ currentViewLabel }}</p>

    <div
      ref="stageEl"
      v-reveal="80"
      class="showcase__stage"
      :class="['showcase__stage--' + view, { 'is-switching': switching }]"
    >
      <article
        v-for="(item, index) in items"
        :key="item.id"
        class="showcase-card"
        :data-flip-key="item.id"
        :data-showcase-id="item.id"
        :class="{ 'is-raised': raisedId === item.id }"
        :style="{
          '--card-index': index,
          zIndex: raisedId === item.id ? 30 : 20 - index,
        }"
        @click="onArticleClick($event, item)"
      >
        <div class="showcase-card__media">
          <LiveRoom
            v-if="item.live === 'room'"
            class="showcase-card__live"
            fill
            :bubble-lines="[]"
          />
          <ComponentCard v-else-if="item.live === 'studio'" class="showcase-card__live" />
          <ShootCard v-else class="showcase-card__live" :title="item.title" time="22:41" />
        </div>

        <div class="showcase-card__body">
          <div class="showcase-card__meta">
            <span class="showcase-card__tag">{{ item.tag }}</span>
            <span class="showcase-card__author">{{ item.author }}</span>
          </div>
          <h3 class="showcase-card__title">{{ item.title }}</h3>
          <p class="showcase-card__note">{{ item.meta }}</p>
          <RouterLink to="/register" class="showcase-card__action">登录后浏览 →</RouterLink>
        </div>
      </article>
    </div>

    <p v-reveal class="showcase__hint">
      示例内容来自社区公开帖子；登录后可在探索页打开完整房间、组件与瞬间。
    </p>
  </section>
</template>

<style scoped>
.showcase__head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: var(--pr-space-4);
  flex-wrap: wrap;
}

/* 像素分段控件：2px 硬边，选中项 lamp 底 */
.showcase__views {
  display: inline-flex;
  border: 2px solid var(--pr-line-strong);
  background: var(--pr-bg-deep);
}

.showcase__view-btn {
  padding: 7px 14px;
  border: none;
  border-right: 2px solid var(--pr-line);
  background: transparent;
  color: var(--pr-muted);
  font-family: var(--pr-font-display);
  font-size: 13px;
  cursor: pointer;
  transition:
    transform var(--pr-dur-fast) var(--pr-ease-step-2),
    background-color var(--pr-dur-fast) var(--pr-ease-step-2),
    color var(--pr-dur-fast) var(--pr-ease-step-2);
}

.showcase__view-btn:last-child {
  border-right: none;
}

.showcase__view-btn.is-active {
  background: var(--pr-lamp);
  color: var(--pr-bg-deep);
}

.showcase__view-btn[aria-disabled='true'] {
  cursor: progress;
}

@media (hover: hover) and (pointer: fine) {
  .showcase__view-btn:not(.is-active):hover {
    color: var(--pr-text);
    transform: translateY(calc(-1 * var(--pr-motion-lift)));
  }
}

/* ---------- 三视图共用卡片 ---------- */
.showcase__stage {
  position: relative;
}

/*
 * 切换锁期间（350ms）：stage 内不接收指针 + 裁剪飞出 stage 的卡片，
 * 避免 FLIP 飞行中的卡片挡住 header 的三视图按钮或被快速误点（曾误触 router.push('/register')）。
 * 锁释放后恢复 overflow，避免影响 hover 阴影与 pack 扇形展开。
 */
.showcase__stage.is-switching {
  pointer-events: none;
  overflow: clip;
}

.showcase-card {
  position: relative;
  display: flex;
  flex-direction: column;
  min-width: 0;
  border: 2px solid var(--pr-line);
  background: var(--pr-surface);
  box-shadow: var(--pr-shadow-pixel);
  cursor: pointer;
  transition:
    transform var(--pr-dur-fast) var(--pr-ease-step-2),
    box-shadow var(--pr-dur-fast) var(--pr-ease-step-2),
    border-color var(--pr-transition);
}

/* 媒体区改成实时卡的容器：固定比例 + 绝对定位，卡片布局完全不变 */
.showcase-card__media {
  position: relative;
  overflow: hidden;
  aspect-ratio: 16 / 10;
  border-bottom: 2px solid var(--pr-line);
  background: var(--pr-bg-deep);
}

.showcase-card__live {
  position: absolute;
  inset: 0;
}

.showcase-card__body {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-1);
  padding: var(--pr-space-3) var(--pr-space-4);
}

.showcase-card__meta {
  display: flex;
  align-items: center;
  gap: var(--pr-space-2);
  font-size: 12px;
}

.showcase-card__tag {
  padding: 1px 6px;
  border: 1px solid var(--pr-line-strong);
  background: var(--pr-bg-deep);
  color: var(--pr-mint);
  font-family: var(--pr-font-display);
}

.showcase-card__author {
  color: var(--pr-muted-2);
}

.showcase-card__title {
  position: relative;
  align-self: flex-start;
  font-size: 16px;
}

.showcase-card__title::after {
  content: '';
  position: absolute;
  left: 0;
  right: 0;
  bottom: -2px;
  height: 2px;
  background: var(--pr-lamp);
  transform: scaleX(0);
  transform-origin: left center;
  transition: transform var(--pr-dur-fast) var(--pr-ease-step-2);
}

.showcase-card__note {
  color: var(--pr-muted-2);
  font-size: 12px;
}

.showcase-card__action {
  margin-top: var(--pr-space-2);
  align-self: flex-start;
  font-family: var(--pr-font-display);
  font-size: 13px;
  color: var(--pr-mint);
}

/* ---------- list：左图右文横条 ---------- */
.showcase__stage--list {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-3);
}

.showcase__stage--list .showcase-card {
  flex-direction: row;
  align-items: stretch;
}

.showcase__stage--list .showcase-card__media {
  flex: none;
  width: 200px;
  aspect-ratio: auto;
  border-bottom: none;
  border-right: 2px solid var(--pr-line);
}

.showcase__stage--list .showcase-card__body {
  flex: 1;
  justify-content: center;
  padding: var(--pr-space-3) var(--pr-space-5);
}

/* ---------- card：三列卡片 ---------- */
.showcase__stage--card {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: var(--pr-space-4);
}

/* ---------- pack：三张叠放 ---------- */
.showcase__stage--pack {
  height: 470px;
}

/*
 * 叠放基线不用 transform 承担位移/旋转，而用布局 top + 独立变换属性 translate/rotate：
 * 这样 FLIP 的 WAAPI transform 动画结束时不会与 CSS transform 抢值（避免形变末尾跳一下）。
 */
.showcase__stage--pack .showcase-card {
  position: absolute;
  top: calc(12px - var(--card-index) * 10px);
  inset-inline: 0;
  width: min(420px, 100%);
  margin-inline: auto;
  translate: calc(var(--card-index) * 10px) 0;
  rotate: calc(var(--card-index) * 1.5deg);
  transition:
    translate var(--pr-dur-slow) var(--pr-ease-step-2),
    rotate var(--pr-dur-slow) var(--pr-ease-step-2),
    box-shadow var(--pr-dur-fast) var(--pr-ease-step-2),
    border-color var(--pr-transition);
}

.showcase__stage--pack .showcase-card.is-raised {
  translate: 0 0;
  rotate: 0deg;
}

/* hover/focus 在 pack 里展开成扇形（只动 translate/rotate） */
@media (hover: hover) and (pointer: fine) {
  .showcase__stage--pack:hover .showcase-card:not(.is-raised),
  .showcase__stage--pack:focus-within .showcase-card:not(.is-raised) {
    translate: calc(var(--card-index) * 30px) calc(var(--card-index) * -5px);
    rotate: calc(var(--card-index) * 3deg);
  }
}

/* ---------- 悬停反馈（仅真 hover 设备） ---------- */
@media (hover: hover) and (pointer: fine) {
  .showcase__stage--list .showcase-card:hover,
  .showcase__stage--card .showcase-card:hover {
    transform: translate(calc(-1 * var(--pr-motion-lift)), calc(-1 * var(--pr-motion-lift)));
    border-color: var(--pr-line-strong);
    box-shadow: 6px 6px 0 rgba(0, 0, 0, 0.36);
  }

  .showcase-card:hover .showcase-card__title::after,
  .showcase-card:focus-within .showcase-card__title::after {
    transform: scaleX(1);
  }
}

.showcase__hint {
  margin-top: var(--pr-space-4);
  color: var(--pr-muted-2);
  font-size: 13px;
}

@media (max-width: 900px) {
  .showcase__stage--card {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 639px) {
  /* 小屏直接切换视图：单列布局，pack 改为顺序列表（不做叠放形变） */
  .showcase__stage--card {
    grid-template-columns: 1fr;
  }

  .showcase__stage--list .showcase-card {
    flex-direction: column;
  }

  .showcase__stage--list .showcase-card__media {
    width: auto;
    border-right: none;
    border-bottom: 2px solid var(--pr-line);
  }

  .showcase__stage--pack {
    height: auto;
    display: flex;
    flex-direction: column;
    gap: var(--pr-space-3);
  }

  .showcase__stage--pack .showcase-card {
    position: static;
    width: auto;
    top: auto;
    translate: none;
    rotate: none;
  }

  .showcase__stage--pack:hover .showcase-card:not(.is-raised),
  .showcase__stage--pack:focus-within .showcase-card:not(.is-raised) {
    translate: none;
    rotate: none;
  }
}

/* 减少动效：只保留静态布局偏移，悬停/图片缩放等位移全部取消；FLIP 由 JS 直接跳过 */
@media (prefers-reduced-motion: reduce) {
  .showcase-card,
  .showcase__view-btn,
  .showcase-card__title::after {
    transition: none !important;
  }

  .showcase__view-btn {
    transform: none !important;
  }

  .showcase__stage--list .showcase-card:hover,
  .showcase__stage--card .showcase-card:hover {
    transform: none !important;
  }

  /* pack 的静态叠放偏移保留（translate/rotate 不是动画），只取消 hover 展开 */
  .showcase__stage--pack:hover .showcase-card:not(.is-raised),
  .showcase__stage--pack:focus-within .showcase-card:not(.is-raised) {
    translate: calc(var(--card-index) * 10px) 0 !important;
    rotate: calc(var(--card-index) * 1.5deg) !important;
  }
}
</style>
