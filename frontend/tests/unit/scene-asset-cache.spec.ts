import { describe, expect, it } from 'vitest'
import { LruCache, pixelSignature } from '@/scene/core/assetCache'

describe('pixelSignature', () => {
  it('同数据同签名，调色板不同则不同', () => {
    const a = { width: 2, height: 1, palette: ['#00000000', '#ffffff'], data: [0, 1] }
    const b = { width: 2, height: 1, palette: ['#00000000', '#ffffff'], data: [0, 1] }
    const c = { width: 2, height: 1, palette: ['#00000000', '#ff0000'], data: [0, 1] }
    expect(pixelSignature(a)).toBe(pixelSignature(b))
    expect(pixelSignature(a)).not.toBe(pixelSignature(c))
  })
})

describe('LruCache', () => {
  it('超过容量淘汰最久未用', () => {
    const cache = new LruCache<number>(2)
    cache.set('a', 1)
    cache.set('b', 2)
    expect(cache.get('a')).toBe(1)
    cache.set('c', 3)
    expect(cache.get('b')).toBeUndefined()
    expect(cache.get('a')).toBe(1)
    expect(cache.get('c')).toBe(3)
    expect(cache.size).toBe(2)
  })
  it('clear 清空', () => {
    const cache = new LruCache<number>(2)
    cache.set('a', 1)
    cache.clear()
    expect(cache.size).toBe(0)
  })
})
