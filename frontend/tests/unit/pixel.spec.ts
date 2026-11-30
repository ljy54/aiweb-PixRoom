import { describe, expect, it } from 'vitest'
import {
  clonePixel,
  emptyPixel,
  floodFill,
  hasContent,
  mirrorHorizontal,
  normalizeColor,
  paintPixel,
  paletteIndexAt,
  rotatePixel,
} from '@/lib/pixel'

describe('lib/pixel', () => {
  it('creates an empty transparent grid', () => {
    const pixel = emptyPixel(16, 32)
    expect(pixel.width).toBe(16)
    expect(pixel.height).toBe(32)
    expect(pixel.data).toHaveLength(512)
    expect(pixel.data.every((value) => value === 0)).toBe(true)
    expect(hasContent(pixel)).toBe(false)
  })

  it('paints a single pixel without mutating the source', () => {
    const source = emptyPixel(8, 8)
    const next = paintPixel(source, 2, 3, 4)
    expect(paletteIndexAt(next, 2, 3)).toBe(4)
    expect(paletteIndexAt(source, 2, 3)).toBe(0)
    expect(next).not.toBe(source)
    expect(next.palette).not.toBe(source.palette)
    expect(hasContent(next)).toBe(true)
  })

  it('ignores out-of-bounds paint', () => {
    const source = emptyPixel(8, 8)
    expect(paintPixel(source, -1, 0, 2)).toBe(source)
    expect(paintPixel(source, 8, 0, 2)).toBe(source)
  })

  it('flood fills connected area only', () => {
    let pixel = emptyPixel(4, 4)
    pixel = paintPixel(pixel, 1, 0, 1)
    pixel = paintPixel(pixel, 1, 1, 1)
    // 用 1 占满一行，下面区域仍连成一片
    pixel = paintPixel(pixel, 2, 2, 1)
    const filled = floodFill(pixel, 0, 2, 2)
    expect(paletteIndexAt(filled, 0, 2)).toBe(2)
    expect(paletteIndexAt(filled, 3, 2)).toBe(2)
    expect(paletteIndexAt(filled, 0, 0)).toBe(2)
    expect(paletteIndexAt(filled, 1, 0)).toBe(1)
    expect(paletteIndexAt(filled, 2, 2)).toBe(1)
  })

  it('mirrors horizontally', () => {
    let pixel = emptyPixel(4, 2)
    pixel = paintPixel(pixel, 0, 0, 3)
    const mirrored = mirrorHorizontal(pixel)
    expect(paletteIndexAt(mirrored, 3, 0)).toBe(3)
    expect(paletteIndexAt(mirrored, 0, 0)).toBe(0)
  })

  it('rotates 90/180/270 degrees', () => {
    let pixel = emptyPixel(2, 2)
    pixel = paintPixel(pixel, 0, 0, 1)
    const r90 = rotatePixel(pixel, 90)
    expect(paletteIndexAt(r90, 1, 0)).toBe(1)
    const r180 = rotatePixel(pixel, 180)
    expect(paletteIndexAt(r180, 1, 1)).toBe(1)
    const r270 = rotatePixel(pixel, 270)
    expect(paletteIndexAt(r270, 0, 1)).toBe(1)
    expect(clonePixel(pixel)).not.toBe(pixel)
  })

  it('normalizes transparent palette entries', () => {
    expect(normalizeColor('#00000000')).toBe('transparent')
    expect(normalizeColor('transparent')).toBe('transparent')
    expect(normalizeColor('#ff0000')).toBe('#ff0000')
  })
})
