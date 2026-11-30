/**
 * 新小屋（A+C）图层契约的类型定义与纯函数。
 *
 * 契约真源：`frontend/public/scene/home/layers.json`
 * 设计文档：`docs/archive/scene-engine/2026-11-06-m1b-home-assets.md`
 *
 * 这里只做「数据 -> 数值」的换算（天空选图、灯光强度、闪烁系数、窗帘摆幅、
 * 图层缩放），不依赖 Pixi / DOM，方便在 jsdom 里直接单测；
 * 真正的 Graphics/Sprite 组装在 `homeBackdrop.ts`。
 */

import type { CameraViewport } from '@/scene/core/camera'
import { waterFrame as waterFrameIndex, waveAlpha } from '@/scene/core/animations'

/** layers.json 的 4 个视觉基线档（由 phase + weather 决定）。 */
export type HomeMode = 'day' | 'dusk' | 'night' | 'rain'

/** 小屋昼夜档位：比 `@/lib/dayPhase` 多一个 DAWN（M1c environment），视觉上并入 day 档。 */
export type HomePhase = 'DAWN' | 'DAY' | 'DUSK' | 'NIGHT'

/** 确定性天气：由后端 environment 提供；M2 起夜间可能出现 METEOR（流星窗口）。 */
export type HomeWeather = 'CLEAR' | 'CLOUDY' | 'WIND' | 'FOG' | 'RAIN' | 'SNOW' | 'METEOR'

const HOME_PHASES: readonly HomePhase[] = ['DAWN', 'DAY', 'DUSK', 'NIGHT']
const HOME_WEATHERS: readonly HomeWeather[] = [
  'CLEAR',
  'CLOUDY',
  'WIND',
  'FOG',
  'RAIN',
  'SNOW',
  'METEOR',
]

/** layers.json.camera：视口/默认偏移/平移边界/整数缩放档（M1c 小屋相机契约）。 */
export interface HomeCameraSpec {
  viewport: { width: number; height: number }
  default: { x: number; y: number }
  bounds: { minX: number; minY: number; maxX: number; maxY: number }
  scales: number[]
  defaultScale: number
}

/** layers.json 缺 camera（旧文件）时的兜底，与当前契约一致。 */
export const HOME_CAMERA_FALLBACK: HomeCameraSpec = {
  viewport: { width: 320, height: 224 },
  default: { x: 32, y: 16 },
  bounds: { minX: 0, minY: 0, maxX: 64, maxY: 32 },
  scales: [2, 3, 4],
  defaultScale: 3,
}

/** 由场景尺寸 + layers.json.camera 生成视口相机规格（渲染器与 DOM 热点层共用）。 */
export function cameraViewportFor(
  scene: { width: number; height: number },
  spec: HomeCameraSpec = HOME_CAMERA_FALLBACK,
): CameraViewport {
  return {
    viewportWidth: spec.viewport.width,
    viewportHeight: spec.viewport.height,
    sceneWidth: scene.width,
    sceneHeight: scene.height,
    zooms: spec.scales,
    defaultZoom: spec.defaultScale,
    defaultX: spec.default.x,
    defaultY: spec.default.y,
  }
}

export interface HomeTintStyle {
  color: string
  alpha: number
}

export interface HomeFlicker {
  type: string
  periodMs: number
  amplitude: number
  phase: number
}

export interface HomeLayerRegion {
  x: number
  y: number
  width: number
  height: number
}

export interface HomeLayerAnimation {
  type: string
  axis?: string
  amplitudePx?: number
  periodMs?: number
  phase?: number
  regions?: Record<string, HomeLayerRegion>
  assetTimes?: string[]
  note?: string
  /** v2 PARALLAX：相机平移时该层的位移系数（0=静止，1=与场景同速）。 */
  factorX?: number
  factorY?: number
  /** v2 WATER：帧数；v2 BIRD：同屏数量。 */
  frames?: number
  count?: number
  /** v2 BIRD：确定性路径 seed。 */
  seed?: number
  /** v2 WATER/BIRD：资产命名模板，如 `water-{n}.png`（{n} 1-based、{i} 0-based）。 */
  assetPattern?: string
  /** v2 FLOAT/WAVE：振幅别名（与 amplitudePx 同义）。 */
  amplitude?: number
  /** v2 DRIFT：横移速度与回卷跨度。 */
  speedPxPerSec?: number
  spanPx?: number
  /** v2 BIRD：飞行矩形（世界 vpx）。 */
  bounds?: HomeLayerRegion
}

export interface HomeLayerDef {
  id: string
  layer: string
  z: number
  src: string
  x: number
  y: number
  width: number
  height: number
  anchor?: string
  blend?: string
  opacity?: number
  /** 串灯在白/黄昏/夜晚/雨天的整体不透明度。 */
  opacityByMode?: Partial<Record<HomeMode, number>>
  animation?: HomeLayerAnimation | null
}

export interface HomeShaftPattern {
  type: string
  mullionWidth: number
  shadowRatio: number
  horizontalBandAt: number
}

