import type { SceneCode, WorldActor } from './world'

/** 生活引擎模式：AI 由模型规划；LEGACY 为旧规则回退；PAUSED/OFFLINE 不产生新计划。 */
export type LifeMode = 'AI' | 'LEGACY' | 'PAUSED' | 'OFFLINE'

/** 连接状态说明的是生活引擎，不是角色情绪；非 OK 时只能作为系统状态展示。 */
export type LifeConnectionState = 'OK' | 'DEGRADED' | 'OFFLINE' | 'PAUSED'

export type LifeThoughtKind = 'INTENTION' | 'REFLECTION' | 'QUESTION'
export type LifeThoughtStatus = 'ACTIVE' | 'EXPIRED' | 'CANCELLED'

export type LifePlanStatus =
  | 'PENDING'
  | 'RUNNING'
  | 'SUCCEEDED'
  | 'FAILED'
  | 'CANCELLED'
  | 'EXPIRED'
export type LifePlanOrigin = 'MODEL' | 'USER'
export type LifePlanStepType = 'TRAVEL' | 'ACTIVITY' | 'WAIT' | 'DECORATE' | 'PROPOSE_BUILDING'
export type LifePlanStepStatus = 'PENDING' | 'RUNNING' | 'SUCCEEDED' | 'FAILED' | 'CANCELLED'

/** 当前场景沿用私人世界的场景码，避免出现第二套位置枚举。 */
export type LifeScene = SceneCode
/** 生活状态里的 actor 就是世界 actor（camelCase、epoch 毫秒）。 */
export type LifeActor = WorldActor

export interface LifeConnection {
  state: LifeConnectionState
  /** 仅 DEGRADED/OFFLINE/PAUSED 时可能有值；null/缺省表示没有额外交代。 */
  notice?: string | null
  nextWakeAt?: number | null
  lastRunAt?: number | null
  lastFailureAt?: number | null
}

export interface LifeThought {
  id: number
  text: string
  kind: LifeThoughtKind
  status: LifeThoughtStatus
  createdAt: number
  expiresAt: number
  personaVersion?: string | null
  planId?: number | null
}

export interface LifePlanStep {
  index: number
  type: LifePlanStepType
  label: string
  status: LifePlanStepStatus
}

export interface LifePlan {
  id: number
  goal: string
  status: LifePlanStatus
  origin: LifePlanOrigin
  /** 服务端给出的诚实时态文案，例如“正在回小屋”“准备歇一会儿”。 */
  statusText: string
  currentStep: number
  expiresAt: number
  steps: LifePlanStep[]
  /** 计划受阻时的简短原因；statusText 通常已包含同一说明。 */
  blockedReason?: string | null
}

export interface LifeLastResult {
  eventId: number
  title: string
  detail?: string | null
  /** 唯一不是 epoch 毫秒的时间：LocalDateTime 字符串。 */
  occurredAt: string
}

/** 用户可选的活跃度档位：只决定思考节奏，不改变行为风格。 */
export type LifeActivityLevel = 'QUIET' | 'NORMAL' | 'LIVELY'

export interface LifeSettings {
  enabled: boolean
  backgroundWindowHours: number
  activityLevel: LifeActivityLevel
  planningMinIntervalSeconds: number
  offlinePlanningIntervalMinutes: number
  dailyPlanningLimit: number
}

/** GET /api/pet/life-state 的 data；自动生活设置、取消计划、用户请求也返回同一结构。 */
export interface LifeState {
  serverTime: number
  contextRevision: number
  enabled: boolean
  mode: LifeMode
  connection: LifeConnection
  actor: LifeActor
  worldVersion: number
  roomVersion: number
  thought?: LifeThought | null
  plan?: LifePlan | null
  lastResult?: LifeLastResult | null
  settings: LifeSettings
  requestQueued?: boolean
}

/** 契约中的短名称，和 Life* 类型等价。 */
export type Thought = LifeThought
export type Plan = LifePlan
export type PlanStep = LifePlanStep
export type Connection = LifeConnection
export type LastResult = LifeLastResult
