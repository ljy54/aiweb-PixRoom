/**
 * 环境粒子与天气特效核心（M2）。
 *
 * 纯函数 + 确定性：只依赖 mulberry32 播种，不依赖 Pixi / DOM / 时间；
 * 同一 seed + 同一 dt 序列产生完全相同的状态，便于单测与视觉基线复现。
 * 坐标是「粒子场局部坐标」：粒子在 [0,width]×[0,height] 内循环，出界回卷；
 * 场的位置/裁剪由渲染层（sceneFx.ts）决定，因此 HOME 窗洞、户外全屏可复用同一套核心。
 */

/** 粒子特效种类；`none` = 当前天气/时段无粒子。 */
export type FxKind = 'none' | 'rain' | 'snow' | 'wind' | 'fireflies' | 'meteor' | 'fog'

/** 粒子场矩形（世界坐标；粒子使用相对该矩形左上角的局部坐标）。 */
export interface ParticleBounds {
  x: number
  y: number
  width: number
  height: number
}

export interface FxConfig {
  kind: FxKind
  /** environment.seed；相同 seed 的粒子序列可复现。 */
  seed: number
  bounds: ParticleBounds
  /** prefers-reduced-motion：数量减半，且渲染层不做闪烁。 */
  reducedMotion?: boolean
}

/** 单个粒子的确定性运动状态。 */
export interface FxParticle {
  x: number
  y: number
  vx: number
  vy: number
  size: number
  /** 0..1 相位，用于摆动/闪烁。 */
  phase: number
  /** 流星寿命（秒）；其余类型恒为 1。 */
  life: number
  maxLife: number
}

export interface FxState {
  kind: FxKind
  seed: number
  reducedMotion: boolean
  bounds: ParticleBounds
  timeMs: number
  /** mulberry32 的当前状态；step 时继续消费，保证跨帧确定性。 */
  rng: number
  particles: FxParticle[]
}

/** 供 dev/e2e 断言的 fx 摘要。 */
export interface FxSummary {
  kind: FxKind
  count: number
  reducedMotion: boolean
}

/** 各特效满配粒子数（reduced-motion 时减半）。 */
const FULL_COUNTS: Record<FxKind, number> = {
  none: 0,
  rain: 90,
  snow: 64,
  wind: 36,
  fireflies: 24,
  meteor: 10,
  fog: 5,
}

/** 一帧最多推进 100ms（切后台回来不瞬移，与 HomeBackdrop 一致）。 */
const MAX_STEP_MS = 100
const TAU = Math.PI * 2
const UINT32 = 4294967296

/**
 * 天气 + 昼夜 → 粒子种类：
 * RAIN→雨条、SNOW→雪粒、WIND→风线/落叶、FOG→雾、CLEAR+NIGHT→萤火、
 * METEOR+NIGHT→流星；CLOUDY 及其它组合无粒子（云影/闪电留后续）。
 */
export function weatherFxFor(
  weather: string | null | undefined,
  phase: string | null | undefined,
): FxKind {
  const value = typeof weather === 'string' ? weather.trim().toUpperCase() : ''
  const phaseValue = typeof phase === 'string' ? phase.trim().toUpperCase() : ''
  switch (value) {
    case 'RAIN':
      return 'rain'
    case 'SNOW':
      return 'snow'
    case 'WIND':
      return 'wind'
    case 'FOG':
      return 'fog'
    case 'METEOR':
      return phaseValue === 'NIGHT' ? 'meteor' : 'none'
    case 'CLEAR':
      return phaseValue === 'NIGHT' ? 'fireflies' : 'none'
    default:
      return 'none'
  }
}

/** 满配/减半后的粒子数量。 */
export function particleCountFor(kind: FxKind, reducedMotion = false): number {
  const full = FULL_COUNTS[kind] ?? 0
  return reducedMotion ? Math.ceil(full / 2) : full
}

