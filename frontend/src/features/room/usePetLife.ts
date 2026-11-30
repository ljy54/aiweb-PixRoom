import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import type { ComputedRef, Ref } from 'vue'
import type { PixelComponent } from '@/types/component'
import type { PlacementDraft } from '@/types/room'
import type { DayPhase } from '@/lib/dayPhase'
import type { PetBubbleTone, PetFacing, PetPose, PetState } from '@/lib/petPose'

/** 网格坐标：x 列 / y 行。 */
export interface Cell {
  x: number
  y: number
}

export interface WalkableGrid {
  width: number
  height: number
  /** 地面行（含）：y >= floorRow 的格子才可行走。 */
  floorRow: number
  walkable: boolean[][]
}

export interface ExploreTarget {
  componentId: number
  name: string
  tags: string[]
  /** 宠物走到目标旁边要站的格子。 */
  cell: Cell
  /** 站定后看向目标的方向。 */
  facing: PetFacing
  /** 从当前位置到目标格子的 BFS 距离。 */
  distance: number
  /** 按 tags 选出的台词。 */
  line: string
}

export type PetLineCategory = 'FOOD' | 'BEDROOM' | 'TOY' | 'PLANT' | 'LIGHT' | 'MEMORY' | 'GENERIC'

export const FLOOR_RATIO = 0.57
export const WALK_STEP_MS = 240
export const LOOK_MS = 500
export const BUBBLE_MS = 3500
export const INITIAL_DELAY_MS = 2500
export const NIGHT_WAKE_CHANCE = 0.2
export const PET_EXPLORED_PREFIX = 'pixroom:pet-explored:'

export const EXPLORE_DELAY_RANGES: Record<DayPhase, { min: number; max: number }> = {
  DAY: { min: 45_000, max: 90_000 },
  DUSK: { min: 60_000, max: 120_000 },
  // 夜晚不是"探索间隔"，而是每段睡眠时长：90-180s 后 20% 概率偷偷醒来（彩蛋）。
  NIGHT: { min: 90_000, max: 180_000 },
}

const DIRECTIONS: ReadonlyArray<Cell> = [
  { x: 0, y: -1 },
  { x: 1, y: 0 },
  { x: 0, y: 1 },
  { x: -1, y: 0 },
]

/** 地面起始行：ceil(height * 0.57)，高度 14 的房间为第 8 行。 */
export function floorStartRow(height: number): number {
  return Math.ceil(height * FLOOR_RATIO)
}

export function cellKey(grid: WalkableGrid, cell: Cell): number {
  return cell.y * grid.width + cell.x
}

export function isWalkable(grid: WalkableGrid, cell: Cell): boolean {
  if (cell.x < 0 || cell.y < 0 || cell.x >= grid.width || cell.y >= grid.height) return false
  return grid.walkable[cell.y]?.[cell.x] === true
}

/** 组件在当前旋转下的占地格子（越界部分会被裁掉）。 */
export function footprintCells(
  component: PixelComponent,
  placement: Pick<PlacementDraft, 'x' | 'y' | 'rotation'>,
  width: number,
  height: number,
): Cell[] {
  const rotated = placement.rotation === 90 || placement.rotation === 270
  const footprintW = Math.max(1, rotated ? component.footprintH : component.footprintW)
  const footprintH = Math.max(1, rotated ? component.footprintW : component.footprintH)
  const cells: Cell[] = []
  for (let dy = 0; dy < footprintH; dy++) {
    for (let dx = 0; dx < footprintW; dx++) {
      const x = placement.x + dx
      const y = placement.y + dy
      if (x >= 0 && x < width && y >= 0 && y < height) cells.push({ x, y })
    }
  }
  return cells
}

/**
 * 构建可行走网格：只有楼层行可走；layer >= 2（墙面/家具）的 footprint 视为障碍；
 * layer 0/1（背景/地面贴花）不阻挡。
 */
