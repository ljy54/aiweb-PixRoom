// 宠物/昼夜过渡的插值纯函数；jsdom 可测，不依赖 Pixi。
import { describe, expect, it } from 'vitest'
import {
  approach,
  approachTint,
  approachVec,
  tintFromHex,
  tintSettled,
  tintToHex,
} from '@/scene/core/interpolate'

describe('approach', () => {
  it('向目标收敛，dt=0 不动', () => {
    expect(approach(0, 100, 0, 100)).toBe(0)
    const half = approach(0, 100, 100, 100)
    expect(half).toBeGreaterThan(60)
    expect(half).toBeLessThan(70)
  })
  it('非法参数安全', () => {
    expect(approach(3, 5, Number.NaN, 100)).toBe(3)
    expect(approach(3, 5, -10, 100)).toBe(3)
  })
})

describe('approachVec / approachTint', () => {
  it('两个轴独立收敛', () => {
    const next = approachVec({ x: 0, y: 100 }, { x: 100, y: 0 }, 100, 100)
    expect(next.x).toBeGreaterThan(60)
    expect(next.y).toBeLessThan(40)
  })
  it('tint 通道与 alpha 一起收敛', () => {
    const next = approachTint({ r: 0, g: 0, b: 0, alpha: 0 }, { r: 255, g: 200, b: 100, alpha: 1 }, 100, 100)
    expect(next.r).toBeGreaterThan(150)
    expect(next.alpha).toBeGreaterThan(0.6)
  })
})

describe('tint helpers', () => {
  it('hex <-> tint', () => {
    expect(tintFromHex(0x0c1222, 0.32)).toEqual({ r: 12, g: 18, b: 34, alpha: 0.32 })
    expect(tintToHex({ r: 12, g: 18, b: 34, alpha: 0.32 })).toBe(0x0c1222)
  })
  it('settled 判定', () => {
    expect(tintSettled({ r: 10, g: 20, b: 30, alpha: 0.5 }, { r: 10, g: 20, b: 30, alpha: 0.5 })).toBe(true)
    expect(tintSettled({ r: 10, g: 20, b: 30, alpha: 0.5 }, { r: 60, g: 20, b: 30, alpha: 0.5 })).toBe(false)
  })
})
