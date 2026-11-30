export interface AiStatus {
  enabled: boolean
  configured: boolean
  model: string
  dailyLimit: number
  usedToday: number
  mode: 'online' | 'offline'
  source: 'USER' | 'SERVER' | 'OFFLINE'
  supportsVision: boolean
}

export interface UserAiSetting {
  configured: boolean
  provider: 'ZHIPU' | 'DEEPSEEK' | 'OPENAI' | 'OLLAMA' | 'CUSTOM'
  baseUrl: string
  completionsPath: string
  model: string
  maskedKey: string
  source: 'USER' | 'SERVER' | 'OFFLINE'
  /** null = 自动判断；true/false = 用户显式指定 */
  supportsVision: boolean | null
}

export interface AiModelInfo {
  id: string
  vision: boolean
}

export interface AiModelList {
  models: AiModelInfo[]
  modelsPath: string
  source: 'USER' | 'SERVER'
}

export interface AiModelListPayload {
  provider: UserAiSetting['provider']
  baseUrl: string
  completionsPath: string
  apiKey?: string
  modelsPath?: string
}

export interface AiTestResult {
  ok: boolean
  message: string
  model: string
  latencyMs: number
}

export interface AiChatMessage {
  id: number
  role: 'user' | 'assistant'
  content: string
  createdAt: string
}

export interface AiConversation {
  id: number
  title: string
  updatedAt: string
}

export interface AiConversationDetail {
  id: number
  title: string
  messages: AiChatMessage[]
}

export interface AiStreamHandlers {
  onPlanAccepted?: (plan: { planId: number }) => void
  onPlanRejected?: (notice: { message: string }) => void
  onMeta?: (meta: { conversationId: number; model: string; offline: boolean }) => void
  onDelta?: (text: string) => void
  onDone?: (done: { messageId: number; latencyMs: number; offline: boolean }) => void
  onFallback?: (notice: { message: string }) => void
  onError?: (error: { code: number; message: string }) => void
}
