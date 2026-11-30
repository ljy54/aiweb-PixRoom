import { describe, expect, it } from 'vitest'
import type { DayPhase } from '@/lib/dayPhase'
import { emptyPixel } from '@/lib/pixel'
import type { PixelComponent } from '@/types/component'
import type { PlacementDraft } from '@/types/room'
import {
  EASTER_EGG_LINES,
  EXPLORE_DELAY_RANGES,
  NIGHT_WAKE_CHANCE,
  adjacentWalkableCells,
  buildWalkableGrid,
  chooseExploreTarget,
  chooseRoutineTarget,
  exploreDelayForPhase,
  exploredStorageKey,
  findExploreTargets,
  findPath,
  floorStartRow,
  footprintCells,
  isWalkable,
  lineCategoryForTags,
  markExploredToday,
  nightSleepMs,
  pickEasterEggLine,
  pickLineForTags,
  readExploredToday,
  shouldWakeAtNight,
} from '@/features/room/usePetLife'

function component(id: number, overrides: Partial<PixelComponent> = {}): PixelComponent {
  return {
    id,
    name: '组件' + id,
    category: 'FURNITURE',
    width: 16,
    height: 16,
    pixel: emptyPixel(),
    author: { id: 1, nickname: '官方', avatarUrl: null },
    anchorX: 0,
    anchorY: 0,
    footprintW: 1,
    footprintH: 1,
    layer: 3,
    tags: [],
    visibility: 'PUBLIC',
    status: 'ACTIVE',
    usageCount: 0,
    remixOf: null,
    createdAt: '2026-11-01T00:00:00',
    ...overrides,
  }
}

function placement(
  key: string,
  componentId: number,
  x: number,
  y: number,
  layer = 3,
  rotation = 0,
): PlacementDraft {
  return { key, componentId, x, y, layer, rotation, zIndex: 0 }
}

describe('usePetLife 地面与 BFS', () => {
  it('地面行 = ceil(height * 0.57)', () => {
    expect(floorStartRow(14)).toBe(8)
    expect(floorStartRow(10)).toBe(6)
    expect(floorStartRow(16)).toBe(10)
  })

  it('墙面/家具 footprint 阻挡，地面贴花不阻挡', () => {
    const components = [
      component(1, { footprintW: 2, footprintH: 2, layer: 3 }),
      component(2, { footprintW: 2, footprintH: 2, layer: 1 }),
      component(3, { footprintW: 1, footprintH: 1, layer: 2 }),
    ]
    const placements = [placement('a', 1, 2, 8), placement('b', 2, 0, 8), placement('c', 3, 6, 2)]
    const grid = buildWalkableGrid(8, 10, placements, components)
    expect(grid.floorRow).toBe(6)
    // 墙面/家具占地被挡住
    expect(isWalkable(grid, { x: 2, y: 8 })).toBe(false)
    expect(isWalkable(grid, { x: 3, y: 9 })).toBe(false)
    // 地板层不影响行走
    expect(isWalkable(grid, { x: 0, y: 8 })).toBe(true)
    // 楼层之上不可行走
    expect(isWalkable(grid, { x: 1, y: 5 })).toBe(false)
    expect(isWalkable(grid, { x: -1, y: 9 })).toBe(false)
  })

  it('BFS 会绕开家具，必要时返回 null', () => {
    const blockedComponents = [
      component(1, { footprintW: 1, footprintH: 1, layer: 3 }),
      component(2, { footprintW: 1, footprintH: 1, layer: 3 }),
    ]
    const path = findPath(
      buildWalkableGrid(8, 10, [placement('a', 1, 3, 9), placement('b', 2, 4, 9)], blockedComponents),
      { x: 0, y: 9 },
      { x: 7, y: 9 },
    )
    expect(path).not.toBeNull()
    expect(path?.length).toBe(9)
    expect(path?.some((cell) => (cell.x === 3 || cell.x === 4) && cell.y === 9)).toBe(false)

    const wallComponents = Array.from({ length: 4 }, (_, index) =>
      component(index + 10, { footprintW: 1, footprintH: 1, layer: 3 }),
    )
    const wallPlacements = Array.from({ length: 4 }, (_, index) =>
      placement('w' + index, index + 10, 2, 6 + index),
    )
    const blockedPath = findPath(
      buildWalkableGrid(5, 10, wallPlacements, wallComponents),
      { x: 0, y: 9 },
      { x: 4, y: 9 },
    )
    expect(blockedPath).toBeNull()
  })

  it('旋转 90° 会交换占地宽高', () => {
    const item = component(1, { footprintW: 2, footprintH: 1 })
    expect(footprintCells(item, { x: 2, y: 8, rotation: 0 }, 8, 10)).toHaveLength(2)
    const rotated = footprintCells(item, { x: 2, y: 8, rotation: 90 }, 8, 10)
    expect(rotated).toHaveLength(2)
    expect(rotated.map((cell) => cell.x)).toEqual([2, 2])
    expect(rotated.map((cell) => cell.y)).toEqual([8, 9])
  })

  it('目标旁的可站立格与 BFS 目标排序', () => {
    const components = [
      component(1, { name: '小圆床', footprintW: 2, footprintH: 1, tags: ['官方', '家具', '卧室'] }),
      component(2, { name: '草莓蛋糕', footprintW: 1, footprintH: 1, tags: ['甜点', '食物'] }),
      component(3, { name: '窗外挂画', footprintW: 1, footprintH: 1, layer: 2 }),
    ]
    const placements = [placement('a', 1, 4, 8), placement('b', 2, 1, 9), placement('c', 3, 3, 2)]
    const grid = buildWalkableGrid(10, 10, placements, components)
    const from = { x: 0, y: 9 }
    const adjacent = adjacentWalkableCells(grid, footprintCells(components[0] as PixelComponent, { x: 4, y: 8, rotation: 0 }, 10, 10))
    expect(adjacent.length).toBeGreaterThan(0)
    expect(adjacent.every((cell) => isWalkable(grid, cell))).toBe(true)

    const targets = findExploreTargets(grid, from, placements, components)
    const ids = targets.map((target) => target.componentId)
    expect(ids).toContain(1)
    expect(ids).toContain(2)
    // 纯墙饰没有可站立的相邻格，不能成为地面目标
    expect(ids).not.toContain(3)
    // 最近的蛋糕排在小圆床之前
    expect(ids[0]).toBe(2)
  })
})

