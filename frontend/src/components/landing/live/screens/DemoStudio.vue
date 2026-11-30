<script setup lang="ts">
/**
 * 演示卷 · ③ 工坊屏（纯展示，无 props、无可聚焦元素）
 *
 * 对应真实「像素工坊」：左侧工具 + 12 色调色板，中间 16×16 画布，右侧组件信息卡。
 * 一个 4.8s 循环：像素逐格「画」出一盏暖光夜灯 → 画完收起光标 → 弹出「已发布到探索页」。
 *
 * 画布是 16×16 个 div（不用 canvas、不写 JS 计时器）：
 * 90 个着墨格按行优先的绘制顺序分成 12 组，每组一条 keyframes（studio-ink-0…11），
 * 组与组之间共用同一个 4.8s 循环，所以整块画布每一轮都能对齐重画。
 * reduced-motion 时动画全部关掉，画布直接停在画完的、可读的终态。
 */
interface StudioCell {
  key: string
  color: string | null
  ink: string
}

/** 工坊调色板：12 色，与 tokens.css 的像素风色板同源；第 1 格（暖黄）选中 */
const PALETTE: readonly string[] = [
  '#f2c14e',
  '#f6d98a',
  '#b8863a',
  '#4a382c',
  '#7a5c40',
  '#232c3d',
  '#8fd3c7',
  '#7aa7ff',
  '#f2836b',
  '#ef6b6b',
  '#a7afbf',
  '#3a4152',
]

/**
 * 「暖光夜灯」16×16 像素稿：A 暖黄灯罩 / B 浅黄高光 / C 琥珀灯罩沿 / D 深木 / E 木色。
 * 5 种颜色，正好可以写进右侧信息卡的「用色」。
 */
const ART: readonly string[] = [
  '................',
  '......BBBB......',
  '.....BAAAAB.....',
  '....BAAAAAAB....',
  '...BAAAAAAAAB...',
  '..BAAAAAAAAAAB..',
  '..CCCCCCCCCCCC..',
  '.......DE.......',
  '.......DE.......',
  '.......DE.......',
  '......DDDD......',
  '.....CDDDDC.....',
  '.....DDDDDD.....',
  '....DDDDDDDD....',
  '....DCCCCCCD....',
  '................',
]

const INK: Record<string, string> = {
  A: '#f2c14e',
  B: '#f6d98a',
  C: '#b8863a',
  D: '#4a382c',
  E: '#7a5c40',
}

/** 着墨格分 12 组，每组对应一条 studio-ink-N 关键帧（见 <style>） */
const INK_BUCKETS = 12

function buildCells(): StudioCell[] {
  const rows = ART.map((row) => Array.from(row))
  const total = rows.reduce((sum, row) => sum + row.filter((ch) => ch !== '.').length, 0)

  let order = 0
  const cells: StudioCell[] = []
  rows.forEach((row, y) => {
    row.forEach((ch, x) => {
      const color = ch === '.' ? null : (INK[ch] ?? null)
      let ink = 'none'
      if (color) {
        const bucket = Math.min(INK_BUCKETS - 1, Math.floor((order * INK_BUCKETS) / total))
        ink = `studio-ink-${bucket}`
        order += 1
      }
      cells.push({ key: `${x}-${y}`, color, ink })
    })
  })
  return cells
}

const cells = buildCells()

const tools = [
  { label: '画笔', tint: 'var(--pr-lamp)', active: true },
  { label: '橡皮', tint: 'var(--pr-muted-2)', active: false },
  { label: '填充', tint: 'var(--pr-mint)', active: false },
  { label: '镜像', tint: 'var(--pr-blue)', active: false },
]

const info = [
  { label: '名称', value: '暖光夜灯' },
  { label: '类别', value: '灯具' },
  { label: '尺寸', value: '16 × 16' },
  { label: '用色', value: '5 色' },
]
</script>

