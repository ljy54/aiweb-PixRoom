/**
 * 户外场景动画/视差纯函数核心（M2）。
 *
 * 渲染无关：不依赖 Pixi / DOM / 真实时间，只做「时间/相机 → 数值」换算，
 * 方便单测与视觉基线复现。约定：
 * - 一切时间单位毫秒，位移单位虚拟像素（vpx），透明度 0..1；
 * - 周期 <= 0 / 非法入参不抛错，退化为静态值（配合 `animationsStill()` 做 reduced-motion）；
 * - 循环一律用取模，跨周期无缝；像素风动画按整数帧/整数档步进。
 *
 * 与渲染层的关系：`renderer-pixi` 的 layers.json 动画（WAVE/SWAY/DRIFT/BIRD/TWINKLE）
 * 与 PARALLAX 视差层直接消费本模块；SWAY/TWINKLE 的公式与
 * `renderer-pixi/homeLayers` 的 `curtainSwayPx` / `flickerFactorAt` 语义一致，
 * 但这里保持 core 不反向依赖渲染层，因此本地实现（同一公式，便于统一测试与降级）。
 */

import type { CameraState } from './camera'
import { nextRandom } from './particles'

const TAU = Math.PI * 2
const UINT32 = 4294967296

export interface AnimVec2 {
  x: number
  y: number
}

/** 场景矩形（世界坐标 vpx）。 */
export interface AnimBounds {
  x: number
  y: number
  width: number
  height: number
}

/** 海鸥/叶子/飘带的位置与镜像标记。 */
export interface BirdPose {
  x: number
  y: number
  /** true = 需要水平镜像（朝左飞）。 */
  flip: boolean
}

/** reduced-motion / 低端设备的动画参数集合；0 表示关闭对应动画。 */
export interface AnimationProfile {
  /** 视差因子：0 静止，0.5 远景半速，1 与场景同速。 */
  parallaxFactorX: number
  parallaxFactorY: number
  /** SWAY 摆动振幅（px）与周期（ms）。 */
  swayAmplitudePx: number
  swayPeriodMs: number
  /** TWINKLE 闪烁振幅（1±amplitude）与周期（ms）。 */
  twinkleAmplitude: number
  twinklePeriodMs: number
  /** 云影/雾横向漂移速度（px/s）。 */
  driftSpeedPxPerSec: number
  /** 水体帧动画周期（ms）；0 = 固定第 0 帧。 */
  waterPeriodMs: number
  /** 海鸥/叶子路径周期（ms）；0 = 停在起点。 */
  birdPeriodMs: number
}

const MOTION_PROFILE: AnimationProfile = Object.freeze({
  parallaxFactorX: 0.5,
  parallaxFactorY: 0.5,
  swayAmplitudePx: 2,
  swayPeriodMs: 5200,
  twinkleAmplitude: 0.12,
  twinklePeriodMs: 2400,
  driftSpeedPxPerSec: 6,
  waterPeriodMs: 900,
  birdPeriodMs: 9000,
})

/** 正常动态参数（渲染器启动时取一份）。 */
export function animationsMotion(): AnimationProfile {
  return { ...MOTION_PROFILE }
}

/** 静态参数：关闭视差/循环/闪烁/水波，供 prefers-reduced-motion 或低端降级使用。 */
export function animationsStill(): AnimationProfile {
  return {
    parallaxFactorX: 0,
    parallaxFactorY: 0,
    swayAmplitudePx: 0,
    swayPeriodMs: 0,
    twinkleAmplitude: 0,
    twinklePeriodMs: 0,
    driftSpeedPxPerSec: 0,
    waterPeriodMs: 0,
    birdPeriodMs: 0,
  }
}

/** 按 reduced-motion 开关选择动画参数。 */
export function resolveAnimations(reducedMotion = false): AnimationProfile {
  return reducedMotion ? animationsStill() : animationsMotion()
}

