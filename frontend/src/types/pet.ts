export interface Pet {
  form?: import('@/scene/core/petAtlas').PetForm
  appearance?: { preset: string }
  persona?: PetPersona | null
  id: number
  name: string
  species: string
  palette: Record<string, string>
  level: number
  exp: number
  expToNext: number
  mood: number
  energy: number
  hunger: number
  lastTickAt: string
}
export interface PetPersona { nickname?: string; traits?: string[]; style?: string; catchphrase?: string; setting?: string }

export interface PetActionResponse {
  pet: Pet
  message: string
  cooldownUntil: string | null
}

export type InteractionLineSource = 'AI' | 'CACHE' | 'OFFLINE' | 'FALLBACK'

/** AI 首次互动台词；line 为 null 时前端回退标签模板。 */
export interface InteractionLineResponse {
  line: string | null
  source: InteractionLineSource
}

/** 小鲸真实发生过的一件小事（GET /api/pet/life/recent、/api/pet/life）。 */
export interface PetLifeEvent {
  id: number
  /** HOME / GARDEN 等场景。 */
  scene: string
  /** FEED / PET / PLAY / EXPLORE / CHAT / ROOM_EDIT / MILESTONE / EVENT。 */
  eventType: string
  /** ACTION / CLIENT / SYSTEM / AI。 */
  origin: string
  title: string
  detail: string | null
  componentId: number | null
  /** ISO 字符串（Asia/Shanghai 本地时间）。 */
  occurredAt: string
}

/** 每日首次进入房间的问候；shown=false 表示今天已经问候过。 */
export interface PetGreeting {
  line: string | null
  shown: boolean
}

export interface PetMemory {
  id: number
  type: 'GOAL' | 'PREFERENCE' | 'EVENT' | 'FACT'
  content: string
  source: 'USER' | 'AI' | 'WORLD' | 'SYSTEM'
  visibility: string
  importance?: number
  /** 记忆来源：CHAT / ACTION:FEED / ACTION:PET / ACTION:PLAY / DIARY / WORLD */
  sourceRef?: string | null
  createdAt: string
  tier: 'CORE' | 'LONG_TERM' | 'RECENT'
  status: 'ACTIVE' | 'ARCHIVED' | 'INVALID'
  rowVersion: number
  pinnedAt?: string | null
  expiresAt?: string | null
  archivedAt?: string | null
  recoverUntil?: string | null
  validTo?: string | null
}

export interface PetMemoryFilters {
  tier?: PetMemory['tier']
  status?: PetMemory['status']
  pinned?: boolean
  visibility?: 'AI' | 'PRIVATE'
}

export interface PetMemoryPage {
  items: PetMemory[]
  nextCursor?: string | null
}

export interface PetMemorySummary {
  active: number
  archived: number
  invalid: number
  aiReadable: number
  pinned: number
}
