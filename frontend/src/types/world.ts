import type { PetLifeEvent } from './pet'

export type SceneCode = 'HOME' | 'GARDEN' | 'BEACH'

/** 环境昼夜档（M1c 起由后端 environment 提供，含黎明）。 */
export type WorldPhase = 'DAWN' | 'DAY' | 'DUSK' | 'NIGHT'
/** 确定性天气；M2 起 METEOR（夜间流星短窗口）由后端 environment 输出。 */
export type WorldWeather = 'CLEAR' | 'CLOUDY' | 'RAIN' | 'SNOW' | 'WIND' | 'FOG' | 'METEOR'
export type WeatherOverride = 'AUTO' | WorldWeather
export type PhaseOverride = 'AUTO' | WorldPhase
export interface EnvironmentSelection { weather?: WeatherOverride; phase?: PhaseOverride; reset?: boolean }

/** 服务端环境快照：小屋 Pixi 背景按 phase + weather 选天空与光照档。 */
export interface WorldEnvironment {
  serverTime: number
  phase: WorldPhase
  weather: WorldWeather
  weatherUntil: number
  seed: number
  manual?: boolean
  weatherOverride?: WeatherOverride
  phaseOverride?: PhaseOverride
}

export interface Cell {
  x: number
  y: number
}
export interface WorldActor {
  form?: import('@/scene/core/petAtlas').PetForm
  interaction?: import('@/scene/core/interaction').InteractionSpec | null
  scene: SceneCode
  x: number
  y: number
  state: 'IDLE' | 'ACTING' | 'TRAVELING' | 'SLEEPING'
  activity: string
  activityLabel: string
  bubble: string | null
  startedAt: number
  endsAt: number | null
  /** Approach ends before the longer activity / cross-scene stage ends. */
  pathEndsAt?: number | null
  nextDecisionAt: number
  path: Cell[]
  /** HOME 探索时关联网页里的真实组件；其余活动为空。 */
  targetComponentId?: number | null
  travelPhase: 'APPROACH_EXIT' | 'CROSS_SCENE' | null
  targetScene: SceneCode | null
}
export interface WorldHotspot {
  interaction?: import('@/scene/core/interaction').InteractionSpec | null
  type: string
  name: string
  x: number
  y: number
}
export interface WorldPortal {
  target: SceneCode
  x: number
  y: number
}
export interface WorldPlacement {
  id: string
  kind: 'DECORATION' | 'BUILDING'
  template: string
  name: string
  x: number
  y: number
  width: number
  height: number
  source: 'PET' | 'USER'
  active: boolean
  createdAt: number
  sourceEventId: number | null
  takenOver: boolean
}
export interface WorldScene {
  code: SceneCode
  name: string
  width: number
  height: number
  version: number
  entry: Cell
  walkable: boolean[][]
  placements: WorldPlacement[]
  hotspots: WorldHotspot[]
  portals: WorldPortal[]
}
export type BuildingTemplate = 'reading_pavilion' | 'stargazing_deck'
export type ProposalDecision = 'ACCEPT' | 'DEFER' | 'REJECT' | 'CANCEL'
export interface WorldProposal {
  id: string
  template: BuildingTemplate
  name: string
  scene: 'GARDEN'
  x: number
  y: number
  width: number
  height: number
  revision: number
  status: 'PENDING' | 'DEFERRED' | 'REJECTED' | 'COMPLETED' | 'CANCELLED'
  reason: string
  benefit: string
  createdAt: number
  availableAt: number
  completedPlacementId: string | null
}
export interface WorldSnapshot {
  serverTime: number
  version: number
  actor: WorldActor
  scenes: WorldScene[]
  proposals: WorldProposal[]
  decorationsEnabled: boolean
  events: PetLifeEvent[]
  offlineNote: string | null
  collection?: string[]
  /** M1c：环境/天气；旧后端/旧测试数据没有该字段时按晴天处理。 */
  environment?: WorldEnvironment | null
}
