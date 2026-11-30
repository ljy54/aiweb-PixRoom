<script setup lang="ts">
/**
 * 演示卷 · ④ 社区屏（纯展示，无 props、无可聚焦元素）
 *
 * 对应真实「探索页」：模板卡片墙 + 顶部页签 + 一键使用。
 * 一个 4.8s 循环：高亮框在 4 张卡片之间轮转 → 停在「像素壁炉模板」→
 * 出现「使用模板」按钮并被按下 → 心形计数 12→13（+1 飘起）→ 顶部 banner「已加入你的库存」。
 *
 * 动效全部 CSS：高亮用 border-color/box-shadow 的 steps() 跳变，位移用 steps()，
 * 透明度用 --pr-ease-out；reduced-motion 时停在终态（壁炉已高亮、已使用、已加入库存）。
 */
interface CommunityCard {
  id: string
  title: string
  img: string
  meta: string
  likes: number
  colors: string[]
}

const cards: CommunityCard[] = [
  {
    id: 'lamp',
    title: '像素吊灯模板',
    img: '/workshop/吊灯.png',
    meta: '16×16 · 灯具',
    likes: 8,
    colors: ['#f2c14e', '#f6d98a', '#b8863a', '#4a382c', '#232c3d'],
  },
  {
    id: 'fire',
    title: '像素壁炉模板',
    img: '/workshop/壁炉.png',
    meta: '16×16 · 家具',
    likes: 12,
    colors: ['#f2836b', '#f2c14e', '#7a5c40', '#4a382c', '#232c3d'],
  },
  {
    id: 'record',
    title: '像素唱片机模板',
    img: '/workshop/唱片机.png',
    meta: '16×16 · 摆件',
    likes: 21,
    colors: ['#7aa7ff', '#a7afbf', '#f6d98a', '#3a4152', '#232c3d'],
  },
  {
    id: 'bed',
    title: '像素宠物床模板',
    img: '/workshop/宠物床.png',
    meta: '16×16 · 家具',
    likes: 15,
    colors: ['#8fd3c7', '#f6d98a', '#7a5c40', '#4a382c', '#232c3d'],
  },
]

/** 循环结束时被「使用」的那张卡 */
const targetIndex = 1
</script>

<template>
  <div class="demo-screen community">
    <div class="community__head">
      <div class="community__head-left">
        <span class="community__title">探索页</span>
        <div class="community__tabs">
          <span class="community__tab">房间</span>
          <span class="community__tab is-active">组件</span>
          <span class="community__tab">模板</span>
        </div>
      </div>
      <span class="community__total">128 个模板</span>
    </div>

    <div class="community__banner-slot">
      <span class="community__banner">
        <i aria-hidden="true" />
        已加入你的库存
      </span>
    </div>

    <div class="community__grid">
      <article
        v-for="(card, index) in cards"
        :key="card.id"
        class="community__card"
        :class="['community__card--' + index, { 'is-target': index === targetIndex }]"
      >
        <div class="community__media pixel-dots">
          <img class="community__img pixelated" :src="card.img" alt="" />
          <span class="community__tag">官方</span>
        </div>

        <div class="community__body">
          <span class="community__name">{{ card.title }}</span>
          <span class="community__meta">{{ card.meta }}</span>

          <span class="community__colors">
            <i
              v-for="color in card.colors"
              :key="color"
              :style="{ background: color }"
              aria-hidden="true"
            />
          </span>

          <div class="community__foot">
            <span class="community__likes">
              <svg class="community__heart" viewBox="0 0 7 6" aria-hidden="true">
                <rect x="1" y="0" width="2" height="1" />
                <rect x="4" y="0" width="2" height="1" />
                <rect x="0" y="1" width="7" height="2" />
                <rect x="1" y="3" width="5" height="1" />
                <rect x="2" y="4" width="3" height="1" />
                <rect x="3" y="5" width="1" height="1" />
              </svg>
              <template v-if="index === targetIndex">
                <span class="community__count-stack">
                  <span class="community__count community__count--before">{{ card.likes }}</span>
                  <span class="community__count community__count--after">{{ card.likes + 1 }}</span>
                </span>
                <span class="community__plus">+1</span>
              </template>
              <span v-else class="community__count">{{ card.likes }}</span>
            </span>

            <span v-if="index === targetIndex" class="community__action">
              <span class="community__btn community__btn--use">使用模板</span>
              <span class="community__btn community__btn--done">已加入</span>
            </span>
            <span v-else class="community__btn community__btn--idle">使用模板</span>
          </div>
        </div>
      </article>
    </div>
  </div>
