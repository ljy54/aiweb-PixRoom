import type { SceneSnapshot } from '@/scene/core/types'
import type { OutdoorSceneProfile, OutdoorStageInput } from './garden'
import { buildOutdoorSnapshot } from './garden'

/** M2：BEACH 与 GARDEN / HOME 统一为 24×16（384×256 vpx）。 */
export const BEACH_GRID = { width: 24, height: 16 } as const
export const BEACH_VIRTUAL = { width: 384, height: 256 } as const

export const BEACH_PROFILE: OutdoorSceneProfile = {
  code: 'BEACH',
  grid: BEACH_GRID,
  virtual: BEACH_VIRTUAL,
  layersUrl: 'scene/beach/layers.json',
  camera: true,
  effectsMask: 'screen',
  groundOffset: 0,
}

/** BEACH 的渲染快照（与 GARDEN 共用同一套纯函数构造器）。 */
export function buildBeachSnapshot(input: OutdoorStageInput): SceneSnapshot {
  return buildOutdoorSnapshot(BEACH_PROFILE, input)
}
