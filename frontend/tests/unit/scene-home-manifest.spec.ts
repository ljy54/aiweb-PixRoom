import { describe, expect, it } from 'vitest'
import { HOME_GRID, VPX_PER_CELL, homeVirtualSize, buildHomeSnapshot, homeLampParts } from '@/scene/manifests/home'
import { placementZIndex } from '@/scene/core/layerOrder'
import { componentParts, type ComponentPart } from '@/scene/core/parts'
import type { PixelComponent } from '@/types/component'

const pixel = { width: 2, height: 2, palette: ['#00000000', '#ffffff'], data: [0, 1, 1, 0] }
const component = {
  id: 7,
  name: '小桌',
  category: 'FURNITURE',
  width: 2,
  height: 2,
  pixel,
  anchorX: 0,
  anchorY: 0,
  footprintW: 2,
  footprintH: 1,
  layer: 3,
  tags: [],
} as PixelComponent
const placement = { key: 'p-1', componentId: 7, x: 3, y: 9, layer: 3, rotation: 90, zIndex: 1 } as never

describe('home scene snapshot', () => {
  it('HOME 24×16 虚拟尺寸', () => {
    expect(HOME_GRID).toEqual({ width: 24, height: 16 })
    expect(VPX_PER_CELL).toBe(16)
    expect(homeVirtualSize()).toEqual({ width: 384, height: 256 })
  })
  it('旋转 90 时宽高交换', () => {
    const s = buildHomeSnapshot({
      width: 20,
      height: 14,
      wallStyle: 'night',
      floorStyle: 'wood',
      placements: [placement],
      components: [component],
      petPose: null,
      dayPhase: 'NIGHT',
    })
    expect(s.placements).toHaveLength(1)
    expect(s.placements[0]).toMatchObject({ key: 'p-1', componentId: 7, x: 3, y: 9, w: 1, h: 2, rotation: 90 })
    expect(s.pet).toBeNull()
    expect(s.dayPhase).toBe('NIGHT')
  })
  it('缺失组件被过滤，空房间合法', () => {
    const s = buildHomeSnapshot({
      width: 20,
      height: 14,
      wallStyle: 'night',
      floorStyle: 'wood',
      placements: [placement],
      components: [],
      petPose: null,
      dayPhase: null,
    })
    expect(s.placements).toEqual([])
  })
  it('zIndex 与 legacy 公式一致', () => {
    expect(placementZIndex(3, 9, 1)).toBe(100 + 300 + 18 + 1)
    expect(placementZIndex(2, 0, 0)).toBe(300)
  })

  it('只标记灯光部件，兼容带灯罩动画的旧家具', () => {
    const body = componentParts(pixel)[0]!
    const light: ComponentPart = { ...body, partKey: 'light', animType: 'FRAME' }
    const parts = [body, light]
    expect(homeLampParts({ ...component, name: '落地灯', parts })).toEqual(['light'])
    expect(homeLampParts({ ...component, parts })).toEqual([])

    const shade = { ...light, partKey: 'shade' }
    expect(homeLampParts({
      ...component,
      parts: [body, shade],
      interactions: [{ type: 'TOGGLE_LAMP', partKey: 'shade', anchorDx: 0, anchorDy: 0 }],
    })).toEqual(['shade'])
  })
})
