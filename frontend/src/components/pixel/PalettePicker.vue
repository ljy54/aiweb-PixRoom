<script setup lang="ts">
import { computed } from 'vue'
import { normalizeColor } from '@/lib/pixel'
import PixelTooltip from '@/components/ui/PixelTooltip.vue'

const props = defineProps<{ palette: string[]; selected: number }>()
const emit = defineEmits<{ 'update:selected': [index: number]; 'update:palette': [palette: string[]] }>()

const currentColor = computed(() => {
  const color = props.palette[props.selected]
  return color && color.length === 7 ? color : '#ffffff'
})

function select(index: number) {
  emit('update:selected', index)
}

function updateColor(event: Event) {
  const value = (event.target as HTMLInputElement).value
  const next = [...props.palette]
  next[props.selected] = value
  emit('update:palette', next)
}

function addColor() {
  if (props.palette.length >= 16) return
  const next = [...props.palette, '#ffffff']
  emit('update:palette', next)
  emit('update:selected', next.length - 1)
}

/** 色块提示：调色板序号 + 当前色值 + 操作；第 1 格是透明，不展示内部色值编码 */
function swatchTooltip(index: number, color: string): string {
  const label = `颜色槽 ${index + 1}`
  if (index === 0 || normalizeColor(color) === 'transparent') return `${label}\n透明 · 点击选中`
  return `${label}\n当前 ${color.toUpperCase()} · 点击选中`
}
</script>

<template>
  <div class="palette">
    <div class="palette__swatches" role="listbox" aria-label="调色板">
      <PixelTooltip
        v-for="(color, index) in palette"
        :key="index"
        :text="swatchTooltip(index, color)"
      >
        <button
          class="palette__swatch"
          :class="{ 'palette__swatch--active': selected === index }"
          :style="{ background: normalizeColor(color) }"
          role="option"
          :aria-selected="selected === index"
          :aria-label="'颜色 ' + (index + 1)"
          @click="select(index)"
        >
          <span v-if="index === 0" class="palette__transparent" aria-hidden="true">／</span>
        </button>
      </PixelTooltip>
    </div>
    <div class="palette__tools">
      <label class="palette__color-input" title="修改当前颜色">
        <input type="color" :value="currentColor" @input="updateColor" />
        <span>改色</span>
      </label>
      <button class="palette__add" :disabled="palette.length >= 16" @click="addColor">＋ 颜色</button>
    </div>
    <p class="palette__hint">第 1 格是透明；最多 16 色。</p>
  </div>
</template>

<style scoped>
.palette {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-2);
}

.palette__swatches {
  display: grid;
  grid-template-columns: repeat(6, 1fr);
  gap: 4px;
}

/* PixelTooltip 包裹后：wrapper 占满栅格单元，色块恢复原 1fr 方形尺寸 */
.palette__swatches :deep(.pixel-tooltip) {
  display: flex;
  width: 100%;
  min-width: 0;
}

.palette__swatch {
  width: 100%;
  aspect-ratio: 1;
  border: 2px solid var(--pr-line);
  image-rendering: pixelated;
  background-color: var(--pr-bg-deep);
  background-image:
    linear-gradient(45deg, var(--pr-surface) 25%, transparent 25%),
    linear-gradient(-45deg, var(--pr-surface) 25%, transparent 25%);
  background-size: 8px 8px;
  background-position:
    0 0,
    0 4px;
}

.palette__swatch--active {
  border-color: var(--pr-lamp);
  outline: 2px solid var(--pr-bg-deep);
  outline-offset: -4px;
}

.palette__transparent {
  display: grid;
  place-items: center;
  width: 100%;
  height: 100%;
  color: var(--pr-coral);
  font-size: 13px;
}

.palette__tools {
  display: flex;
  gap: var(--pr-space-2);
}

.palette__color-input {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 4px 8px;
  border: 2px solid var(--pr-line);
  color: var(--pr-muted);
  font-size: 13px;
  cursor: pointer;
}

.palette__color-input input {
  width: 22px;
  height: 22px;
  padding: 0;
  border: none;
  background: none;
  cursor: pointer;
}

.palette__add {
  padding: 4px 8px;
  border: 2px solid var(--pr-line);
  color: var(--pr-muted);
  font-size: 13px;
}
.palette__add:hover:not(:disabled) {
  color: var(--pr-mint);
  border-color: var(--pr-mint);
}
.palette__add:disabled {
  opacity: 0.4;
  cursor: not-allowed;
}

.palette__hint {
  color: var(--pr-muted-2);
  font-size: 12px;
}
</style>