<template>
  <div class="demo-screen studio">
    <div class="studio__bar">
      <div class="studio__bar-left">
        <span class="studio__title">像素工坊</span>
        <span class="studio__chip">16 × 16</span>
      </div>
      <span class="studio__chip studio__chip--mint">自动保存</span>
    </div>

    <div class="studio__body">
      <div class="studio__col">
        <div class="studio__panel">
          <span class="studio__label">工具</span>
          <div class="studio__tools">
            <span
              v-for="tool in tools"
              :key="tool.label"
              class="studio__tool"
              :class="{ 'is-active': tool.active }"
            >
              <i class="studio__tool-icon" :style="{ background: tool.tint }" aria-hidden="true" />
              {{ tool.label }}
            </span>
          </div>
        </div>

        <div class="studio__panel">
          <span class="studio__label">调色板 · 12 色</span>
          <div class="studio__palette">
            <span
              v-for="(color, index) in PALETTE"
              :key="color"
              class="studio__swatch"
              :class="{ 'is-selected': index === 0 }"
              :style="{ background: color }"
              aria-hidden="true"
            />
          </div>
          <span class="studio__picked">
            <i aria-hidden="true" />
            暖黄 · #f2c14e
          </span>
        </div>
      </div>

      <div class="studio__stage">
        <div class="studio__canvas-wrap">
          <div class="studio__canvas">
            <span
              v-for="cell in cells"
              :key="cell.key"
              class="studio__cell"
              :style="{ background: cell.color ?? undefined, '--ink': cell.ink }"
            />
          </div>
          <span class="studio__cursor" aria-hidden="true" />
        </div>
        <span class="studio__stage-cap">16 × 16 · 5 色 · 点击格子上色</span>
      </div>

      <div class="studio__col">
        <div class="studio__panel">
          <span class="studio__label">组件信息</span>
          <dl class="studio__info">
            <div v-for="row in info" :key="row.label" class="studio__info-row">
              <dt>{{ row.label }}</dt>
              <dd>{{ row.value }}</dd>
            </div>
          </dl>
        </div>

        <div class="studio__panel">
          <span class="studio__label">状态</span>
          <span class="studio__status">
            <i aria-hidden="true" />
            已发布 · 探索页
          </span>
        </div>
      </div>
    </div>

    <div class="studio__toast">
      <span class="studio__toast-dot" aria-hidden="true" />
      已发布到探索页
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

/* ---------- 顶部标题条 ---------- */
.studio__bar {
  display: flex;
  flex: none;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: clamp(8px, 1.9cqw, 14px) clamp(8px, 1.9cqw, 14px) 0;
}

.studio__bar-left {
  display: flex;
  align-items: baseline;
  gap: 8px;
}

.studio__title {
  font-family: var(--pr-font-display);
  font-size: var(--screen-fs-lg);
}

.studio__chip {
  padding: 2px 7px;
  border: 2px solid var(--pr-line-strong);
  border-radius: var(--pr-radius);
  background: var(--pr-surface);
  color: var(--pr-muted);
  font-family: var(--pr-font-display);
  font-size: var(--screen-fs-sm);
  white-space: nowrap;
}

.studio__chip--mint {
  border-color: color-mix(in srgb, var(--pr-mint) 60%, var(--pr-line));
  color: var(--pr-mint);
}

/* ---------- 三栏主体 ---------- */
.studio__body {
  display: flex;
  flex: 1;
  align-items: stretch;
  justify-content: space-between;
  gap: clamp(6px, 1.4cqw, 12px);
  min-height: 0;
  padding: clamp(6px, 1.3cqw, 10px) clamp(8px, 1.9cqw, 14px) clamp(8px, 1.9cqw, 14px);
}

.studio__col {
  display: flex;
  flex: none;
  flex-direction: column;
  gap: 8px;
  width: clamp(118px, 19.5cqw, 144px);
}

.studio__panel {
  padding: 7px;
  border: 2px solid var(--pr-line);
  border-radius: var(--pr-radius);
  background: var(--pr-surface);
  box-shadow: 2px 2px 0 rgba(0, 0, 0, 0.24);
}

