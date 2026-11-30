/**
 * 动效 settle 标记：路由进入动画 / 首屏编排结束后在 <html data-motion-settled="true"> 打标。
 * 仅供测试（Playwright 截图、motion-check）等待动画结束，不影响 UI 行为。
 */

const SETTLED_EVENT = 'pixroom:motion-settled'

function rootElement(): HTMLElement | null {
  if (typeof document === 'undefined') return null
  return document.documentElement
}

/** 打标并广播事件，等待方（whenMotionSettled）据此立即放行 */
export function markMotionSettled(): void {
  const root = rootElement()
  if (!root) return
  root.dataset.motionSettled = 'true'
  document.dispatchEvent(new Event(SETTLED_EVENT))
}

/** 路由切换前清标，保证下一次截图等待的是新页面的动画结束 */
export function resetMotionSettled(): void {
  const root = rootElement()
  if (!root) return
  delete root.dataset.motionSettled
}

/** 等待 settle 标记；超时也 resolve（等待辅助，不 reject、不阻塞业务） */
export function whenMotionSettled(timeoutMs = 4000): Promise<void> {
  const root = rootElement()
  if (!root || root.dataset.motionSettled === 'true') return Promise.resolve()
  return new Promise<void>((resolve) => {
    let timer: ReturnType<typeof setTimeout> | undefined
    const finish = (): void => {
      if (timer !== undefined) clearTimeout(timer)
      document.removeEventListener(SETTLED_EVENT, finish)
      resolve()
    }
    timer = setTimeout(finish, timeoutMs)
    document.addEventListener(SETTLED_EVENT, finish)
  })
}
