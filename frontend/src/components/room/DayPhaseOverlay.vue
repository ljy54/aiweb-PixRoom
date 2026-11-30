<script setup lang="ts">
import type { DayPhase } from '@/lib/dayPhase'

withDefaults(defineProps<{ phase: DayPhase; transitionMs?: number }>(), { transitionMs: 600 })
</script>

<template>
  <div
    class="day-phase"
    :class="'day-phase--' + phase.toLowerCase()"
    :data-day-phase="phase"
    :style="{ '--day-phase-transition': transitionMs + 'ms' }"
    aria-hidden="true"
  >
    <div class="day-phase__layer day-phase__layer--day" />
    <div class="day-phase__layer day-phase__layer--dusk" />
    <div class="day-phase__layer day-phase__layer--night" />
  </div>
</template>

<style scoped>
/*
 * 纯 CSS 渐变叠层：不使用 mix-blend-mode / filter / backdrop-filter，
 * 保证 html-to-image 截图时颜色稳定。
 * 层级：家具(<=427) < 时段叠层(500) < 宠物(510) < 气泡。
 */
.day-phase {
  position: absolute;
  inset: 0;
  z-index: 500;
  overflow: hidden;
  pointer-events: none;
}

.day-phase__layer {
  position: absolute;
  inset: 0;
  opacity: 0;
  transition: opacity var(--day-phase-transition) ease;
}

.day-phase--day .day-phase__layer--day,
.day-phase--dusk .day-phase__layer--dusk,
.day-phase--night .day-phase__layer--night {
  opacity: 1;
}

/* 白天：右上角斜下来的明亮暖光 */
.day-phase__layer--day {
  background-image:
    radial-gradient(circle at 82% 6%, rgba(255, 229, 172, 0.34), transparent 46%),
    radial-gradient(circle at 18% 92%, rgba(255, 206, 138, 0.12), transparent 48%),
    linear-gradient(180deg, rgba(255, 216, 148, 0.16), rgba(255, 200, 128, 0.04) 55%, rgba(18, 22, 32, 0.08));
}

/* 黄昏：暖橙落日 + 紫灰天光 */
.day-phase__layer--dusk {
  background-image:
    radial-gradient(circle at 76% 78%, rgba(242, 131, 107, 0.36), transparent 54%),
    radial-gradient(circle at 20% 12%, rgba(176, 124, 240, 0.16), transparent 52%),
    linear-gradient(180deg, rgba(84, 58, 86, 0.26), rgba(242, 161, 90, 0.14) 60%, rgba(26, 20, 30, 0.2));
}

/* 夜晚：深蓝夜色 + 星点 */
.day-phase__layer--night {
  background-image:
    radial-gradient(1.5px 1.5px at 18px 26px, rgba(244, 241, 232, 0.55), transparent),
    radial-gradient(1.5px 1.5px at 76px 62px, rgba(242, 193, 78, 0.5), transparent),
    radial-gradient(1px 1px at 112px 20px, rgba(122, 167, 255, 0.5), transparent),
    radial-gradient(1px 1px at 42px 84px, rgba(244, 241, 232, 0.32), transparent),
    linear-gradient(180deg, rgba(12, 18, 34, 0.4), rgba(10, 16, 30, 0.22) 48%, rgba(6, 10, 20, 0.38));
  background-size:
    140px 110px,
    170px 140px,
    120px 96px,
    90px 72px,
    100% 100%;
}

@media (prefers-reduced-motion: reduce) {
  .day-phase__layer {
    transition: none;
  }
}
</style>