export interface HomeLightDef {
  id: string
  kind: 'POINT' | 'AREA' | 'SHAFT' | 'LEAK' | string
  shape?: string
  x?: number
  y?: number
  width?: number
  height?: number
  radius?: number
  polygon?: number[][]
  color: Partial<Record<HomeMode, string>>
  intensity: Partial<Record<HomeMode, number>>
  flicker?: HomeFlicker | null
  shaftPattern?: HomeShaftPattern
}

export interface HomeBulbDef {
  index: number
  x: number
  y: number
  color: string
  radius: number
  intensity: Partial<Record<HomeMode, number>>
  flicker?: HomeFlicker | null
}

export interface HomeStringLights {
  asset?: string
  layer?: string
  wireColor?: string
  curve?: string
  bulbs: HomeBulbDef[]
  flickerCurve?: string
}

export interface HomeSkyAssetDef {
  src: string
  phase: string[]
  weather: string[]
}

export interface HomeSkyRule {
  id: string
  when: { weather: string[]; phases: string[] }
  asset: string
  priority: number
}

export interface HomeSkySpec {
  assets: Record<string, HomeSkyAssetDef>
  resolve: HomeSkyRule[]
  fallback: string
  byMode: Partial<Record<HomeMode, string>>
}

export interface HomeLayerOrderEntry {
  name: string
  z: number
  note?: string
}

export interface HomeLightingSpec {
  model?: string
  composite?: string
  ambient: Partial<Record<HomeMode, HomeTintStyle>>
  vignette: Partial<Record<HomeMode, HomeTintStyle>>
  lights: HomeLightDef[]
  stringLights: HomeStringLights
  contactShadow?: {
    color: string
    alpha: number
    heightRatio: number
    widthScale: number
    offsetY: number
  }
  previewTimeMs?: number
}

export interface HomeLayersManifest {
  version: number
  scene: string
  unit?: string
  size: { width: number; height: number }
  floorLine?: { y: number; wallBottom?: number }
  windowOpening?: HomeLayerRegion
  layerOrder: HomeLayerOrderEntry[]
  layers: HomeLayerDef[]
  sky: HomeSkySpec
  lighting: HomeLightingSpec
  /** M1c 相机契约；旧文件可能没有，用 HOME_CAMERA_FALLBACK 兜底。 */
  camera?: HomeCameraSpec
  /** v2：天气粒子裁剪策略；缺省时 windowOpening 存在即为 window，否则 screen。 */
  effectsMask?: SceneEffectsMask
  /** v2：视差层配置（可选；图层 animation.factorX/Y 亦可直接给）。 */
  parallax?: HomeParallaxSpec
  /** v2：水体帧/高光配置（可选；WATER 图层 animation 亦可直接给）。 */
  water?: HomeWaterSpec
}

/** v2：粒子裁剪策略（HOME=window，户外=screen）。 */
export type SceneEffectsMask = 'window' | 'screen'

/** v2：单条视差层配置。 */
export interface HomeParallaxLayerSpec {
  id: string
  factorX?: number
  factorY?: number
}

/** v2：顶层 parallax 段。 */
export interface HomeParallaxSpec {
  reference?: string
  layers?: HomeParallaxLayerSpec[]
  /** prefers-reduced-motion 时的系数（默认 0）。 */
  stillFactor?: number
}

export interface HomeWaterGlintSpec {
  periodMs?: number
  amplitude?: number
  phase?: number
}

/** v2：顶层 water 段。 */
export interface HomeWaterSpec {
  frames?: number
  periodMs?: number
  glint?: HomeWaterGlintSpec
  shore?: HomeLayerRegion
  note?: string
}

/** 灯光形状绘制用：径向衰减曲线 `(1 - d/r)^power`，与 generate.py 的 `_radial_patch` 同式。 */
export function lightFalloff(distanceRatio: number, power = 1.8): number {
  if (!Number.isFinite(distanceRatio)) return 0
  const ratio = Math.min(1, Math.max(0, distanceRatio))
  return Math.pow(1 - ratio, Math.max(0.01, power))
}

/** 光带垂直衰减：从窗口落地处 y=160 向下线性变暗（generate.py 的 `(1 - t) ** 1.4`）。 */
export function shaftVerticalFade(t: number, power = 1.4): number {
  if (!Number.isFinite(t)) return 0
  const ratio = Math.min(1, Math.max(0, t))
  return Math.pow(1 - ratio, Math.max(0.01, power))
}

/** 光带左右边缘羽化：与画面边缘距离除以 feather，开 0.7 次方（generate.py 同式）。 */
export function shaftFeather(edgeDistance: number, feather = 16): number {
  if (!Number.isFinite(edgeDistance) || feather <= 0) return 0
  const ratio = Math.min(1, Math.max(0, edgeDistance / feather))
  return Math.pow(ratio, 0.7)
}

