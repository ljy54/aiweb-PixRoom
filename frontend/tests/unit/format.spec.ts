import { describe, expect, it } from 'vitest'
import { clamp, formatDate } from '@/lib/format'
import { floorStyleMeta, wallStyleMeta } from '@/lib/roomStyles'

describe('lib/format + roomStyles', () => {
  it('clamps numbers', () => {
    expect(clamp(-1, 0, 100)).toBe(0)
    expect(clamp(42, 0, 100)).toBe(42)
    expect(clamp(101, 0, 100)).toBe(100)
  })

  it('formats missing dates safely', () => {
    expect(formatDate(null)).toBe('—')
    expect(formatDate('not-a-date')).toBe('—')
  })

  it('resolves wall/floor styles with fallback', () => {
    expect(wallStyleMeta('star').name).toContain('星')
    expect(floorStyleMeta('unknown').id).toBe('wood')
  })
})