describe('usePetLife 台词模板优先级', () => {
  it('食物标签优先级最高，且食物台词必须包含固定句', () => {
    expect(lineCategoryForTags(['官方', '家具', '卧室'])).toBe('BEDROOM')
    expect(lineCategoryForTags(['官方', '家具', '卧室', '蛋糕'])).toBe('FOOD')
    expect(lineCategoryForTags(['玩具', '植物'])).toBe('TOY')
    expect(lineCategoryForTags(['灯光', '回忆'])).toBe('LIGHT')
    expect(lineCategoryForTags([])).toBe('GENERIC')
    expect(pickLineForTags(['甜点'], '草莓蛋糕')).toContain('谢谢主人的蛋糕！')
    expect(pickLineForTags(['蛋糕', '卧室'], '奶油蛋糕', () => 0.99)).toContain('谢谢主人的蛋糕！')
  })

  it('卧室/玩具/植物/灯光/回忆各有模板，未知标签走通用句', () => {
    expect(pickLineForTags(['卧室'], '小圆床', () => 0)).toContain('小圆床')
    expect(pickLineForTags(['玩具'], '皮球', () => 0)).toContain('皮球')
    expect(pickLineForTags(['植物'], '绿植', () => 0)).toContain('绿植')
    expect(pickLineForTags(['灯光'], '夜灯', () => 0)).toContain('夜灯')
    expect(pickLineForTags(['回忆'], '照片墙', () => 0)).toContain('照片墙')
    const generic = pickLineForTags(['官方'], '木桌', () => 0)
    expect(generic).toContain('木桌')
    expect(generic).not.toContain('谢谢主人的蛋糕！')
  })
})

describe('usePetLife 时段节奏', () => {
  it('白天 45-90s、黄昏 60-120s、夜晚睡眠 90-180s', () => {
    const phases: DayPhase[] = ['DAY', 'DUSK']
    for (const phase of phases) {
      const range = EXPLORE_DELAY_RANGES[phase]
      for (let index = 0; index <= 10; index++) {
        const delay = exploreDelayForPhase(phase, () => index / 10)
        expect(delay).toBeGreaterThanOrEqual(range.min)
        expect(delay).toBeLessThanOrEqual(range.max)
      }
    }
    expect(exploreDelayForPhase('DAY', () => 0)).toBe(45_000)
    expect(exploreDelayForPhase('DUSK', () => 0)).toBe(60_000)
    expect(nightSleepMs(() => 0)).toBe(90_000)
    expect(nightSleepMs(() => 0.999)).toBeLessThanOrEqual(180_000)
  })

  it('夜晚 20% 概率醒来（彩蛋，不频繁）', () => {
    expect(NIGHT_WAKE_CHANCE).toBe(0.2)
    expect(shouldWakeAtNight(() => 0.1)).toBe(true)
    expect(shouldWakeAtNight(() => 0.199)).toBe(true)
    expect(shouldWakeAtNight(() => 0.2)).toBe(false)
    expect(shouldWakeAtNight(() => 0.9)).toBe(false)
  })
})

