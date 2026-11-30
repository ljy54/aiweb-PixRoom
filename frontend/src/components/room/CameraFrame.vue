<script setup lang="ts">
withDefaults(defineProps<{ frame?: 'night' | 'lamp' | 'sticker'; label?: string }>(), {
  frame: 'night',
  label: '4:3 · 夜灯相框',
})
</script>

<template>
  <div class="camera-frame" :class="'camera-frame--' + frame">
    <div class="camera-frame__stage">
      <slot />
    </div>
    <span class="camera-frame__corner camera-frame__corner--tl" aria-hidden="true" />
    <span class="camera-frame__corner camera-frame__corner--tr" aria-hidden="true" />
    <span class="camera-frame__corner camera-frame__corner--bl" aria-hidden="true" />
    <span class="camera-frame__corner camera-frame__corner--br" aria-hidden="true" />
    <p class="camera-frame__label">{{ label }}</p>
  </div>
</template>

<style scoped>
.camera-frame {
  position: relative;
  padding: 14px;
  border: 3px solid var(--pr-lamp);
  background: var(--pr-bg-deep);
  box-shadow:
    0 0 0 3px var(--pr-bg-deep),
    0 0 0 6px var(--pr-line-strong);
}

.camera-frame--night {
  border-color: var(--pr-blue);
}
.camera-frame--lamp {
  border-color: var(--pr-lamp);
}
.camera-frame--sticker {
  border-color: var(--pr-coral);
  border-style: dashed;
}

.camera-frame__stage {
  position: relative;
  overflow: hidden;
}

.camera-frame__corner {
  position: absolute;
  width: 16px;
  height: 16px;
  border: 3px solid var(--pr-text);
}
.camera-frame__corner--tl {
  top: 2px;
  left: 2px;
  border-right: none;
  border-bottom: none;
}
.camera-frame__corner--tr {
  top: 2px;
  right: 2px;
  border-left: none;
  border-bottom: none;
}
.camera-frame__corner--bl {
  bottom: 2px;
  left: 2px;
  border-right: none;
  border-top: none;
}
.camera-frame__corner--br {
  bottom: 2px;
  right: 2px;
  border-left: none;
  border-top: none;
}

.camera-frame__label {
  position: absolute;
  right: 18px;
  bottom: -11px;
  padding: 1px 8px;
  background: var(--pr-bg-deep);
  color: var(--pr-lamp);
  font-family: var(--pr-font-display);
  font-size: 12px;
  letter-spacing: 0.08em;
}
</style>
