/**
 * prefers-reduced-motion 的唯一判断入口。
 * CSS 侧由 base.css 总开关与 motion.css 覆盖兜底；JS 侧统一走这里，避免散落 matchMedia。
 */

/** 当前系统是否要求减少动效；SSR/测试环境下安全返回 false */
export function prefersReducedMotion(): boolean {
  if (typeof window === 'undefined' || typeof window.matchMedia !== 'function') return false
  return window.matchMedia('(prefers-reduced-motion: reduce)').matches
}

/** 订阅系统 reduced-motion 变化；返回解绑函数（SSR/无 matchMedia 时为空操作） */
export function onReducedMotionChange(callback: (reduced: boolean) => void): () => void {
  if (typeof window === 'undefined' || typeof window.matchMedia !== 'function') return () => {}
  const query = window.matchMedia('(prefers-reduced-motion: reduce)')
  const handler = (event: MediaQueryListEvent): void => callback(event.matches)
  query.addEventListener('change', handler)
  return () => query.removeEventListener('change', handler)
}