.studio__label {
  display: block;
  margin-bottom: 5px;
  color: var(--pr-muted);
  font-family: var(--pr-font-display);
  font-size: var(--screen-fs-sm);
  letter-spacing: 0.08em;
}

/* ---------- 工具 ---------- */
.studio__tools {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.studio__tool {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 3px 5px;
  border: 2px solid transparent;
  background: var(--pr-surface-2);
  color: var(--pr-muted);
  font-size: var(--screen-fs-sm);
}

.studio__tool.is-active {
  border-color: var(--pr-lamp);
  background: color-mix(in srgb, var(--pr-lamp) 16%, var(--pr-surface-2));
  color: var(--pr-text);
}

.studio__tool-icon {
  width: 8px;
  height: 8px;
  flex: none;
}

/* ---------- 调色板 ---------- */
.studio__palette {
  display: grid;
  grid-template-columns: repeat(6, minmax(0, 1fr));
  gap: 3px;
}

.studio__swatch {
  aspect-ratio: 1;
  border: 2px solid var(--pr-bg-deep);
  border-radius: 1px;
}

.studio__swatch.is-selected {
  box-shadow: 0 0 0 2px var(--pr-lamp);
}

.studio__picked {
  display: flex;
  align-items: center;
  gap: 5px;
  margin-top: 6px;
  color: var(--pr-muted);
  font-size: var(--screen-fs-sm);
  white-space: nowrap;
}

.studio__picked i {
  width: 8px;
  height: 8px;
  flex: none;
  background: var(--pr-lamp);
}

/* ---------- 中间画布 ---------- */
.studio__stage {
  --cell: clamp(10px, 2.1cqw, 15px);
  display: flex;
  flex: 1;
  min-width: 0;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 6px;
}

.studio__canvas-wrap {
  position: relative;
  border: 2px solid var(--pr-line-strong);
  border-radius: var(--pr-radius);
  background: var(--pr-surface);
  box-shadow: var(--pr-shadow-pixel);
}

.studio__canvas {
  display: grid;
  grid-template-columns: repeat(16, var(--cell));
  grid-template-rows: repeat(16, var(--cell));
  /* 像素画布底的棋盘格，透明格子看得见 */
  background-color: var(--pr-surface);
  background-image:
    linear-gradient(
      45deg,
      color-mix(in srgb, var(--pr-surface-2) 74%, transparent) 25%,
      transparent 25% 75%,
      color-mix(in srgb, var(--pr-surface-2) 74%, transparent) 75%
    ),
    linear-gradient(
      45deg,
      color-mix(in srgb, var(--pr-surface-2) 74%, transparent) 25%,
      transparent 25% 75%,
      color-mix(in srgb, var(--pr-surface-2) 74%, transparent) 75%
    );
  background-size: calc(var(--cell) * 2) calc(var(--cell) * 2);
  background-position:
    0 0,
    var(--cell) var(--cell);
}

/*
 * 每个格子听着自己的 studio-ink-N：名字来自建表时的分组，
 * 没着墨的格子是 animation-name: none（也不会盖住棋盘格）。
 */
.studio__cell {
  width: var(--cell);
  height: var(--cell);
  animation-name: var(--ink);
  animation-duration: var(--cycle);
  animation-timing-function: steps(1, end);
  animation-iteration-count: infinite;
}

/* 绘制光标：跟着分组从上往下走，画完就消失 */
.studio__cursor {
  position: absolute;
  left: 24%;
  top: 8%;
  width: 9px;
  height: 9px;
  border: 2px solid var(--pr-text);
  box-shadow: 0 0 0 1px var(--pr-bg-deep);
  opacity: 0;
  pointer-events: none;
  animation: studio-cursor var(--cycle) steps(4, end) infinite;
}

.studio__stage-cap {
  color: var(--pr-muted-2);
  font-size: var(--screen-fs-sm);
}

/* ---------- 右侧信息卡 ---------- */
.studio__info {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.studio__info-row {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 6px;
}

.studio__info-row dt {
  flex: none;
  color: var(--pr-muted-2);
  font-size: var(--screen-fs-sm);
}

.studio__info-row dd {
  color: var(--pr-text);
  font-size: var(--screen-fs-sm);
  text-align: right;
}

.studio__status {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  color: var(--pr-mint);
  font-size: var(--screen-fs-sm);
}

.studio__status i {
  width: 6px;
  height: 6px;
  background: var(--pr-mint);
}

/* ---------- 底部发布提示 ---------- */
.studio__toast {
  position: absolute;
  z-index: 6;
  left: 50%;
  bottom: clamp(8px, 1.8cqw, 14px);
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 5px 12px;
  border: 2px solid var(--pr-line-strong);
  border-radius: var(--pr-radius);
  background: var(--pr-surface);
  box-shadow: var(--pr-shadow-pixel);
  color: var(--pr-text);
  font-family: var(--pr-font-display);
  font-size: var(--screen-fs);
  transform: translateX(-50%);
  animation: studio-toast var(--cycle) steps(2, end) infinite;
}

.studio__toast-dot {
  width: 6px;
  height: 6px;
  background: var(--pr-mint);
}

/* ---------- 关键帧：12 组逐格上色（共用 4.8s 循环，百分位互不重叠） ---------- */
@keyframes studio-ink-0 {
  0% {
    opacity: 0;
  }
  5% {
    opacity: 1;
  }
}

@keyframes studio-ink-1 {
  0% {
    opacity: 0;
  }
  8% {
    opacity: 1;
  }
}

@keyframes studio-ink-2 {
  0% {
    opacity: 0;
  }
  11% {
    opacity: 1;
  }
}

@keyframes studio-ink-3 {
  0% {
    opacity: 0;
  }
  14% {
    opacity: 1;
  }
}

@keyframes studio-ink-4 {
  0% {
    opacity: 0;
  }
  17% {
    opacity: 1;
  }
}

@keyframes studio-ink-5 {
  0% {
    opacity: 0;
  }
  20% {
    opacity: 1;
  }
}

@keyframes studio-ink-6 {
  0% {
    opacity: 0;
  }
  23% {
    opacity: 1;
  }
}

@keyframes studio-ink-7 {
  0% {
    opacity: 0;
  }
  26% {
    opacity: 1;
  }
}

@keyframes studio-ink-8 {
  0% {
    opacity: 0;
  }
  29% {
    opacity: 1;
  }
}

@keyframes studio-ink-9 {
  0% {
    opacity: 0;
  }
  32% {
    opacity: 1;
  }
}

@keyframes studio-ink-10 {
  0% {
    opacity: 0;
  }
  35% {
    opacity: 1;
  }
}

@keyframes studio-ink-11 {
  0% {
    opacity: 0;
  }
  38% {
    opacity: 1;
  }
}

@keyframes studio-cursor {
  0%,
  3% {
    opacity: 0;
    left: 24%;
    top: 8%;
  }
  5% {
    opacity: 1;
  }
  12% {
    left: 66%;
    top: 20%;
  }
  20% {
    left: 22%;
    top: 34%;
  }
  28% {
    left: 72%;
    top: 46%;
  }
  36% {
    left: 28%;
    top: 62%;
  }
  42% {
    left: 64%;
    top: 80%;
  }
  45%,
  100% {
    opacity: 0;
    left: 64%;
    top: 80%;
  }
}

@keyframes studio-toast {
  0%,
  78% {
    opacity: 0;
    transform: translate(-50%, 10px);
  }
  81%,
  100% {
    opacity: 1;
    transform: translate(-50%, 0);
  }
}

/* 减少动效：画布直接是画完的状态，光标与发布提示不再演出 */
@media (prefers-reduced-motion: reduce) {
  .studio__cell,
  .studio__cursor,
  .studio__toast {
    animation: none !important;
  }

  .studio__cell {
    opacity: 1;
  }

  .studio__cursor {
    opacity: 0;
  }
}
</style>
