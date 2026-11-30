<script setup lang="ts">
import { computed } from 'vue'
import type { CSSProperties } from 'vue'

/**
 * 纯展示用精灵图播放器（计划 Task 9）。
 * 横向 spritesheet 逐帧播放：只动 background-position，整数倍放大保持像素硬边。
 * - 只负责展示，不含业务逻辑；CTA 的挥手小鲸使用它。
 * - paused / prefers-reduced-motion 时停在第一帧（base.css 总开关也会关掉动画）。
 */
const props = withDefaults(
  defineProps<{
    /** spritesheet 图片地址 */
    src: string
    /** 单帧宽（原图像素） */
    frameWidth: number
    /** 单帧高（原图像素） */
    frameHeight: number
    /** 横向帧数 */
    frames: number
    /** 帧率，默认 10fps */
    fps?: number
    /** 整数倍放大，默认 2 */
    scale?: number
    /** 暂停在首帧（reduced-motion 由 CSS 兜底） */
    paused?: boolean
    /** 有可读文案时 role=img；纯装饰时省略（aria-hidden） */
    label?: string
  }>(),
  { fps: 10, scale: 2, paused: false, label: '' },
)

const width = computed(() => props.frameWidth * props.scale)
const height = computed(() => props.frameHeight * props.scale)
const stripWidth = computed(() => props.frameWidth * props.frames * props.scale)
const duration = computed(() => Math.max(1, Math.round((props.frames / props.fps) * 1000)))

const style = computed<CSSProperties>(() => ({
  width: `${width.value}px`,
  height: `${height.value}px`,
  backgroundImage: `url(${props.src})`,
  backgroundSize: `${stripWidth.value}px ${height.value}px`,
  // 动画属性在 scoped CSS 里引用这些变量：Vue 会给 scoped @keyframes 改名，
  // 因此 animation-name 不能写在内联 style 上。
  '--sprite-duration': `${duration.value}ms`,
  '--sprite-steps': `steps(${props.frames}, end)`,
  '--sprite-strip-width': `${stripWidth.value}px`,
}))
</script>

<template>
  <span
    class="sprite-player"
    :class="{ 'sprite-player--paused': paused }"
    :style="style"
    :role="label ? 'img' : undefined"
    :aria-label="label || undefined"
    :aria-hidden="label ? undefined : 'true'"
  />
</template>

<style scoped>
.sprite-player {
  display: inline-block;
  flex: none;
  background-repeat: no-repeat;
  background-position: 0 0;
  image-rendering: pixelated;
  animation: sprite-player-strip var(--sprite-duration, 300ms) var(--sprite-steps, steps(3, end)) infinite;
}

.sprite-player--paused {
  animation-play-state: paused;
}

@keyframes sprite-player-strip {
  to {
    background-position: calc(-1 * var(--sprite-strip-width, 192px)) 0;
  }
}

/* 减少动效：停在第一帧，内容不依赖动画 */
@media (prefers-reduced-motion: reduce) {
  .sprite-player {
    animation: none;
    background-position: 0 0;
  }
}
</style>