/**
 * 视差层位移（canvas 像素，已含 zoom）：把该层放在「不使用主相机变换的覆盖容器」时，
 * 直接设置 `layer.position = parallaxOffset(...)` 即可；factor=1 与主场景容器位移一致，
 * factor<1 比场景慢（远景），factor=0 完全静止，factor>1 比场景快（前景）。
 * 相机已被 clamp 的连续值直接使用，不做取整，因此不会因边界产生跳变。
 */
export function parallaxOffset(camera: CameraState, factorX = 1, factorY = 1): AnimVec2 {
  const zoom = finiteOr(camera?.zoom, 0)
  if (zoom <= 0) return { x: 0, y: 0 }
  return {
    x: normalizeZero(-finiteOr(camera?.x, 0) * finiteOr(factorX, 0) * zoom),
    y: normalizeZero(-finiteOr(camera?.y, 0) * finiteOr(factorY, 0) * zoom),
  }
}

/**
 * 同上，但用于「已经在主 world 容器内」的视差层：返回额外虚拟像素位移，
 * `layer.position = parallaxWorldOffset(...)`。两式等价：
 * `(worldOffset - camera) * zoom === parallaxOffset(...)`。
 */
export function parallaxWorldOffset(camera: CameraState, factorX = 1, factorY = 1): AnimVec2 {
  const zoom = finiteOr(camera?.zoom, 0)
  if (zoom <= 0) return { x: 0, y: 0 }
  return {
    x: normalizeZero(finiteOr(camera?.x, 0) * (1 - finiteOr(factorX, 0))),
    y: normalizeZero(finiteOr(camera?.y, 0) * (1 - finiteOr(factorY, 0))),
  }
}

/** 水体帧序号：0..frames-1 的整数，按 periodMs 步进并循环。 */
export function waterFrame(timeMs: number, frames: number, periodMs: number): number {
  const count = Math.floor(finiteOr(frames, 0))
  const period = finiteOr(periodMs, 0)
  const time = finiteOr(timeMs, 0)
  if (count < 1 || period <= 0) return 0
  return mod(Math.floor(time / period), count)
}

/**
 * 水面高光透明度 0..1（4 档整数步进，像素风，不做平滑插值）：
 * `round((0.5 + 0.5 * sin(2π(t/period + phase))) * 4) / 4`。
 */
export function waveAlpha(timeMs: number, periodMs: number, phase = 0): number {
  const time = finiteOr(timeMs, Number.NaN)
  const period = finiteOr(periodMs, Number.NaN)
  if (!Number.isFinite(time) || !Number.isFinite(period) || period <= 0) return 0
  const unit = mod(time / period + finiteOr(phase, 0), 1)
  const wave = 0.5 + 0.5 * Math.sin(TAU * unit)
  return Math.round(wave * 4) / 4
}

/** 云影/雾的循环横移：按 px/s 累积并在 0..spanPx 内取模（负速度同为正区间）。 */
export function driftOffset(timeMs: number, speedPxPerSec: number, spanPx: number): number {
  const span = finiteOr(spanPx, 0)
  if (!(span > 0)) return 0
  const distance = (finiteOr(timeMs, 0) / 1000) * finiteOr(speedPxPerSec, 0)
  return mod(distance, span)
}

/**
 * 海鸥/叶子/飘带的确定性循环路径：seed 决定相位/振幅/高度/朝向，periodMs 内横穿 bounds，
 * 两端各留 margin 作为出入场缓冲；y 用正弦上下浮动并夹在 bounds 内。
 * 同一入参恒等；periodMs<=0 时停在起点（reduced-motion）。
 */
