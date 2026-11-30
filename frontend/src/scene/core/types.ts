import type { PixelData } from '@/types/api'
import type { PixelComponent } from '@/types/component'
import type { PlacementDraft } from '@/types/room'
import type { WorldEnvironment } from '@/types/world'
import type { PetPose } from '@/lib/petPose'
import type { DayPhase } from '@/lib/dayPhase'

/** 舞台上的一件摆放物：已完成 footprint 旋转换算与 legacy zIndex 计算。 */
export interface ScenePlacementView {
  parts?: import('./parts').ComponentPart[]
  lampParts?: string[]
  paletteOverride?: Record<string,string>
  colorSlots?: import('@/features/studio/colorSlots').ColorSlots | null
  key: string
  componentId: number
  x: number
  y: number
  w: number
  h: number
  rotation: number
  layer: number
  zIndex: number
  pixel: PixelData
}

/** 渲染器唯一输入：一次快照即一帧完整场景，不含任何 Vue/Pixi 依赖。 */
export interface SceneSnapshot {
  code: string
  grid: { width: number; height: number }
  virtual: { width: number; height: number }
  wallStyle: string
  floorStyle: string
  placements: ScenePlacementView[]
  pet: PetPose | null
  dayPhase: DayPhase | null
  /** 服务端环境/天气；缺省时退回 dayPhase（固定晴天）。 */
  environment?: WorldEnvironment | null
}

/** 场景清单：网格/视觉尺寸与默认表现参数。 */
export interface SceneManifest {
  code: string
  grid: { width: number; height: number }
  virtual: { width: number; height: number }
}

/** 小屋舞台的原始输入（与 `RoomStage` props 同形）。 */
export interface HomeStageInput {
  width: number
  height: number
  wallStyle: string
  floorStyle: string
  placements: PlacementDraft[]
  components: PixelComponent[]
  petPose: PetPose | null
  dayPhase: DayPhase | null
  /** 可选：服务端环境/天气（M1c）。 */
  environment?: WorldEnvironment | null
}
