<script setup lang="ts">
import { onMounted, ref, watch } from 'vue'
import type { PixelData } from '@/types/api'
import { renderPixelCanvas, rotatePixel } from '@/lib/pixel'

const props = withDefaults(
  defineProps<{ pixel: PixelData; scale?: number; rotation?: number; natural?: boolean }>(),
  { scale: 1, rotation: 0, natural: true },
)

const canvas = ref<HTMLCanvasElement | null>(null)

function draw() {
  if (!canvas.value) return
  const data = props.rotation ? rotatePixel(props.pixel, props.rotation) : props.pixel
  renderPixelCanvas(canvas.value, data)
}

onMounted(draw)
watch(() => props.pixel, draw, { deep: true })
watch(() => props.rotation, draw)
</script>

<template>
  <canvas
    ref="canvas"
    class="pixel-sprite pixelated"
    :style="natural ? { width: pixel.width * scale + 'px', height: pixel.height * scale + 'px' } : undefined"
  />
</template>

<style scoped>
.pixel-sprite {
  image-rendering: pixelated;
}
</style>