/** 色相字符串 -> Pixi 颜色整数；支持 #rgb / #rrggbb / #rrggbbaa，非法值回退。 */
export function hexToInt(value: string | undefined, fallback = 0xffffff): number {
  if (typeof value !== 'string') return fallback
  const hex = value.trim().replace(/^#/, '')
  if (hex.length === 3) {
    return parseInt(hex[0]! + hex[0]! + hex[1]! + hex[1]! + hex[2]! + hex[2]!, 16)
  }
  if (hex.length >= 6) {
    const parsed = parseInt(hex.slice(0, 6), 16)
    return Number.isFinite(parsed) ? parsed : fallback
  }
  return fallback
}

/** 昼夜档位 + 天气 -> layers.json 的 4 个视觉基线档；RAIN/SNOW 优先用 rain 档。 */
export function modeForPhase(phase: HomePhase, weather: HomeWeather = 'CLEAR'): HomeMode {
  if (weather === 'RAIN' || weather === 'SNOW') return 'rain'
  if (phase === 'NIGHT') return 'night'
  if (phase === 'DUSK') return 'dusk'
  return 'day'
}

/**
 * 天空选图：按 `sky.resolve` 的 priority 降序取第一个命中，未命中用 `sky.fallback`。
 * 与契约 §4 的 `resolveSky(phase, weather)` 完全一致。
 */
export function resolveSkyAsset(
  sky: HomeSkySpec,
  phase: HomePhase,
  weather: HomeWeather = 'CLEAR',
): string {
  const rules = [...(sky.resolve ?? [])].sort((a, b) => b.priority - a.priority)
  for (const rule of rules) {
    const phases = rule.when?.phases ?? []
    const weathers = rule.when?.weather ?? []
    if (phases.includes(phase) && weathers.includes(weather)) return rule.asset
  }
  return sky.fallback
}

/** 当前 phase + weather 的天空图；不传 weather 时保持 M1b 的晴天行为。 */
export function skyAssetForPhase(
  manifest: HomeLayersManifest,
  phase: HomePhase,
  weather: HomeWeather = 'CLEAR',
): string {
  return resolveSkyAsset(manifest.sky, phase, weather)
}

/** 环境 phase 的运行时校验（后端字符串 -> HomePhase）。 */
export function isHomePhase(value: unknown): value is HomePhase {
  return typeof value === 'string' && (HOME_PHASES as readonly string[]).includes(value)
}

/** 环境 weather 的运行时校验（后端字符串 -> HomeWeather）。 */
export function isHomeWeather(value: unknown): value is HomeWeather {
  return typeof value === 'string' && (HOME_WEATHERS as readonly string[]).includes(value)
}

/** 缺省/非法天气按晴天处理，保证旧快照与脏数据不炸。 */
export function normalizeHomeWeather(value: unknown): HomeWeather {
  return isHomeWeather(value) ? value : 'CLEAR'
}

/** 环境罩色（over）；只取渲染需要的字段，避免把 note 等元数据带进绘制。 */
export function ambientStyle(lighting: HomeLightingSpec, mode: HomeMode): HomeTintStyle {
  const style = lighting.ambient[mode]
  return style ? { color: style.color, alpha: style.alpha } : { color: '#000000', alpha: 0 }
}

/** 暗角罩色（最后 over）。 */
export function vignetteStyle(lighting: HomeLightingSpec, mode: HomeMode): HomeTintStyle {
  const style = lighting.vignette[mode]
  return style ? { color: style.color, alpha: style.alpha } : { color: '#000000', alpha: 0 }
}

/** 闪烁系数：`1 + amplitude * sin(2π * (t / periodMs + phase))`（契约 §5.3）。 */
export function flickerFactorAt(flicker: HomeFlicker | null | undefined, timeMs: number): number {
  if (!flicker || !Number.isFinite(timeMs)) return 1
  const period = Math.max(1, flicker.periodMs || 1)
  const amplitude = Number.isFinite(flicker.amplitude) ? flicker.amplitude : 0
  const phase = Number.isFinite(flicker.phase) ? flicker.phase : 0
  return 1 + amplitude * Math.sin(2 * Math.PI * (timeMs / period + phase))
}

/** 单盏灯的当前强度（0..1，闪烁可略高于基准值，绘制时再钳制）。 */
export function lightIntensityAt(
  light: Pick<HomeLightDef, 'intensity' | 'flicker'>,
  mode: HomeMode,
  timeMs: number,
): number {
  const base = light.intensity[mode] ?? 0
  if (!Number.isFinite(base) || base <= 0) return 0
  return Math.max(0, base * flickerFactorAt(light.flicker, timeMs))
}

/** 串灯单颗灯泡的时间偏移：`lighting.previewTimeMs` 之外，契约要求逐颗错开相位。 */
export const BULB_TIME_OFFSET_MS = 37

/** 串灯单颗灯泡的当前强度（逐颗相位 = index * 37ms，与 generate.py 一致）。 */
export function bulbIntensityAt(bulb: HomeBulbDef, mode: HomeMode, timeMs: number): number {
  const base = bulb.intensity[mode] ?? 0
  if (!Number.isFinite(base) || base <= 0) return 0
  const offset = Number.isFinite(bulb.index) ? bulb.index * BULB_TIME_OFFSET_MS : 0
  return Math.max(0, base * flickerFactorAt(bulb.flicker, timeMs + offset))
}

/** 窗帘摆幅（底部水平像素）：`amplitude * sin(2π * (t / period + phase))`。 */
export function curtainSwayPx(
  animation: HomeLayerAnimation | null | undefined,
  timeMs: number,
): number {
  if (!animation || animation.type !== 'SWAY' || !Number.isFinite(timeMs)) return 0
  const period = Math.max(1, animation.periodMs ?? 5200)
  const amplitude = animation.amplitudePx ?? 0
  const phase = animation.phase ?? 0
  return amplitude * Math.sin(2 * Math.PI * (timeMs / period + phase))
}

/** 串灯整体不透明度：优先 `opacityByMode`，否则退回图层 opacity。 */
export function stringLightsOpacity(layer: HomeLayerDef | undefined, mode: HomeMode): number {
  if (!layer) return 1
  const byMode = layer.opacityByMode?.[mode]
  if (typeof byMode === 'number') return Math.min(1, Math.max(0, byMode))
  const opacity = layer.opacity
  return typeof opacity === 'number' ? Math.min(1, Math.max(0, opacity)) : 1
}

/** 按 id 取图层定义。 */
export function layerById(manifest: HomeLayersManifest, id: string): HomeLayerDef | undefined {
  return manifest.layers.find((layer) => layer.id === id)
}

/** layers.json 尺寸装进渲染器虚拟画布：整数倍优先，不足时等比缩小并居中。 */
export function fitLayerScale(
  size: { width: number; height: number },
  virtual: { width: number; height: number },
): { scale: number; offsetX: number; offsetY: number } {
  const width = Math.max(1, size.width)
  const height = Math.max(1, size.height)
  const viewWidth = Math.max(1, virtual.width)
  const viewHeight = Math.max(1, virtual.height)
  const scale = Math.min(viewWidth / width, viewHeight / height)
  const safeScale = Number.isFinite(scale) && scale > 0 ? scale : 1
  return {
    scale: safeScale,
    offsetX: (viewWidth - width * safeScale) / 2,
    offsetY: (viewHeight - height * safeScale) / 2,
  }
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null
}

function isFiniteNumber(value: unknown): value is number {
  return typeof value === 'number' && Number.isFinite(value)
}

function isCameraSpec(value: unknown): value is HomeCameraSpec {
  if (!isRecord(value)) return false
  const viewport = value.viewport
  if (
    !isRecord(viewport) ||
    !isFiniteNumber(viewport.width) ||
    !isFiniteNumber(viewport.height) ||
    viewport.width <= 0 ||
    viewport.height <= 0
  ) {
    return false
  }
  const fallback = value.default
  if (!isRecord(fallback) || !isFiniteNumber(fallback.x) || !isFiniteNumber(fallback.y)) return false
  const bounds = value.bounds
  if (
    !isRecord(bounds) ||
    !isFiniteNumber(bounds.minX) ||
    !isFiniteNumber(bounds.minY) ||
    !isFiniteNumber(bounds.maxX) ||
    !isFiniteNumber(bounds.maxY)
  ) {
    return false
  }
  if (!Array.isArray(value.scales) || value.scales.length === 0) return false
  if (!value.scales.every((scale) => isFiniteNumber(scale) && scale > 0)) return false
  return isFiniteNumber(value.defaultScale) && value.defaultScale > 0
}

/**
 * layers.json 结构校验：只校验渲染必需字段。
 * 结构不符时让加载失败并退回旧背景，而不是带着半个 manifest 崩在渲染循环里。
 */
export function isHomeLayersManifest(value: unknown): value is HomeLayersManifest {
  if (!isRecord(value)) return false
  const size = value.size
  if (!isRecord(size) || !isFiniteNumber(size.width) || !isFiniteNumber(size.height)) return false
  if (size.width <= 0 || size.height <= 0) return false
  if (!Array.isArray(value.layerOrder) || value.layerOrder.length === 0) return false
  if (!Array.isArray(value.layers) || value.layers.length === 0) return false
  const layersOk = value.layers.every((layer) => {
    if (!isRecord(layer)) return false
    return (
      typeof layer.id === 'string' &&
      typeof layer.layer === 'string' &&
      typeof layer.src === 'string' &&
      isFiniteNumber(layer.z) &&
      isFiniteNumber(layer.x) &&
      isFiniteNumber(layer.y) &&
      isFiniteNumber(layer.width) &&
      isFiniteNumber(layer.height)
    )
  })
  if (!layersOk) return false
  const sky = value.sky
  if (!isRecord(sky) || !Array.isArray(sky.resolve) || typeof sky.fallback !== 'string')
    return false
  const lighting = value.lighting
  if (!isRecord(lighting)) return false
  if (!isRecord(lighting.ambient) || !isRecord(lighting.vignette)) return false
  if (!Array.isArray(lighting.lights)) return false
  const strings = lighting.stringLights
  if (!isRecord(strings) || !Array.isArray(strings.bulbs)) return false
  // camera 可选（旧 layers.json 没有）；存在则必须结构完整
  if (value.camera !== undefined && !isCameraSpec(value.camera)) return false
  return true
}

// ================================================================== v2 户外扩展
// 以下均为可选能力：v1（HOME）layers.json 缺这些字段时行为与 M1 完全一致。

/** 前端已支持渲染的私有场景。 */
export const SCENE_CODES = ['HOME', 'GARDEN', 'BEACH'] as const
export type SceneCodeName = (typeof SCENE_CODES)[number]

/** 场景素材目录（相对 BASE_URL），如 `scene/garden`。 */
export function sceneAssetDir(code: string): string {
  const normalized = (code || 'HOME').trim().toLowerCase()
  return `scene/${normalized || 'home'}`
}

/** 场景 layers.json 相对路径，如 `scene/garden/layers.json`（HOME 仍为 `scene/home/layers.json`）。 */
export function sceneLayersUrl(code: string): string {
  return `${sceneAssetDir(code)}/layers.json`
}

/**
 * 展开动画资产命名模板：`{n}` 为 1-based 序号、`{i}` 为 0-based 序号。
 * 无占位符或数量非法时返回空数组（调用方回退到图层 src）。
 */
export function expandAssetPattern(
  pattern: string | null | undefined,
  count: number,
): string[] {
  if (typeof pattern !== 'string' || pattern.length === 0) return []
  const total = Math.floor(Number.isFinite(count) ? count : 0)
  if (total <= 0) return []
  const hasN = pattern.includes('{n}')
  const hasI = pattern.includes('{i}')
  if (!hasN && !hasI) return []
  const result: string[] = []
  for (let index = 0; index < total; index++) {
    result.push(
      pattern
        .replaceAll('{n}', String(index + 1))
        .replaceAll('{i}', String(index)),
    )
  }
  return result
}

/**
 * 天气粒子裁剪策略：显式 effectsMask 优先；
 * 否则有 windowOpening 视为窗外（HOME v1），没有则整屏（户外）。
 */
export function particleMaskFor(manifest: HomeLayersManifest): SceneEffectsMask {
  if (manifest.effectsMask === 'window' || manifest.effectsMask === 'screen') {
    return manifest.effectsMask
  }
  return manifest.windowOpening ? 'window' : 'screen'
}

/** 视差层配置：顶层 parallax.layers 与图层 animation.factorX/Y 合并（顶层优先）。 */
export function parallaxLayerSpecs(manifest: HomeLayersManifest): HomeParallaxLayerSpec[] {
  const specs = new Map<string, HomeParallaxLayerSpec>()
  for (const def of manifest.layers) {
    const animation = def.animation
    if (!animation || animation.type !== 'PARALLAX') continue
    specs.set(def.id, {
      id: def.id,
      factorX: isFiniteNumber(animation.factorX) ? animation.factorX : 0.5,
      factorY: isFiniteNumber(animation.factorY) ? animation.factorY : 0.5,
    })
  }
  for (const spec of manifest.parallax?.layers ?? []) {
    if (!spec || typeof spec.id !== 'string') continue
    specs.set(spec.id, {
      id: spec.id,
      factorX: isFiniteNumber(spec.factorX) ? spec.factorX : (specs.get(spec.id)?.factorX ?? 0.5),
      factorY: isFiniteNumber(spec.factorY) ? spec.factorY : (specs.get(spec.id)?.factorY ?? 0.5),
    })
  }
  return [...specs.values()]
}

/**
 * 某个视差层的有效系数：reduced-motion 时用 manifest.parallax.stillFactor（默认 0）。
 * 未配置时返回 null（该层不做视差）。
 */
export function effectiveParallaxFactor(
  manifest: HomeLayersManifest,
  layerId: string,
  reducedMotion = false,
): { factorX: number; factorY: number } | null {
  const spec = parallaxLayerSpecs(manifest).find((item) => item.id === layerId)
  if (!spec) return null
  if (reducedMotion) {
    const still = isFiniteNumber(manifest.parallax?.stillFactor)
      ? manifest.parallax.stillFactor
      : 0
    return { factorX: still, factorY: still }
  }
  return { factorX: spec.factorX ?? 0, factorY: spec.factorY ?? 0 }
}

/** 水体帧序号：无水体配置返回 -1；reduced-motion 固定首帧。 */
export function waterFrameAt(
  manifest: HomeLayersManifest,
  timeMs: number,
  reducedMotion = false,
): number {
  const frames = Math.floor(
    isFiniteNumber(manifest.water?.frames) ? manifest.water.frames : (findWaterAnimation(manifest)?.frames ?? 0),
  )
  const period = isFiniteNumber(manifest.water?.periodMs)
    ? manifest.water.periodMs
    : (findWaterAnimation(manifest)?.periodMs ?? 0)
  if (frames < 1 || !(period > 0)) return -1
  if (reducedMotion) return 0
  return waterFrameIndex(timeMs, frames, period)
}

/** 水面高光透明度（0..1）：无 glint 配置返回 0；reduced-motion 为 0（静止高光）。 */
export function waterGlintAlphaAt(
  manifest: HomeLayersManifest,
  timeMs: number,
  reducedMotion = false,
): number {
  const glint = manifest.water?.glint
  if (!glint || !(isFiniteNumber(glint.periodMs) && glint.periodMs > 0)) return 0
  if (reducedMotion) return 0
  return waveAlpha(timeMs, glint.periodMs, isFiniteNumber(glint.phase) ? glint.phase : 0)
}

/** BIRD 动画的路径参数（缺省值保证 v2 素材字段不全也能动起来）。 */
export function birdAnimationSpec(
  animation: HomeLayerAnimation | null | undefined,
  fallbackBounds: HomeLayerRegion,
): { count: number; seed: number; periodMs: number; bounds: HomeLayerRegion } | null {
  if (!animation || animation.type !== 'BIRD') return null
  const count = Math.max(1, Math.min(8, Math.floor(isFiniteNumber(animation.count) ? animation.count : 1)))
  const seed = isFiniteNumber(animation.seed) ? animation.seed : 1
  const periodMs = isFiniteNumber(animation.periodMs) && animation.periodMs > 0 ? animation.periodMs : 9000
  const rawBounds = animation.bounds
  const bounds =
    rawBounds &&
    isFiniteNumber(rawBounds.width) &&
    isFiniteNumber(rawBounds.height) &&
    rawBounds.width > 0 &&
    rawBounds.height > 0
      ? {
          x: isFiniteNumber(rawBounds.x) ? rawBounds.x : fallbackBounds.x,
          y: isFiniteNumber(rawBounds.y) ? rawBounds.y : fallbackBounds.y,
          width: rawBounds.width,
          height: rawBounds.height,
        }
      : fallbackBounds
  return { count, seed, periodMs, bounds }
}

function findWaterAnimation(manifest: HomeLayersManifest): HomeLayerAnimation | null {
  return manifest.layers.find((def) => def.animation?.type === 'WATER')?.animation ?? null
}

// ------------------------------------------------------------------ v2 解析

/**
 * 容错解析 layers.json（v1 HOME / v2 GARDEN/BEACH）：
 * - v1 字段按原语义保留；
 * - v2 未知字段忽略；缺省 sky/lighting/layerOrder 时补安全默认值；
 * - 结构关键字段（size / layers）非法返回 null，由加载器回退旧程序化背景。
 */
export function parseSceneLayersManifest(value: unknown): HomeLayersManifest | null {
  if (!isRecord(value)) return null
  const size = value.size
  if (!isRecord(size) || !isFiniteNumber(size.width) || !isFiniteNumber(size.height)) return null
  if (size.width <= 0 || size.height <= 0) return null
  if (!Array.isArray(value.layers) || value.layers.length === 0) return null

  const layers: HomeLayerDef[] = []
  for (const raw of value.layers) {
    const def = normalizeLayer(raw)
    if (!def) return null
    layers.push(def)
  }

  const manifest: HomeLayersManifest = {
    version: isFiniteNumber(value.version) ? value.version : 1,
    scene: typeof value.scene === 'string' ? value.scene : '',
    size: { width: size.width, height: size.height },
    layerOrder: normalizeLayerOrder(value.layerOrder, layers),
    layers,
    sky: normalizeSky(value.sky),
    lighting: normalizeLighting(value.lighting),
  }
  if (typeof value.unit === 'string') manifest.unit = value.unit
  if (isRecord(value.floorLine) && isFiniteNumber(value.floorLine.y)) {
    manifest.floorLine = {
      y: value.floorLine.y,
      ...(isFiniteNumber(value.floorLine.wallBottom) ? { wallBottom: value.floorLine.wallBottom } : {}),
    }
  }
  if (isRegion(value.windowOpening)) manifest.windowOpening = copyRegion(value.windowOpening)
  if (isCameraSpec(value.camera)) manifest.camera = value.camera
  if (value.effectsMask === 'window' || value.effectsMask === 'screen') {
    manifest.effectsMask = value.effectsMask
  }
  const parallax = normalizeParallax(value.parallax)
  if (parallax) manifest.parallax = parallax
  const water = normalizeWater(value.water)
  if (water) manifest.water = water
  return manifest
}

function normalizeLayer(raw: unknown): HomeLayerDef | null {
  if (!isRecord(raw)) return null
  if (typeof raw.id !== 'string' || typeof raw.layer !== 'string') return null
  if (
    !isFiniteNumber(raw.z) ||
    !isFiniteNumber(raw.x) ||
    !isFiniteNumber(raw.y) ||
    !isFiniteNumber(raw.width) ||
    !isFiniteNumber(raw.height)
  ) {
    return null
  }
  const def: HomeLayerDef = {
    id: raw.id,
    layer: raw.layer,
    z: raw.z,
    src: typeof raw.src === 'string' ? raw.src : '',
    x: raw.x,
    y: raw.y,
    width: raw.width,
    height: raw.height,
  }
  if (typeof raw.anchor === 'string') def.anchor = raw.anchor
  if (typeof raw.blend === 'string') def.blend = raw.blend
  if (isFiniteNumber(raw.opacity)) def.opacity = raw.opacity
  const byMode = raw.opacityByMode
  if (isRecord(byMode)) {
    const normalized: Partial<Record<HomeMode, number>> = {}
    for (const mode of ['day', 'dusk', 'night', 'rain'] as const) {
      const entry = byMode[mode]
      if (isFiniteNumber(entry)) normalized[mode] = entry
    }
    if (Object.keys(normalized).length > 0) def.opacityByMode = normalized
  }
  const animation = normalizeLayerAnimation(raw.animation)
  if (animation) def.animation = animation
  return def
}

function normalizeLayerAnimation(raw: unknown): HomeLayerAnimation | null {
  if (!isRecord(raw) || typeof raw.type !== 'string') return null
  const animation: HomeLayerAnimation = { type: raw.type }
  if (typeof raw.axis === 'string') animation.axis = raw.axis
  if (typeof raw.note === 'string') animation.note = raw.note
  if (typeof raw.assetPattern === 'string') animation.assetPattern = raw.assetPattern
  const numericKeys = [
    'amplitudePx',
    'periodMs',
    'phase',
    'factorX',
    'factorY',
    'frames',
    'count',
    'seed',
    'amplitude',
    'speedPxPerSec',
    'spanPx',
  ] as const
  for (const key of numericKeys) {
    const entry = raw[key]
    if (isFiniteNumber(entry)) animation[key] = entry
  }
  if (Array.isArray(raw.assetTimes) && raw.assetTimes.every((item) => typeof item === 'string')) {
    animation.assetTimes = [...raw.assetTimes]
  }
  if (isRecord(raw.regions)) {
    const regions: Record<string, HomeLayerRegion> = {}
    for (const [name, region] of Object.entries(raw.regions)) {
      if (isRegion(region)) regions[name] = copyRegion(region)
    }
    if (Object.keys(regions).length > 0) animation.regions = regions
  }
  if (isRegion(raw.bounds)) animation.bounds = copyRegion(raw.bounds)
  return animation
}

function normalizeLayerOrder(
  raw: unknown,
  layers: HomeLayerDef[],
): HomeLayerOrderEntry[] {
  if (Array.isArray(raw)) {
    const entries: HomeLayerOrderEntry[] = []
    for (const entry of raw) {
      if (!isRecord(entry) || typeof entry.name !== 'string' || !isFiniteNumber(entry.z)) continue
      const normalized: HomeLayerOrderEntry = { name: entry.name, z: entry.z }
      if (typeof entry.note === 'string') normalized.note = entry.note
      entries.push(normalized)
    }
    if (entries.length > 0) return entries
  }
  // v2 允许省略 layerOrder：按图层的 layer 名与最小 z 推导
  const derived = new Map<string, number>()
  for (const def of layers) {
    const current = derived.get(def.layer)
    derived.set(def.layer, current === undefined ? def.z : Math.min(current, def.z))
  }
  return [...derived.entries()].map(([name, z]) => ({ name, z }))
}

function normalizeSky(raw: unknown): HomeSkySpec {
  if (!isRecord(raw)) return { assets: {}, resolve: [], fallback: '', byMode: {} }
  const assets: HomeSkySpec['assets'] = {}
  if (isRecord(raw.assets)) {
    for (const [name, asset] of Object.entries(raw.assets)) {
      if (!isRecord(asset) || typeof asset.src !== 'string') continue
      assets[name] = {
        src: asset.src,
        phase: Array.isArray(asset.phase) ? asset.phase.filter((v): v is string => typeof v === 'string') : [],
        weather: Array.isArray(asset.weather)
          ? asset.weather.filter((v): v is string => typeof v === 'string')
          : [],
      }
    }
  }
  const resolve: HomeSkyRule[] = []
  if (Array.isArray(raw.resolve)) {
    for (const rule of raw.resolve) {
      if (!isRecord(rule) || typeof rule.asset !== 'string') continue
      const when = isRecord(rule.when) ? rule.when : {}
      resolve.push({
        id: typeof rule.id === 'string' ? rule.id : rule.asset,
        when: {
          weather: Array.isArray(when.weather)
            ? when.weather.filter((v): v is string => typeof v === 'string')
            : [],
          phases: Array.isArray(when.phases)
            ? when.phases.filter((v): v is string => typeof v === 'string')
            : [],
        },
        asset: rule.asset,
        priority: isFiniteNumber(rule.priority) ? rule.priority : 0,
      })
    }
  }
  const byMode: HomeSkySpec['byMode'] = {}
  if (isRecord(raw.byMode)) {
    for (const mode of ['day', 'dusk', 'night', 'rain'] as const) {
      const entry = raw.byMode[mode]
      if (typeof entry === 'string') byMode[mode] = entry
    }
  }
  return { assets, resolve, fallback: typeof raw.fallback === 'string' ? raw.fallback : '', byMode }
}

function normalizeLighting(raw: unknown): HomeLightingSpec {
  const empty: HomeLightingSpec = {
    ambient: {},
    vignette: {},
    lights: [],
    stringLights: { bulbs: [] },
  }
  if (!isRecord(raw)) return empty
  const lighting: HomeLightingSpec = {
    ambient: normalizeTintStyles(raw.ambient),
    vignette: normalizeTintStyles(raw.vignette),
    lights: Array.isArray(raw.lights)
      ? raw.lights.filter((light): light is HomeLightDef => isLightDef(light))
      : [],
    stringLights: normalizeStringLights(raw.stringLights),
  }
  if (typeof raw.model === 'string') lighting.model = raw.model
  if (typeof raw.composite === 'string') lighting.composite = raw.composite
  if (isFiniteNumber(raw.previewTimeMs)) lighting.previewTimeMs = raw.previewTimeMs
  if (isRecord(raw.contactShadow) && typeof raw.contactShadow.color === 'string') {
    lighting.contactShadow = {
      color: raw.contactShadow.color,
      alpha: isFiniteNumber(raw.contactShadow.alpha) ? raw.contactShadow.alpha : 0.3,
      heightRatio: isFiniteNumber(raw.contactShadow.heightRatio) ? raw.contactShadow.heightRatio : 0.24,
      widthScale: isFiniteNumber(raw.contactShadow.widthScale) ? raw.contactShadow.widthScale : 1.05,
      offsetY: isFiniteNumber(raw.contactShadow.offsetY) ? raw.contactShadow.offsetY : 2,
    }
  }
  return lighting
}

function normalizeTintStyles(raw: unknown): Partial<Record<HomeMode, HomeTintStyle>> {
  const styles: Partial<Record<HomeMode, HomeTintStyle>> = {}
  if (!isRecord(raw)) return styles
  for (const mode of ['day', 'dusk', 'night', 'rain'] as const) {
    const entry = raw[mode]
    if (isRecord(entry) && typeof entry.color === 'string' && isFiniteNumber(entry.alpha)) {
      styles[mode] = { color: entry.color, alpha: entry.alpha }
    }
  }
  return styles
}

function normalizeStringLights(raw: unknown): HomeStringLights {
  if (!isRecord(raw)) return { bulbs: [] }
  const stringLights: HomeStringLights = { bulbs: [] }
  if (typeof raw.asset === 'string') stringLights.asset = raw.asset
  if (typeof raw.layer === 'string') stringLights.layer = raw.layer
  if (typeof raw.wireColor === 'string') stringLights.wireColor = raw.wireColor
  if (typeof raw.curve === 'string') stringLights.curve = raw.curve
  if (typeof raw.flickerCurve === 'string') stringLights.flickerCurve = raw.flickerCurve
  if (Array.isArray(raw.bulbs)) {
    stringLights.bulbs = raw.bulbs.filter((bulb): bulb is HomeBulbDef => {
      if (!isRecord(bulb)) return false
      return (
        isFiniteNumber(bulb.index) &&
        isFiniteNumber(bulb.x) &&
        isFiniteNumber(bulb.y) &&
        typeof bulb.color === 'string' &&
        isFiniteNumber(bulb.radius) &&
        isRecord(bulb.intensity)
      )
    })
  }
  return stringLights
}

function isLightDef(value: unknown): value is HomeLightDef {
  if (!isRecord(value) || !isRecord(value.color) || !isRecord(value.intensity)) return false
  return typeof value.id === 'string' && typeof value.kind === 'string'
}

function normalizeParallax(raw: unknown): HomeParallaxSpec | null {
  if (!isRecord(raw)) return null
  const layers: HomeParallaxLayerSpec[] = []
  if (Array.isArray(raw.layers)) {
    for (const layer of raw.layers) {
      if (!isRecord(layer) || typeof layer.id !== 'string') continue
      const spec: HomeParallaxLayerSpec = { id: layer.id }
      if (isFiniteNumber(layer.factorX)) spec.factorX = layer.factorX
      if (isFiniteNumber(layer.factorY)) spec.factorY = layer.factorY
      layers.push(spec)
    }
  }
  const parallax: HomeParallaxSpec = { layers }
  if (typeof raw.reference === 'string') parallax.reference = raw.reference
  if (isFiniteNumber(raw.stillFactor)) parallax.stillFactor = raw.stillFactor
  return parallax
}

function normalizeWater(raw: unknown): HomeWaterSpec | null {
  if (!isRecord(raw)) return null
  const water: HomeWaterSpec = {}
  if (isFiniteNumber(raw.frames)) water.frames = Math.max(1, Math.floor(raw.frames))
  if (isFiniteNumber(raw.periodMs)) water.periodMs = raw.periodMs
  if (isRecord(raw.glint)) {
    const glint: HomeWaterGlintSpec = {}
    if (isFiniteNumber(raw.glint.periodMs)) glint.periodMs = raw.glint.periodMs
    if (isFiniteNumber(raw.glint.amplitude)) glint.amplitude = raw.glint.amplitude
    if (isFiniteNumber(raw.glint.phase)) glint.phase = raw.glint.phase
    water.glint = glint
  }
  if (isRegion(raw.shore)) water.shore = copyRegion(raw.shore)
  if (typeof raw.note === 'string') water.note = raw.note
  return water
}

function isRegion(value: unknown): value is HomeLayerRegion {
  return (
    isRecord(value) &&
    isFiniteNumber(value.x) &&
    isFiniteNumber(value.y) &&
    isFiniteNumber(value.width) &&
    isFiniteNumber(value.height)
  )
}

function copyRegion(region: HomeLayerRegion): HomeLayerRegion {
  return { x: region.x, y: region.y, width: region.width, height: region.height }
}