</template>

<style scoped>
.demo-screen {
  position: relative;
  display: flex;
  width: 100%;
  height: 100%;
  flex-direction: column;
  overflow: hidden;
  isolation: isolate;
  container-type: inline-size;
  background: var(--pr-bg-deep);
  color: var(--pr-text);
  font-family: var(--pr-font-body);
  font-size: 13px;
  line-height: 1.45;
  --cycle: 4800ms;
  --screen-fs: clamp(11px, 1.75cqw, 13px);
  --screen-fs-sm: clamp(11px, 1.55cqw, 12px);
  --screen-fs-lg: clamp(12px, 1.9cqw, 13px);
}

/* ---------- 顶部：标题 + 分段页签 ---------- */
.community__head {
  display: flex;
  flex: none;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: clamp(8px, 1.9cqw, 14px) clamp(8px, 1.9cqw, 14px) 0;
}

.community__head-left {
  display: flex;
  align-items: center;
  gap: 10px;
}

.community__title {
  font-family: var(--pr-font-display);
  font-size: var(--screen-fs-lg);
}

.community__tabs {
  display: inline-flex;
  border: 2px solid var(--pr-line-strong);
  background: var(--pr-bg-deep);
}

.community__tab {
  padding: 1px 8px;
  border-right: 2px solid var(--pr-line);
  color: var(--pr-muted);
  font-family: var(--pr-font-display);
  font-size: var(--screen-fs-sm);
}

.community__tab:last-child {
  border-right: none;
}

.community__tab.is-active {
  background: var(--pr-lamp);
  color: var(--pr-bg-deep);
}

.community__total {
  color: var(--pr-muted-2);
  font-size: var(--screen-fs-sm);
}

/* ---------- 顶部 banner（位置常驻，靠 transform 滑入，不挤动卡片墙） ---------- */
.community__banner-slot {
  display: flex;
  flex: none;
  height: clamp(26px, 4.4cqw, 30px);
  align-items: center;
  justify-content: center;
  margin: 4px 0 2px;
  overflow: hidden;
}

.community__banner {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 3px 12px;
  border: 2px solid color-mix(in srgb, var(--pr-mint) 55%, var(--pr-line));
  border-radius: var(--pr-radius);
  background: color-mix(in srgb, var(--pr-mint) 14%, var(--pr-surface));
  color: var(--pr-mint);
  font-family: var(--pr-font-display);
  font-size: var(--screen-fs-sm);
  animation: community-banner var(--cycle) steps(2, end) infinite;
}

.community__banner i {
  width: 6px;
  height: 6px;
  background: var(--pr-mint);
}

/* ---------- 卡片墙 ---------- */
.community__grid {
  display: grid;
  flex: 1;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: clamp(6px, 1.4cqw, 10px);
  min-height: 0;
  padding: 0 clamp(8px, 1.9cqw, 14px) clamp(8px, 1.9cqw, 14px);
}

.community__card {
  display: flex;
  min-width: 0;
  flex-direction: column;
  overflow: hidden;
  border: 2px solid var(--pr-line);
  border-radius: var(--pr-radius);
  background: var(--pr-surface);
  box-shadow: var(--pr-shadow-pixel);
  animation-duration: var(--cycle);
  animation-timing-function: steps(1, end);
  animation-iteration-count: infinite;
}

/* 高亮框轮转：0→1→2→3，最后停在 1 号（壁炉） */
.community__card--0 {
  animation-name: community-focus-0;
}

.community__card--1 {
  animation-name: community-focus-1;
}

.community__card--2 {
  animation-name: community-focus-2;
}

.community__card--3 {
  animation-name: community-focus-3;
}

/* 终态：壁炉卡保持高亮（reduced-motion 时动画关掉，直接看到它） */
.community__card.is-target {
  border-color: var(--pr-lamp);
  box-shadow:
    0 0 0 2px color-mix(in srgb, var(--pr-lamp) 28%, transparent),
    var(--pr-shadow-pixel);
  transform: translateY(-2px);
}

