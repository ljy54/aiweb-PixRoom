import { ApiError, del, get, post, request, upload } from './http'
import { readEvents } from './sse'

export interface AudioTrack {
  id: number
  title: string
  mime: string
  bytes: number
  durationMs: number
}

interface Activity {
  activityId: number
  state: 'RUNNING' | 'ENDED' | 'CANCELLED'
  elapsedMs: number
  paused: boolean
  modelNotice: string | null
}

export interface ListeningActivity extends Activity {
  kind: 'LISTEN'
  song: AudioTrack
  positionMs: number
}

export interface BookChapterMeta { index: number; title: string; charCount: number }
export interface BookChapter extends BookChapterMeta { paragraphs: string[] }
export interface Book { bookId: number; title: string; chapters: BookChapterMeta[] }
export type ReadingScene = 'HOME' | 'GARDEN'
export interface ReadingActivity extends Activity {
  kind: 'READ'
  reading: { book: Book; chapter: BookChapter; paragraphIndex: number; scene: ReadingScene }
}
export interface ReadingPosition { chapterIndex: number; paragraphIndex: number; elapsedMs: number }
export interface ReadingBookmark { chapterIndex: number; paragraphIndex: number; state: Activity['state'] }
export interface ReadingQuestion { chapterIndex: number; paragraphIndex: number; question: string; requestId: string }
export interface ReadingAnswer { answer: string; tts: TtsSettings }

export interface StarSky { seed: number; constellation: string; dayPhase: 'NIGHT'; weather: string }
export interface StargazingActivity extends Activity { kind: 'STARGAZE'; sky: StarSky; petCue: 'look_up' }
export interface StarStory { constellation: string; story: string; tts: TtsSettings }
export interface PhotoInterpretation { id: number; comment: string; savedAt: string }
export interface PhotoHistory { entries: PhotoInterpretation[]; nextBeforeId?: number }
export interface PrivatePhoto { id: number; title: string; mime: string; bytes: number; latestInterpretation?: PhotoInterpretation }
export type VisionSource = { source: 'ROOM'; snapshotBase64: string } | { source: 'PHOTO'; photoMediaId: number }

export interface TtsSettings {
  rate: number
  pitch: number
  voiceStyle: 'soft' | 'normal' | 'bright'
  source: 'browser'
}

export interface ListeningReply {
  speech: string
  tts: TtsSettings
  emotion: string
  reflection: string | null
  memoryId: number | null
}

export type Cue = 'OPEN' | 'MID' | 'END'
export interface ListeningPosition { positionMs: number; elapsedMs: number; paused: boolean }
export interface ListeningFinish { positionMs: number; elapsedMs: number; completed: boolean }

function action(id: number, name: string) {
  return '/activities/' + id + '/' + name
}

function modelRequest<T>(path: string, body: unknown, timeoutMs = 12_000) {
  return request<T>(path, { method: 'POST', body: JSON.stringify(body), timeoutMs })
}

export const activitiesApi = {
  list: () => get<AudioTrack[]>('/library/audio'),
  upload: (file: File, title: string) => {
    const form = new FormData()
    form.append('file', file)
    if (title.trim()) form.append('title', title.trim())
    return upload<AudioTrack>('/library/audio', form)
  },
  remove: (id: number) => del<void>('/library/' + id),
  stream: (id: number) => '/api/library/audio/' + id + '/stream',
  active: () => get<ListeningActivity | ReadingActivity | StargazingActivity | null>('/activities/active'),
  get: (id: number) => get<ListeningActivity | ReadingActivity | StargazingActivity>('/activities/' + id),
  resume: () => get<ListeningActivity | null>('/activities/resume'),
  start: (refId: number, positionMs = 0) => post<ListeningActivity>('/activities', { kind: 'LISTEN', refId, positionMs }),
  heartbeat: (id: number) => post<void>(action(id, 'heartbeat')),
  position: (id: number, progress: ListeningPosition) => post<void>(action(id, 'position'), progress),
  cancelPath: (id: number, progress: ListeningPosition) =>
    action(id, 'cancel') + '?' + new URLSearchParams({
      positionMs: String(progress.positionMs),
      elapsedMs: String(progress.elapsedMs),
    }),
  cancel: (id: number, progress: ListeningPosition) => post<void>(activitiesApi.cancelPath(id, progress)),
  cue: (id: number, cue: Cue, progress: ListeningPosition, snapshotBase64?: string) =>
    modelRequest<ListeningReply>(action(id, 'cue'), { ...progress, cue, snapshotBase64 }, 20_000),
  finish: (id: number, body: ListeningFinish) =>
    modelRequest<ListeningReply | null>(action(id, 'end'), body, 30_000),
}

