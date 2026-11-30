<script setup lang="ts">
import { onMounted, ref, watch } from 'vue'
import type { PixelData } from '@/types/api'
import type { PixelTool } from '@/types/studio'
import { floodFill, mirrorHorizontal, normalizeColor, paletteIndexAt, paintPixel } from '@/lib/pixel'

const props = withDefaults(
  defineProps<{
    modelValue: PixelData
    tool: PixelTool
    colorIndex: number
    zoom?: number
    readonly?: boolean
  }>(),
  { zoom: 20, readonly: false },
)

const emit = defineEmits<{
  'update:modelValue': [value: PixelData]
  'pick-color': [index: number]
  'stroke-start': []
}>()

const canvas = ref<HTMLCanvasElement | null>(null)
let drawing = false

function draw() {
  const element = canvas.value
  if (!element) return
  element.width = props.modelValue.width * props.zoom
  element.height = props.modelValue.height * props.zoom
  const ctx = element.getContext('2d')
  if (!ctx) return
  ctx.clearRect(0, 0, element.width, element.height)
  for (let y = 0; y < props.modelValue.height; y++) {
    for (let x = 0; x < props.modelValue.width; x++) {
      const index = props.modelValue.data[y * props.modelValue.width + x] ?? 0
      const color = normalizeColor(props.modelValue.palette[index])
      if (color === 'transparent') continue
      ctx.fillStyle = color
      ctx.fillRect(x * props.zoom, y * props.zoom, props.zoom, props.zoom)
    }
  }
  // 网格线：只在放大时绘制，帮助对齐像素。
  // 用整数坐标 fillRect 而不是浮点 stroke，避免非整数缩放/抗锯齿造成某些网格线丢失。
  if (props.zoom >= 12) {
    ctx.fillStyle = 'rgba(244, 241, 232, 0.1)'
    for (let x = 1; x < props.modelValue.width; x++) {
      ctx.fillRect(x * props.zoom, 0, 1, element.height)
    }
    for (let y = 1; y < props.modelValue.height; y++) {
      ctx.fillRect(0, y * props.zoom, element.width, 1)
    }
  }
}

function cellFromEvent(event: PointerEvent): { x: number; y: number } {
  const element = canvas.value
  if (!element) return { x: -1, y: -1 }
  const rect = element.getBoundingClientRect()
  const x = Math.floor(((event.clientX - rect.left) / rect.width) * props.modelValue.width)
  const y = Math.floor(((event.clientY - rect.top) / rect.height) * props.modelValue.height)
  return { x, y }
}

function applyAt(x: number, y: number) {
  if (props.readonly) return
  if (props.tool === 'picker') {
    emit('pick-color', paletteIndexAt(props.modelValue, x, y))
    return
  }
  if (props.tool === 'mirror') {
    emit('update:modelValue', mirrorHorizontal(props.modelValue))
    return
  }
  if (props.tool === 'fill') {
    emit('update:modelValue', floodFill(props.modelValue, x, y, props.colorIndex))
    return
  }
  const index = props.tool === 'eraser' ? 0 : props.colorIndex
  emit('update:modelValue', paintPixel(props.modelValue, x, y, index))
}

function onPointerDown(event: PointerEvent) {
  if (props.readonly || event.button !== 0) return
  emit('stroke-start')
  const { x, y } = cellFromEvent(event)
  applyAt(x, y)
  if (props.tool === 'pencil' || props.tool === 'eraser') {
    drawing = true
    ;(event.currentTarget as HTMLCanvasElement).setPointerCapture(event.pointerId)
  }
  event.preventDefault()
}

function onPointerMove(event: PointerEvent) {
  if (!drawing) return
  const { x, y } = cellFromEvent(event)
  applyAt(x, y)
}

function onPointerUp() {
  drawing = false
}

onMounted(draw)
watch(() => props.modelValue, draw, { deep: true })
watch(() => props.zoom, draw)
</script>

<template>
  <canvas
    ref="canvas"
    class="pixel-canvas pixelated"
    :class="{ 'pixel-canvas--readonly': readonly }"
    :style="{ width: modelValue.width * zoom + 'px' }"
    role="img"
    aria-label="像素绘制画布"
    @pointerdown="onPointerDown"
    @pointermove="onPointerMove"
    @pointerup="onPointerUp"
    @pointercancel="onPointerUp"
    @pointerleave="onPointerUp"
    @contextmenu.prevent
  />
</template>

<style scoped>
.pixel-canvas {
  display: block;
  box-sizing: content-box;
  width: auto;
  max-width: 100%;
  height: auto;
  border: 2px solid var(--pr-line-strong);
  background: var(--pr-bg-deep);
  image-rendering: pixelated;
  cursor: crosshair;
  touch-action: none;
}

.pixel-canvas--readonly {
  cursor: default;
}
</style>