import { nextTick, onBeforeUnmount, onMounted, ref, type Ref } from 'vue'

/**
 * 户外场景热点标签的避让布局。
 *
 * 字号提升到 12px 后，同一片区域的热点（例如花园长椅的两个动作、海边的看浪处与摸海水）
 * 标签会互相压住，窄屏舞台更明显。这里按「DOM 先测量 → 优先级排序 → 逐个挑一个
 * 不重叠的方位」计算，尽量保留标签；四个方位都放不下时只隐藏该标签（保留热点圆点与
 * aria-label），绝不回退字号。
 *
 * 不使用缩放/变形来“塞进去”，避免破坏像素风与 12px 的可读性。
 */
export type SpotLabelPlacement = '' | 'above' | 'right' | 'left' | 'hidden'

interface Box {
  left: number
  top: number
  right: number
  bottom: number
}

interface SpotLabelFitOptions {
  /** 标签优先级：数值越大越先占位（默认按 DOM 顺序） */
  priority?: (index: number) => number
}

const OBSTACLE_SELECTOR = [
  '.outdoor__hint',
  '.outdoor__pet-name',
  '.outdoor__caption',
  '.outdoor__portal',
  '.scene-surface__controls',
].join(',')

/** 候选方位：先下（原设计），再上、右、左 */
const CANDIDATES: Exclude<SpotLabelPlacement, 'hidden'>[] = ['', 'above', 'right', 'left']
/** 标签与热点圆点的间距（px），与 CSS 中的 4px/6px 对齐后留一点余量 */
const GAP = 6
/** 碰撞检测的额外安全边距 */
const PAD = 2

function inflate(box: Box, pad: number): Box {
  return { left: box.left - pad, top: box.top - pad, right: box.right + pad, bottom: box.bottom + pad }
}

function overlaps(a: Box, b: Box): boolean {
  return !(a.right <= b.left || a.left >= b.right || a.bottom <= b.top || a.top >= b.bottom)
}

function inside(box: Box, outer: Box): boolean {
  return box.left >= outer.left && box.right <= outer.right && box.top >= outer.top && box.bottom <= outer.bottom
}

function candidateBox(
  candidate: Exclude<SpotLabelPlacement, 'hidden'>,
  anchor: Box,
  width: number,
  height: number,
): Box {
  const centerX = (anchor.left + anchor.right) / 2
  const centerY = (anchor.top + anchor.bottom) / 2
  switch (candidate) {
    case 'above':
      return {
        left: centerX - width / 2,
        top: anchor.top - GAP - height,
        right: centerX + width / 2,
        bottom: anchor.top - GAP,
      }
    case 'right':
      return {
        left: anchor.right + GAP,
        top: centerY - height / 2,
        right: anchor.right + GAP + width,
        bottom: centerY + height / 2,
      }
    case 'left':
      return {
        left: anchor.left - GAP - width,
        top: centerY - height / 2,
        right: anchor.left - GAP,
        bottom: centerY + height / 2,
      }
    default:
      return {
        left: centerX - width / 2,
        top: anchor.bottom + GAP,
        right: centerX + width / 2,
        bottom: anchor.bottom + GAP + height,
      }
  }
}

