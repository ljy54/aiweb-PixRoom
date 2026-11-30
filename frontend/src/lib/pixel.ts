import type { PixelData } from '@/types/api'

export const DEFAULT_PALETTE = [
  '#00000000',
  '#171a21',
  '#f4f1e8',
  '#f2c14e',
  '#f2836b',
  '#8fd3c7',
  '#7aa7ff',
  '#f6d98a',
  '#b07cf0',
  '#6ac06a',
  '#e05a7a',
  '#8a6a4a',
]

export function emptyPixel(width = 16, height = 16): PixelData {
  return {
    width,
    height,
    palette: [...DEFAULT_PALETTE],
    data: new Array(width * height).fill(0),
  }
}

export function clonePixel(pixel: PixelData): PixelData {
  return {
    width: pixel.width,
    height: pixel.height,
    palette: [...pixel.palette],
    data: [...pixel.data],
  }
}

export function normalizeColor(color: string | undefined): string {
  if (!color) return 'transparent'
  if (color.toLowerCase().startsWith('#') && color.length === 9) {
    if (color.toLowerCase() === '#00000000') return 'transparent'
    return color
  }
  return color === 'transparent' ? 'transparent' : color
}

export function renderPixelCanvas(canvas: HTMLCanvasElement, pixel: PixelData): void {
  canvas.width = pixel.width
  canvas.height = pixel.height
  const ctx = canvas.getContext('2d')
  if (!ctx) return
  ctx.clearRect(0, 0, pixel.width, pixel.height)
  for (let y = 0; y < pixel.height; y++) {
    for (let x = 0; x < pixel.width; x++) {
      const index = pixel.data[y * pixel.width + x] ?? 0
      const color = normalizeColor(pixel.palette[index])
      if (color === 'transparent') continue
      ctx.fillStyle = color
      ctx.fillRect(x, y, 1, 1)
    }
  }
}

export function pixelToDataUrl(pixel: PixelData, scale = 1): string {
  const canvas = document.createElement('canvas')
  canvas.width = pixel.width * scale
  canvas.height = pixel.height * scale
  const ctx = canvas.getContext('2d')
  if (!ctx) return ''
  ctx.imageSmoothingEnabled = false
  for (let y = 0; y < pixel.height; y++) {
    for (let x = 0; x < pixel.width; x++) {
      const index = pixel.data[y * pixel.width + x] ?? 0
      const color = normalizeColor(pixel.palette[index])
      if (color === 'transparent') continue
      ctx.fillStyle = color
      ctx.fillRect(x * scale, y * scale, scale, scale)
    }
  }
  return canvas.toDataURL('image/png')
}

export function paintPixel(pixel: PixelData, x: number, y: number, colorIndex: number): PixelData {
  if (x < 0 || y < 0 || x >= pixel.width || y >= pixel.height) return pixel
  const next = clonePixel(pixel)
  next.data[y * pixel.width + x] = colorIndex
  return next
}

export function floodFill(pixel: PixelData, x: number, y: number, colorIndex: number): PixelData {
  if (x < 0 || y < 0 || x >= pixel.width || y >= pixel.height) return pixel
  const target = pixel.data[y * pixel.width + x] ?? 0
  if (target === colorIndex) return pixel
  const next = clonePixel(pixel)
  const stack: Array<[number, number]> = [[x, y]]
  const seen = new Set<number>()
  while (stack.length > 0) {
    const [cx, cy] = stack.pop() as [number, number]
    if (cx < 0 || cy < 0 || cx >= pixel.width || cy >= pixel.height) continue
    const key = cy * pixel.width + cx
    if (seen.has(key)) continue
    seen.add(key)
    if (next.data[key] !== target) continue
    next.data[key] = colorIndex
    stack.push([cx + 1, cy], [cx - 1, cy], [cx, cy + 1], [cx, cy - 1])
  }
  return next
}

export function mirrorHorizontal(pixel: PixelData): PixelData {
  const next = clonePixel(pixel)
  for (let y = 0; y < pixel.height; y++) {
    for (let x = 0; x < pixel.width; x++) {
      next.data[y * pixel.width + x] = pixel.data[y * pixel.width + (pixel.width - 1 - x)] ?? 0
    }
  }
  return next
}

export function paletteIndexAt(pixel: PixelData, x: number, y: number): number {
  if (x < 0 || y < 0 || x >= pixel.width || y >= pixel.height) return 0
  return pixel.data[y * pixel.width + x] ?? 0
}

export function hasContent(pixel: PixelData): boolean {
  return pixel.data.some((value) => value > 0)
}
export function rotatePixel(pixel: PixelData, degrees: number): PixelData {
  const normalized = ((degrees % 360) + 360) % 360
  if (normalized === 0) return clonePixel(pixel)
  if (normalized === 180) {
    const next = clonePixel(pixel)
    for (let y = 0; y < pixel.height; y++) {
      for (let x = 0; x < pixel.width; x++) {
        const source = y * pixel.width + x
        const target = (pixel.height - 1 - y) * pixel.width + (pixel.width - 1 - x)
        next.data[target] = pixel.data[source] ?? 0
      }
    }
    return next
  }
  const width = pixel.height
  const height = pixel.width
  const data = new Array(width * height).fill(0)
  for (let y = 0; y < pixel.height; y++) {
    for (let x = 0; x < pixel.width; x++) {
      const value = pixel.data[y * pixel.width + x] ?? 0
      const targetX = normalized === 90 ? pixel.height - 1 - y : y
      const targetY = normalized === 90 ? x : pixel.width - 1 - x
      data[targetY * width + targetX] = value
    }
  }
  return { width, height, palette: [...pixel.palette], data }
}
