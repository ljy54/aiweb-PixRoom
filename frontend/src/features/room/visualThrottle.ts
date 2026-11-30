/**
 * 把高频视觉状态（音频能量 10Hz / SSE delta）合并成最多约 8Hz 的 emit。
 * 只在真正 flush 时构造一次必要字段，避免每个采样点都整包传递。
 */
export function createVisualThrottle(flush: () => void, intervalMs = 120) {
  let timer: number | undefined
  let last = 0
  function run() {
    timer = undefined
    last = performance.now()
    flush()
  }
  return {
    push() {
      if (timer !== undefined) return
      const wait = Math.max(0, intervalMs - (performance.now() - last))
      timer = window.setTimeout(run, wait)
    },
    cancel() {
      window.clearTimeout(timer)
      timer = undefined
    },
  }
}
