import { onBeforeUnmount, ref, watch } from 'vue'
import { useStorage } from '@vueuse/core'
import type { TtsSettings } from '@/api/activities'

/** 设计 §10.4：默认本机 MeloTTS；不可用时自动回退浏览器朗读。 */
export const useSpeechEnabled = () => useStorage('pixroom.speech.enabled', true)
// v2：默认从浏览器朗读切换到 MeloTTS；旧 key 里保存的 browser 不再沿用，避免老用户永远停在旧默认。
export const useSpeechEngine = () => useStorage('pixroom.speech.engine.v2', 'auto')
export const useSpeechVoice = () => useStorage('pixroom.speech.voice', 'tongtong')
export const SPEECH_VOICES = [
  { value: 'tongtong', label: '彤彤' },
  { value: 'xiaochen', label: '小陈' },
  { value: 'chuichui', label: '锤锤' },
]

type Sentence = { text: string; options: TtsSettings }
type SpeechProvider = 'melo' | 'glm'
const serverBackoff = new Map<SpeechProvider, { retryAt: number; notice: string }>()
/** speechSynthesis 不可用只全局提示一次。 */
let speechUnavailableNotified = false
/** 全局同一时刻只有一个队列在朗读；后开始的队列会取消前一个。 */
let activeSpeaker: (() => void) | null = null

/** 按标点切句，再按 maxChars 硬切，保证每段 ≤80 字。 */
export function splitSpeech(text: string, maxChars = 80): string[] {
  const sentences = text.match(/[^。！？!?；;]+[。！？!?；;]*/gu) ?? [text]
  const chunks: string[] = []
  for (const sentence of sentences) {
    const trimmed = sentence.trim()
    if (!trimmed) continue
    const chars = Array.from(trimmed)
    for (let i = 0; i < chars.length; i += maxChars) {
      chunks.push(chars.slice(i, i + maxChars).join(''))
    }
  }
  return chunks
}

function mandarinVoice(): SpeechSynthesisVoice | undefined {
  try {
    const voices = speechSynthesis.getVoices().filter(voice => /^zh[-_](CN|Hans)(?:$|[-_])/i.test(voice.lang))
    return voices.find(voice => /natural|neural|online|自然/i.test(voice.name) && /xiaoxiao|晓晓/i.test(voice.name))
      ?? voices.find(voice => /natural|neural|online|自然/i.test(voice.name))
      ?? voices.find(voice => /yaoyao|瑶瑶|xiaoxiao|晓晓/i.test(voice.name))
      ?? voices[0]
  } catch {
    return undefined
  }
}