export const starApi = {
  start: (previousId?: number, sameConstellation = false) =>
    post<StargazingActivity>('/activities', { kind: 'STARGAZE', previousId, sameConstellation }),
  story: (id: number, { constellation, dayPhase, weather }: StarSky) =>
    modelRequest<StarStory>(action(id, 'story'), { constellation, dayPhase, weather }),
  finish: (id: number) => post<ListeningReply | null>(action(id, 'end'), { completed: true }),
  cancelPath: (id: number) => action(id, 'cancel'),
  cancel: (id: number) => post<void>(action(id, 'cancel')),
}

export const visionApi = {
  photos: () => get<PrivatePhoto[]>('/library/photos'),
  upload: (file: File) => {
    const form = new FormData()
    form.append('file', file)
    return upload<PrivatePhoto>('/library/photos', form)
  },
  content: (id: number) => '/api/library/photos/' + id + '/content',
  see: (source: VisionSource) => modelRequest<{ comment: string; tts: TtsSettings; analysisId?: number }>('/ai/see', source),
  history: (id: number, beforeId?: number) =>
    get<PhotoHistory>(`/library/photos/${id}/interpretations` + (beforeId === undefined ? '' : '?beforeId=' + beforeId)),
  saveInterpretation: (id: number, analysisId: number, comment: string) =>
    post<PhotoInterpretation>(`/library/photos/${id}/interpretations`, { analysisId, comment }),
  removeInterpretation: (id: number, interpretationId: number) =>
    del<void>(`/library/photos/${id}/interpretations/${interpretationId}`),
}

export const readingApi = {
  books: () => get<Book[]>('/library/books'),
  upload: (file: File) => {
    const form = new FormData()
    form.append('file', file)
    return upload<Book>('/library/books', form)
  },
  bookmark: (bookId: number) => get<ReadingBookmark | null>('/library/books/' + bookId + '/progress'),
  start: (refId: number, chapterIndex: number, scene: ReadingScene) =>
    post<ReadingActivity>('/activities', { kind: 'READ', refId, chapterIndex, scene }),
  position: (id: number, progress: ReadingPosition) => post<void>(action(id, 'position'), progress),
  cancelPath: (id: number, { chapterIndex, paragraphIndex, elapsedMs }: ReadingPosition) =>
    action(id, 'cancel') + '?' + new URLSearchParams({
      chapterIndex: String(chapterIndex), paragraphIndex: String(paragraphIndex), elapsedMs: String(elapsedMs),
    }),
  cancel: (id: number, progress: ReadingPosition) => post<void>(readingApi.cancelPath(id, progress)),
  finish: (id: number, progress: ReadingPosition) =>
    request<ListeningReply | null>(action(id, 'end'), {
      method: 'POST', body: JSON.stringify({ ...progress, completed: true }), timeoutMs: 23_000,
    }),
  async ask(id: number, payload: ReadingQuestion, onDelta: (text: string) => void, signal: AbortSignal) {
    const response = await fetch('/api' + action(id, 'ask'), {
      method: 'POST', credentials: 'include', signal,
      headers: { 'Content-Type': 'application/json', Accept: 'text/event-stream' },
      body: JSON.stringify(payload),
    })
    if (response.status === 401) window.dispatchEvent(new CustomEvent('pixroom:unauthorized'))
    if (!response.ok || !response.body) {
      const result = await response.json().catch(() => null) as { code: number; message: string } | null
      throw new ApiError(response.status, result?.code ?? response.status, result?.message ?? '问答暂时不可用')
    }
    let answer: ReadingAnswer | undefined
    let streamed = ''
    let failure: ApiError | undefined
    await readEvents(response.body, (event, data) => {
      if (event === 'delta') {
        const text = (data as { text: string }).text
        streamed += text
        onDelta(text)
      } else if (event === 'done') answer = data as ReadingAnswer
      else if (event === 'error') {
        const error = data as { code: number; message: string }
        failure = new ApiError(0, error.code, error.message)
      }
    })
    if (failure) throw failure
    if (answer) return answer
    // 长答案可能被服务端 SseEmitter 提前 complete，但只要收到过 delta 就按已生成内容展示，
    // 不要误报“断线”让用户重试并丢掉已经写出来的回答。
    if (streamed.trim()) {
      const fallback: ReadingAnswer = {
        answer: streamed,
        tts: { rate: 1, pitch: 1, voiceStyle: 'normal', source: 'browser' },
      }
      return fallback
    }
    throw new Error('问答连接中断，可以重试')
  },
}
