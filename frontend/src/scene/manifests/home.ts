import { placementPixel } from '@/features/studio/colorSlots'
import type { HomeStageInput, ScenePlacementView, SceneSnapshot } from '@/scene/core/types'
import { placementZIndex } from '@/scene/core/layerOrder'
import type { PixelComponent } from '@/types/component'

/** HOME 为 24×16（M1a 起）；GARDEN/BEACH 户外场景仍沿用 20×14。 */
export const HOME_GRID = { width: 24, height: 16 } as const

/** 1 网格 = 16 虚拟像素（vpx）。 */
export const VPX_PER_CELL = 16

export function homeVirtualSize(grid: { width: number; height: number } = HOME_GRID): {
  width: number
  height: number
} {
  return { width: grid.width * VPX_PER_CELL, height: grid.height * VPX_PER_CELL }
}

function isRotated(rotation: number): boolean {
  return rotation === 90 || rotation === 270
}

export function homeLampParts(component: PixelComponent): string[] {
  const configured = component.interactions?.filter((point) => point.type === 'TOGGLE_LAMP') ?? []
  const parts = component.parts ?? []
  const matches = parts.filter((part) => configured.some((point) => point.partKey === part.partKey))
  if (matches.length) return matches.map((part) => part.partKey)

  const isLamp = configured.length > 0 || /台灯|落地灯|lamp/i.test([component.name, ...component.tags].join(' '))
  return isLamp && parts.some((part) => part.partKey === 'light') ? ['light'] : []
}

/** 把小屋舞台输入转换成与渲染器解耦的纯数据快照。 */
export function buildHomeSnapshot(input: HomeStageInput): SceneSnapshot {
  const components = new Map(input.components.map((component) => [component.id, component]))
  const grid = { width: input.width, height: input.height }
  const placements: ScenePlacementView[] = []
  for (const placement of input.placements) {
    const component = components.get(placement.componentId)
    if (!component) continue
    const rotated = isRotated(placement.rotation)
    placements.push({
      key: placement.key,
      componentId: placement.componentId,
      x: placement.x,
      y: placement.y,
      w: rotated ? component.footprintH : component.footprintW,
      h: rotated ? component.footprintW : component.footprintH,
      rotation: placement.rotation,
      layer: placement.layer,
      zIndex: placementZIndex(placement.layer, placement.y, placement.zIndex),
      pixel: placementPixel(component,placement.paletteOverride),
      paletteOverride: {...component.colorSlots?.values,...placement.paletteOverride},
      colorSlots: component.colorSlots,
      parts: component.parts,
      lampParts: homeLampParts(component),
    })
  }
  return {
    code: 'HOME',
    grid,
    virtual: homeVirtualSize(grid),
    wallStyle: input.wallStyle,
    floorStyle: input.floorStyle,
    placements,
    pet: input.petPose,
    dayPhase: input.dayPhase,
    environment: input.environment ?? null,
  }
}
