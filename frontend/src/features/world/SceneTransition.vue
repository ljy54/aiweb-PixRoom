<script setup lang="ts">
/**
 * 私人世界场景切换过渡（M2）：场景内容瞬间替换，用一层像素抖动帘幕盖住交接帧，
 * 帘幕以 steps() 淡出，读起来像老式像素游戏的“翻页/溶解”。
 *
 * 用法：`<SceneTransition :scene-key="browsing" />`；scene-key 变化时组件重挂载并重播动画。
 * 只做视觉遮罩：pointer-events:none，不拦截场景点击；prefers-reduced-motion 下不播放。
 */

defineProps<{
  /** 当前场景 code；变化时重挂载（本组件由调用方用 :key 控制）。 */
  sceneKey?: string
  /** 可选：切换方向提示（预留，暂不影响视觉）。 */
  direction?: 'left' | 'right' | null
}>()
</script>

<template>
  <div class="scene-transition" aria-hidden="true">
    <span class="scene-transition__dither" />
  </div>
</template>

<style scoped>
.scene-transition {
  position: absolute;
  inset: 0;
  z-index: 90;
  overflow: hidden;
  pointer-events: none;
  animation: scene-transition-out 340ms steps(5, end) forwards;
}
/* 4px 像素棋盘帘幕：抖动感来自棋盘格与 steps 淡出，而不是平滑渐变 */
.scene-transition__dither {
  position: absolute;
  inset: -4px;
  background-color: #0d1210;
  background-image:
    linear-gradient(45deg, #1c2620 25%, transparent 25%, transparent 75%, #1c2620 75%),
    linear-gradient(45deg, #1c2620 25%, transparent 25%, transparent 75%, #1c2620 75%);
  background-position:
    0 0,
    4px 4px;
  background-size: 8px 8px;
  animation: scene-transition-dither 340ms steps(5, end) forwards;
}
@keyframes scene-transition-out {
  0% {
    opacity: 1;
  }
  60% {
    opacity: 0.85;
  }
  100% {
    opacity: 0;
    visibility: hidden;
  }
}
@keyframes scene-transition-dither {
  0% {
    transform: scale(1);
    opacity: 1;
  }
  100% {
    transform: scale(1.02);
    opacity: 0;
  }
}
@media (prefers-reduced-motion: reduce) {
  .scene-transition {
    display: none;
  }
}
</style>
