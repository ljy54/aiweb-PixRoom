import { describe, expect, it } from 'vitest'
import { isPixiScene } from '@/scene/pixiFlag'

describe('isPixiScene', () => {
  it('默认走 pixi，可显式回退', () => {
    expect(isPixiScene()).toBe(true)
    expect(isPixiScene('', undefined)).toBe(true)
    expect(isPixiScene('?renderer=legacy', 'pixi')).toBe(false)
    expect(isPixiScene('', 'legacy')).toBe(false)
  })
  it('query 参数优先于 env', () => {
    expect(isPixiScene('?renderer=pixi', 'legacy')).toBe(true)
    expect(isPixiScene('?renderer=legacy', 'pixi')).toBe(false)
  })
  it('非法/缺省值回退 env，未配置时默认 pixi', () => {
    expect(isPixiScene('?renderer=nope', 'legacy')).toBe(false)
    expect(isPixiScene('?renderer=nope', 'pixi')).toBe(true)
    expect(isPixiScene('?renderer=nope', undefined)).toBe(true)
  })
})
