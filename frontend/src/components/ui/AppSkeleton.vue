<script setup lang="ts">
import { computed } from 'vue'

const props = withDefaults(
  defineProps<{
    /** 形状：文本行 / 块占位 / 卡片占位 */
    variant?: 'line' | 'block' | 'card'
    /** line 变体的行数 */
    lines?: number
    /** 宽度（CSS 长度） */
    width?: string
    /** 高度（CSS 长度）；line 默认 14px、block 默认 60px、card 由 4:3 宽高比决定 */
    height?: string
  }>(),
  { variant: 'line', lines: 3, width: '100%', height: '' },
)

const lineCount = computed(() => Math.max(1, Math.floor(props.lines)))

const rootStyle = computed<Record<string, string>>(() => {
  const style: Record<string, string> = { width: props.width }
  if (props.variant === 'line') return style
  style.height = props.height || (props.variant === 'block' ? '60px' : '')
  if (!style.height) delete style.height
  return style
})

const lineStyle = computed<Record<string, string> | undefined>(() =>
  props.height ? { height: props.height } : undefined,
)
</script>

<template>
  <div class="app-skeleton" :class="`app-skeleton--${variant}`" :style="rootStyle" aria-hidden="true">
    <template v-if="variant === 'line'">
      <span v-for="index in lineCount" :key="index" class="app-skeleton__line" :style="lineStyle" />
    </template>
  </div>
</template>

<style scoped>
.app-skeleton {
  display: block;
  width: 100%;
}

.app-skeleton--line {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-2);
}

.app-skeleton--block,
.app-skeleton--card,
.app-skeleton__line {
  display: block;
  border-radius: 0;
  background-color: var(--pr-surface-2);
  background-image: repeating-linear-gradient(
    90deg,
    var(--pr-surface-2) 0 6px,
    var(--pr-surface-3) 6px 12px
  );
  background-size: 12px 100%;
  animation: app-skeleton-shimmer 1200ms var(--pr-ease-step-6) infinite;
}

.app-skeleton__line {
  height: 14px;
}

.app-skeleton--block {
  height: 60px;
}

.app-skeleton--card {
  aspect-ratio: 4 / 3;
  border: 2px solid var(--pr-line);
}

@keyframes app-skeleton-shimmer {
  to {
    background-position: 12px 0;
  }
}

@media (prefers-reduced-motion: reduce) {
  .app-skeleton--block,
  .app-skeleton--card,
  .app-skeleton__line {
    animation: none;
  }
}
</style>
