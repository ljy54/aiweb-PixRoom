<script setup lang="ts">
import PixelMatrixLoader from './PixelMatrixLoader.vue'
import PixelSceneLoader from './PixelSceneLoader.vue'

withDefaults(defineProps<{ label?: string; variant?: 'default' | 'matrix' | 'scene' }>(), {
  label: '加载中',
  variant: 'default',
})
</script>

<template>
  <PixelSceneLoader v-if="variant === 'scene'" :label="label" />
  <PixelMatrixLoader v-else-if="variant === 'matrix'" :label="label" />
  <div v-else class="app-spinner" role="status">
    <span class="app-spinner__pixels" aria-hidden="true">
      <i v-for="index in 4" :key="index" :style="{ animationDelay: index * 90 + 'ms' }" />
    </span>
    <span class="app-spinner__label">{{ label }}</span>
  </div>
</template>

<style scoped>
.app-spinner {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: var(--pr-space-3);
  padding: var(--pr-space-5);
  color: var(--pr-muted);
  font-family: var(--pr-font-display);
  font-size: var(--pr-fs-xs);
}
.app-spinner__pixels {
  display: inline-flex;
  gap: 4px;
}
.app-spinner__pixels i {
  width: 8px;
  height: 8px;
  background: var(--pr-lamp);
  animation: app-spinner-blink 0.8s steps(2) infinite;
}
@keyframes app-spinner-blink {
  0%,
  100% {
    opacity: 0.2;
    transform: translateY(0);
  }
  50% {
    opacity: 1;
    transform: translateY(-3px);
  }
}
</style>
