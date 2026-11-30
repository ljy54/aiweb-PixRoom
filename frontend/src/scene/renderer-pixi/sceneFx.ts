import { Container, Graphics } from 'pixi.js'
import type { FxKind, FxState, ParticleBounds } from '@/scene/core/particles'
import type { FxSummary } from '@/scene/core/particles'
import { createFxState, stepFxState, summarizeFx } from '@/scene/core/particles'

/** 供 PixiSceneRenderer.stats 使用的 fx 摘要类型。 */
export type SceneFxSummary = FxSummary

/** 粒子场配置：世界矩形 + 可选裁剪（HOME 窗洞），由渲染器按场景/天气推导。 */
export interface SceneFxConfig {
  kind: FxKind
  /** environment.seed：相同快照/天气得到相同粒子序列。 */
  seed: number
  /** 粒子场世界矩形；container 摆在 (bounds.x, bounds.y)。 */
  bounds: ParticleBounds
  /** 世界坐标裁剪矩形（如 windowOpening）；null/缺省 = 不裁剪（户外全屏）。 */
  clipRect?: ParticleBounds | null
  /** prefers-reduced-motion：粒子数量减半，且萤火/流星不闪。 */
  reducedMotion?: boolean
  countScale?: number
}

/** 一帧最多推进 100ms，与 HomeBackdrop 的步进上限一致。 */
const MAX_STEP_MS = 100
const TAU = Math.PI * 2

const COLORS = {
  rain: 0xa9d8d2,
  snow: 0xffffff,
  windLine: 0xd9a76c,
  windLeaf: 0x9dbf7d,
  fireflyGold: 0xffe6a3,
  fireflyMint: 0x8fd3c7,
  meteor: 0xfffaf0,
  fog: 0xd8e4e8,
} as const

/**
 * 天气特效层（EFFECTS z=85）：pet 之后、HomeBackdrop.over 之前。
 *
 * 只负责把 `core/particles` 的确定性状态画成几何图形；
 * 图层/相机变换由 `PixiSceneRenderer` 统一管理，这里不感知场景尺寸。
 * weather/phase/seed 变化只重建粒子状态，不触碰布局（不影响 layoutRebuilds）。
 */
export class SceneFx {
  /** 挂到渲染器的 worldLayer（相机缩放/平移会一起作用）。 */
  readonly container = new Container()

  private readonly graphics = new Graphics()
  private mask: Graphics | null = null
  private state: FxState | null = null
  private configKey = ''
  private reducedMotion = false
  private destroyed = false

  constructor() {
    this.container.visible = false
    this.container.addChild(this.graphics)
  }

  /** 供 dev/e2e 断言：当前粒子种类/数量/是否 reduced-motion。 */
  get summary(): FxSummary {
    if (!this.state) return { kind: 'none', count: 0, reducedMotion: this.reducedMotion }
    return summarizeFx(this.state)
  }

  /** 应用粒子场配置；相同配置重复调用不重置粒子。 */
  apply(config: SceneFxConfig): void {
    if (this.destroyed) return
    const bounds = normalizeBounds(config.bounds)
    const clip = config.clipRect ?? null
    const reducedMotion = Boolean(config.reducedMotion)
    const key = JSON.stringify([
      config.kind,
      normalizeSeed(config.seed),
      bounds,
      clip,
      reducedMotion,
      config.countScale??1,
    ])
    this.reducedMotion = reducedMotion
    if (key === this.configKey && this.state) return
    this.configKey = key
    this.state = createFxState({
      kind: config.kind,
      seed: config.seed,
      bounds,
      reducedMotion,
    })
    this.state.particles=this.state.particles.slice(0,Math.ceil(this.state.particles.length*(config.countScale??1)))
    this.container.position.set(bounds.x, bounds.y)
    const localClip = clip
      ? {
          x: clip.x - bounds.x,
          y: clip.y - bounds.y,
          width: clip.width,
          height: clip.height,
        }
      : null
    this.applyMask(localClip)
    this.draw()
  }

  /** 每帧推进粒子并重绘；无粒子时直接跳过。 */
  tick(deltaMS: number): void {
    if (this.destroyed || !this.state || this.state.kind === 'none' || this.reducedMotion) return
    const dt = Number.isFinite(deltaMS) ? Math.min(MAX_STEP_MS, Math.max(0, deltaMS)) : 0
    if (dt <= 0) return
    this.state = stepFxState(this.state, dt)
    this.draw()
  }