describe('usePetLife 目标选择', () => {
  it('优先没探索过的目标，全部探索过后随机重访而不是空转', () => {
    const base = { name: '组件', tags: [], cell: { x: 0, y: 9 }, facing: 'up' as const, line: '台词' }
    const targets = [
      { ...base, componentId: 1, distance: 2 },
      { ...base, componentId: 2, distance: 5 },
      { ...base, componentId: 3, distance: 8 },
    ]
    expect(chooseExploreTarget(targets, new Set([1]), () => 0)?.componentId).toBe(2)
    expect(chooseExploreTarget(targets, new Set([1, 2, 3]), () => 0)?.componentId).toBe(1)
    expect(chooseExploreTarget(targets, new Set([1, 2, 3]), () => 0.99)?.componentId).toBe(3)
    expect(chooseExploreTarget([], new Set([1]), () => 0)).toBeNull()
  })
})

describe('usePetLife 家具小仪式', () => {
  it('白天优先书架/植物，黄昏优先窗/灯，无匹配时回退普通探索', () => {
    const base = { cell: { x: 0, y: 9 }, facing: 'up' as const, line: '台词' }
    const targets = [
      { ...base, componentId: 1, name: '小圆床', tags: ['卧室'], distance: 1 },
      { ...base, componentId: 2, name: '书架', tags: ['书'], distance: 5 },
      { ...base, componentId: 3, name: '窗', tags: ['窗'], distance: 3 },
    ]
    expect(chooseRoutineTarget(targets, 'DAY', new Set(), () => 0)?.componentId).toBe(2)
    expect(chooseRoutineTarget(targets, 'DUSK', new Set(), () => 0)?.componentId).toBe(3)
    // 当天的小仪式已经做过时，回到普通探索，不反复只盯一件家具
    expect(chooseRoutineTarget(targets, 'DAY', new Set([2]), () => 0.9)?.componentId).toBe(1)

    const noMatch = [{ ...base, componentId: 9, name: '木桌', tags: ['家具'], distance: 1 }]
    expect(chooseRoutineTarget(noMatch, 'DAY', new Set(), () => 0)?.componentId).toBe(9)
  })
})

describe('usePetLife 夜间彩蛋台词', () => {
  it('食物目标说蛋糕，普通目标从彩蛋池里选', () => {
    const food = {
      componentId: 25,
      name: '草莓蛋糕',
      tags: ['蛋糕', '食物'],
      cell: { x: 0, y: 9 },
      facing: 'up' as const,
      distance: 0,
      line: '',
    }
    expect(pickEasterEggLine(food)).toContain('蛋糕')
    expect(pickEasterEggLine(null, () => 0)).toBe(EASTER_EGG_LINES[0])
    expect(pickEasterEggLine(null, () => 0.99)).toBe(EASTER_EGG_LINES[EASTER_EGG_LINES.length - 1])
  })
})

describe('usePetLife 每日探索去重', () => {
  it('同一天同一组件只记录一次，跨天互不影响', () => {
    const date = new Date(2026, 10, 4, 10, 0, 0)
    const key = exploredStorageKey(date)
    expect(key.endsWith('2026-11-04')).toBe(true)
    localStorage.removeItem(key)
    expect(readExploredToday(localStorage, date)).toEqual([])
    markExploredToday(7, localStorage, date)
    markExploredToday(7, localStorage, date)
    markExploredToday(9, localStorage, date)
    expect(readExploredToday(localStorage, date).sort((a, b) => a - b)).toEqual([7, 9])

    const tomorrow = new Date(2026, 10, 5, 10, 0, 0)
    expect(readExploredToday(localStorage, tomorrow)).toEqual([])
    localStorage.removeItem(key)
    localStorage.removeItem(exploredStorageKey(tomorrow))
  })
})
