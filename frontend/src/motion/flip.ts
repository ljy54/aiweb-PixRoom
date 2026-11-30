import { nextTick, type Ref } from 'vue'

import { prefersReducedMotion } from './reduced'

export interface FlipMorphOptions {
  /** 形变时长（ms），默认 320 */
  duration?: number
  /** WAAPI 缓动，默认像素阶跃 steps(5) */
  easing?: string
}

export interface FlipMorphController {
  /** 切换视图前记录 [data-flip-key] 子元素的旧位置 */
  capture(): void
  /** DOM 更新后从旧位置过渡到新位置；结束后 resolve */
  play(): Promise<void>
}

/**
 * FLIP morph：同一批 DOM 节点在布局切换时保持身份，用 WAAPI 从旧 rect 过渡到新 rect。
 * 只动 transform/opacity，reduced-motion 或无旧快照时直接切换。
 */
export function useFlipMorph(
  container: Ref<HTMLElement | null>,
  options: FlipMorphOptions = {},
): FlipMorphController {
  const duration = options.duration ?? 320
  const easing = options.easing ?? 'steps(5)'
  let snapshot: Map<string, DOMRect> | null = null

  function capture(): void {
    const element = container.value
    if (!element) {
      snapshot = null
      return
    }
    const rects = new Map<string, DOMRect>()
    element.querySelectorAll<HTMLElement>('[data-flip-key]').forEach((node) => {
      const key = node.dataset.flipKey
      if (key) rects.set(key, node.getBoundingClientRect())
    })
    snapshot = rects
  }

  async function play(): Promise<void> {
    const element = container.value
    const previous = snapshot
    snapshot = null
    await nextTick()
    if (!element || !previous || prefersReducedMotion()) return

    const animations: Animation[] = []
    element.querySelectorAll<HTMLElement>('[data-flip-key]').forEach((node) => {
      const key = node.dataset.flipKey
      if (!key) return
      const first = previous.get(key)
      if (!first) return
      const last = node.getBoundingClientRect()
      const dx = first.left - last.left
      const dy = first.top - last.top
      const scaleX = last.width === 0 ? 1 : first.width / last.width
      const scaleY = last.height === 0 ? 1 : first.height / last.height
      const scale = Math.abs(scaleX - 1) > 0.01 || Math.abs(scaleY - 1) > 0.01
      const from = scale
        ? `translate(${dx}px, ${dy}px) scale(${scaleX}, ${scaleY})`
        : `translate(${dx}px, ${dy}px)`
      animations.push(
        node.animate([{ transform: from }, { transform: 'none' }], {
          duration,
          easing,
          fill: 'both',
        }),
      )
    })
    if (animations.length === 0) return
    await Promise.all(animations.map((animation) => animation.finished.catch(() => undefined)))
    for (const animation of animations) animation.cancel()
  }

  return { capture, play }
}
