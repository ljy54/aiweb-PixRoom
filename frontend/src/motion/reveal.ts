import type { Directive } from 'vue'

import { prefersReducedMotion } from './reduced'

/** v-reveal 参数：数字表示延迟毫秒，对象形式可同时指定延迟/位移/是否只播一次 */
export interface RevealOptions {
  /** 延迟毫秒（错峰入场） */
  delay?: number
  /** 初始下移距离（px），默认用 --pr-motion-reveal-y */
  y?: number
  /** 是否只播一次，默认 true */
  once?: boolean
}

export type RevealValue = RevealOptions | number | undefined

interface RevealState {
  observer?: IntersectionObserver
  timer?: ReturnType<typeof setTimeout>
  options: RevealOptions
}

/** 状态挂在 WeakMap 上，避免污染 DOM 元素类型 */
const states = new WeakMap<HTMLElement, RevealState>()

function normalizeOptions(value: RevealValue): RevealOptions {
  if (typeof value === 'number') return { delay: value }
  return value ?? {}
}

/** 立即显示元素（reduced-motion / 无 IO / 已进入视口时调用） */
export function revealNow(el: HTMLElement): void {
  const state = states.get(el)
  if (state?.timer !== undefined) {
    clearTimeout(state.timer)
    state.timer = undefined
  }
  el.classList.add('is-revealed')
  // 兜底清掉可能残留的内联过渡延迟
  el.style.transitionDelay = ''
}

function hideAgain(el: HTMLElement): void {
  const state = states.get(el)
  if (state?.timer !== undefined) {
    clearTimeout(state.timer)
    state.timer = undefined
  }
  el.classList.remove('is-revealed')
}

const vReveal: Directive<HTMLElement, RevealValue> = {
  mounted(el, binding) {
    const options = normalizeOptions(binding.value)
    states.set(el, { options })
    el.classList.add('motion-reveal')
    if (options.y !== undefined) el.style.setProperty('--pr-motion-reveal-y', `${options.y}px`)

    // reduced-motion / 无 IntersectionObserver：直接显示，内容不依赖动画可见
    if (prefersReducedMotion() || typeof IntersectionObserver === 'undefined') {
      revealNow(el)
      return
    }

    const state = states.get(el)
    if (!state) return
    const once = options.once ?? true
    const observer = new IntersectionObserver(
      (entries) => {
        for (const entry of entries) {
          if (entry.isIntersecting) {
            const delay = options.delay ?? 0
            if (delay > 0) {
              state.timer = setTimeout(() => revealNow(el), delay)
            } else {
              revealNow(el)
            }
            if (once) observer.unobserve(el)
          } else if (!once) {
            hideAgain(el)
          }
        }
      },
      { threshold: 0.15, rootMargin: '0px 0px -10% 0px' },
    )
    state.observer = observer
    observer.observe(el)
  },
  unmounted(el) {
    const state = states.get(el)
    if (!state) return
    if (state.timer !== undefined) clearTimeout(state.timer)
    state.observer?.disconnect()
    states.delete(el)
  },
}

export { vReveal }
