import { describe, expect, it } from 'vitest'
import { LIFE_ACTIVITY_LEVELS, lifeActivityLevelLabel, lifeRhythmText } from '@/lib/life'
import type { LifeSettings } from '@/types/life'

const settings: LifeSettings = {
  enabled: true,
  backgroundWindowHours: 24,
  activityLevel: 'NORMAL',
  planningMinIntervalSeconds: 120,
  offlinePlanningIntervalMinutes: 45,
  dailyPlanningLimit: 40,
}

describe('life activity level', () => {
  it('exposes three levels in quiet → lively order', () => {
    expect(LIFE_ACTIVITY_LEVELS.map((item) => item.value)).toEqual(['QUIET', 'NORMAL', 'LIVELY'])
    expect(LIFE_ACTIVITY_LEVELS.map((item) => item.label)).toEqual(['安静', '正常', '活泼'])
  })

  it('labels unknown levels without inventing a rhythm', () => {
    expect(lifeActivityLevelLabel('LIVELY')).toBe('活泼')
    expect(lifeActivityLevelLabel(null)).toBe('未知')
  })

  it('renders the server-provided rhythm, not a hard-coded one', () => {
    expect(lifeRhythmText(settings)).toBe(
      '约每 2 分钟想一次 · 每天最多 40 次；离开后约 45 分钟想一次',
    )
    expect(
      lifeRhythmText({
        ...settings,
        activityLevel: 'QUIET',
        planningMinIntervalSeconds: 600,
        offlinePlanningIntervalMinutes: 120,
        dailyPlanningLimit: 12,
      }),
    ).toBe('约每 10 分钟想一次 · 每天最多 12 次；离开后约 2 小时想一次')
    expect(lifeRhythmText(null)).toBe('')
  })
})