/** mulberry32：给定 seed 返回 [0,1) 的确定性伪随机序列。 */
export function mulberry32(seed: number): () => number {
  let state = normalizeSeed(seed)
  return () => {
    const step = nextRandom(state)
    state = step.state
    return step.value
  }
}

/** mulberry32 的单步纯函数形式：`{ value, state }`。 */
export function nextRandom(state: number): { value: number; state: number } {
  const next = ((Number.isFinite(state) ? state : 0) + 0x6d2b79f5) >>> 0
  let t = next
  t = Math.imul(t ^ (t >>> 15), t | 1)
  t ^= t + Math.imul(t ^ (t >>> 7), t | 61)
  return { value: ((t ^ (t >>> 14)) >>> 0) / UINT32, state: next }
}

/** 用 environment.seed 创建初始粒子状态（不传 kind 按 none）。 */
export function createFxState(config: FxConfig): FxState {
  const kind = config.kind ?? 'none'
  const bounds = normalizeBounds(config.bounds)
  const reducedMotion = Boolean(config.reducedMotion)
  const seed = normalizeSeed(config.seed)
  let rng = seed
  const rand = (): number => {
    const step = nextRandom(rng)
    rng = step.state
    return step.value
  }
  const particles: FxParticle[] = []
  const count = particleCountFor(kind, reducedMotion)
  for (let index = 0; index < count; index++) particles.push(spawnParticle(kind, rand, bounds))
  return { kind, seed, reducedMotion, bounds, timeMs: 0, rng, particles }
}

/**
 * 推进一帧（纯函数：返回新状态，不修改入参）。
 * 非法/负数 dt 视为 0；超大 dt 钳到 100ms；粒子出界回卷。
 */
export function stepFxState(state: FxState, deltaMs: number): FxState {
  const dtMs = Number.isFinite(deltaMs) ? Math.min(MAX_STEP_MS, Math.max(0, deltaMs)) : 0
  if (dtMs <= 0 || state.kind === 'none' || state.particles.length === 0) return state
  const dt = dtMs / 1000
  const timeMs = state.timeMs + dtMs
  const { width, height } = state.bounds
  let rng = state.rng
  const rand = (): number => {
    const step = nextRandom(rng)
    rng = step.state
    return step.value
  }
  const particles = state.particles.map((particle) =>
    stepParticle(state.kind, particle, dt, timeMs, width, height, rand),
  )
  return { ...state, timeMs, rng, particles }
}

/** 供渲染器/e2e 的摘要；空状态返回 none。 */
export function summarizeFx(state: FxState | null | undefined): FxSummary {
  if (!state) return { kind: 'none', count: 0, reducedMotion: false }
  return { kind: state.kind, count: state.particles.length, reducedMotion: state.reducedMotion }
}

// ------------------------------------------------------------------ 内部

function stepParticle(
  kind: FxKind,
  particle: FxParticle,
  dt: number,
  timeMs: number,
  width: number,
  height: number,
  rand: () => number,
): FxParticle {
  switch (kind) {
    case 'rain': {
      return {
        ...particle,
        x: wrap(particle.x + particle.vx * dt, width),
        y: wrap(particle.y + particle.vy * dt, height),
      }
    }
    case 'snow': {
      // 冷天落雪：轻微左右摇摆
      const sway = Math.sin(TAU * (timeMs / 2600 + particle.phase)) * 18
      return {
        ...particle,
        x: wrap(particle.x + (particle.vx + sway) * dt, width),
        y: wrap(particle.y + particle.vy * dt, height),
      }
    }
    case 'wind': {
      // 风线/落叶：横向吹动 + 上下起伏
      const sway = Math.sin(TAU * (timeMs / 1900 + particle.phase)) * 26
      return {
        ...particle,
        x: wrap(particle.x + particle.vx * dt, width),
        y: wrap(particle.y + (particle.vy + sway) * dt, height),
      }
    }
    case 'fireflies': {
      // 萤火缓慢游荡：随机轻推并限速
      const vx = clamp(particle.vx + (rand() - 0.5) * 30 * dt, -18, 18)
      const vy = clamp(particle.vy + (rand() - 0.5) * 24 * dt, -14, 14)
      return {
        ...particle,
        vx,
        vy,
        x: wrap(particle.x + vx * dt, width),
        y: wrap(particle.y + vy * dt, height),
      }
    }
    case 'meteor': {
      const life = particle.life - dt
      if (life <= 0) return spawnParticle('meteor', rand, { x: 0, y: 0, width, height })
      return { ...particle, life, x: particle.x + particle.vx * dt, y: particle.y + particle.vy * dt }
    }
    case 'fog': {
      return { ...particle, x: wrap(particle.x + particle.vx * dt, width), y: particle.y }
    }
    default:
      return particle
  }
}

