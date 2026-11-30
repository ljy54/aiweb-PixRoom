import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { defineComponent, h, watch } from 'vue'
import { flushPromises, mount } from '@vue/test-utils'
import { splitSpeech, useSpeechEngine, useTtsQueue } from '@/features/room/useTtsQueue'
import type { TtsSettings } from '@/api/activities'

class FakeUtterance {
  text: string
  lang = ''
  rate = 1
  pitch = 1
  voice: SpeechSynthesisVoice | null = null
  onstart: (() => void) | null = null
  onend: (() => void) | null = null
  onerror: (() => void) | null = null

  constructor(text: string) {
    this.text = text
  }
}

const settings: TtsSettings = { rate: 1, pitch: 1, voiceStyle: 'normal', source: 'browser' }
const spoken: FakeUtterance[] = []
let generation = 0
let cancelled = 0
const wrappers: ReturnType<typeof mount>[] = []

const fakeSpeech = {
  getVoices: () => [
    { lang: 'zh-CN', name: 'Microsoft Xiaoxiao Natural', voiceURI: 'xiaoxiao', localService: true, default: true },
  ] as SpeechSynthesisVoice[],
  speak(utterance: FakeUtterance) {
    spoken.push(utterance)
    const ticket = ++generation
    queueMicrotask(() => {
      if (ticket !== generation) return
      utterance.onstart?.()
      queueMicrotask(() => {
        if (ticket === generation) utterance.onend?.()
      })
    })
  },
  cancel() {
    cancelled++
    generation++
  },
}

function installFakeSpeech() {
  spoken.length = 0
  generation = 0
  cancelled = 0
  const target = window as unknown as {
    speechSynthesis: typeof fakeSpeech
    SpeechSynthesisUtterance: typeof FakeUtterance
  }
  Object.defineProperty(target, 'speechSynthesis', { configurable: true, value: fakeSpeech })
  Object.defineProperty(target, 'SpeechSynthesisUtterance', { configurable: true, value: FakeUtterance })
}

function mountQueue() {
  let queue!: ReturnType<typeof useTtsQueue>
  const wrapper = mount(defineComponent({
    setup() {
      queue = useTtsQueue()
      return () => h('div')
    },
  }))
  wrappers.push(wrapper)
  return queue
}

beforeEach(() => {
  localStorage.clear()
  // 本文件验证浏览器朗读路径；默认引擎为 MeloTTS，这里显式固定成 browser 让断言稳定。
  localStorage.setItem('pixroom.speech.engine.v2', 'browser')
  installFakeSpeech()
})

afterEach(() => {
  for (const wrapper of wrappers.splice(0)) wrapper.unmount()
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
  localStorage.clear()
})

describe('useTtsQueue 朗读队列', () => {
  it('默认朗读方式为 MeloTTS（auto），浏览器仅作兜底', () => {
    localStorage.clear()
    expect(useSpeechEngine().value).toBe('auto')
  })

  it('按标点切句，每句不超过 80 字', () => {
    expect(splitSpeech('第一句。第二句！')).toEqual(['第一句。', '第二句！'])
    const long = '长'.repeat(85)
    const chunks = splitSpeech('第一句。' + long)
    expect(chunks).toEqual(['第一句。', '长'.repeat(80), '长'.repeat(5)])
    expect(chunks.every(chunk => Array.from(chunk).length <= 80)).toBe(true)
    expect(chunks.join('')).toBe('第一句。' + long)
  })

  it('按顺序朗读，每句都经历 loading → speaking', async () => {
    const queue = mountQueue()
    queue.speak('第一句。第二句。第三句。', settings)
    await vi.waitFor(() => expect(queue.state.value).toBe('idle'))

    expect(spoken.map(utterance => utterance.text)).toEqual(['第一句。', '第二句。', '第三句。'])
    expect(queue.completed.value).toBe(1)
  })

  it('data-tts-state 状态序列是 idle → loading → speaking → idle', async () => {
    const queue = mountQueue()
    const states: string[] = []
    watch(queue.state, value => states.push(value), { flush: 'sync', immediate: true })

    queue.speak('只有一句。', settings)
    await vi.waitFor(() => expect(queue.state.value).toBe('idle'))

    expect(states).toEqual(['idle', 'loading', 'speaking', 'idle'])
    expect(spoken.map(utterance => utterance.text)).toEqual(['只有一句。'])
  })

  it('cancel() 清空后续队列并停止当前句', async () => {
    const queue = mountQueue()
    queue.speak('一。二。三。', settings)
    expect(spoken.map(utterance => utterance.text)).toEqual(['一。'])
    queue.cancel()
    await flushPromises()

    expect(queue.state.value).toBe('idle')
    expect(cancelled).toBeGreaterThan(0)
    expect(spoken.map(utterance => utterance.text)).toEqual(['一。'])
    await new Promise(resolve => setTimeout(resolve, 0))
    expect(spoken.map(utterance => utterance.text)).toEqual(['一。'])
  })

  it('全局同一时刻只保留一个队列朗读', async () => {
    const first = mountQueue()
    const second = mountQueue()
    first.speak('甲。乙。', settings)
    expect(spoken.map(utterance => utterance.text)).toEqual(['甲。'])

    second.speak('丙。', settings)
    await vi.waitFor(() => expect(second.state.value).toBe('idle'))
    expect(spoken.map(utterance => utterance.text)).toEqual(['甲。', '丙。'])
  })

  it('服务端朗读失败回退浏览器并给出提示', async () => {
    localStorage.setItem('pixroom.speech.engine.v2', 'auto')
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue({
      ok: false,
      status: 424,
      json: async () => ({ code: 42402 }),
    }))
    const queue = mountQueue()

    queue.speak('先试服务端。', settings)
    await vi.waitFor(() => expect(queue.state.value).toBe('idle'))
    expect(spoken.map(utterance => utterance.text)).toEqual(['先试服务端。'])
    expect(queue.notice.value).toContain('浏览器音色')
    expect(queue.source.value).toBe('browser')
  })

  it('speechSynthesis 不可用时只提示一次且文字继续显示', () => {
    Reflect.deleteProperty(window, 'speechSynthesis')
    Reflect.deleteProperty(window, 'SpeechSynthesisUtterance')
    const queue = mountQueue()

    queue.speak('第一段。', settings)
    const notice = queue.notice.value
    expect(notice).toContain('文字会继续显示')
    queue.speak('第二段。', settings)
    expect(queue.state.value).toBe('idle')
    expect(queue.notice.value).toBe(notice)
  })
})