export function buildWalkableGrid(
  width: number,
  height: number,
  placements: readonly PlacementDraft[],
  components: readonly PixelComponent[],
): WalkableGrid {
  const safeWidth = Math.max(1, Math.floor(width))
  const safeHeight = Math.max(1, Math.floor(height))
  const floorRow = floorStartRow(safeHeight)
  const componentMap = new Map(components.map((component) => [component.id, component]))
  const walkable: boolean[][] = Array.from({ length: safeHeight }, (_, y) =>
    Array.from({ length: safeWidth }, () => y >= floorRow),
  )
  for (const placement of placements) {
    const component = componentMap.get(placement.componentId)
    if (!component) continue
    const layer = component.layer
    if (layer < 2) continue
    for (const cell of footprintCells(component, placement, safeWidth, safeHeight)) {
      const row = walkable[cell.y]
      if (row) row[cell.x] = false
    }
  }
  return { width: safeWidth, height: safeHeight, floorRow, walkable }
}

/** 四连通 BFS；返回不含起点、含终点的格子序列；不可达返回 null。 */
export function findPath(grid: WalkableGrid, from: Cell, to: Cell): Cell[] | null {
  if (!isWalkable(grid, from) || !isWalkable(grid, to)) return null
  const startKey = cellKey(grid, from)
  const targetKey = cellKey(grid, to)
  if (startKey === targetKey) return []
  const visited = new Set<number>([startKey])
  const parents = new Map<number, number>()
  const queue: Cell[] = [from]
  let head = 0
  while (head < queue.length) {
    const current = queue[head]
    head += 1
    if (!current) break
    const currentKey = cellKey(grid, current)
    for (const direction of DIRECTIONS) {
      const next = { x: current.x + direction.x, y: current.y + direction.y }
      if (!isWalkable(grid, next)) continue
      const nextKey = cellKey(grid, next)
      if (visited.has(nextKey)) continue
      visited.add(nextKey)
      parents.set(nextKey, currentKey)
      if (nextKey === targetKey) {
        const path: Cell[] = []
        let step: number | undefined = targetKey
        while (step !== undefined && step !== startKey) {
          path.push({ x: step % grid.width, y: Math.floor(step / grid.width) })
          step = parents.get(step)
        }
        path.reverse()
        return path
      }
      queue.push(next)
    }
  }
  return null
}

/** 最近的可行走格子（用于宠物初始落点/家具改动后重新落位）。 */
export function findNearestWalkable(grid: WalkableGrid, preferred: Cell): Cell | null {
  if (isWalkable(grid, preferred)) return preferred
  let best: Cell | null = null
  let bestDistance = Number.POSITIVE_INFINITY
  for (let y = 0; y < grid.height; y++) {
    const row = grid.walkable[y]
    if (!row) continue
    for (let x = 0; x < grid.width; x++) {
      if (!row[x]) continue
      const distance = Math.abs(x - preferred.x) + Math.abs(y - preferred.y)
      if (distance < bestDistance) {
        bestDistance = distance
        best = { x, y }
      }
    }
  }
  return best
}

/** 站在 from 格子看向 target 点的朝向。 */
export function facingToward(from: Cell, target: { x: number; y: number }): PetFacing {
  const dx = target.x - (from.x + 0.5)
  const dy = target.y - (from.y + 0.5)
  if (Math.abs(dx) >= Math.abs(dy)) return dx >= 0 ? 'right' : 'left'
  return dy >= 0 ? 'down' : 'up'
}

/** 目标 footprint 四周可站立的格子（不含 footprint 自身）。 */
export function adjacentWalkableCells(grid: WalkableGrid, footprint: readonly Cell[]): Cell[] {
  const blocked = new Set(footprint.map((cell) => cellKey(grid, cell)))
  const seen = new Set<number>()
  const result: Cell[] = []
  for (const cell of footprint) {
    for (const direction of DIRECTIONS) {
      const next = { x: cell.x + direction.x, y: cell.y + direction.y }
      const nextKey = cellKey(grid, next)
      if (blocked.has(nextKey) || seen.has(nextKey)) continue
      if (!isWalkable(grid, next)) continue
      seen.add(nextKey)
      result.push(next)
    }
  }
  return result
}

/** 按 tags 命中的台词模板，优先级从高到低：食物 > 卧室 > 玩具 > 植物 > 灯光 > 回忆。 */
export const PET_LINE_TAG_RULES: ReadonlyArray<{ category: PetLineCategory; keywords: readonly string[] }> = [
  { category: 'FOOD', keywords: ['蛋糕', '甜点', '食物', '零食', '美食', '面包', '饼干', '糖果'] },
  { category: 'BEDROOM', keywords: ['卧室', '床', '枕头', '被子', '睡觉'] },
  { category: 'TOY', keywords: ['玩具', '游戏', '玩偶'] },
  { category: 'PLANT', keywords: ['植物', '绿植', '自然', '绿色', '花草'] },
  { category: 'LIGHT', keywords: ['灯光', '灯', '暖色', '暖光', '夜晚'] },
  { category: 'MEMORY', keywords: ['回忆', '照片', '相册', '纪念'] },
]