  /** 释放掩码与粒子状态；container 交给 Application.destroy 回收。 */
  destroy(): void {
    if (this.destroyed) return
    this.destroyed = true
    this.state = null
    this.configKey = ''
    this.graphics.mask = null
    this.graphics.clear()
    this.container.visible = false
    if (this.mask) {
      this.container.removeChild(this.mask)
      this.mask.destroy()
      this.mask = null
    }
  }

  // ------------------------------------------------------------------ 内部

  /** HOME 窗洞裁剪：mask 是 container 的子节点（局部坐标），只作用于粒子 Graphics。 */
  private applyMask(localClip: ParticleBounds | null): void {
    if (!localClip) {
      this.graphics.mask = null
      if (this.mask) {
        this.container.removeChild(this.mask)
        this.mask.destroy()
        this.mask = null
      }
      return
    }
    const mask = this.mask ?? new Graphics()
    mask.clear().rect(localClip.x, localClip.y, localClip.width, localClip.height).fill(0xffffff)
    if (!this.mask) {
      this.mask = mask
      this.container.addChild(mask)
    }
    this.graphics.mask = mask
  }

  private draw(): void {
    const graphics = this.graphics
    graphics.clear()
    const state = this.state
    if (!state || state.kind === 'none' || state.particles.length === 0) {
      this.container.visible = false
      return
    }
    this.container.visible = true
    const timeMs = state.timeMs
    for (const particle of state.particles) {
      switch (state.kind) {
        case 'rain': {
          const length = particle.size * 4
          graphics
            .moveTo(particle.x, particle.y)
            .lineTo(particle.x - particle.vx * 0.012, particle.y - length)
            .stroke({ width: 1, color: COLORS.rain, alpha: 0.55 })
          break
        }
        case 'snow':
          graphics.circle(particle.x, particle.y, particle.size).fill({
            color: COLORS.snow,
            alpha: 0.85,
          })
          break
        case 'wind': {
          const sway = Math.sin(TAU * (timeMs / 1900 + particle.phase)) * 1.5
          graphics
            .moveTo(particle.x, particle.y)
            .lineTo(particle.x - particle.size * 3, particle.y + sway)
            .stroke({ width: 1, color: COLORS.windLine, alpha: 0.55 })
          graphics.circle(particle.x, particle.y, particle.size * 0.7).fill({
            color: COLORS.windLeaf,
            alpha: 0.7,
          })
          break
        }
        case 'fireflies': {
          // reduced-motion：不闪烁，只保留微弱常亮
          const blink = state.reducedMotion
            ? 0
            : (Math.sin(TAU * (timeMs / 2200 + particle.phase)) + 1) * 0.5
          const color = particle.phase < 0.3 ? COLORS.fireflyMint : COLORS.fireflyGold
          // 外圈光晕 + 亮核：窗洞内也能读出“萤火”而不是噪点
          graphics.circle(particle.x, particle.y, particle.size * 2.6).fill({
            color,
            alpha: 0.08 + 0.1 * blink,
          })
          graphics.circle(particle.x, particle.y, particle.size).fill({
            color,
            alpha: 0.4 + 0.5 * blink,
          })
          break
        }
        case 'meteor': {
          const lifeRatio = particle.maxLife > 0 ? particle.life / particle.maxLife : 0
          const alpha = Math.min(1, Math.max(0, lifeRatio)) * 0.9
          graphics
            .moveTo(particle.x, particle.y)
            .lineTo(particle.x - particle.size, particle.y - particle.size * 0.65)
            .stroke({ width: 2, color: COLORS.meteor, alpha })
          graphics.circle(particle.x, particle.y, 1.6).fill({ color: COLORS.meteor, alpha })
          break
        }
        case 'fog':
          graphics.ellipse(particle.x, particle.y, particle.size, particle.size * 0.45).fill({
            color: COLORS.fog,
            alpha: 0.06,
          })
          break
        default:
          break
      }
    }
  }
}

function normalizeBounds(bounds: ParticleBounds | null | undefined): ParticleBounds {
  const x = Number.isFinite(bounds?.x) ? (bounds!.x as number) : 0
  const y = Number.isFinite(bounds?.y) ? (bounds!.y as number) : 0
  const width = Math.max(1, Math.abs(bounds?.width ?? 1))
  const height = Math.max(1, Math.abs(bounds?.height ?? 1))
  return { x, y, width, height }
}

function normalizeSeed(seed: number): number {
  const value = Number.isFinite(seed) ? Math.floor(Math.abs(seed)) : 1
  return value % 4294967296
}
