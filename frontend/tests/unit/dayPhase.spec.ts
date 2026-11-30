import { describe, expect, it } from 'vitest'
import {
  DAY_PHASE_STORAGE_KEY,
  PHASE_LABELS,
  formatClock,
  normalizeOverride,
  persistOverride,
  phaseFromDate,
  phaseFromMinuteOfDay,
  phaseLabel,
  readStoredOverride,
  resolvePhase,
} from '@/lib/dayPhase'

const at = (hour: number, minute = 0) => new Date(2026, 10, 4, hour, minute, 0)

describe('lib/dayPhase 时段边界', () => {
  it('05:59 仍是夜晚，06:00-17:59 是白天', () => {
    expect(phaseFromDate(at(5, 59))).toBe('NIGHT')
    expect(phaseFromDate(at(6, 0))).toBe('DAY')
    expect(phaseFromDate(at(12, 0))).toBe('DAY')
    expect(phaseFromDate(at(17, 59))).toBe('DAY')
  })

  it('18:00-20:59 是黄昏', () => {
    expect(phaseFromDate(at(17, 59))).not.toBe('DUSK')
    expect(phaseFromDate(at(18, 0))).toBe('DUSK')
    expect(phaseFromDate(at(19, 30))).toBe('DUSK')
    expect(phaseFromDate(at(20, 59))).toBe('DUSK')
  })

  it('21:00-05:59 是夜晚', () => {
    expect(phaseFromDate(at(21, 0))).toBe('NIGHT')
    expect(phaseFromDate(at(23, 59))).toBe('NIGHT')
    expect(phaseFromDate(at(0, 0))).toBe('NIGHT')
    expect(phaseFromDate(at(5, 0))).toBe('NIGHT')
  })

  it('按分钟换算，并处理跨天取模', () => {
    expect(phaseFromMinuteOfDay(6 * 60)).toBe('DAY')
    expect(phaseFromMinuteOfDay(18 * 60 - 1)).toBe('DAY')
    expect(phaseFromMinuteOfDay(18 * 60)).toBe('DUSK')
    expect(phaseFromMinuteOfDay(21 * 60)).toBe('NIGHT')
    expect(phaseFromMinuteOfDay(24 * 60 + 7 * 60)).toBe('DAY')
    expect(phaseFromMinuteOfDay(-60)).toBe('NIGHT')
  })

  it('覆盖值优先于本机时钟', () => {
    expect(resolvePhase('DAY', at(23, 30))).toBe('DAY')
    expect(resolvePhase('DUSK', at(9, 0))).toBe('DUSK')
    expect(resolvePhase('NIGHT', at(9, 0))).toBe('NIGHT')
    expect(resolvePhase('AUTO', at(19, 0))).toBe('DUSK')
  })

  it('标签与时钟格式', () => {
    expect(phaseLabel('DAY')).toBe(PHASE_LABELS.DAY)
    expect(phaseLabel('DUSK')).toBe(PHASE_LABELS.DUSK)
    expect(phaseLabel('NIGHT')).toBe(PHASE_LABELS.NIGHT)
    expect(formatClock(at(6, 5))).toBe('06:05')
    expect(formatClock(at(23, 59))).toBe('23:59')
  })

  it('覆盖值持久化到 localStorage，非法值回落 AUTO', () => {
    localStorage.removeItem(DAY_PHASE_STORAGE_KEY)
    expect(readStoredOverride()).toBe('AUTO')
    persistOverride('NIGHT')
    expect(readStoredOverride()).toBe('NIGHT')
    persistOverride('AUTO')
    expect(readStoredOverride()).toBe('AUTO')
    expect(normalizeOverride('bad-value')).toBe('AUTO')
    expect(normalizeOverride(null)).toBe('AUTO')
    expect(normalizeOverride('DAY')).toBe('DAY')
  })
})
