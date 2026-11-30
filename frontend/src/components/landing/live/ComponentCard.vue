<script setup lang="ts">
/**
 * 组件预览卡（社区精选「暖光夜灯」用）：
 * - 画面就是真实素材 /workshop/吊灯.png（32×32 原始像素画，304 字节）放大展示；
 * - 调色板按格轮播选中态，光标在画布上跳格，右下角「已发布」周期性弹出；
 * - 尺寸全部用容器查询单位（cqw），卡片 200px 或 400px 宽都等比缩放。
 */
const swatches: readonly string[] = [
  '#10131a',
  '#2c3444',
  '#3a4152',
  '#f2c14e',
  '#f6d98a',
  '#d9853f',
  '#8a5a2b',
  '#8fd3c7',
  '#7aa7ff',
  '#f2836b',
  '#a7afbf',
  '#f4f1e8',
]
</script>

<template>
  <div class="component-card" aria-hidden="true">
    <span class="component-card__checker" />
    <span class="component-card__tag">官方组件</span>

    <div class="component-card__stage">
      <img class="component-card__art pixelated" src="/workshop/吊灯.png" alt="" />
      <span class="component-card__cursor" />
    </div>

    <div class="component-card__meta">
      <p class="component-card__name">暖光夜灯</p>
      <p class="component-card__sub">16×16 · 家具 · 5 色</p>
      <div class="component-card__palette">
        <i
          v-for="(color, index) in swatches"
          :key="index"
          :style="{ background: color, '--i': index }"
        />
      </div>
    </div>

    <span class="component-card__badge">已发布到探索页</span>
  </div>
</template>

<style scoped>
.component-card {
  position: relative;
  display: flex;
  flex-direction: column;
  height: 100%;
  width: 100%;
  overflow: hidden;
  container-type: inline-size;
  padding: 4.6cqw 5cqw 4cqw;
  gap: 2.4cqw;
  background: var(--pr-bg-deep);
}

/* 画布棋盘格：两个 45° 硬边渐变叠出来的像素底 */
.component-card__checker {
  position: absolute;
  inset: 0;
  background-image:
    linear-gradient(
      45deg,
      color-mix(in srgb, var(--pr-line) 34%, transparent) 25%,
      transparent 25%
    ),
    linear-gradient(
      -45deg,
      color-mix(in srgb, var(--pr-line) 34%, transparent) 25%,
      transparent 25%
    ),
    linear-gradient(
      45deg,
      transparent 75%,
      color-mix(in srgb, var(--pr-line) 34%, transparent) 75%
    ),
    linear-gradient(
      -45deg,
      transparent 75%,
      color-mix(in srgb, var(--pr-line) 34%, transparent) 75%
    );
  background-size: 5cqw 5cqw;
  background-position:
    0 0,
    0 2.5cqw,
    2.5cqw -2.5cqw,
    -2.5cqw 0;
  opacity: 0.5;
  pointer-events: none;
}

.component-card__tag {
  position: relative;
  align-self: flex-start;
  padding: 0.6cqw 2cqw;
  border: 1px solid var(--pr-line-strong);
  background: color-mix(in srgb, var(--pr-bg-deep) 82%, transparent);
  color: var(--pr-mint);
  font-family: var(--pr-font-display);
  font-size: clamp(9px, 2.9cqw, 12px);
  letter-spacing: 0.08em;
}

.component-card__stage {
  position: relative;
  flex: 1;
  display: grid;
  place-items: center;
  min-height: 0;
}

.component-card__art {
  width: 30cqw;
  height: auto;
  image-rendering: pixelated;
  filter: drop-shadow(0 2cqw 2cqw rgba(0, 0, 0, 0.45));
  animation: component-bob 3.6s steps(3, end) infinite alternate;
}

/* 2×2 像素光标：在画布上跳格 */
.component-card__cursor {
  position: absolute;
  width: 5cqw;
  height: 5cqw;
  border: 2px solid var(--pr-mint);
  box-shadow: 0 0 0 1px var(--pr-bg-deep) inset;
  animation: component-cursor 5.4s steps(9, end) infinite;
}

.component-card__meta {
  position: relative;
  display: grid;
  gap: 0.8cqw;
}

.component-card__name {
  margin: 0;
  font-family: var(--pr-font-display);
  font-size: clamp(11px, 4.4cqw, 18px);
  color: var(--pr-text);
}

.component-card__sub {
  margin: 0;
  color: var(--pr-muted-2);
  font-size: clamp(9px, 2.9cqw, 12px);
}

.component-card__palette {
  display: flex;
  gap: 0.7cqw;
  margin-top: 1.4cqw;
}

.component-card__palette i {
  flex: 1;
  aspect-ratio: 1;
  min-width: 0;
  border: 2px solid transparent;
  animation: component-swatch 5.4s steps(1, end) infinite;
  animation-delay: calc(var(--i) * -0.45s);
}

.component-card__badge {
  position: absolute;
  right: 4cqw;
  bottom: 34%;
  padding: 0.6cqw 2cqw;
  background: var(--pr-lamp);
  color: var(--pr-bg-deep);
  font-family: var(--pr-font-display);
  font-size: clamp(9px, 2.6cqw, 11px);
  animation: component-badge 5.4s steps(2, end) infinite;
  transform-origin: right bottom;
}

@keyframes component-bob {
  from {
    transform: translateY(0);
  }
  to {
    transform: translateY(-1.6cqw);
  }
}

@keyframes component-cursor {
  0% {
    left: 39%;
    top: 26%;
  }
  25% {
    left: 55%;
    top: 34%;
  }
  50% {
    left: 47%;
    top: 52%;
  }
  75% {
    left: 60%;
    top: 62%;
  }
  100% {
    left: 39%;
    top: 26%;
  }
}

@keyframes component-swatch {
  0% {
    border-color: var(--pr-text);
  }
  12% {
    border-color: transparent;
  }
}

@keyframes component-badge {
  0%,
  62% {
    opacity: 0;
    transform: translateY(1.4cqw);
  }
  70%,
  94% {
    opacity: 1;
    transform: translateY(0);
  }
  100% {
    opacity: 0;
    transform: translateY(0);
  }
}

@media (prefers-reduced-motion: reduce) {
  .component-card__art,
  .component-card__cursor,
  .component-card__palette i,
  .component-card__badge {
    animation: none !important;
  }

  .component-card__badge {
    opacity: 1;
  }
}
</style>