.community__media {
  position: relative;
  display: grid;
  flex: 1;
  min-height: 0;
  place-items: center;
  border-bottom: 2px solid var(--pr-line);
  background-color: var(--pr-bg-deep);
}

.community__img {
  width: clamp(60px, 13.7cqw, 96px);
  height: clamp(60px, 13.7cqw, 96px);
  object-fit: contain;
  filter: drop-shadow(0 4px 0 rgba(0, 0, 0, 0.35));
}

.community__tag {
  position: absolute;
  top: 5px;
  left: 5px;
  padding: 0 5px;
  border: 1px solid var(--pr-line-strong);
  background: var(--pr-bg-deep);
  color: var(--pr-mint);
  font-family: var(--pr-font-display);
  font-size: var(--screen-fs-sm);
}

.community__body {
  display: flex;
  flex: none;
  flex-direction: column;
  gap: 3px;
  padding: 7px;
}

.community__name {
  overflow: hidden;
  font-family: var(--pr-font-display);
  font-size: var(--screen-fs);
  text-overflow: ellipsis;
  white-space: nowrap;
}

.community__meta {
  color: var(--pr-muted-2);
  font-size: var(--screen-fs-sm);
}

.community__colors {
  display: flex;
  gap: 3px;
  margin-top: 1px;
}

.community__colors i {
  width: 8px;
  height: 8px;
}

.community__foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
  margin-top: 4px;
}

.community__likes {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  color: var(--pr-muted);
  font-size: var(--screen-fs-sm);
  font-variant-numeric: tabular-nums;
}

.community__heart {
  display: block;
  width: 14px;
  height: 12px;
  flex: none;
  fill: var(--pr-coral);
  shape-rendering: crispEdges;
}

/* 计数 12 → 13：两个数字叠在同一格里，切换时 layout 不抖 */
.community__count-stack {
  display: inline-grid;
}

.community__count {
  display: inline-block;
}

.community__count--before,
.community__count--after {
  grid-area: 1 / 1;
}

.community__count--before {
  opacity: 0;
  animation: community-count-before var(--cycle) steps(1, end) infinite;
}

.community__count--after {
  animation: community-count-after var(--cycle) steps(1, end) infinite;
}

.community__plus {
  color: var(--pr-mint);
  font-size: var(--screen-fs-sm);
  opacity: 0;
  animation: community-plus var(--cycle) steps(2, end) infinite;
}

/* ---------- 「使用模板」按钮 ---------- */
.community__action {
  display: grid;
  flex: none;
  animation: community-action var(--cycle) steps(2, end) infinite;
}

.community__btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  padding: 3px 8px;
  border: 2px solid var(--pr-line-strong);
  border-radius: var(--pr-radius);
  background: var(--pr-bg-deep);
  color: var(--pr-muted);
  font-family: var(--pr-font-display);
  font-size: var(--screen-fs-sm);
  white-space: nowrap;
}

.community__btn--idle {
  flex: none;
}

.community__btn--use,
.community__btn--done {
  grid-area: 1 / 1;
}

/* 按下前淡入的「使用模板」：56% 按下变灯色，59% 收起 */
.community__btn--use {
  opacity: 0;
  animation: community-use var(--cycle) steps(2, end) infinite;
}

/* 终态按钮：已加入 */
.community__btn--done {
  border-color: color-mix(in srgb, var(--pr-mint) 60%, var(--pr-line));
  background: color-mix(in srgb, var(--pr-mint) 14%, var(--pr-bg-deep));
  color: var(--pr-mint);
  animation: community-done var(--cycle) steps(2, end) infinite;
}

/* ---------- 关键帧：高亮框轮转，最后停在 1 号卡 ---------- */
@keyframes community-focus-0 {
  0%,
  2% {
    border-color: var(--pr-line);
    box-shadow: var(--pr-shadow-pixel);
    transform: none;
  }
  3%,
  12% {
    border-color: var(--pr-lamp);
    box-shadow:
      0 0 0 2px color-mix(in srgb, var(--pr-lamp) 28%, transparent),
      var(--pr-shadow-pixel);
    transform: translateY(-2px);
  }
  13%,
  100% {
    border-color: var(--pr-line);
    box-shadow: var(--pr-shadow-pixel);
    transform: none;
  }
}

