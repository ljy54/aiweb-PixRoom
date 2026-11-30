import { describe, expect, it } from 'vitest'
import { floorColor, phaseTint, wallColor } from '@/scene/renderer-pixi/tints'

describe('tints', () => {
  it('昼夜 tint 固定值', () => {
    expect(phaseTint('DAY')).toEqual({ color: 0xffe4a0, alpha: 0.1 })
    expect(phaseTint('NIGHT')).toEqual({ color: 0x0c1222, alpha: 0.32 })
    expect(phaseTint(null)).toBeNull()
  })
  it('墙/地板颜色回退到首个样式', () => {
    expect(wallColor('night')).toBe('#232c3d')
    expect(wallColor('nope')).toBe('#232c3d')
    expect(floorColor('wood')).toBe('#4a382c')
  })
})
