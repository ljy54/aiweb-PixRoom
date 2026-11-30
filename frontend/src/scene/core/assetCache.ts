import type { PixelData } from '@/types/api'

/**
 * PixelData 的内容签名（FNV-1a 32 位），供纹理缓存做 key。
 * 覆盖尺寸、调色板与像素索引，任一不同则签名不同。
 */
export function pixelSignature(pixel: PixelData): string {
  const source = `${pixel.width}x${pixel.height}|${pixel.palette.join(',')}|${pixel.data.join(',')}`
  let hash = 0x811c9dc5
  for (let i = 0; i < source.length; i++) {
    hash ^= source.charCodeAt(i)
    hash = Math.imul(hash, 0x01000193)
  }
  return (hash >>> 0).toString(16)
}

/**
 * 基于 `Map` 插入顺序实现的 LRU 缓存。
 * `get` 命中后把条目移到队尾；`set` 超出容量时淘汰队首最久未用项。
 */
export class LruCache<V> {
  private readonly capacity: number
  private readonly entries = new Map<string, V>()

  constructor(capacity = 256) {
    this.capacity = Math.max(1, Math.floor(capacity))
  }

  get size(): number {
    return this.entries.size
  }

  get(key: string): V | undefined {
    const value = this.entries.get(key)
    if (value !== undefined) {
      this.entries.delete(key)
      this.entries.set(key, value)
      return value
    }
    return undefined
  }

  set(key: string, value: V): void {
    if (this.entries.has(key)) this.entries.delete(key)
    this.entries.set(key, value)
    while (this.entries.size > this.capacity) {
      const oldest = this.entries.keys().next().value
      if (oldest === undefined) break
      this.entries.delete(oldest)
    }
  }

  clear(): void {
    this.entries.clear()
  }
}
