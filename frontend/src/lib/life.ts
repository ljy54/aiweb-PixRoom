import type {
  LifeActivityLevel,
  LifeConnection,
  LifeMode,
  LifePlan,
  LifePlanStep,
  LifePlanStepStatus,
  LifeSettings,
  LifeState,
} from '@/types/life'
import type { SceneCode } from '@/types/world'

const SCENE_NAMES: Record<SceneCode, string> = {
  HOME: '小屋',
  GARDEN: '小花园',
  BEACH: '海边',
}

/** 场景中文名：小屋/小花园/海边。未知场景不编造具体地点。 */
export function sceneName(scene: SceneCode | null | undefined): string {
  return scene ? (SCENE_NAMES[scene] ?? '小世界') : '小世界'
}

/**
 * “她现在”行文案：来自服务端 actor，不拼事件模板。
 * 旅行中显示“正在前往X”；睡眠时诚实说明睡着了；其余显示“场景 · 正在做的事”。
 */
export function lifeLocationText(life: LifeState | null | undefined): string {
  const actor = life?.actor
  if (!actor) return '位置暂时读不到'
  if (actor.state === 'TRAVELING') {
    return `正在前往${sceneName(actor.targetScene ?? actor.scene)}`
  }
  if (actor.state === 'SLEEPING') {
    return `${sceneName(actor.scene)} · 睡着了`
  }
  const activity = actor.activityLabel?.trim()
  return activity ? `${sceneName(actor.scene)} · ${activity}` : sceneName(actor.scene)
}

/** 当前有效念头：只有 ACTIVE 且文本非空才展示，过期/取消的念头不给假句子。 */
export function activeThoughtText(life: LifeState | null | undefined): string | null {
  const thought = life?.thought
  if (!thought) return null
  if (thought.status && thought.status !== 'ACTIVE') return null
  const text = thought.text?.trim()
  return text ? text : null
}

/** 计划末尾最多展示 3 步（服务端本身也限制最多 3 步）。 */
export function visiblePlanSteps(plan: LifePlan | null | undefined): LifePlanStep[] {
  return plan?.steps?.slice(0, 3) ?? []
}

export function isPlanActive(plan: LifePlan | null | undefined): boolean {
  return plan?.status === 'PENDING' || plan?.status === 'RUNNING'
}

export const PLAN_STEP_STATUS_LABELS: Record<LifePlanStepStatus, string> = {
  PENDING: '待开始',
  RUNNING: '进行中',
  SUCCEEDED: '已完成',
  FAILED: '受阻',
  CANCELLED: '已取消',
}

/**
 * 连接状态文案：只能放在系统状态区，不能放进角色气泡或台词。
 * 后端给 notice 时优先用后端原文，否则按状态给出克制说明。
 */
export function connectionNotice(connection: LifeConnection | null | undefined): string | null {
  if (!connection || connection.state === 'OK') return null
  const notice = connection.notice?.trim()
  if (notice) return notice
  switch (connection.state) {
    case 'DEGRADED':
      return '连接不太稳定，暂时无法产生新想法。'
    case 'OFFLINE':
      return '暂时联系不上小鲸的生活引擎。'
    case 'PAUSED':
      return '自主生活已暂停。'
    default:
      return '生活状态暂时不可用。'
  }
}

export function lifeModeLabel(mode: LifeMode | null | undefined): string {
  switch (mode) {
    case 'AI':
      return 'AI 自主生活'
    case 'LEGACY':
      return '规则生活'
    case 'PAUSED':
      return '自主生活已暂停'
    case 'OFFLINE':
      return '离线'
    default:
      return '生活状态未知'
  }
}

export interface LifeActivityLevelOption {
  value: LifeActivityLevel
  label: string
}

/** 顺序固定：安静 → 正常 → 活泼；后端仍以 settings.activityLevel 为准。 */
export const LIFE_ACTIVITY_LEVELS: readonly LifeActivityLevelOption[] = [
  { value: 'QUIET', label: '安静' },
  { value: 'NORMAL', label: '正常' },
  { value: 'LIVELY', label: '活泼' },
]

export function lifeActivityLevelLabel(level: LifeActivityLevel | null | undefined): string {
  return LIFE_ACTIVITY_LEVELS.find((item) => item.value === level)?.label ?? '未知'
}

function formatInterval(seconds: number): string {
  if (seconds <= 0) return '0 秒'
  if (seconds % 3600 === 0) return `${seconds / 3600} 小时`
  if (seconds % 60 === 0) return `${seconds / 60} 分钟`
  return `${seconds} 秒`
}

/** 说明文字只描述服务端返回的生效参数，不在前端重复写死档位数值。 */
export function lifeRhythmText(settings: LifeSettings | null | undefined): string {
  if (!settings) return ''
  const online = formatInterval(settings.planningMinIntervalSeconds)
  const offline = formatInterval(settings.offlinePlanningIntervalMinutes * 60)
  return `约每 ${online}想一次 · 每天最多 ${settings.dailyPlanningLimit} 次；离开后约 ${offline}想一次`
}
