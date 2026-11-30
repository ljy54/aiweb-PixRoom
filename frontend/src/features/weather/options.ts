import type { DayPhase } from '@/lib/dayPhase'
import type {
  EnvironmentSelection,
  PhaseOverride,
  WeatherOverride,
  WorldEnvironment,
  WorldPhase,
} from '@/types/world'
export const WEATHER_OPTIONS: { value: WeatherOverride; label: string }[] = [
  { value: 'AUTO', label: '自动天气' },
  { value: 'CLEAR', label: '晴' },
  { value: 'CLOUDY', label: '多云' },
  { value: 'RAIN', label: '雨' },
  { value: 'SNOW', label: '雪' },
  { value: 'WIND', label: '风' },
  { value: 'FOG', label: '雾' },
  { value: 'METEOR', label: '流星' },
]
export const PHASE_OPTIONS: { value: PhaseOverride; label: string }[] = [
  { value: 'AUTO', label: '自动' },
  { value: 'DAWN', label: '黎明' },
  { value: 'DAY', label: '白天' },
  { value: 'DUSK', label: '黄昏' },
  { value: 'NIGHT', label: '夜晚' },
]
export const PHASE_LABELS: Record<WorldPhase, string> = {
  DAWN: '黎明',
  DAY: '白天',
  DUSK: '黄昏',
  NIGHT: '夜晚',
}
export function legacyPhase(phase?: WorldPhase): DayPhase {
  return phase === 'NIGHT' ? 'NIGHT' : phase === 'DUSK' ? 'DUSK' : 'DAY'
}
export function environmentSelection(
  environment: WorldEnvironment | null | undefined,
  change: EnvironmentSelection,
): EnvironmentSelection {
  if (change.reset) return { reset: true }
  const weather = change.weather ?? environment?.weatherOverride ?? 'AUTO'
  const phase =
    weather === 'METEOR' ? 'NIGHT' : (change.phase ?? environment?.phaseOverride ?? 'AUTO')
  return { weather, phase }
}
