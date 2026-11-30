import { describe, expect, it } from 'vitest'
import { clampCamera, fitCamera, screenToVirtual, zoomAt } from '@/scene/core/camera'

describe('camera', () => {
  it('大视口按整数倍放大并居中', () => {
    expect(fitCamera(320, 224, 960, 672)).toEqual({ zoom: 3, x: 0, y: 0 })
  })
  it('小视口 zoom=1 且居中显示整场景', () => {
    const c = fitCamera(320, 224, 160, 112)
    expect(c.zoom).toBe(1)
    expect(c).toEqual({ zoom: 1, x: 80, y: 56 })
  })
  it('clamp 不出场景边界', () => {
    expect(clampCamera({ zoom: 2, x: -50, y: 999 }, 320, 224, 320, 224)).toEqual({ zoom: 2, x: 0, y: 112 })
    expect(clampCamera({ zoom: 2, x: 500, y: 0 }, 320, 224, 640, 448)).toEqual({ zoom: 2, x: 0, y: 0 })
  })
  it('屏幕坐标转虚拟坐标', () => {
    expect(screenToVirtual({ zoom: 2, x: 10, y: 20 }, 640, 448, 100, 60)).toEqual({ x: 60, y: 50 })
  })
  it('以鼠标点为锚缩放', () => {
    const start = fitCamera(320, 224, 400, 300)
    const before = screenToVirtual(start, 400, 300, 200, 150)
    const next = zoomAt(start, 320, 224, 400, 300, 200, 150, 1)
    const after = screenToVirtual(next, 400, 300, 200, 150)
    expect(next.zoom).toBe(2)
    expect(after.x).toBeCloseTo(before.x, 5)
    expect(after.y).toBeCloseTo(before.y, 5)
  })
})
