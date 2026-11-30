<script setup lang="ts">
import { PIXEL_TOOLS, type PixelTool } from '@/types/studio'

defineProps<{ tool: PixelTool }>()
defineEmits<{ 'update:tool': [tool: PixelTool] }>()
</script>

<template>
  <div class="pixel-toolbar" role="toolbar" aria-label="绘制工具">
    <button
      v-for="item in PIXEL_TOOLS"
      :key="item.id"
      class="pixel-toolbar__button"
      :class="{ 'pixel-toolbar__button--active': tool === item.id }"
      :title="item.hint"
      :aria-pressed="tool === item.id"
      @click="$emit('update:tool', item.id)"
    >
      {{ item.label }}
    </button>
  </div>
</template>

<style scoped>
.pixel-toolbar {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(56px, 1fr));
  gap: 4px;
}

.pixel-toolbar__button {
  padding: 8px 4px;
  border: 2px solid var(--pr-line);
  background: var(--pr-surface);
  color: var(--pr-muted);
  font-family: var(--pr-font-display);
  font-size: var(--pr-fs-sm);
  white-space: nowrap;
  transition:
    color var(--pr-transition),
    border-color var(--pr-transition),
    background-color var(--pr-transition);
}

.pixel-toolbar__button:hover {
  color: var(--pr-text);
  border-color: var(--pr-line-strong);
}

.pixel-toolbar__button--active {
  color: var(--pr-bg-deep);
  background: var(--pr-lamp);
  border-color: var(--pr-lamp-soft);
}
</style>
