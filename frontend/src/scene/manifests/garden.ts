import type { SceneSnapshot } from '@/scene/core/types'
import type { PetPose } from '@/lib/petPose'
import type { DayPhase } from '@/lib/dayPhase'
import type { WorldEnvironment, WorldScene } from '@/types/world'

/**
 * M2：GARDEN / BEACH 与 HOME 统一为 24×16（384×256 vpx）。
 * 前端 manifest 只描述视觉表现；可走区/热点/门户仍以服务端快照为准。
 */
export const GARDEN_GRID = { width: 24, height: 16 } as const
export const GARDEN_VIRTUAL = { width: 384, height: 256 } as const

/** 户外场景的渲染 profile（渲染器按 snapshot.code 取；相机语义与 HOME 一致）。 */
export interface OutdoorSceneProfile {
  code: 'GARDEN' | 'BEACH'
  grid: { width: number; height: number }
  virtual: { width: number; height: number }
  /** layers.json 路径（相对 public/，不含前导斜杠）。 */
  layersUrl: string
  /** M2 已确认：户外启用与 HOME 相同的视口相机（320×224 取景 + 整数缩放）。 */
  camera: boolean
  /** 粒子裁剪：户外全屏（HOME 为窗洞）。 */
  effectsMask: 'screen'
  /** 地面起始 vpx（户外为 0；保留给 DOM 层校准）。 */
  groundOffset: number
}

export const GARDEN_PROFILE: OutdoorSceneProfile = {
  code: 'GARDEN',
  grid: GARDEN_GRID,
  virtual: GARDEN_VIRTUAL,
  layersUrl: 'scene/garden/layers.json',
  camera: true,
  effectsMask: 'screen',
  groundOffset: 0,
}

/** 户外舞台输入（与 legacy OutdoorStage 的 props 同源）。 */
export interface OutdoorStageInput {
  scene: WorldScene
  petPose: PetPose | null
  dayPhase: DayPhase | null
  environment?: WorldEnvironment | null
}

/**
 * 由 WorldScene 构造渲染器快照（纯函数）：
 * - grid/virtual 用前端 manifest（M2 已确认 24×16），不依赖服务端 room 尺寸；
 * - placements 传空数组：户外摆件仍由 DOM overlay（WorldAsset）渲染，不在 canvas 重绘；
 * - pet/dayPhase/environment 透传，昼夜/天气/粒子由渲染器统一处理。
 */
export function buildOutdoorSnapshot(
  profile: Pick<OutdoorSceneProfile, 'code' | 'grid' | 'virtual'>,
  input: OutdoorStageInput,
): SceneSnapshot {
  return {
    code: profile.code,
    grid: { width: profile.grid.width, height: profile.grid.height },
    virtual: { width: profile.virtual.width, height: profile.virtual.height },
    // 分层背景由 SceneBackdrop 接管；这里只给旧程序化背景兜底的样式名。
    wallStyle: profile.code === 'GARDEN' ? 'garden' : 'beach',
    floorStyle: profile.code === 'GARDEN' ? 'grass' : 'sand',
    placements: [],
    pet: input.petPose,
    dayPhase: input.dayPhase,
    environment: input.environment ?? null,
  }
}

/** GARDEN 的渲染快照。 */
export function buildGardenSnapshot(input: OutdoorStageInput): SceneSnapshot {
  return buildOutdoorSnapshot(GARDEN_PROFILE, input)
}
