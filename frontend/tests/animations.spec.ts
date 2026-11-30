import { describe, expect, it } from 'vitest'
import {
  animationsMotion,
  animationsStill,
  birdPath,
  driftOffset,
  parallaxOffset,
  parallaxWorldOffset,
  resolveAnimations,
  swayOffset,
  twinkleFactor,
  waterFrame,
  waveAlpha,
} from '@/scene/core/animations'
import type { AnimBounds } from '@/scene/core/animations'

const camera = { x: 32, y: 16, zoom: 3 }
const bounds: AnimBounds = { x: 0, y: 0, width: 384, height: 256 }

describe('parallaxOffset', () => {
  it('factor=1 与主场景容器位移一致，factor 越小移动越慢', () => {
    expect(parallaxOffset(camera, 1, 1)).toEqual({ x: -96, y: -48 })
    expect(parallaxOffset(camera, 0.5, 0.25)).toEqual({ x: -48, y: -12 })
    expect(parallaxOffset(camera, 0, 0)).toEqual({ x: 0, y: 0 })
    // factor>1 表示前景比场景更快
    expect(parallaxOffset(camera, 2, 2)).toEqual({ x: -192, y: -96 })
  })

  it('world 容器内使用的额外位移与屏幕位移等价', () => {
    const offset = parallaxWorldOffset(camera, 0.5, 0.25)
    const screen = parallaxOffset(camera, 0.5, 0.25)
    expect((offset.x - camera.x) * camera.zoom).toBeCloseTo(screen.x, 10)
    expect((offset.y - camera.y) * camera.zoom).toBeCloseTo(screen.y, 10)
    expect(offset).toEqual({ x: 16, y: 12 })
  })

  it('相机值连续变化时偏移线性、无跳变（clamp 后不抖动）', () => {
    const samples = []
    for (let x = 63.5; x <= 64.5 + 1e-9; x += 0.25) {
      samples.push(parallaxOffset({ x, y: 16, zoom: 3 }, 0.5, 0.5).x)
    }
    for (let index = 1; index < samples.length; index++) {
      expect(samples[index]! - samples[index - 1]!).toBeCloseTo(-0.25 * 3 * 0.5, 10)
    }
  })

  it('非法相机值不会产生 NaN（静默归零）', () => {
    expect(parallaxOffset({ x: Number.NaN, y: Infinity, zoom: 3 } as never, 0.5, 0.5)).toEqual({
      x: 0,
      y: 0,
    })
    expect(parallaxOffset({ x: 10, y: 10, zoom: 0 } as never, 0.5, 0.5)).toEqual({ x: 0, y: 0 })
    expect(parallaxOffset(camera, Number.NaN, Number.POSITIVE_INFINITY)).toEqual({ x: 0, y: 0 })
  })
})

describe('waterFrame', () => {
  it('按整数帧步进并在 frames 内循环', () => {
    expect(waterFrame(0, 3, 800)).toBe(0)
    expect(waterFrame(799, 3, 800)).toBe(0)
    expect(waterFrame(800, 3, 800)).toBe(1)
    expect(waterFrame(1599, 3, 800)).toBe(1)
    expect(waterFrame(1600, 3, 800)).toBe(2)
    expect(waterFrame(2400, 3, 800)).toBe(0)
  })

  it('负时间也能回卷到合法帧', () => {
    expect(waterFrame(-800, 3, 800)).toBe(2)
  })

  it('返回 0..frames-1 的整数', () => {
    for (let t = 0; t <= 5000; t += 37) {
      const frame = waterFrame(t, 4, 500)
      expect(Number.isInteger(frame)).toBe(true)
      expect(frame).toBeGreaterThanOrEqual(0)
      expect(frame).toBeLessThanOrEqual(3)
    }
  })

  it('非法参数不崩溃（0 帧 / 0 周期 / NaN）', () => {
    expect(waterFrame(100, 0, 800)).toBe(0)
    expect(waterFrame(100, -3, 800)).toBe(0)
    expect(waterFrame(100, Number.NaN, 800)).toBe(0)
    expect(waterFrame(0, 3, 0)).toBe(0)
    expect(waterFrame(Number.NaN, 3, 800)).toBe(0)
  })
})

