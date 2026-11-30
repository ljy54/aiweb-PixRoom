/** 2D 场景的轻量插值工具：指数收敛，帧率无关。 */

export interface Vec2 {
  x: number
  y: number
}

export interface Tint {
  r: number
  g: number
  b: number
  alpha: number
}

/** 指数收敛到目标；dt 为毫秒，tau 越大越慢。 */
export function approach(current: number, target: number, dtMs: number, tauMs: number): number {
  if (!Number.isFinite(dtMs) || dtMs <= 0) return current
  if (!Number.isFinite(tauMs) || tauMs <= 0) return target
  const factor = 1 - Math.exp(-dtMs / tauMs)
  return current + (target - current) * factor
}

export function approachVec(current: Vec2, target: Vec2, dtMs: number, tauMs = 90): Vec2 {
  return {
    x: approach(current.x, target.x, dtMs, tauMs),
    y: approach(current.y, target.y, dtMs, tauMs),
  }
}

export function approachTint(current: Tint, target: Tint, dtMs: number, tauMs = 180): Tint {
  return {
    r: approach(current.r, target.r, dtMs, tauMs),
    g: approach(current.g, target.g, dtMs, tauMs),
    b: approach(current.b, target.b, dtMs, tauMs),
    alpha: approach(current.alpha, target.alpha, dtMs, tauMs),
  }
}

export function tintFromHex(color: number, alpha: number): Tint {
  return {
    r: (color >> 16) & 0xff,
    g: (color >> 8) & 0xff,
    b: color & 0xff,
    alpha,
  }
}

export function tintToHex(tint: Tint): number {
  return (
    ((Math.round(tint.r) << 16) | (Math.round(tint.g) << 8) | Math.round(tint.b)) >>> 0
  )
}

/** RGB 差 <=1、alpha 差 <=epsilon 视为已到位，避免无限微调。 */
export function tintSettled(current: Tint, target: Tint, epsilon = 0.004): boolean {
  const rgbDelta =
    Math.abs(current.r - target.r) + Math.abs(current.g - target.g) + Math.abs(current.b - target.b)
  return rgbDelta <= 1 && Math.abs(current.alpha - target.alpha) <= epsilon
}