@keyframes community-focus-1 {
  0%,
  12% {
    border-color: var(--pr-line);
    box-shadow: var(--pr-shadow-pixel);
    transform: none;
  }
  13%,
  23% {
    border-color: var(--pr-lamp);
    box-shadow:
      0 0 0 2px color-mix(in srgb, var(--pr-lamp) 28%, transparent),
      var(--pr-shadow-pixel);
    transform: translateY(-2px);
  }
  24%,
  52% {
    border-color: var(--pr-line);
    box-shadow: var(--pr-shadow-pixel);
    transform: none;
  }
  53%,
  100% {
    border-color: var(--pr-lamp);
    box-shadow:
      0 0 0 2px color-mix(in srgb, var(--pr-lamp) 28%, transparent),
      var(--pr-shadow-pixel);
    transform: translateY(-2px);
  }
}

@keyframes community-focus-2 {
  0%,
  23% {
    border-color: var(--pr-line);
    box-shadow: var(--pr-shadow-pixel);
    transform: none;
  }
  24%,
  34% {
    border-color: var(--pr-lamp);
    box-shadow:
      0 0 0 2px color-mix(in srgb, var(--pr-lamp) 28%, transparent),
      var(--pr-shadow-pixel);
    transform: translateY(-2px);
  }
  35%,
  100% {
    border-color: var(--pr-line);
    box-shadow: var(--pr-shadow-pixel);
    transform: none;
  }
}

@keyframes community-focus-3 {
  0%,
  34% {
    border-color: var(--pr-line);
    box-shadow: var(--pr-shadow-pixel);
    transform: none;
  }
  35%,
  45% {
    border-color: var(--pr-lamp);
    box-shadow:
      0 0 0 2px color-mix(in srgb, var(--pr-lamp) 28%, transparent),
      var(--pr-shadow-pixel);
    transform: translateY(-2px);
  }
  46%,
  100% {
    border-color: var(--pr-line);
    box-shadow: var(--pr-shadow-pixel);
    transform: none;
  }
}

@keyframes community-action {
  0%,
  48% {
    opacity: 0;
    transform: translateY(6px);
  }
  50%,
  100% {
    opacity: 1;
    transform: none;
  }
}

@keyframes community-use {
  0%,
  49% {
    opacity: 0;
    transform: none;
  }
  51%,
  55% {
    opacity: 1;
    transform: none;
  }
  56%,
  58% {
    opacity: 1;
    border-color: var(--pr-lamp);
    background: var(--pr-lamp);
    color: var(--pr-bg-deep);
    transform: translateY(2px);
  }
  59%,
  100% {
    opacity: 0;
    border-color: var(--pr-lamp);
    background: var(--pr-lamp);
    color: var(--pr-bg-deep);
    transform: translateY(2px);
  }
}

@keyframes community-done {
  0%,
  58% {
    opacity: 0;
    transform: scale(0.86);
  }
  61%,
  100% {
    opacity: 1;
    transform: scale(1);
  }
}

@keyframes community-count-before {
  0%,
  63% {
    opacity: 1;
  }
  64%,
  100% {
    opacity: 0;
  }
}

@keyframes community-count-after {
  0%,
  63% {
    opacity: 0;
  }
  64%,
  100% {
    opacity: 1;
  }
}

@keyframes community-plus {
  0%,
  63% {
    opacity: 0;
    transform: translateY(0);
  }
  65% {
    opacity: 1;
    transform: translateY(0);
  }
  74%,
  100% {
    opacity: 0;
    transform: translateY(-10px);
  }
}

@keyframes community-banner {
  0%,
  69% {
    opacity: 0;
    transform: translateY(-100%);
  }
  72%,
  100% {
    opacity: 1;
    transform: none;
  }
}

/* 减少动效：停在「壁炉模板已加入库存」的终态 */
@media (prefers-reduced-motion: reduce) {
  .community__card,
  .community__action,
  .community__btn--use,
  .community__btn--done,
  .community__count--before,
  .community__count--after,
  .community__plus,
  .community__banner {
    animation: none !important;
  }

  .community__count--before,
  .community__plus,
  .community__btn--use {
    opacity: 0;
  }

  .community__count--after,
  .community__banner,
  .community__btn--done {
    opacity: 1;
  }
}
</style>
