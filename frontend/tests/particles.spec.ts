import { describe, expect, it } from 'vitest'
import {
  createFxState,
  mulberry32,
  nextRandom,
  particleCountFor,
  stepFxState,
  summarizeFx,
  weatherFxFor,
} from '@/scene/core/particles'
import type { FxConfig, FxKind } from '@/scene/core/particles'

const bounds = { x: 140, y: 40, width: 112, height: 88 }
const config = (kind: FxKind, seed = 7, reducedMotion = false): FxConfig => ({
  kind,
  seed,
  bounds,
  reducedMotion,
})

describe('weatherFxFor', () => {
  it('按天气/昼夜映射粒子种类', () => {
    expect(weatherFxFor('RAIN', 'DAY')).toBe('rain')
    expect(weatherFxFor('RAIN', 'NIGHT')).toBe('rain')
    expect(weatherFxFor('SNOW', 'NIGHT')).toBe('snow')
    expect(weatherFxFor('WIND', 'DAY')).toBe('wind')
    expect(weatherFxFor('FOG', 'DUSK')).toBe('fog')
    expect(weatherFxFor('CLEAR', 'NIGHT')).toBe('fireflies')
    expect(weatherFxFor('CLEAR', 'DAY')).toBe('none')
    expect(weatherFxFor('CLOUDY', 'NIGHT')).toBe('none')
    expect(weatherFxFor('METEOR', 'NIGHT')).toBe('meteor')
    expect(weatherFxFor('METEOR', 'DAY')).toBe('none')
    expect(weatherFxFor(null, null)).toBe('none')
    // 大小写不敏感；未知值按无粒子处理
    expect(weatherFxFor('rain', 'night')).toBe('rain')
    expect(weatherFxFor('nope', 'NIGHT')).toBe('none')
  })
})

describe('mulberry32 确定性', () => {
  it('相同 seed 序列恒等且落在 [0,1)', () => {
    const a = mulberry32(12345)
    const b = mulberry32(12345)
    const seqA = Array.from({ length: 6 }, () => a())
    const seqB = Array.from({ length: 6 }, () => b())
    expect(seqA).toEqual(seqB)
    for (const value of seqA) {
      expect(value).toBeGreaterThanOrEqual(0)
      expect(value).toBeLessThan(1)
    }
  })

  it('不同 seed 序列不同', () => {
    expect(mulberry32(1)()).not.toBe(mulberry32(2)())
  })

  it('nextRandom 是纯函数', () => {
    const first = nextRandom(42)
    const second = nextRandom(42)
    expect(first).toEqual(second)
    expect(first.value).not.toBe(nextRandom(43).value)
    expect(first.state).not.toBe(42)
  })
})

describe('createFxState / stepFxState', () => {
  it('相同 seed 的状态恒等，不同 seed 状态不同', () => {
    expect(createFxState(config('rain'))).toEqual(createFxState(config('rain')))
    expect(createFxState(config('rain', 7))).not.toEqual(createFxState(config('rain', 8)))
  })

  it('粒子数覆盖各类型，reducedMotion 数量减半', () => {
    for (const kind of ['rain', 'snow', 'wind', 'fireflies', 'meteor', 'fog'] as const) {
      const full = createFxState(config(kind))
      const reduced = createFxState(config(kind, 7, true))
      expect(full.particles.length).toBe(particleCountFor(kind, false))
      expect(reduced.particles.length).toBe(particleCountFor(kind, true))
      expect(reduced.particles.length).toBe(Math.ceil(full.particles.length / 2))
      expect(full.particles.length).toBeGreaterThan(0)
    }
    expect(createFxState(config('none')).particles).toEqual([])
    expect(particleCountFor('none', false)).toBe(0)
  })

  it('相同 seed + dt 序列结果恒等（环境 seed 可复现）', () => {
    let a = createFxState(config('rain'))
    let b = createFxState(config('rain'))
    for (const dt of [16, 16, 33, 8, 50, 16]) {
      a = stepFxState(a, dt)
      b = stepFxState(b, dt)
    }
    expect(a).toEqual(b)
    expect(a.timeMs).toBe(b.timeMs)
  })

  it('粒子出界循环回边界内', () => {
    let state = createFxState(config('rain'))
    for (let index = 0; index < 600; index++) state = stepFxState(state, 16)
    for (const particle of state.particles) {
      expect(particle.x).toBeGreaterThanOrEqual(0)
      expect(particle.x).toBeLessThanOrEqual(bounds.width)
      expect(particle.y).toBeGreaterThanOrEqual(0)
      expect(particle.y).toBeLessThanOrEqual(bounds.height)
    }
  })

  it('非法/超大 dt 被钳制，不会瞬移', () => {
    const state = createFxState(config('snow'))
    expect(stepFxState(state, Number.NaN)).toEqual(state)
    expect(stepFxState(state, -5).timeMs).toBe(state.timeMs)
    expect(stepFxState(state, 10_000).timeMs - state.timeMs).toBeLessThanOrEqual(100)
  })

  it('summarizeFx 返回 kind/count/reducedMotion', () => {
    const state = createFxState(config('meteor', 7, true))
    expect(summarizeFx(state)).toEqual({ kind: 'meteor', count: 5, reducedMotion: true })
    expect(summarizeFx(null)).toEqual({ kind: 'none', count: 0, reducedMotion: false })
  })
})