/** 食物类台词必须包含的固定句。 */
export const FOOD_BUBBLE_LINE = '谢谢主人的蛋糕！'

export const PET_LINE_TEMPLATES: Record<PetLineCategory, readonly string[]> = {
  FOOD: [
    '{name}闻起来甜甜的，谢谢主人的蛋糕！',
    '是给{name}准备的惊喜吗？谢谢主人的蛋糕！',
    '今天也有好吃的，谢谢主人的蛋糕！',
  ],
  BEDROOM: ['{name}软软的，我想在这里打个盹。', '主人的卧室有阳光晒过的味道。', '晚安之前，我要先在被子上踩两圈。'],
  TOY: ['{name}陪我玩一会儿吧！', '这个玩具滚来滚去，真好玩。', '我可以把{name}顶在鼻尖上！'],
  PLANT: ['{name}又长高了一点，我每天都来看它。', '叶子沙沙响，像在跟我说话。', '在{name}旁边深呼吸，心情会变好。'],
  LIGHT: ['{name}亮着，房间里就不冷了。', '在{name}旁边，我能看见自己的影子。', '{name}的光像一颗小太阳。'],
  MEMORY: ['{name}里都是我们一起度过的日子。', '这张照片里的我，看起来很开心。', '每次看到{name}，我都会想起那天。'],
  GENERIC: ['{name}放在这里刚刚好。', '房间的每个角落，我都想走一遍。', '今天也要好好陪主人。'],
}

export const POKE_LINES: readonly string[] = [
  '别戳啦，我在呢。',
  '主人是在叫我吗？',
  '我醒了我醒了！',
  '要一起玩吗？',
]

/** 夜间随机醒来的彩蛋台词：只在这个时刻出现，使用金色气泡。 */
export const EASTER_EGG_LINES: readonly string[] = [
  '嘘……我只是偷偷醒一下。',
  '我梦见房间里的蛋糕了。',
  '这么晚还没睡呀？',
  '再陪我待一小会儿，我就回去睡。',
]

export const EASTER_EGG_FOOD_LINE = '嘘——我偷偷来看一眼蛋糕。'

export function pickEasterEggLine(
  target: ExploreTarget | null,
  rng: () => number = Math.random,
): string {
  if (target && lineCategoryForTags(target.tags) === 'FOOD') return EASTER_EGG_FOOD_LINE
  return pickFrom(EASTER_EGG_LINES, rng) ?? EASTER_EGG_LINES[0] ?? ''
}

function pickFrom<T>(items: readonly T[], rng: () => number): T | null {
  if (items.length === 0) return null
  const index = Math.min(items.length - 1, Math.max(0, Math.floor(rng() * items.length)))
  return items[index] ?? null
}

export function lineCategoryForTags(tags: readonly string[]): PetLineCategory {
  const text = tags.join('|')
  for (const rule of PET_LINE_TAG_RULES) {
    if (rule.keywords.some((keyword) => text.includes(keyword))) return rule.category
  }
  return 'GENERIC'
}

export function pickLineForTags(
  tags: readonly string[],
  name: string,
  rng: () => number = Math.random,
): string {
  const category = lineCategoryForTags(tags)
  const templates = PET_LINE_TEMPLATES[category]
  const template = pickFrom(templates, rng) ?? templates[0] ?? ''
  return template.split('{name}').join(name)
}

export function pickPokeLine(rng: () => number = Math.random): string {
  return pickFrom(POKE_LINES, rng) ?? POKE_LINES[0] ?? ''
}

export function exploreDelayForPhase(phase: DayPhase, rng: () => number = Math.random): number {
  const range = EXPLORE_DELAY_RANGES[phase]
  const ratio = Math.min(0.999, Math.max(0, rng()))
  return Math.round(range.min + (range.max - range.min) * ratio)
}

