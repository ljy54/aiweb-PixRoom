import { describe, expect, it } from 'vitest'
import {
  cameraCanvasSize,
  clampViewportCamera,
  panViewportCamera,
  viewportCameraDefaults,
  zoomViewportCamera,
} from '@/scene/core/camera'
import type { CameraViewport } from '@/scene/core/camera'

/** HOME 小屋的相机取景：320×224 窗口在 384×256 场景内。 */
const home: CameraViewport = {
  viewportWidth: 320,
  viewportHeight: 224,
  sceneWidth: 384,
  sceneHeight: 256,
  zooms: [2, 3, 4],
  defaultZoom: 3,
  defaultX: 32,
  defaultY: 16,
}

describe('viewport camera', () => {
  it('默认取景居中：32,16 / zoom 3', () => {
    expect(viewportCameraDefaults(home)).toEqual({ x: 32, y: 16, zoom: 3 })
  })

  it('clamp 限制平移边界与整数缩放档', () => {
    expect(clampViewportCamera({ x: -10, y: 99, zoom: 2 }, home)).toEqual({
      x: 0,
      y: 32,
      zoom: 2,
    })
    expect(clampViewportCamera({ x: 999, y: -5, zoom: 7 }, home)).toEqual({
      x: 64,
      y: 0,
      zoom: 4,
    })
    // 低于最小档/高于最大档都钳制到最近合法整数档
    expect(clampViewportCamera({ x: 10, y: 10, zoom: 1 }, home).zoom).toBe(2)
    expect(clampViewportCamera({ x: 10, y: 10, zoom: 3.4 }, home).zoom).toBe(3)
  })

  it('拖拽屏幕像素按 zoom 换算、内容跟随指针', () => {
    // 向左拖 60px（dx=-60）=> 视野右移 20 场景像素（zoom 3）
    expect(panViewportCamera({ x: 32, y: 16, zoom: 3 }, home, -60, 0)).toEqual({
      x: 52,
      y: 16,
      zoom: 3,
    })
    expect(panViewportCamera({ x: 32, y: 16, zoom: 3 }, home, 60, 0)).toEqual({
      x: 12,
      y: 16,
      zoom: 3,
    })
    expect(panViewportCamera({ x: 32, y: 16, zoom: 3 }, home, -9999, -9999)).toEqual({
      x: 64,
      y: 32,
      zoom: 3,
    })
  })

  it('缩放按 2/3/4 整数档，锚点下的场景坐标保持不动', () => {
    const start = { x: 32, y: 16, zoom: 3 }
    expect(zoomViewportCamera(start, home, 1).zoom).toBe(4)
    expect(zoomViewportCamera(start, home, -1).zoom).toBe(2)
    expect(zoomViewportCamera({ ...start, zoom: 4 }, home, 1).zoom).toBe(4)
    expect(zoomViewportCamera({ ...start, zoom: 2 }, home, -1).zoom).toBe(2)
    const anchored = zoomViewportCamera(start, home, 1, 160, 112)
    const before = { x: start.x + 160 / 3, y: start.y + 112 / 3 }
    const after = { x: anchored.x + 160 / 4, y: anchored.y + 112 / 4 }
    expect(after.x).toBeCloseTo(before.x, 5)
    expect(after.y).toBeCloseTo(before.y, 5)
  })

  it('canvas 尺寸 = 视口 × zoom', () => {
    expect(cameraCanvasSize({ x: 32, y: 16, zoom: 3 }, home)).toEqual({ width: 960, height: 672 })
    expect(cameraCanvasSize({ x: 0, y: 0, zoom: 2 }, home)).toEqual({ width: 640, height: 448 })
  })
})