describe('waveAlpha', () => {
  it('返回 0..1 的整数档透明度（像素风）', () => {
    const allowed = new Set([0, 0.25, 0.5, 0.75, 1])
    for (let t = 0; t <= 4800; t += 150) {
      const alpha = waveAlpha(t, 2400, 0.2)
      expect(alpha).toBeGreaterThanOrEqual(0)
      expect(alpha).toBeLessThanOrEqual(1)
      expect(allowed.has(alpha)).toBe(true)
    }
  })

  it('按 periodMs 周期循环且确定性', () => {
    for (const t of [0, 300, 900, 1500]) {
      expect(waveAlpha(t, 2400, 0.2)).toBe(waveAlpha(t + 2400, 2400, 0.2))
      expect(waveAlpha(t, 2400, 0.2)).toBe(waveAlpha(t, 2400, 0.2))
    }
  })

  it('非法参数不崩溃', () => {
    expect(waveAlpha(100, 0, 0)).toBe(0)
    expect(waveAlpha(100, Number.NaN, 0)).toBe(0)
    expect(waveAlpha(Number.NaN, 2400, 0)).toBe(0)
  })
})

describe('driftOffset', () => {
  it('按速度循环位移，范围 0..spanPx', () => {
    expect(driftOffset(0, 10, 100)).toBe(0)
    expect(driftOffset(1000, 10, 100)).toBeCloseTo(10, 10)
    expect(driftOffset(5000, 10, 100)).toBeCloseTo(50, 10)
    expect(driftOffset(10000, 10, 100)).toBeCloseTo(0, 10)
    expect(driftOffset(15000, 10, 100)).toBeCloseTo(50, 10)
    for (let t = 0; t <= 20000; t += 333) {
      const value = driftOffset(t, 17, 96)
      expect(value).toBeGreaterThanOrEqual(0)
      expect(value).toBeLessThan(96)
    }
  })

  it('负速度同样回卷到正值', () => {
    expect(driftOffset(1000, -10, 100)).toBeCloseTo(90, 10)
  })

  it('非法参数不崩溃', () => {
    expect(driftOffset(100, 10, 0)).toBe(0)
    expect(driftOffset(100, 10, -5)).toBe(0)
    expect(driftOffset(100, Number.NaN, 100)).toBe(0)
    expect(driftOffset(Number.NaN, 10, 100)).toBe(0)
  })
})

describe('birdPath', () => {
  it('相同入参输出恒等，不同 seed 输出不同（确定性/可 seed）', () => {
    const first = birdPath(1234, bounds, 9000, 7)
    expect(birdPath(1234, bounds, 9000, 7)).toEqual(first)
    const other = birdPath(1234, bounds, 9000, 8)
    expect(other).not.toEqual(first)
    expect(typeof first.flip).toBe('boolean')
  })

  it('按 periodMs 无缝循环', () => {
    const start = birdPath(0, bounds, 9000, 7)
    expect(birdPath(9000, bounds, 9000, 7)).toEqual(start)
    expect(birdPath(18000, bounds, 9000, 7)).toEqual(start)
    for (const t of [0, 1500, 4000, 7500]) {
      expect(birdPath(t, bounds, 9000, 7)).toEqual(birdPath(t + 9000, bounds, 9000, 7))
    }
  })

  it('路径留在 bounds（含出入场边距）内，y 不越界', () => {
    const margin = Math.max(8, bounds.width * 0.08)
    for (let t = 0; t <= 9000; t += 250) {
      const pose = birdPath(t, bounds, 9000, 7)
      expect(pose.x).toBeGreaterThanOrEqual(bounds.x - margin - 1e-9)
      expect(pose.x).toBeLessThanOrEqual(bounds.x + bounds.width + margin + 1e-9)
      expect(pose.y).toBeGreaterThanOrEqual(bounds.y - 1e-9)
      expect(pose.y).toBeLessThanOrEqual(bounds.y + bounds.height + 1e-9)
    }
  })

  it('非法参数不崩溃（0 周期静止 / NaN bounds）', () => {
    expect(birdPath(500, bounds, 0, 7)).toEqual(birdPath(0, bounds, 0, 7))
    const safe = birdPath(500, { x: Number.NaN, y: Number.NaN, width: Number.NaN, height: 0 }, 9000, Number.NaN)
    expect(Number.isFinite(safe.x)).toBe(true)
    expect(Number.isFinite(safe.y)).toBe(true)
    expect(typeof safe.flip).toBe('boolean')
  })
})

