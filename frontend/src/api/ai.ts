import { del, get, post, put } from './http'
import { readEvents } from './sse'
import type {
  AiConversation,
  AiConversationDetail,
  AiModelList,
  AiModelListPayload,
  AiStatus,
  AiStreamHandlers,
  AiTestResult,
  UserAiSetting,
} from '@/types/ai'

export const aiApi = {
  status: () => get<AiStatus>('/ai/status'),
  setting: () => get<UserAiSetting>('/ai/setting'),
  models: (payload: AiModelListPayload) => post<AiModelList>('/ai/models', payload),
  saveSetting: (payload: {
    provider: UserAiSetting['provider']
    baseUrl: string
    completionsPath: string
    model: string
    apiKey: string
    supportsVision: boolean | null
  }) => put<UserAiSetting>('/ai/setting', payload),
  clearSetting: () => del<void>('/ai/setting'),
  test: () => post<AiTestResult>('/ai/test'),
  conversations: () => get<AiConversation[]>('/ai/conversations?limit=20'),
  conversation: (id: number) => get<AiConversationDetail>('/ai/conversations/' + id),
  async chat(
    payload: { message: string; conversationId?: number | null },
    handlers: AiStreamHandlers,
    signal?: AbortSignal,
  ): Promise<void> {
    const response = await fetch('/api/ai/chat', {
      method: 'POST',
      credentials: 'include',
      headers: { 'Content-Type': 'application/json', Accept: 'text/event-stream' },
      body: JSON.stringify(payload),
      signal,
    })
    if (response.status === 401) {
      window.dispatchEvent(new CustomEvent('pixroom:unauthorized'))
    }
    if (!response.ok || !response.body) {
      let message = 'AI 服务暂时不可用'
      try {
        const data = (await response.json()) as { message?: string }
        message = data.message ?? message
      } catch {
        // ignore
      }
      throw new Error(message)
    }
    await readEvents(response.body, (event, data) => dispatchEvent(event, data, handlers))
  },
}

function dispatchEvent(event: string, data: unknown, handlers: AiStreamHandlers) {
  if (event === 'meta') handlers.onMeta?.(data as Parameters<NonNullable<AiStreamHandlers['onMeta']>>[0])
  else if (event === 'delta') handlers.onDelta?.((data as { text: string }).text)
  else if (event === 'done') handlers.onDone?.(data as Parameters<NonNullable<AiStreamHandlers['onDone']>>[0])
  else if (event === 'fallback') handlers.onFallback?.(data as { message: string })
  else if (event === 'error') handlers.onError?.(data as { code: number; message: string })
  else if (event === 'plan.accepted') handlers.onPlanAccepted?.(data as { planId: number })
  else if (event === 'plan.rejected') handlers.onPlanRejected?.(data as { message: string })
}