export function nightSleepMs(rng: () => number = Math.random): number {
  return exploreDelayForPhase('NIGHT', rng)
}

export function shouldWakeAtNight(rng: () => number = Math.random): boolean {
  return Math.min(0.999, Math.max(0, rng())) < NIGHT_WAKE_CHANCE
}

/** 把房间里所有可接近的组件变成候选目标，按 BFS 距离排序。 */
export function findExploreTargets(
  grid: WalkableGrid,
  from: Cell,
  placements: readonly PlacementDraft[],
  components: readonly PixelComponent[],
): ExploreTarget[] {
  const componentMap = new Map(components.map((component) => [component.id, component]))
  const seen = new Set<number>()
  const targets: ExploreTarget[] = []
  for (const placement of placements) {
    const component = componentMap.get(placement.componentId)
    if (!component || seen.has(component.id)) continue
    const footprint = footprintCells(component, placement, grid.width, grid.height)
    if (footprint.length === 0) continue
    let best: { cell: Cell; distance: number } | null = null
    for (const candidate of adjacentWalkableCells(grid, footprint)) {
      const path = findPath(grid, from, candidate)
      if (!path) continue
      if (!best || path.length < best.distance) best = { cell: candidate, distance: path.length }
    }
    if (!best) continue
    const centerX = footprint.reduce((sum, cell) => sum + cell.x, 0) / footprint.length + 0.5
    const centerY = footprint.reduce((sum, cell) => sum + cell.y, 0) / footprint.length + 0.5
    targets.push({
      componentId: component.id,
      name: component.name,
      tags: [...component.tags],
      cell: best.cell,
      facing: facingToward(best.cell, { x: centerX, y: centerY }),
      distance: best.distance,
      line: pickLineForTags(component.tags, component.name),
    })
    seen.add(component.id)
  }
  return targets.sort((left, right) => left.distance - right.distance)
}

/** 优先没探索过的目标；全部探索过时随机重访一个，避免宠物一直发呆。 */
export function chooseExploreTarget(
  targets: readonly ExploreTarget[],
  explored: ReadonlySet<number>,
  rng: () => number = Math.random,
): ExploreTarget | null {
  const fresh = targets.filter((target) => !explored.has(target.componentId))
  if (fresh.length > 0) return fresh[0] ?? null
  return pickFrom(targets, rng)
}

/** 时段对应的家具小仪式关键词：有书架才翻书，有窗才看夜色。 */
export const PHASE_ROUTINE_KEYWORDS: Record<DayPhase, readonly string[]> = {
  DAY: ['书', '书架', '植物', '绿植', '花', '玩具', '积木', '玩偶'],
  DUSK: ['窗', '灯', '灯光', '植物', '绿植', '照片', '回忆', '音乐'],
  NIGHT: ['床', '枕头', '被子', '夜灯', '窗'],
}

export function matchesRoutine(target: ExploreTarget, phase: DayPhase): boolean {
  const text = [target.name, ...target.tags].join('|')
  return PHASE_ROUTINE_KEYWORDS[phase].some((keyword) => text.includes(keyword))
}

/**
 * 家具小仪式：优先选与当前时段匹配、今天还没探索过的物件；
 * 没有匹配家具时退回普通探索，避免“没有书架就发呆”。
 */
export function chooseRoutineTarget(
  targets: readonly ExploreTarget[],
  phase: DayPhase,
  explored: ReadonlySet<number>,
  rng: () => number = Math.random,
): ExploreTarget | null {
  const routine = targets.filter((target) => matchesRoutine(target, phase))
  if (routine.length === 0) return chooseExploreTarget(targets, explored, rng)
  const fresh = routine.filter((target) => !explored.has(target.componentId))
  // 70% 优先当天还没做过的小仪式；其余走普通探索，避免蛋糕/玩具永远排不上
  if (fresh.length > 0 && rng() < 0.7) return pickFrom(fresh, rng)
  return chooseExploreTarget(targets, explored, rng)
}

function pad2(value: number): string {
  return String(value).padStart(2, '0')
}

export function localDateKey(date: Date = new Date()): string {
  return date.getFullYear() + '-' + pad2(date.getMonth() + 1) + '-' + pad2(date.getDate())
}

export function exploredStorageKey(date: Date = new Date()): string {
  return PET_EXPLORED_PREFIX + localDateKey(date)
}

