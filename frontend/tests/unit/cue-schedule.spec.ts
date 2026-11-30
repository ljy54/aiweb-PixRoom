import { describe, expect, it } from 'vitest'
import { END_LEAD_MS, MID_RATIO, nextCue } from '@/features/room/cueSchedule'
import type { Cue } from '@/api/activities'

const seen = (...cues: Cue[]) => new Set<Cue>(cues)

describe('cueSchedule 听歌 cue 调度', () => {
  it('0% 起播触发 OPEN', () => {
    expect(nextCue({ durationMs: 200_000, positionMs: 0, seen: seen() })).toBe('OPEN')
    expect(nextCue({ durationMs: 200_000, positionMs: 2_000, seen: seen() })).toBe('OPEN')
  })

  it('MID 在 45% 边界触发，45% 前不触发', () => {
    const duration = 200_000
    expect(nextCue({ durationMs: duration, positionMs: duration * MID_RATIO - 1, seen: seen('OPEN') })).toBeNull()
    expect(nextCue({ durationMs: duration, positionMs: duration * MID_RATIO, seen: seen('OPEN') })).toBe('MID')
  })

  it('END 在 duration - 10.5s 边界触发，提前 1ms 不触发', () => {
    const duration = 200_000
    const endAt = duration - END_LEAD_MS
    expect(nextCue({ durationMs: duration, positionMs: endAt - 1, seen: seen('OPEN', 'MID') })).toBeNull()
    expect(nextCue({ durationMs: duration, positionMs: endAt, seen: seen('OPEN', 'MID') })).toBe('END')
  })

  it('每个 cue 只触发一次，重复调用由调用方加入 seen 后返回 null', () => {
    const duration = 200_000
    const handled = new Set<Cue>()
    const first = nextCue({ durationMs: duration, positionMs: 0, seen: handled })
    expect(first).toBe('OPEN')
    if (first) handled.add(first)
    expect(nextCue({ durationMs: duration, positionMs: 0, seen: handled })).toBeNull()

    const mid = nextCue({ durationMs: duration, positionMs: duration * MID_RATIO, seen: handled })
    expect(mid).toBe('MID')
    if (mid) handled.add(mid)
    expect(nextCue({ durationMs: duration, positionMs: duration * MID_RATIO, seen: handled })).toBeNull()
  })

  it('暂停或后退不重发已经触发过的 cue', () => {
    const duration = 200_000
    const handled = seen('OPEN', 'MID')
    expect(nextCue({ durationMs: duration, positionMs: 0, seen: handled })).toBeNull()
    expect(nextCue({ durationMs: duration, positionMs: duration * 0.3, seen: handled })).toBeNull()
    expect(nextCue({ durationMs: duration, positionMs: duration - END_LEAD_MS, seen: handled })).toBe('END')
  })

  it('时长未知时只允许 OPEN，之后不再调度', () => {
    for (const durationMs of [0, Number.NaN, Number.POSITIVE_INFINITY]) {
      expect(nextCue({ durationMs, positionMs: 0, seen: seen() })).toBe('OPEN')
      expect(nextCue({ durationMs, positionMs: 100, seen: seen('OPEN') })).toBeNull()
    }
  })

  it('同时越过 MID/END 时按 MID → END 顺序返回', () => {
    const duration = 200_000
    const handled = seen('OPEN')
    expect(nextCue({ durationMs: duration, positionMs: duration, seen: handled })).toBe('MID')
    handled.add('MID')
    expect(nextCue({ durationMs: duration, positionMs: duration, seen: handled })).toBe('END')
  })

  it('跳到 3s 之后再回来不补发 OPEN', () => {
    expect(nextCue({ durationMs: 200_000, positionMs: 4_000, seen: seen() })).toBeNull()
  })
})
