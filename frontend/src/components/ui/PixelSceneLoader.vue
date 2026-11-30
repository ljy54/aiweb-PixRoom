<!--
  PixelSceneLoader：像素小鲸横滚场景加载器（纯 CSS/SVG，零图片、零依赖）。
  Scene-scroll loader mechanism inspired by Uiverse.io by Subaashbala (MIT) —
  https://uiverse.io/Subaashbala/tender-baboon-47
  美术为原创：16×16 像素小鲸 + 气泡 + 扫描线；未使用 Flappy Bird 角色/管道等第三方 IP 素材。
-->
<script setup lang="ts">
withDefaults(
  defineProps<{
    /** 无障碍状态文案（视觉对 AT 隐藏，由 sr-only 播报） */
    label?: string
    /** 窗口紧凑尺寸：sm 64px / md 80px 高 */
    size?: 'sm' | 'md'
  }>(),
  { label: '加载中', size: 'md' },
)

type Pixel = readonly [x: number, y: number]

// 16×16 像素小鲸（朝右）：身体 / 肚皮 / 鳍 / 眼睛 / 喷气 / 两帧尾巴（上下摆动）
const bodyPixels: Pixel[] = [
  [5, 5], [6, 5], [7, 5], [8, 5], [9, 5],
  [4, 6], [5, 6], [6, 6], [7, 6], [8, 6], [9, 6], [10, 6], [11, 6],
  [3, 7], [4, 7], [5, 7], [6, 7], [7, 7], [8, 7], [9, 7], [10, 7], [11, 7], [12, 7],
  [3, 8], [4, 8], [5, 8], [6, 8], [7, 8], [8, 8], [9, 8], [10, 8], [11, 8], [12, 8],
  [4, 9], [5, 9], [6, 9], [7, 9], [8, 9], [9, 9], [10, 9], [11, 9],
  [5, 10], [6, 10], [7, 10], [8, 10], [9, 10], [10, 10],
  [6, 11], [7, 11], [8, 11], [9, 11],
]
const bellyPixels: Pixel[] = [
  [5, 9], [6, 9], [7, 9], [8, 9], [9, 9], [10, 9],
  [6, 10], [7, 10], [8, 10], [9, 10],
  [7, 11], [8, 11],
]
const finPixels: Pixel[] = [[6, 4], [7, 4], [5, 10]]
const eyePixels: Pixel[] = [[10, 7], [11, 9]]
const spoutPixels: Pixel[] = [[8, 3], [8, 2], [7, 2]]
const tailUpPixels: Pixel[] = [[2, 7], [2, 8], [1, 6], [1, 5], [0, 4], [0, 5], [1, 9], [1, 10], [0, 10], [0, 11]]
const tailDownPixels: Pixel[] = [[2, 7], [2, 8], [1, 7], [1, 6], [0, 6], [1, 8], [1, 9], [0, 9]]

// 气泡：固定错峰位置，负延迟让首帧就有层次（纯 CSS，无 JS 定时器）
const bubbles: Record<string, string>[] = [
  { left: '56%', animationDelay: '-0.2s', '--bubble-size': '4px' },
  { left: '65%', animationDelay: '-1.1s', '--bubble-size': '2px' },
  { left: '71%', animationDelay: '-1.9s', '--bubble-size': '3px' },
  { left: '60%', animationDelay: '-2.5s', '--bubble-size': '2px' },
]
</script>

<template>
  <div class="scene-loader" :class="`scene-loader--${size}`" role="status">
    <span class="sr-only">{{ label }}</span>
    <div class="scene-loader__window" aria-hidden="true">
      <span class="scene-loader__scanlines" />
      <div class="scene-loader__whale">
        <div class="scene-loader__whale-bob">
          <svg class="scene-loader__whale-svg" viewBox="0 0 16 16" shape-rendering="crispEdges" focusable="false">
            <g class="scene-loader__tail scene-loader__tail--a">
              <rect v-for="p in tailUpPixels" :key="`ta-${p[0]}-${p[1]}`" :x="p[0]" :y="p[1]" width="1" height="1" />
            </g>
            <g class="scene-loader__tail scene-loader__tail--b">
              <rect v-for="p in tailDownPixels" :key="`tb-${p[0]}-${p[1]}`" :x="p[0]" :y="p[1]" width="1" height="1" />
            </g>
            <g class="scene-loader__body">
              <rect v-for="p in bodyPixels" :key="`body-${p[0]}-${p[1]}`" :x="p[0]" :y="p[1]" width="1" height="1" />
            </g>
            <g class="scene-loader__belly">
              <rect v-for="p in bellyPixels" :key="`belly-${p[0]}-${p[1]}`" :x="p[0]" :y="p[1]" width="1" height="1" />
            </g>
            <g class="scene-loader__fin">
              <rect v-for="p in finPixels" :key="`fin-${p[0]}-${p[1]}`" :x="p[0]" :y="p[1]" width="1" height="1" />
            </g>
            <g class="scene-loader__eye">
              <rect v-for="p in eyePixels" :key="`eye-${p[0]}-${p[1]}`" :x="p[0]" :y="p[1]" width="1" height="1" />
            </g>
            <g class="scene-loader__spout">
              <rect v-for="p in spoutPixels" :key="`spout-${p[0]}-${p[1]}`" :x="p[0]" :y="p[1]" width="1" height="1" />
            </g>
          </svg>
        </div>
      </div>
      <span v-for="(bubble, index) in bubbles" :key="`bubble-${index}`" class="scene-loader__bubble" :style="bubble" />
      <span class="scene-loader__seabed" />
    </div>
  </div>
