/**
 * 房间昼夜时段：纯函数，方便单测与复用。
 * DAY 06:00-17:59 / DUSK 18:00-20:59 / NIGHT 21:00-05:59。
 */
export type DayPhase = 'DAY' | 'DUSK' | 'NIGHT'
export type DayPhaseOverride = 'AUTO' | DayPhase

export const DAY_PHASE_STORAGE_KEY = 'pixroom:day-phase-override'
export const PHASE_REFRESH_MS = 30_000
export const DAY_START_MINUTE = 6 * 60
export const DUSK_START_MINUTE = 18 * 60
export const NIGHT_START_MINUTE = 21 * 60
export const MINUTES_PER_DAY = 24 * 60

export const PHASE_ORDER: DayPhase[] = ['DAY', 'DUSK', 'NIGHT']

export const PHASE_LABELS: Record<DayPhase, string> = {
  DAY: '白天',
  DUSK: '黄昏',
  NIGHT: '夜晚',
}

export const OVERRIDE_LABELS: Record<DayPhaseOverride, string> = {
  AUTO: '自动',
  DAY: '白天',
  DUSK: '黄昏',
  NIGHT: '夜晚',
}

export const PHASE_OPTIONS: Array<{ value: DayPhaseOverride; label: string }> = [
  { value: 'AUTO', label: OVERRIDE_LABELS.AUTO },
  { value: 'DAY', label: OVERRIDE_LABELS.DAY },
  { value: 'DUSK', label: OVERRIDE_LABELS.DUSK },
  { value: 'NIGHT', label: OVERRIDE_LABELS.NIGHT },
]

function normalizeMinuteOfDay(minuteOfDay: number): number {
  if (!Number.isFinite(minuteOfDay)) return 0
  const rounded = Math.floor(minuteOfDay)
  return ((rounded % MINUTES_PER_DAY) + MINUTES_PER_DAY) % MINUTES_PER_DAY
}

/** 一天中的第几分钟 -> 时段（边界按分钟精确划分）。 */
export function phaseFromMinuteOfDay(minuteOfDay: number): DayPhase {
  const minute = normalizeMinuteOfDay(minuteOfDay)
  if (minute >= DAY_START_MINUTE && minute < DUSK_START_MINUTE) return 'DAY'
  if (minute >= DUSK_START_MINUTE && minute < NIGHT_START_MINUTE) return 'DUSK'
  return 'NIGHT'
}

export function phaseFromDate(date: Date): DayPhase {
  return phaseFromMinuteOfDay(date.getHours() * 60 + date.getMinutes())
}

export function resolvePhase(override: DayPhaseOverride, date: Date = new Date()): DayPhase {
  return override === 'AUTO' ? phaseFromDate(date) : override
}

export function phaseLabel(phase: DayPhase): string {
  return PHASE_LABELS[phase]
}

function pad2(value: number): string {
  return String(value).padStart(2, '0')
}

export function formatClock(date: Date): string {
  return pad2(date.getHours()) + ':' + pad2(date.getMinutes())
}

export function normalizeOverride(value: unknown): DayPhaseOverride {
  if (value === 'DAY' || value === 'DUSK' || value === 'NIGHT' || value === 'AUTO') return value
  return 'AUTO'
}

function defaultStorage(): Storage | null {
  try {
    if (typeof window === 'undefined') return null
    return window.localStorage
  } catch {
    return null
  }
}

export function readStoredOverride(
  storageKey: string = DAY_PHASE_STORAGE_KEY,
  storage: Storage | null = defaultStorage(),
): DayPhaseOverride {
  if (!storage) return 'AUTO'
  try {
    return normalizeOverride(storage.getItem(storageKey))
  } catch {
    return 'AUTO'
  }
}

export function persistOverride(
  value: DayPhaseOverride,
  storageKey: string = DAY_PHASE_STORAGE_KEY,
  storage: Storage | null = defaultStorage(),
): void {
  if (!storage) return
  try {
    storage.setItem(storageKey, normalizeOverride(value))
  } catch {
    // 隐私模式/禁用 localStorage 时忽略，保持内存状态即可
  }
}