export function useTtsQueue() {
  const enabled = useSpeechEnabled()
  const engine = useSpeechEngine()
  const voice = useSpeechVoice()
  const browserAvailable = 'speechSynthesis' in window && 'SpeechSynthesisUtterance' in window
  const state = ref<'idle' | 'loading' | 'speaking'>('idle')
  const source = ref<'melo' | 'server' | 'browser' | null>(null)
  const error = ref('')
  const notice = ref('')
  const completed = ref(0)
  const pending: Sentence[] = []
  let current: AbortController | null = null

  function notifyBrowserUnavailable() {
    if (speechUnavailableNotified) return
    speechUnavailableNotified = true
    notice.value = '当前浏览器不支持语音朗读，文字会继续显示。'
  }

  function releaseSpeaker() {
    if (activeSpeaker === cancel) activeSpeaker = null
  }

  function claimSpeaker() {
    if (activeSpeaker && activeSpeaker !== cancel) activeSpeaker()
    activeSpeaker = cancel
  }

  function cancel() {
    const owned = activeSpeaker === cancel || current !== null
    pending.length = 0
    current?.abort()
    current = null
    state.value = 'idle'
    source.value = null
    releaseSpeaker()
    if (!browserAvailable || !owned) return
    try {
      speechSynthesis.cancel()
    } catch {
      // 浏览器拒绝 cancel 时保持静默；后续 speak 仍会尝试。
    }
  }

  function playBrowser(item: Sentence, signal: AbortSignal): Promise<boolean> {
    if (!browserAvailable || signal.aborted) return Promise.resolve(false)
    return new Promise(resolve => {
      const utterance = new SpeechSynthesisUtterance(item.text)
      const selected = mandarinVoice()
      utterance.lang = selected?.lang ?? 'zh-CN'
      utterance.rate = item.options.rate
      utterance.pitch = item.options.pitch
      if (selected) utterance.voice = selected
      function finish(ok: boolean) {
        signal.removeEventListener('abort', stop)
        utterance.onstart = utterance.onend = utterance.onerror = null
        resolve(ok)
      }
      function stop() {
        finish(false)
        try {
          speechSynthesis.cancel()
        } catch {
          // 已经停止时忽略。
        }
      }
      utterance.onstart = () => {
        state.value = 'speaking'
        source.value = 'browser'
      }
      utterance.onend = () => finish(true)
      utterance.onerror = () => finish(false)
      signal.addEventListener('abort', stop, { once: true })
      try {
        speechSynthesis.speak(utterance)
      } catch {
        finish(false)
      }
    })
  }

  function playAudio(blob: Blob, signal: AbortSignal, provider: SpeechProvider): Promise<boolean> {
    if (signal.aborted) return Promise.resolve(false)
    return new Promise(resolve => {
      const url = URL.createObjectURL(blob)
      const player = new Audio(url)
      function finish(ok: boolean) {
        signal.removeEventListener('abort', stop)
        player.onplaying = player.onended = player.onerror = null
        player.pause()
        player.removeAttribute('src')
        player.load()
        URL.revokeObjectURL(url)
        resolve(ok)
      }
      function stop() { finish(false) }
      player.onplaying = () => {
        state.value = 'speaking'
        source.value = provider === 'melo' ? 'melo' : 'server'
      }
      player.onended = () => finish(true)
      player.onerror = () => finish(false)
      signal.addEventListener('abort', stop, { once: true })
      void player.play().catch(stop)
    })
  }

  async function playServer(item: Sentence, signal: AbortSignal, provider: SpeechProvider) {
    const request = new AbortController()
    const abort = () => request.abort()
    const timeout = window.setTimeout(abort, 7500)
    signal.addEventListener('abort', abort, { once: true })
    let blob: Blob
    try {
      const response = await fetch('/api/ai/speech', {
        method: 'POST',
        credentials: 'include',
        signal: request.signal,
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          text: item.text,
          provider,
          voice: provider === 'glm' && SPEECH_VOICES.some(option => option.value === voice.value) ? voice.value : 'tongtong',
          rate: item.options.rate,
          voiceStyle: item.options.voiceStyle,
        }),
      })
      if (!response.ok) {
        const result = await response.json().catch(() => null) as { code?: number } | null
        serverBackoff.set(provider, {
          retryAt: Date.now() + (response.status === 424 ? 60_000 : 15_000),
          notice: result?.code === 42402 ? '智谱语音额度不可用，已切换到浏览器音色。'
            : provider === 'melo' ? 'MeloTTS 暂不可用，已切换到浏览器音色。'
            : '服务端朗读暂不可用，已切换到浏览器音色。',
        })
        return false
      }
      serverBackoff.delete(provider)
      blob = await response.blob()
    } catch {
      if (!signal.aborted) {
        serverBackoff.set(provider, {
          retryAt: Date.now() + 15_000,
          notice: '服务端朗读暂不可用，已切换到浏览器音色。',
        })
      }
      return false
    } finally {
      window.clearTimeout(timeout)
      signal.removeEventListener('abort', abort)
    }
    return playAudio(blob, signal, provider)
  }

  async function next() {
    const item = pending.shift()
    if (!item) {
      state.value = 'idle'
      releaseSpeaker()
      return
    }
    const ticket = new AbortController()
    current = ticket
    state.value = 'loading'
    source.value = null
    notice.value = ''
    const watchdog = window.setTimeout(() => ticket.abort(), 32_000)
    try {
      let played = false
      const provider = engine.value === 'glm' ? 'glm' : 'melo'
      if (engine.value !== 'browser' && Date.now() >= (serverBackoff.get(provider)?.retryAt ?? 0)) {
        played = await playServer(item, ticket.signal, provider)
      }
      if (!played && !ticket.signal.aborted) {
        state.value = 'loading'
        played = await playBrowser(item, ticket.signal)
        if (!played && !browserAvailable && engine.value !== 'browser') notifyBrowserUnavailable()
        if (played && current === ticket && engine.value !== 'browser') {
          notice.value = serverBackoff.get(provider)?.notice ?? ''
        }
      }
      if (!played && current === ticket) {
        error.value = browserAvailable ? '暂时无法朗读，回应仍会显示为文字。' : '暂时无法朗读，文字会继续显示。'
      }
    } finally {
      window.clearTimeout(watchdog)
      if (current === ticket) {
        current = null
        const finished = pending.length === 0 && !error.value && !ticket.signal.aborted
        void next()
        if (finished) completed.value++
      }
    }
  }

  function speak(text: string, options: TtsSettings) {
    if (!enabled.value) return
    const chunks = splitSpeech(text)
    if (!chunks.length) return
    if (!browserAvailable && engine.value === 'browser') {
      notifyBrowserUnavailable()
      return
    }
    claimSpeaker()
    error.value = ''
    for (const chunk of chunks) pending.push({ text: chunk, options })
    if (!current) void next()
  }

  function finishSentence() {
    pending.length = 0
  }

  watch([engine, voice], () => {
    cancel()
    source.value = null
    error.value = ''
    notice.value = ''
  })
  watch(enabled, on => { if (!on) cancel() })
  onBeforeUnmount(cancel)
  return { state, source, error, notice, completed, speak, cancel, finishSentence }
}
