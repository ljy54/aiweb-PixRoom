<script setup lang="ts">
import { computed } from 'vue'

const props = withDefaults(
  defineProps<{
    /** 边长（px） */
    size?: number
    /** 可读状态文案（视觉层对 AT 隐藏，由 sr-only 播报） */
    label?: string
    /** 是否运行呼吸动画；暂停时保留当前点阵 */
    active?: boolean
  }>(),
  { size: 72, label: '加载中', active: true },
)

const GRID = 12
const TOTAL = GRID * GRID
const CENTER = (GRID - 1) / 2
const MAX_DISTANCE = Math.hypot(CENTER, CENTER)

interface MatrixCell {
  index: number
  style: Record<string, string>
}

/**
 * 两个移动焦点：沿相反方向的对角路径扫过 12×12 点阵，周期 2.4s / steps(12)。
 * 每个格子用“相位”映射到负 animation-delay（CSS 变量），不引入 JS 定时器；
 * 中心更亮形成静态点阵底图，reduced-motion 停格时就是这张图案。
 */
const cells: MatrixCell[] = Array.from({ length: TOTAL }, (_, index) => {
  const row = Math.floor(index / GRID)
  const col = index % GRID
  const phaseA = Math.min(11, Math.floor((row + col) / 2))
  const phaseB = Math.min(11, Math.floor((GRID * 2 - 2 - (row + col)) / 2))
  const distance = Math.hypot(row - CENTER, col - CENTER)
  const base = 0.16 + 0.55 * (1 - distance / MAX_DISTANCE)
  return {
    index,
    style: {
      '--px-phase-a': String(phaseA),
      '--px-phase-b': String(phaseB),
      '--px-base': base.toFixed(2),
    },
  }
})

const rootStyle = computed<Record<string, string>>(() => ({
  width: `${props.size}px`,
  height: `${props.size}px`,
}))
</script>

<template>
  <div
    class="pixel-matrix"
    :class="{ 'pixel-matrix--paused': !active }"
    :style="rootStyle"
    role="status"
  >
    <span class="sr-only">{{ label }}</span>
    <span class="pixel-matrix__grid" aria-hidden="true">
      <i v-for="cell in cells" :key="cell.index" class="pixel-matrix__cell" :style="cell.style" />
    </span>
  </div>
</template>

<style scoped>
.pixel-matrix {
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.pixel-matrix__grid {
  display: grid;
  grid-template-columns: repeat(12, 1fr);
  grid-template-rows: repeat(12, 1fr);
  gap: 1px;
  width: 100%;
  height: 100%;
}

.pixel-matrix__cell {
  position: relative;
  display: block;
  background: var(--pr-surface-3);
}

.pixel-matrix__cell::before,
.pixel-matrix__cell::after {
  content: '';
  position: absolute;
  inset: 0;
  opacity: var(--px-base, 0.2);
}

.pixel-matrix__cell::before {
  background: var(--pr-lamp);
  animation: pixel-matrix-focus 2.4s var(--pr-ease-step-6) infinite;
  animation-delay: calc(var(--px-phase-a, 0) * -200ms);
}

.pixel-matrix__cell::after {
  background: var(--pr-mint);
  animation: pixel-matrix-focus 2.4s var(--pr-ease-step-6) infinite;
  animation-delay: calc(var(--px-phase-b, 0) * -200ms);
}

.pixel-matrix--paused .pixel-matrix__cell::before,
.pixel-matrix--paused .pixel-matrix__cell::after {
  animation-play-state: paused;
}

@keyframes pixel-matrix-focus {
  0%,
  10% {
    opacity: var(--px-base, 0.2);
  }
  25%,
  100% {
    opacity: 0.1;
  }
}

@media (prefers-reduced-motion: reduce) {
  .pixel-matrix__cell::before,
  .pixel-matrix__cell::after {
    animation: none;
  }
  .pixel-matrix__cell::after {
    opacity: 0;
  }
}
</style>