function defaultStorage(): Storage | null {
  try {
    if (typeof window === 'undefined') return null
    return window.localStorage
  } catch {
    return null
  }
}

export function readExploredToday(
  storage: Storage | null = defaultStorage(),
  date: Date = new Date(),
): number[] {
  if (!storage) return []
  try {
    const raw = storage.getItem(exploredStorageKey(date))
    if (!raw) return []
    const parsed: unknown = JSON.parse(raw)
    if (!Array.isArray(parsed)) return []
    return parsed.filter((value): value is number => typeof value === 'number' && Number.isFinite(value))
  } catch {
    return []
  }
}

export function markExploredToday(
  componentId: number,
  storage: Storage | null = defaultStorage(),
  date: Date = new Date(),
): void {
  if (!storage) return
  try {
    const explored = readExploredToday(storage, date)
    if (explored.includes(componentId)) return
    explored.push(componentId)
    storage.setItem(exploredStorageKey(date), JSON.stringify(explored))
  } catch {
    // 忽略 localStorage 写入失败（隐私模式等）
  }
}

export interface UsePetLifeOptions {
  width: () => number
  height: () => number
  placements: () => readonly PlacementDraft[]
  components: () => readonly PixelComponent[]
  phase: () => DayPhase
  /** 编辑模式 / 聊天 / 相机 / 设置等打开时返回 true：自动行为暂停。 */
  paused?: () => boolean
  /** 宠物是否显示（无宠物时关闭状态机）。 */
  enabled?: () => boolean
  /** 首次遇到组件时生成专属台词；返回 null 时回退模板。 */
  generateLine?: (componentId: number) => Promise<string | null>
  /** 真实看过一个物件后上报生活事件；失败不影响演出。 */
  onExplore?: (target: ExploreTarget) => void
}

export interface UsePetLifeReturn {
  pose: ComputedRef<PetPose | null>
  state: Ref<PetState>
  facing: Ref<PetFacing>
  bubble: Ref<string | null>
  poke: () => void
  /** 点击地板跟随：走路但不唤醒；睡眠中返回 false。 */
  moveTo: (cell: Cell) => boolean
}

/**
 * 宠物自主探索状态机：SLEEP / IDLE / WALK / LOOK / TALK。
 * - 白天每 45-90s、黄昏每 60-120s 探索一次；夜晚先睡 90-180s，再 20% 概率醒来（彩蛋）。
 * - 只用 BFS 在地面行行走，绕开 layer>=2 的 footprint；到目标旁面向目标并说 3.5s 台词。
 * - 同一天探索过的组件优先只走一次（localStorage 去重）。
 * - 点击地板可手动跟随；睡眠中不响应，避免把「点地板」当成唤醒。
 */
