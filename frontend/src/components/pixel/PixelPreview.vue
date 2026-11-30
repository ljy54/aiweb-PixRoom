<script setup lang="ts">
import PixelSprite from './PixelSprite.vue'
import type { PixelData } from '@/types/api'

withDefaults(defineProps<{ pixel: PixelData; scale?: number; label?: string; size?: string }>(), {
  scale: 2,
  size: 'md',
})
</script>

<template>
  <div class="pixel-preview" :class="'pixel-preview--' + size">
    <div class="pixel-preview__checker">
      <PixelSprite :pixel="pixel" :scale="scale" />
    </div>
    <span v-if="label" class="pixel-preview__label">{{ label }}</span>
  </div>
</template>

<style scoped>
.pixel-preview {
  display: inline-flex;
  flex-direction: column;
  align-items: center;
  gap: 6px;
}

.pixel-preview__checker {
  display: grid;
  place-items: center;
  padding: 6px;
  border: 2px solid var(--pr-line);
  background-color: var(--pr-bg-deep);
  background-image:
    linear-gradient(45deg, var(--pr-surface) 25%, transparent 25%),
    linear-gradient(-45deg, var(--pr-surface) 25%, transparent 25%),
    linear-gradient(45deg, transparent 75%, var(--pr-surface) 75%),
    linear-gradient(-45deg, transparent 75%, var(--pr-surface) 75%);
  background-size: 12px 12px;
  background-position:
    0 0,
    0 6px,
    6px -6px,
    -6px 0;
}

.pixel-preview--sm .pixel-preview__checker {
  padding: 3px;
}

.pixel-preview__label {
  font-family: var(--pr-font-display);
  font-size: 12px;
  color: var(--pr-muted);
}
</style>
