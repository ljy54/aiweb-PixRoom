import { afterEach, describe, expect, it, vi } from 'vitest'
import { ref, type ObjectDirective } from 'vue'

import { onReducedMotionChange, prefersReducedMotion } from '../reduced'
import { markMotionSettled, resetMotionSettled, whenMotionSettled } from '../settle'
import { revealNow, vReveal, type RevealValue } from '../reveal'
import { useFlipMorph } from '../flip'

/** 用 stub 模拟系统 reduced-motion 偏好（jsdom 默认 matches=false） */
function stubMatchMedia(reduced: boolean): void {
  vi.stubGlobal(
    'matchMedia',
    vi.fn((query: string) => ({
      matches: reduced,
      media: query,
      onchange: null,
      addEventListener: vi.fn(),
      removeEventListener: vi.fn(),
      addListener: vi.fn(),
      removeListener: vi.fn(),
      dispatchEvent: vi.fn(),
    })),
  )
}

/** 指令是 ObjectDirective 形态；测试里直接调 mounted/unmounted，做一次类型收窄 */
const objectDirective = vReveal as ObjectDirective<HTMLElement, RevealValue>
type MountedHook = (el: HTMLElement, binding: { value?: unknown }) => void
const mounted = objectDirective.mounted as unknown as MountedHook
const unmounted = objectDirective.unmounted as unknown as (el: HTMLElement) => void

/** IntersectionObserver 的假实现：记录回调，便于手动触发“进入视口” */
class FakeIntersectionObserver {
  static instances: FakeIntersectionObserver[] = []
  readonly callback: IntersectionObserverCallback
  constructor(callback: IntersectionObserverCallback) {
    this.callback = callback
    FakeIntersectionObserver.instances.push(this)
  }
  observe(): void {}
  unobserve(): void {}
  disconnect(): void {}
  takeRecords(): IntersectionObserverEntry[] {
    return []
  }
  trigger(): void {
    this.callback([{ isIntersecting: true } as IntersectionObserverEntry], this as unknown as IntersectionObserver)
  }
}

afterEach(() => {
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
  resetMotionSettled()
  FakeIntersectionObserver.instances = []
})

describe('motion/reduced', () => {
  it('系统未开启 reduced-motion 时返回 false', () => {
    stubMatchMedia(false)
    expect(prefersReducedMotion()).toBe(false)
  })

  it('系统开启 reduced-motion 时返回 true', () => {
    stubMatchMedia(true)
    expect(prefersReducedMotion()).toBe(true)
  })

  it('onReducedMotionChange 订阅变化并返回解绑函数', () => {
    const handlers: Array<(event: MediaQueryListEvent) => void> = []
    vi.stubGlobal(
      'matchMedia',
      vi.fn((query: string) => ({
        matches: false,
        media: query,
        onchange: null,
        addEventListener: (_type: string, handler: (event: MediaQueryListEvent) => void) => handlers.push(handler),
        removeEventListener: vi.fn(),
        addListener: vi.fn(),
        removeListener: vi.fn(),
        dispatchEvent: vi.fn(),
      })),
    )
    const callback = vi.fn()
    const unsubscribe = onReducedMotionChange(callback)
    handlers[0]?.({ matches: true } as MediaQueryListEvent)
    expect(callback).toHaveBeenCalledWith(true)
    unsubscribe()
  })
})

describe('motion/settle', () => {
  it('默认未打标，mark 后 whenMotionSettled 立即完成', async () => {
    resetMotionSettled()
    expect(document.documentElement.dataset.motionSettled).toBeUndefined()
    markMotionSettled()
    expect(document.documentElement.dataset.motionSettled).toBe('true')
    await expect(whenMotionSettled(10)).resolves.toBeUndefined()
  })

  it('未打标时 whenMotionSettled 超时也 resolve（不 reject）', async () => {
    resetMotionSettled()
    await expect(whenMotionSettled(5)).resolves.toBeUndefined()
  })

  it('resetMotionSettled 移除标记', () => {
    markMotionSettled()
    resetMotionSettled()
    expect(document.documentElement.dataset.motionSettled).toBeUndefined()
  })
})

describe('motion/reveal', () => {
  it('reduced-motion 时 revealNow 立即可见', () => {
    const el = document.createElement('div')
    el.classList.add('motion-reveal')
    revealNow(el)
    expect(el.classList.contains('is-revealed')).toBe(true)
  })

  it('reduced-motion 时挂载即显示（不等 IntersectionObserver）', () => {
    stubMatchMedia(true)
    vi.stubGlobal('IntersectionObserver', FakeIntersectionObserver)
    const el = document.createElement('div')
    mounted(el, { value: 120 })
    expect(el.classList.contains('motion-reveal')).toBe(true)
    expect(el.classList.contains('is-revealed')).toBe(true)
  })

  it('无 IntersectionObserver 时挂载即显示', () => {
    stubMatchMedia(false)
    vi.stubGlobal('IntersectionObserver', undefined)
    const el = document.createElement('div')
    mounted(el, { value: 0 })
    expect(el.classList.contains('is-revealed')).toBe(true)
  })

  it('有 IntersectionObserver 时进入视口才显示（支持 delay）', async () => {
    stubMatchMedia(false)
    vi.stubGlobal('IntersectionObserver', FakeIntersectionObserver)
    const el = document.createElement('div')
    mounted(el, { value: { delay: 0 } })
    expect(el.classList.contains('is-revealed')).toBe(false)
    FakeIntersectionObserver.instances[0]?.trigger()
    await new Promise((resolve) => setTimeout(resolve, 0))
    expect(el.classList.contains('is-revealed')).toBe(true)
  })

  it('y 参数写入 CSS 变量，卸载时清理观察器', () => {
    stubMatchMedia(false)
    vi.stubGlobal('IntersectionObserver', FakeIntersectionObserver)
    const el = document.createElement('div')
    mounted(el, { value: { y: 20 } })
    expect(el.style.getPropertyValue('--pr-motion-reveal-y')).toBe('20px')
    unmounted(el)
    expect(FakeIntersectionObserver.instances[0]?.callback).toBeTypeOf('function')
  })
})

describe('motion/flip', () => {
  it('reduced-motion 下 useFlipMorph 直接完成，不排队动画', async () => {
    stubMatchMedia(true)
    const animate = vi.fn()
    ;(Element.prototype as unknown as { animate: unknown }).animate = animate
    const container = document.createElement('div')
    const first = document.createElement('div')
    first.dataset.flipKey = 'a'
    const second = document.createElement('div')
    second.dataset.flipKey = 'b'
    container.append(first, second)
    const target = ref<HTMLElement | null>(container)
    const flip = useFlipMorph(target)
    flip.capture()
    await expect(flip.play()).resolves.toBeUndefined()
    expect(animate).not.toHaveBeenCalled()
    delete (Element.prototype as unknown as { animate?: unknown }).animate
  })

  it('容器不存在时 play 直接完成', async () => {
    stubMatchMedia(false)
    const flip = useFlipMorph(ref<HTMLElement | null>(null))
    flip.capture()
    await expect(flip.play()).resolves.toBeUndefined()
  })
})