</template>

<style scoped>
.scene-loader {
  --scene-h: 80px;
  --scene-whale: 64px;
  --scene-travel: 116px;
  display: flex;
  justify-content: center;
  width: 100%;
  padding: var(--pr-space-4) 0;
}

.scene-loader--sm {
  --scene-h: 64px;
  --scene-whale: 32px;
  --scene-travel: 72px;
}

/* 2px 硬边像素窗口：bg-deep 底 + line 边框 + 像素硬阴影 */
.scene-loader__window {
  position: relative;
  width: 100%;
  max-width: 360px;
  height: var(--scene-h);
  overflow: hidden;
  border: 2px solid var(--pr-line-strong);
  border-radius: var(--pr-radius);
  background: var(--pr-bg-deep);
  box-shadow: var(--pr-shadow-pixel);
  pointer-events: none;
}

/* 静态扫描线（不闪，只做 CRT 质感） */
.scene-loader__scanlines {
  position: absolute;
  inset: 0;
  background: repeating-linear-gradient(
    to bottom,
    transparent 0 2px,
    color-mix(in srgb, var(--pr-text) 4%, transparent) 2px 3px
  );
}

/* 海底：一排 8px 像素块，静态装饰 */
.scene-loader__seabed {
  position: absolute;
  right: 0;
  bottom: 0;
  left: 0;
  height: 8px;
  border-top: 2px solid var(--pr-line);
  background: repeating-linear-gradient(
    90deg,
    var(--pr-wall-night) 0 8px,
    var(--pr-surface) 8px 16px
  );
}

/* 小鲸：横向游动 + 帧感上下浮动（只动 transform/opacity） */
.scene-loader__whale {
  position: absolute;
  top: calc((var(--scene-h) - var(--scene-whale)) / 2);
  left: var(--pr-space-3);
  width: var(--scene-whale);
  height: var(--scene-whale);
  animation: scene-swim 3.2s var(--pr-ease-step-6) infinite alternate;
}

.scene-loader__whale-bob {
  width: 100%;
  height: 100%;
  animation: scene-bob 1.6s var(--pr-ease-step-2) infinite alternate;
}

.scene-loader__whale-svg {
  display: block;
  width: 100%;
  height: 100%;
  overflow: visible;
}

/* 16×16 像素色块：颜色全部来自 tokens */
.scene-loader__body rect {
  fill: var(--pr-blue);
}
.scene-loader__belly rect {
  fill: var(--pr-mint);
}
.scene-loader__fin rect {
  fill: color-mix(in srgb, var(--pr-blue) 55%, var(--pr-bg-deep));
}
.scene-loader__eye rect {
  fill: var(--pr-bg-deep);
}
.scene-loader__spout rect {
  fill: var(--pr-mint);
}
.scene-loader__tail {
  fill: var(--pr-blue);
}

/* 尾巴两帧交叉显隐：steps(2) 跳变，每 0.6s 换帧（≈1.7Hz，≤3Hz 不闪烁） */
.scene-loader__tail--a {
  animation: scene-tail-a 1.2s steps(2, jump-none) infinite;
}
.scene-loader__tail--b {
  opacity: 0;
  animation: scene-tail-b 1.2s steps(2, jump-none) infinite;
}

/* 气泡上浮：错峰负延迟，steps(6) 保住像素阶跃感 */
.scene-loader__bubble {
  position: absolute;
  bottom: 14px;
  width: var(--bubble-size, 3px);
  height: var(--bubble-size, 3px);
  opacity: 0.55;
  background: var(--pr-mint);
  animation: scene-bubble 2.8s var(--pr-ease-step-6) infinite;
}

@keyframes scene-swim {
  to {
    transform: translateX(var(--scene-travel));
  }
}

@keyframes scene-bob {
  to {
    transform: translateY(-4px);
  }
}

@keyframes scene-tail-a {
  from {
    opacity: 1;
  }
  to {
    opacity: 0;
  }
}

@keyframes scene-tail-b {
  from {
    opacity: 0;
  }
  to {
    opacity: 1;
  }
}

@keyframes scene-bubble {
  0% {
    transform: translateY(0);
    opacity: 0.55;
  }
  60% {
    opacity: 0.7;
  }
  100% {
    transform: translateY(-52px);
    opacity: 0;
  }
}

/* reduced-motion：停首帧、静态可见（base.css 还有全局 animation:none 兜底） */
@media (prefers-reduced-motion: reduce) {
  .scene-loader__whale,
  .scene-loader__whale-bob,
  .scene-loader__tail,
  .scene-loader__bubble {
    animation: none;
  }
  .scene-loader__tail--b {
    opacity: 0;
  }
  .scene-loader__bubble {
    opacity: 0.35;
    transform: translateY(-24px);
  }
}
</style>
