import type { DayPhase } from '@/lib/dayPhase'
import { floorStyleMeta, wallStyleMeta } from '@/lib/roomStyles'

/** 全屏昼夜叠层的染色与不透明度。 */
export interface PhaseTint {
  color: number
  alpha: number
}

const PHASE_TINTS: Record<DayPhase, PhaseTint> = {
  DAY: { color: 0xffe4a0, alpha: 0.1 },
  DUSK: { color: 0xf2836b, alpha: 0.16 },
  NIGHT: { color: 0x0c1222, alpha: 0.32 },
}

/** 时段叠层；`null` 表示不叠加（与原 DOM 叠层一致）。 */
export function phaseTint(phase: DayPhase | null): PhaseTint | null {
  if (!phase) return null
  return PHASE_TINTS[phase]
}

/** 墙面底色，复用 `@/lib/roomStyles`；未知样式回退首个样式。 */
export function wallColor(style: string): string {
  return wallStyleMeta(style).color
}

/** 地板底色，复用 `@/lib/roomStyles`；未知样式回退首个样式。 */
export function floorColor(style: string): string {
  return floorStyleMeta(style).color
}
