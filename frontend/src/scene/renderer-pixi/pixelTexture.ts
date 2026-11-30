import type { PixelData } from '@/types/api'
import { normalizeColor, renderPixelCanvas } from '@/lib/pixel'

/**
 * PixelData → 离屏 canvas（1 像素 = 1 vpx）。
 * 对空像素数据/非法调色板做透明兜底，保证渲染器不会因脏数据崩溃。
 */
export function pixelToCanvas(pixel: PixelData): HTMLCanvasElement {
  const canvas = document.createElement('canvas')
  const palette = Array.isArray(pixel.palette) && pixel.palette.length > 0
    ? pixel.palette.map((color) => normalizeColor(color))
    : ['transparent']
  renderPixelCanvas(canvas, { ...pixel, palette })
  // 0 尺寸 canvas 无法建立纹理，退化为 1×1 透明纹理
  if (canvas.width === 0) canvas.width = 1
  if (canvas.height === 0) canvas.height = 1
  return canvas
}