export function useSpotLabelFit(
  stage: Ref<HTMLElement | null>,
  labelEls: Ref<(HTMLElement | null)[] | null>,
  options: SpotLabelFitOptions = {},
) {
  const placements = ref<SpotLabelPlacement[]>([])
  let frame = 0
  let settleTimer: ReturnType<typeof setTimeout> | undefined
  let observer: ResizeObserver | undefined

  function fit(): void {
    frame = 0
    const stageEl = stage.value
    if (!stageEl) return
    const labels = labelEls.value
    if (!labels?.length) {
      if (placements.value.length) placements.value = []
      return
    }
    const stageRect = stageEl.getBoundingClientRect()
    if (stageRect.width === 0 || stageRect.height === 0) return
    const stageBox = inflate(
      { left: stageRect.left, top: stageRect.top, right: stageRect.right, bottom: stageRect.bottom },
      PAD,
    )

    // 每个热点圆点自身也是障碍：标签若压在别的圆点上会被后来的按钮盖住
    const spotBoxes = labels.map((el) => {
      const rect = el?.parentElement?.getBoundingClientRect()
      if (!rect || rect.width === 0 || rect.height === 0) return null
      return inflate({ left: rect.left, top: rect.top, right: rect.right, bottom: rect.bottom }, PAD)
    })

    const obstacles: Box[] = []
    for (const el of stageEl.querySelectorAll<HTMLElement>(OBSTACLE_SELECTOR)) {
      const rect = el.getBoundingClientRect()
      if (rect.width > 0 && rect.height > 0) {
        obstacles.push(inflate({ left: rect.left, top: rect.top, right: rect.right, bottom: rect.bottom }, PAD))
      }
    }

    const order = labels.map((_, index) => index)
    const priority = options.priority
    if (priority) order.sort((a, b) => priority(b) - priority(a))

    const next: SpotLabelPlacement[] = labels.map(() => 'hidden' as const)
    for (const index of order) {
      const el = labels[index]
      const anchorEl = el?.parentElement
      if (!el || !anchorEl) continue
      const width = el.offsetWidth
      const height = el.offsetHeight
      if (width === 0 || height === 0) continue
      const anchorRect = anchorEl.getBoundingClientRect()
      const anchor: Box = {
        left: anchorRect.left,
        top: anchorRect.top,
        right: anchorRect.right,
        bottom: anchorRect.bottom,
      }
      const brotherSpots = spotBoxes.filter((box, spotIndex): box is Box => box !== null && spotIndex !== index)
      for (const candidate of CANDIDATES) {
        const box = candidateBox(candidate, anchor, width, height)
        if (!inside(inflate(box, PAD), stageBox)) continue
        if (obstacles.some((item) => overlaps(box, item))) continue
        if (brotherSpots.some((item) => overlaps(box, item))) continue
        next[index] = candidate
        obstacles.push(inflate(box, PAD))
        break
      }
    }

    const changed =
      next.length !== placements.value.length || next.some((value, index) => placements.value[index] !== value)
    if (changed) placements.value = next
  }

  function refresh(): void {
    if (frame !== 0) return
    frame = requestAnimationFrame(fit)
  }

  onMounted(() => {
    void nextTick(refresh)
    window.addEventListener('resize', refresh)
    if (typeof ResizeObserver !== 'undefined' && stage.value) {
      observer = new ResizeObserver(() => refresh())
      observer.observe(stage.value)
    }
    if (typeof document !== 'undefined' && 'fonts' in document) {
      void document.fonts.ready.then(refresh).catch(() => undefined)
    }
    // 舞台尺寸在挂载后一帧才同步（相机视口），再补一次测量
    settleTimer = setTimeout(refresh, 150)
  })

  onBeforeUnmount(() => {
    window.removeEventListener('resize', refresh)
    observer?.disconnect()
    observer = undefined
    if (frame !== 0) cancelAnimationFrame(frame)
    if (settleTimer !== undefined) clearTimeout(settleTimer)
  })

  return { placements, refresh }
}

/** 场景热点标签优先级：少见但明确的行为优先保留，普通探索/休息类最后。 */
const SPOT_PRIORITY: Record<string, number> = {
  SIT_SWING: 100,
  STARGAZE: 90,
  READ: 80,
  COLLECT_SHELL: 70,
  WATCH_WAVES: 60,
  WATCH: 55,
  TOUCH_WATER: 50,
  LOOK_PLANTS: 40,
  REST: 30,
  SEAT: 20,
  SLEEP: 15,
  TOGGLE_LAMP: 15,
}

export function spotLabelPriority(type: string | undefined): number {
  return type ? (SPOT_PRIORITY[type] ?? 10) : 10
}