describe('swayOffset', () => {
  it('返回 -amplitude..amplitude 的摆动值', () => {
    expect(swayOffset(250, 10, 1000, 0)).toBeCloseTo(10, 10)
    expect(swayOffset(750, 10, 1000, 0)).toBeCloseTo(-10, 10)
    for (let t = 0; t <= 3000; t += 50) {
      const value = swayOffset(t, 6, 1000, 0.1)
      expect(value).toBeGreaterThanOrEqual(-6)
      expect(value).toBeLessThanOrEqual(6)
    }
  })

  it('按 period 周期循环、确定性；phase 可偏移波形', () => {
    expect(swayOffset(300, 6, 1200, 0.2)).toBeCloseTo(swayOffset(1500, 6, 1200, 0.2), 10)
    expect(swayOffset(300, 6, 1200, 0.2)).toBe(swayOffset(300, 6, 1200, 0.2))
    expect(swayOffset(0, 6, 1200, 0)).toBeCloseTo(0, 10)
    expect(swayOffset(0, 6, 1200, 0.25)).toBeCloseTo(6, 10)
    // 语义与 homeLayers.curtainSwayPx 相同：amplitude * sin(2π(t/period + phase))
    expect(swayOffset(0, 4, 5200, 0.125)).toBeCloseTo(4 * Math.SQRT1_2, 6)
  })

  it('非法参数不崩溃（0 振幅 / 0 周期 / NaN）', () => {
    expect(swayOffset(100, 0, 1000, 0)).toBe(0)
    expect(swayOffset(100, 10, 0, 0)).toBe(0)
    expect(swayOffset(Number.NaN, 10, 1000, 0)).toBe(0)
    expect(swayOffset(100, Number.NaN, 1000, 0)).toBe(0)
  })
})

describe('twinkleFactor', () => {
  it('返回 1±amplitude 的闪烁系数', () => {
    expect(twinkleFactor(250, 1000, 0.2, 0)).toBeCloseTo(1.2, 10)
    expect(twinkleFactor(750, 1000, 0.2, 0)).toBeCloseTo(0.8, 10)
    for (let t = 0; t <= 3000; t += 50) {
      const value = twinkleFactor(t, 2400, 0.15, 0.3)
      expect(value).toBeGreaterThanOrEqual(0.85 - 1e-9)
      expect(value).toBeLessThanOrEqual(1.15 + 1e-9)
    }
  })

  it('按 period 周期循环、确定性', () => {
    expect(twinkleFactor(500, 2400, 0.15, 0.3)).toBeCloseTo(twinkleFactor(2900, 2400, 0.15, 0.3), 10)
    expect(twinkleFactor(500, 2400, 0.15, 0.3)).toBe(twinkleFactor(500, 2400, 0.15, 0.3))
  })

  it('非法参数不崩溃（0 振幅→1 / 0 周期→1 / NaN→1）', () => {
    expect(twinkleFactor(100, 1000, 0, 0)).toBe(1)
    expect(twinkleFactor(100, 0, 0.2, 0)).toBe(1)
    expect(twinkleFactor(Number.NaN, 1000, 0.2, 0)).toBe(1)
    expect(twinkleFactor(100, Number.NaN, 0.2, 0)).toBe(1)
  })
})

describe('reduced-motion 静态化参数', () => {
  it('animationsStill 全零、animationsMotion 有默认动态参数', () => {
    const still = animationsStill()
    expect(still).toEqual({
      parallaxFactorX: 0,
      parallaxFactorY: 0,
      swayAmplitudePx: 0,
      swayPeriodMs: 0,
      twinkleAmplitude: 0,
      twinklePeriodMs: 0,
      driftSpeedPxPerSec: 0,
      waterPeriodMs: 0,
      birdPeriodMs: 0,
    })
    const motion = animationsMotion()
    expect(motion.parallaxFactorX).toBeGreaterThan(0)
    expect(motion.parallaxFactorX).toBeLessThanOrEqual(1)
    expect(motion.swayAmplitudePx).toBeGreaterThan(0)
    expect(motion.twinkleAmplitude).toBeGreaterThan(0)
    expect(motion.waterPeriodMs).toBeGreaterThan(0)
    expect(motion.birdPeriodMs).toBeGreaterThan(0)
    expect(animationsStill()).not.toBe(animationsStill())
  })

  it('resolveAnimations 按 reduced-motion 返回静态/动态参数', () => {
    expect(resolveAnimations(true)).toEqual(animationsStill())
    expect(resolveAnimations(false)).toEqual(animationsMotion())
    expect(resolveAnimations()).toEqual(animationsMotion())
  })

  it('静态参数关闭视差/循环/闪烁', () => {
    const still = animationsStill()
    expect(parallaxOffset(camera, still.parallaxFactorX, still.parallaxFactorY)).toEqual({ x: 0, y: 0 })
    expect(swayOffset(1234, still.swayAmplitudePx, still.swayPeriodMs, 0.3)).toBe(0)
    expect(twinkleFactor(1234, still.twinklePeriodMs, still.twinkleAmplitude, 0.3)).toBe(1)
    expect(driftOffset(1234, still.driftSpeedPxPerSec, 96)).toBe(0)
    expect(waterFrame(1234, 3, still.waterPeriodMs)).toBe(0)
    expect(birdPath(1234, bounds, still.birdPeriodMs, 7)).toEqual(birdPath(0, bounds, 0, 7))
  })
})