export function usePetLife(options: UsePetLifeOptions) {
  const cell = ref<Cell | null>(null)
  const state = ref<PetState>('IDLE')
  const facing = ref<PetFacing>('left')
  const bubble = ref<string | null>(null)
  const bubbleTone = ref<PetBubbleTone>('default')
  const hidden = ref(false)

  let token = 0
  let loopTimer: number | null = null
  let bubbleTimer: number | null = null
  let disposed = false

  const pose = computed<PetPose | null>(() => {
    const current = cell.value
    if (!current) return null
    return {
      x: current.x,
      y: current.y,
      facing: facing.value,
      state: state.value,
      bubble: bubble.value,
      bubbleTone: bubbleTone.value,
    }
  })

  function isEnabled(): boolean {
    return options.enabled ? options.enabled() : true
  }

  function isPaused(): boolean {
    return hidden.value || !isEnabled() || (options.paused ? options.paused() : false)
  }

  function currentGrid(): WalkableGrid {
    return buildWalkableGrid(options.width(), options.height(), options.placements(), options.components())
  }

  function preferredStartCell(): Cell {
    const width = Math.max(1, Math.floor(options.width()))
    const height = Math.max(1, Math.floor(options.height()))
    return { x: Math.min(width - 1, Math.max(0, Math.round(width * 0.63))), y: Math.max(0, height - 3) }
  }

  function ensureCell(): Cell {
    const grid = currentGrid()
    if (cell.value && isWalkable(grid, cell.value)) return cell.value
    const start = findNearestWalkable(grid, preferredStartCell())
    const next = start ?? { x: 0, y: grid.floorRow }
    cell.value = next
    return next
  }

  function clearLoopTimer() {
    if (loopTimer !== null) {
      window.clearTimeout(loopTimer)
      loopTimer = null
    }
  }

  function clearBubbleTimer() {
    if (bubbleTimer !== null) {
      window.clearTimeout(bubbleTimer)
      bubbleTimer = null
    }
  }

  function interrupt() {
    token += 1
    clearLoopTimer()
    clearBubbleTimer()
  }

  function schedule(delayMs: number) {
    clearLoopTimer()
    if (disposed) return
    loopTimer = window.setTimeout(() => {
      loopTimer = null
      void runCycle()
    }, Math.max(60, delayMs))
  }

  function wait(ms: number): Promise<void> {
    return new Promise((resolve) => {
      window.setTimeout(resolve, ms)
    })
  }

  /** 等待 AI 台词，但最多等 ms；超时返回 null，继续用模板气泡。 */
  function waitForLine(promise: Promise<string | null>, ms: number): Promise<string | null> {
    return new Promise((resolve) => {
      let settled = false
      const timer = window.setTimeout(() => {
        if (!settled) {
          settled = true
          resolve(null)
        }
      }, ms)
      promise
        .then((value) => {
          if (!settled) {
            settled = true
            window.clearTimeout(timer)
            resolve(value)
          }
        })
        .catch(() => {
          if (!settled) {
            settled = true
            window.clearTimeout(timer)
            resolve(null)
          }
        })
    })
  }

  async function walkTo(id: number, path: readonly Cell[]): Promise<boolean> {
    for (const next of path) {
      if (disposed || id !== token || isPaused()) return false
      const previous = cell.value
      if (previous) {
        if (next.x !== previous.x) facing.value = next.x > previous.x ? 'right' : 'left'
        else if (next.y !== previous.y) facing.value = next.y > previous.y ? 'down' : 'up'
      }
      state.value = 'WALK'
      cell.value = next
      await wait(WALK_STEP_MS)
    }
    return true
  }

  async function speakEasterEggInPlace(id: number): Promise<boolean> {
    state.value = 'TALK'
    bubbleTone.value = 'lamp'
    bubble.value = pickEasterEggLine(null)
    await wait(BUBBLE_MS)
    if (disposed || id !== token) return false
    bubble.value = null
    bubbleTone.value = 'default'
    state.value = 'IDLE'
    return true
  }

  function moveTo(target: Cell): boolean {
    if (disposed || hidden.value || !isEnabled() || isPaused()) return false
    // 睡眠中点击地板：保持睡觉，不唤醒也不移动
    if (state.value === 'SLEEP') return false
    const grid = currentGrid()
    const clicked: Cell = { x: Math.floor(target.x), y: Math.floor(target.y) }
    if (!Number.isFinite(clicked.x) || !Number.isFinite(clicked.y)) return false
    if (clicked.y < grid.floorRow) return false
    const walkTarget = isWalkable(grid, clicked) ? clicked : findNearestWalkable(grid, clicked)
    if (!walkTarget) return false
    const path = findPath(grid, ensureCell(), walkTarget)
    if (!path) return false
    if (path.length === 0) return true
    interrupt()
    bubble.value = null
    bubbleTone.value = 'default'
    const id = token
    state.value = 'WALK'
    void (async () => {
      const arrived = await walkTo(id, path)
      if (!arrived || disposed || id !== token) return
      state.value = 'IDLE'
      schedule(options.phase() === 'NIGHT' ? 4000 : exploreDelayForPhase(options.phase()))
    })()
    return true
  }

  async function exploreOnce(id: number, special = false): Promise<boolean> {
    const grid = currentGrid()
    const from = ensureCell()
    const explored = new Set(readExploredToday())
    const target = chooseRoutineTarget(
      findExploreTargets(grid, from, options.placements(), options.components()),
      options.phase(),
      explored,
    )
    if (!target) {
      if (special) return speakEasterEggInPlace(id)
      state.value = 'IDLE'
      return false
    }
    const path = findPath(grid, from, target.cell)
    if (!path) {
      if (special) return speakEasterEggInPlace(id)
      state.value = 'IDLE'
      return false
    }
    // 走路时并行请求 AI 台词；彩蛋时刻不调用模型
    const generatedLine =
      !special && options.generateLine
        ? options.generateLine(target.componentId).catch(() => null)
        : null
    const arrived = await walkTo(id, path)
    if (!arrived || disposed || id !== token) return false
    facing.value = target.facing
    state.value = 'LOOK'
    await wait(LOOK_MS)
    if (disposed || id !== token || isPaused()) return false
    let line = special ? pickEasterEggLine(target) : target.line
    if (generatedLine) {
      const generated = await waitForLine(generatedLine, 4000)
      if (disposed || id !== token || isPaused()) return false
      if (generated && generated.trim()) line = generated.trim()
    }
    state.value = 'TALK'
    bubbleTone.value = special ? 'lamp' : 'default'
    bubble.value = line
    markExploredToday(target.componentId)
    if (!special && options.onExplore) {
      try {
        options.onExplore(target)
      } catch {
        // 上报失败不影响演出
      }
    }
    await wait(BUBBLE_MS)
    if (disposed || id !== token) return false
    bubble.value = null
    bubbleTone.value = 'default'
    state.value = 'IDLE'
    return true
  }

  async function runCycle(): Promise<void> {
    if (disposed) return
    if (isPaused()) {
      schedule(1200)
      return
    }
    const id = token
    ensureCell()
    const phase = options.phase()
    if (phase === 'NIGHT') {
      state.value = 'SLEEP'
      bubble.value = null
      bubbleTone.value = 'default'
      facing.value = 'left'
      await wait(nightSleepMs())
      if (disposed || id !== token) return
      if (!shouldWakeAtNight()) {
        schedule(80)
        return
      }
      state.value = 'IDLE'
      await exploreOnce(id, true)
      if (disposed || id !== token) return
      schedule(300)
      return
    }
    await exploreOnce(id)
    if (disposed || id !== token) return
    schedule(exploreDelayForPhase(options.phase()))
  }

  function start() {
    if (disposed || isPaused()) return
    interrupt()
    bubble.value = null
    bubbleTone.value = 'default'
    if (state.value !== 'SLEEP') state.value = 'IDLE'
    ensureCell()
    schedule(INITIAL_DELAY_MS)
  }

  function pause() {
    interrupt()
    if (state.value === 'WALK') state.value = 'IDLE'
  }

  /** 手动「逗它一下」：立刻醒来看向最近的目标说话，不走动，3.5s 后恢复闲逛。 */
  function poke() {
    if (disposed || hidden.value || !isEnabled()) return
    interrupt()
    const from = ensureCell()
    const target =
      findExploreTargets(currentGrid(), from, options.placements(), options.components())[0] ?? null
    bubbleTone.value = 'default'
    bubble.value = target ? pickLineForTags(target.tags, target.name) : pickPokeLine()
    facing.value = target ? facingToward(from, target.cell) : 'down'
    state.value = 'TALK'
    bubbleTimer = window.setTimeout(() => {
      bubbleTimer = null
      bubble.value = null
      bubbleTone.value = 'default'
      state.value = 'IDLE'
      if (!isPaused()) schedule(4000)
    }, BUBBLE_MS)
  }

  function onVisibilityChange() {
    hidden.value = document.hidden
    if (!hidden.value && !isPaused()) start()
  }

  watch(
    () => isPaused(),
    (paused, wasPaused) => {
      if (paused && !wasPaused) pause()
      else if (!paused && wasPaused) start()
    },
  )

  watch(
    () => options.phase(),
    () => {
      if (!isPaused()) start()
    },
  )

  watch(
    () => [options.width(), options.height(), options.placements(), options.components()] as const,
    () => {
      const grid = currentGrid()
      if (cell.value && !isWalkable(grid, cell.value)) {
        cell.value = findNearestWalkable(grid, preferredStartCell())
      }
      if (!isPaused()) start()
    },
  )

  onMounted(() => {
    disposed = false
    if (typeof document !== 'undefined') {
      hidden.value = document.hidden
      document.addEventListener('visibilitychange', onVisibilityChange)
    }
    if (!isPaused()) start()
  })

  onUnmounted(() => {
    disposed = true
    interrupt()
    if (typeof document !== 'undefined') {
      document.removeEventListener('visibilitychange', onVisibilityChange)
    }
  })

  return { pose, state, facing, bubble, poke, moveTo }
}