function spawnParticle(kind: FxKind, rand: () => number, bounds: ParticleBounds): FxParticle {
  const width = Math.max(1, bounds.width)
  const height = Math.max(1, bounds.height)
  switch (kind) {
    case 'rain':
      return {
        x: rand() * width,
        y: rand() * height,
        vx: (rand() - 0.5) * 36,
        vy: 200 + rand() * 220,
        size: 3 + rand() * 3,
        phase: rand(),
        life: 1,
        maxLife: 1,
      }
    case 'snow':
      return {
        x: rand() * width,
        y: rand() * height,
        vx: (rand() - 0.5) * 22,
        vy: 22 + rand() * 42,
        size: 1 + rand() * 1.6,
        phase: rand(),
        life: 1,
        maxLife: 1,
      }
    case 'wind':
      return {
        x: rand() * width,
        y: rand() * height,
        vx: 70 + rand() * 90,
        vy: (rand() - 0.5) * 36,
        size: 2.5 + rand() * 2.5,
        phase: rand(),
        life: 1,
        maxLife: 1,
      }
    case 'fireflies':
      return {
        x: rand() * width,
        y: rand() * height,
        vx: (rand() - 0.5) * 16,
        vy: (rand() - 0.5) * 12,
        size: 1.2 + rand() * 1.4,
        phase: rand(),
        life: 1,
        maxLife: 1,
      }
    case 'fog':
      return {
        x: rand() * width,
        y: rand() * height * 0.85,
        vx: -(5 + rand() * 9),
        vy: 0,
        size: 22 + rand() * 30,
        phase: rand(),
        life: 1,
        maxLife: 1,
      }
    case 'meteor': {
      const maxLife = 0.8 + rand() * 0.9
      return {
        x: rand() * width * 0.8,
        y: rand() * height * 0.25,
        vx: 90 + rand() * 80,
        vy: 55 + rand() * 55,
        size: 10 + rand() * 14,
        phase: rand(),
        life: maxLife * (0.3 + rand() * 0.7),
        maxLife,
      }
    }
    default:
      return { x: 0, y: 0, vx: 0, vy: 0, size: 0, phase: 0, life: 0, maxLife: 0 }
  }
}

function normalizeBounds(bounds: ParticleBounds | null | undefined): ParticleBounds {
  const x = toFinite(bounds?.x, 0)
  const y = toFinite(bounds?.y, 0)
  const width = Math.max(1, Math.abs(toFinite(bounds?.width, 1)))
  const height = Math.max(1, Math.abs(toFinite(bounds?.height, 1)))
  return { x, y, width, height }
}

function normalizeSeed(seed: number): number {
  const value = Number.isFinite(seed) ? Math.floor(Math.abs(seed)) : 1
  return value % UINT32
}

function wrap(value: number, size: number): number {
  if (!(size > 0) || !Number.isFinite(value)) return 0
  return ((value % size) + size) % size
}

function clamp(value: number, min: number, max: number): number {
  return Math.min(max, Math.max(min, value))
}

function toFinite(value: number | undefined, fallback: number): number {
  return typeof value === 'number' && Number.isFinite(value) ? value : fallback
}
