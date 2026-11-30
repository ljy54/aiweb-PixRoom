import { describe, expect, it } from 'vitest'
import {
  GARDEN_GRID,
  GARDEN_PROFILE,
  GARDEN_VIRTUAL,
  buildGardenSnapshot,
  buildOutdoorSnapshot,
} from '@/scene/manifests/garden'
import {
  BEACH_GRID,
  BEACH_PROFILE,
  BEACH_VIRTUAL,
  buildBeachSnapshot,
} from '@/scene/manifests/beach'
import type { WorldEnvironment, WorldScene } from '@/types/world'

const pose = { x: 3.5, y: 9, facing: 'right', state: 'IDLE', bubble: '嗨' } as const
const environment: WorldEnvironment = {
  serverTime: 1,
  phase: 'NIGHT',
  weather: 'RAIN',
  weatherUntil: 2,
  seed: 3,
}
const scene = (code: 'GARDEN' | 'BEACH') =>
  ({
    code,
    name: code,
    // 后端 24×16 迁移尚未重启生效时仍可能是 20×14；前端快照按 manifest 24×16 走
    width: 20,
    height: 14,
    version: 1,
    entry: { x: 1, y: 10 },
    walkable: [],
    placements: [],
    hotspots: [],
    portals: [],
  }) as unknown as WorldScene

describe('outdoor scene manifests（M2，24×16）', () => {
  it('GARDEN / BEACH 网格与虚拟尺寸', () => {
    expect(GARDEN_GRID).toEqual({ width: 24, height: 16 })
    expect(GARDEN_VIRTUAL).toEqual({ width: 384, height: 256 })
    expect(BEACH_GRID).toEqual({ width: 24, height: 16 })
    expect(BEACH_VIRTUAL).toEqual({ width: 384, height: 256 })
    expect(GARDEN_PROFILE).toMatchObject({
      code: 'GARDEN',
      camera: true,
      effectsMask: 'screen',
      layersUrl: 'scene/garden/layers.json',
    })
    expect(BEACH_PROFILE).toMatchObject({
      code: 'BEACH',
      camera: true,
      effectsMask: 'screen',
      layersUrl: 'scene/beach/layers.json',
    })
  })

  it('buildGardenSnapshot：code/grid/virtual/空 placements/宠物与天气透传', () => {
    const snapshot = buildGardenSnapshot({
      scene: scene('GARDEN'),
      petPose: pose,
      dayPhase: 'NIGHT',
      environment,
    })
    expect(snapshot).toMatchObject({
      code: 'GARDEN',
      grid: { width: 24, height: 16 },
      virtual: { width: 384, height: 256 },
      placements: [],
      pet: pose,
      dayPhase: 'NIGHT',
      environment,
    })
  })

  it('buildBeachSnapshot：code=BEACH，无宠物/无 environment 也可用', () => {
    const snapshot = buildBeachSnapshot({
      scene: scene('BEACH'),
      petPose: null,
      dayPhase: 'DAY',
    })
    expect(snapshot.code).toBe('BEACH')
    expect(snapshot.pet).toBeNull()
    expect(snapshot.dayPhase).toBe('DAY')
    expect(snapshot.environment).toBeNull()
    expect(snapshot.placements).toEqual([])
  })

  it('buildOutdoorSnapshot 与 profile 解耦：同一输入按 profile 产出不同 code/grid', () => {
    const snapshot = buildOutdoorSnapshot(
      { code: 'BEACH', grid: { width: 24, height: 16 }, virtual: { width: 384, height: 256 } },
      { scene: scene('GARDEN'), petPose: pose, dayPhase: 'DUSK', environment: null },
    )
    expect(snapshot.code).toBe('BEACH')
    expect(snapshot.grid).toEqual({ width: 24, height: 16 })
    expect(snapshot.virtual).toEqual({ width: 384, height: 256 })
    expect(snapshot.dayPhase).toBe('DUSK')
  })
})
