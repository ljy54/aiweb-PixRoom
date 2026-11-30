import { del, get, patch, post, put } from './http'
import type { PetPersona } from '@/types/pet'
import type { PetForm } from '@/scene/core/petAtlas'
import type {
  InteractionLineResponse,
  Pet,
  PetActionResponse,
  PetGreeting,
  PetLifeEvent,
  PetMemory,
  PetMemoryFilters,
  PetMemoryPage,
  PetMemorySummary,
} from '@/types/pet'
import type { DiaryCreateRequest, PetDiaryEntry } from '@/types/diary'

export const petApi = {
  setForm: (form: PetForm) => put<Pet>('/pet/form', { form }),
  persona: () => get<{persona: PetPersona | null; version: string}>('/pet/persona'),
  setPersona: (persona: PetPersona | null) => put<{persona: PetPersona | null; version: string}>('/pet/persona', persona),
  get: () => get<Pet>('/pet'),
  update: (payload: { name?: string; palette?: Record<string, string> }) => patch<Pet>('/pet', payload),
  act: (action: 'FEED' | 'PET' | 'PLAY') => post<PetActionResponse>('/pet/actions', { action }),
  interactionLine: (componentId: number, phase: string) =>
    post<InteractionLineResponse>('/pet/interaction-line', { componentId, phase }),
  memories: () => get<PetMemory[]>('/pet/memories'),
  memoryPage: (filters: PetMemoryFilters, cursor: string | null) => {
    const params = new URLSearchParams({ limit: '30' })
    for (const [key, value] of Object.entries(filters)) {
      if (value !== undefined) params.set(key, String(value))
    }
    if (cursor) params.set('cursor', cursor)
    return get<PetMemoryPage>('/pet/memories/page?' + params)
  },
  memorySummary: () => get<PetMemorySummary>('/pet/memories/summary'),
  addMemory: (payload: { type: PetMemory['type']; content: string; expiresAt?: string }) =>
    post<PetMemory>('/pet/memories', payload),
  deleteMemory: (id: number) => del<void>('/pet/memories/' + id),
  correctMemory: (id: number, content: string, expectedVersion: number, validTo: string | null) =>
    patch<PetMemory>(`/pet/memories/${id}/content`, { content, expectedVersion, validTo }),
  setMemoryPermission: (id: number, aiReadable: boolean, expectedVersion?: number) =>
    patch<PetMemory>(`/pet/memories/${id}/permission`, { aiReadable, expectedVersion }),
  pinMemory: (id: number, pinned: boolean, expectedVersion: number) =>
    patch<PetMemory>(`/pet/memories/${id}/pin`, { pinned, expectedVersion }),
  changeMemoryTier: (id: number, tier: 'CORE' | 'DEFAULT', expectedVersion: number) =>
    patch<PetMemory>(`/pet/memories/${id}/tier`, { tier, expectedVersion }),
  restoreMemory: (id: number, expectedVersion: number) =>
    post<PetMemory>(`/pet/memories/${id}/restore`, { expectedVersion }),
  setMemoryRetention: (id: number, expiresAt: string | null, expectedVersion: number) =>
    patch<PetMemory>(`/pet/memories/${id}/retention`, { expiresAt, expectedVersion }),
  diary: (limit = 30) => get<PetDiaryEntry[]>('/pet/diary?limit=' + limit),
  createDiary: (payload: DiaryCreateRequest) => post<PetDiaryEntry>('/pet/diary', payload),
  updateDiaryDraft: (id: number, payload: DiaryCreateRequest) => put<PetDiaryEntry>('/pet/diary/' + id, payload),
  /** 把共同活动生成的草稿确认成正式日记（draft:false）。 */
  publishDiaryDraft: (id: number) => post<PetDiaryEntry>('/pet/diaries/' + id + '/publish'),
  deleteDiary: (id: number) => del<void>('/pet/diary/' + id),
  /** 最近生活事件（侧栏/宠物页时间线）。 */
  life: (limit = 50) => get<PetLifeEvent[]>('/pet/life/recent?limit=' + limit),
  /** 指定日期（YYYY-MM-DD）的生活事件。 */
  lifeByDate: (date: string) => get<PetLifeEvent[]>('/pet/life?date=' + encodeURIComponent(date)),
  /** 每日首次进入房间的问候；一天只 shown 一次。 */
  greeting: () => post<PetGreeting>('/pet/greeting'),
  /** 客户端上报“小鲸走到某个组件旁边看了看”；服务端按天去重、不发奖励。 */
  reportExplore: (componentId: number) => post<PetLifeEvent>('/pet/life/explore', { componentId }),
}