export function birdPath(
  timeMs: number,
  bounds: AnimBounds,
  periodMs: number,
  seed = 1,
): BirdPose {
  const box = normalizeBounds(bounds)
  const period = finiteOr(periodMs, 0)
  const params = birdParams(seed)
  const margin = Math.max(8, box.width * 0.08)
  let progress = 0
  if (period > 0) progress = mod(finiteOr(timeMs, 0), period) / period
  const spanX = box.width + margin * 2
  const startX = params.direction > 0 ? box.x - margin : box.x + box.width + margin
  const x = startX + params.direction * progress * spanX
  const wave = Math.sin(TAU * (progress + params.phase)) * box.height * params.amplitudeRatio
  const y = clamp(
    box.y + box.height * params.baselineRatio + wave,
    box.y,
    box.y + box.height,
  )
  return { x, y, flip: params.direction < 0 }
}

/** 摆动位移：`amplitude * sin(2π(t/period + phase))`，返回 -|amplitude|..|amplitude|（与 SWAY 契约同式）。 */
export function swayOffset(
  timeMs: number,
  amplitudePx: number,
  periodMs: number,
  phase = 0,
): number {
  const amplitude = Math.abs(finiteOr(amplitudePx, 0))
  const period = finiteOr(periodMs, 0)
  const time = finiteOr(timeMs, Number.NaN)
  if (!Number.isFinite(time) || period <= 0 || amplitude <= 0) return 0
  const unit = mod(time / period + finiteOr(phase, 0), 1)
  return clamp(amplitude * Math.sin(TAU * unit), -amplitude, amplitude)
}

/** 闪烁系数：`1 + amplitude * sin(2π(t/period + phase))`，返回 1±|amplitude|（与 TWINKLE 契约同式）。 */
export function twinkleFactor(
  timeMs: number,
  periodMs: number,
  amplitude = 0.15,
  phase = 0,
): number {
  const strength = Math.abs(finiteOr(amplitude, 0))
  const period = finiteOr(periodMs, 0)
  const time = finiteOr(timeMs, Number.NaN)
  if (!Number.isFinite(time) || period <= 0 || strength <= 0) return 1
  const unit = mod(time / period + finiteOr(phase, 0), 1)
  return clamp(1 + strength * Math.sin(TAU * unit), 1 - strength, 1 + strength)
}

// ------------------------------------------------------------------ 内部

interface BirdParams {
  phase: number
  amplitudeRatio: number
  baselineRatio: number
  direction: 1 | -1
}

/** 由 seed 推导的确定性路径参数（mulberry32 风格，复用 core/particles 的 nextRandom）。 */
function birdParams(seed: number): BirdParams {
  let state = normalizeSeed(seed)
  const next = (): number => {
    const step = nextRandom(state)
    state = step.state
    return step.value
  }
  return {
    phase: next(),
    amplitudeRatio: 0.05 + next() * 0.12,
    baselineRatio: 0.15 + next() * 0.35,
    direction: next() < 0.5 ? -1 : 1,
  }
}

function normalizeBounds(bounds: AnimBounds | null | undefined): AnimBounds {
  return {
    x: finiteOr(bounds?.x, 0),
    y: finiteOr(bounds?.y, 0),
    width: Math.max(1, Math.abs(finiteOr(bounds?.width, 1))),
    height: Math.max(1, Math.abs(finiteOr(bounds?.height, 1))),
  }
}

function normalizeSeed(seed: number): number {
  const value = Number.isFinite(seed) ? Math.floor(Math.abs(seed)) : 1
  return value % UINT32
}

function finiteOr(value: number | undefined, fallback: number): number {
  return typeof value === 'number' && Number.isFinite(value) ? value : fallback
}

/** 把 -0 归一成 +0，避免 deep-equal / JSON 断言里的 -0 噪声。 */
function normalizeZero(value: number): number {
  return value === 0 ? 0 : value
}

function mod(value: number, size: number): number {
  if (!(size > 0) || !Number.isFinite(value)) return 0
  return ((value % size) + size) % size
}

function clamp(value: number, min: number, max: number): number {
  return Math.min(max, Math.max(min, value))
}
