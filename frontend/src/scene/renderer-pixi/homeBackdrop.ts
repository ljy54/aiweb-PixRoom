/**
 * 多场景分层背景（M2 由 homeBackdrop 泛化而来；HOME 行为保持 M1 不变）。
 *
 * 负责：
 * 1. 读取 `/<scene>/layers.json` 与全部图层 PNG（nearest 采样）；HOME 仍为 `scene/home/layers.json`；
 * 2. 按 `layerOrder.z` 建立图层容器，图片按 `layers[].x/y/width/height` 1:1 摆放；
 * 3. `setEnvironment()` 只换天空纹理、重绘 ambient/vignette/灯光形状并调 alpha（不重建图层）；
 * 4. v1：窗帘 SWAY（顶部为轴的小角度摆动）与串灯 TWINKLE；
 *    v2：PARALLAX / WATER / WAVE / DRIFT / BIRD / FLOAT（数学在 `core/animations.ts`）；
 * 5. 光照按契约 §5.1 合成：`over(ambient) -> add(lights) -> over(vignette)`。
 *
 * 图层被切成两段交给渲染器：`back`（z < 50，位于家具/宠物之下）与
 * `over`（z >= 90，前景遮挡 + 光照，位于宠物之上）。
 *
 * 性能约定：构造时建一次图层；每帧只更新 transform / alpha / 水体贴图帧；
 * 只有 phase 变化才重绘 Graphics（灯光形状与颜色随 mode 变）。
 */

import { daylightBlend, mixColor, mixStyle } from '@/scene/core/daylight'
import { Assets, Container, Graphics, Rectangle, Sprite, Texture } from 'pixi.js'
import type { DayPhase } from '@/lib/dayPhase'
import {
  animationsMotion,
  birdPath,
  driftOffset,
  parallaxWorldOffset,
  swayOffset,
  twinkleFactor,
  waterFrame as waterFrameIndex,
  waveAlpha,
} from '@/scene/core/animations'
import type { AnimationProfile } from '@/scene/core/animations'
import type { CameraState } from '@/scene/core/camera'
import {
  HOME_CAMERA_FALLBACK,
  ambientStyle,
  birdAnimationSpec,
  bulbIntensityAt,
  curtainSwayPx,
  effectiveParallaxFactor,
  expandAssetPattern,
  fitLayerScale,
  hexToInt,
  isHomeLayersManifest,
  lightFalloff,
  lightIntensityAt,
  modeForPhase,
  parseSceneLayersManifest,
  particleMaskFor,
  sceneAssetDir,
  sceneLayersUrl,
  shaftFeather,
  shaftVerticalFade,
  skyAssetForPhase,
  stringLightsOpacity,
  vignetteStyle,
  waterFrameAt,
  waterGlintAlphaAt,
} from './homeLayers'
import type {
  HomeBulbDef,
  HomeCameraSpec,
  HomeLayerAnimation,
  HomeLayerDef,
  HomeLayerRegion,
  HomeLightDef,
  HomeLayersManifest,
  HomeMode,
  HomePhase,
  HomeShaftPattern,
  HomeWeather,
  SceneEffectsMask,
} from './homeLayers'

/** 素材根目录（Vite 会按 BASE_URL 处理部署前缀）。 */
const HOME_ASSET_DIR = 'scene/home'
/** z >= 90 的图层（FOREGROUND / LIGHTING）要盖在宠物之上。 */
const OVERLAY_Z = 90
/** z >= 110（DOM_OVERLAY）由 Vue 覆盖层负责。 */
const DOM_OVERLAY_Z = 110

/** 窗帘两片帘子的相位差：反相摆动，避免像一块硬板。 */
const CURTAIN_PANEL_PHASE_OFFSET = 0.5
/** 光带左右羽化宽度（与 generate.py 的 feather=16 一致）。 */
const SHAFT_FEATHER_PX = 16
/** 光带按 2px 一行绘制，兼顾平滑与几何量。 */
const SHAFT_ROW_HEIGHT = 2
/** 暗角用 30 层 1px 内缩描边（与 generate.py 的 apply_vignette 一致）。 */
const VIGNETTE_RINGS = 30
/** 光带随云影整体慢抖动的周期；契约要求 ±15%。 */
const CLOUD_SWAY_PERIOD_MS = 9000
const CLOUD_SWAY_AMPLITUDE = 0.15

/** 一帧最多推进 100ms，切后台回来不会让窗帘/串灯跳帧。 */
const MAX_STEP_MS = 100

export interface SceneBackdropSize {
  width: number
  height: number
}

export type HomeBackdropSize = SceneBackdropSize

export interface SceneBackdropOptions {
  /** 场景 code（HOME/GARDEN/BEACH）；缺省 HOME，用于日志与 stats。 */
  code?: string
  manifest: HomeLayersManifest
  /** `src` -> 已加载纹理（同一个 map 供所有图层与天空图共用）。 */
  textures: Map<string, Texture>
  virtual: SceneBackdropSize
  phase: HomePhase
  /** 天气只影响天空选图与光照档；默认晴天（M1c environment）。 */
  weather?: HomeWeather
  /** 动画参数（reduced-motion 时传 animationsStill()）；默认 motion。 */
  animationProfile?: AnimationProfile
}

export type HomeBackdropOptions = SceneBackdropOptions

interface CurtainPanel {
  sprite: Sprite
  /** 区域高度，用来把底部水平摆幅换算成小角度。 */
  height: number
  /** 与 animation.phase 叠加的相位差（0..1）。 */
  phaseOffset: number
}

interface LightEntry {
  light: HomeLightDef
  graphics: Graphics
}

interface BulbEntry {
  bulb: HomeBulbDef
  graphics: Graphics
}

/** v2 通用动画层：位置/透明度由 core/animations 的纯函数在每帧写入。 */
interface AnimatedLayerEntry {
  def: HomeLayerDef
  sprite: Sprite
  animation: HomeLayerAnimation
  kind: 'parallax' | 'drift' | 'sway' | 'float' | 'twinkle' | 'glint'
  baseX: number
  baseY: number
  baseAlpha: number
  factorX?: number
  factorY?: number
}

interface WaterLayerEntry {
  sprite: Sprite
  frames: Texture[]
  periodMs: number
  frame: number
}

interface BirdLayerEntry {
  sprites: Sprite[]
  animation: HomeLayerAnimation
  bounds: HomeLayerRegion
  periodMs: number
  seed: number
}

export interface SceneBackdropLoadOptions {
  /** 场景 code；决定默认目录 `scene/<code 小写>/`。 */
  code?: string
  /** 显式 layers.json 相对路径（默认 `scene/<code 小写>/layers.json`）。 */
  layersUrl?: string
  virtual: SceneBackdropSize
  phase?: HomePhase
  weather?: HomeWeather
  animationProfile?: AnimationProfile
  /** 默认按 `scene/<code 小写>`（含 BASE_URL）。 */
  baseUrl?: string
  /** 单测/嵌入式替换 fetch。 */
  fetchImpl?: typeof fetch
}

export type HomeBackdropLoadOptions = SceneBackdropLoadOptions

export class SceneBackdrop {
  /** z < 50 的图片层：天空、墙、门、窗框、地板、窗帘、串灯、视差/水体。 */
  readonly back = new Container()
  /** z >= 90 的前景与光照层：横梁、垂枝剪影、环境/灯光/暗角。 */
  readonly over = new Container()
  /** M1c 相机契约（layers.json.camera），渲染器据此初始化平移/缩放。 */
  readonly camera: HomeCameraSpec
  /** 场景 code（HOME/GARDEN/BEACH）。 */
  readonly sceneCode: string
  /** layers.json 是否显式提供 camera（户外未确认相机时可为 false）。 */
  readonly hasCamera: boolean

  private readonly manifest: HomeLayersManifest
  private readonly textures: Map<string, Texture>
  private readonly virtual: SceneBackdropSize
  private readonly effectsMaskValue: SceneEffectsMask
  private animationProfile: AnimationProfile
  private cameraValue: CameraState | null = null
  private readonly animatedEntries: AnimatedLayerEntry[] = []
  private readonly birdLayers: BirdLayerEntry[] = []
  private waterLayer: WaterLayerEntry | null = null
  private waterFrameValue = -1
  private parallaxFactorValue = 0
  private fitScaleValue = 1
  private readonly groups = new Map<string, Container>()
  /** 自行创建的裁剪纹理（窗帘子区域），销毁时要单独释放。 */
  private readonly createdFrames: Texture[] = []
  private readonly curtainPanels: CurtainPanel[] = []
  private readonly lightEntries: LightEntry[] = []
  private readonly bulbEntries: BulbEntry[] = []

  private skySprite: Sprite | null = null
  private skyLayerDef: HomeLayerDef | null = null
  private stringSprite: Sprite | null = null
  private stringLayerDef: HomeLayerDef | undefined
  private curtainLayerDef: HomeLayerDef | undefined
  private ambient: Graphics | null = null
  private lights: Container | null = null
  private vignette: Graphics | null = null

  private phase: HomePhase = 'DAY'
  private weather: HomeWeather = 'CLEAR'
  private mode: HomeMode = 'day'
  /** 当前生效的天空图，供 dev/e2e stats 断言。 */
  private skySrc = ''
  private elapsedMs = 0
  private visualsBuilt = false
  private attached = false
  private destroyed = false

  constructor(options: SceneBackdropOptions) {
    this.manifest = options.manifest
    this.textures = options.textures
    this.virtual = options.virtual
    this.sceneCode = options.code ?? options.manifest.scene ?? 'HOME'
    this.hasCamera = options.manifest.camera !== undefined
    this.effectsMaskValue = particleMaskFor(options.manifest)
    this.animationProfile = options.animationProfile ?? animationsMotion()
    this.weather = options.weather ?? 'CLEAR'
    this.camera = options.manifest.camera ?? HOME_CAMERA_FALLBACK
    this.createLayerGroups()
    this.applyTransform()
    this.buildImageLayers()
    this.buildLightingLayers()
    this.setEnvironment(options.phase, this.weather)
  }

  /** `PixiSceneRenderer` 把 back/over 挂到 stage 后调用：销毁容器交给 Application。 */
  markAttached(): void {
    this.attached = true
  }

  get currentPhase(): HomePhase {
    return this.phase
  }

  get currentWeather(): HomeWeather {
    return this.weather
  }

  /** 当前生效的天空图（dev/e2e stats 用）。 */
  get currentSky(): string {
    return this.skySrc
  }

  get currentMode(): HomeMode {
    return this.mode
  }

  /** 窗洞矩形（layers.json.windowOpening）；旧素材文件可能没有，用于天气粒子的窗外裁剪。 */
  get windowOpening(): HomeLayerRegion | null {
    return this.manifest.windowOpening ?? null
  }

  /** 天气粒子裁剪策略（v2 由 layers.json effectsMask 决定；HOME 缺省 window、户外 screen）。 */
  get effectsMask(): SceneEffectsMask {
    return this.effectsMaskValue
  }

  /** 当前水体帧序号；无 WATER 图层为 -1（dev/e2e stats 用）。 */
  get currentWaterFrame(): number {
    return this.waterFrameValue
  }

  /** 主视差层系数（dev/e2e stats 用，无 PARALLAX 层为 0）。 */
  get primaryParallaxFactor(): number {
    return this.parallaxFactorValue
  }

  /** 场景 manifest（只读；集成方查 camera/effectsMask 等能力）。 */
  get manifestInfo(): HomeLayersManifest {
    return this.manifest
  }
  get textureBytes():number{const sources=new Set([...this.textures.values()].map(t=>t.source));return [...sources].reduce((n,s)=>n+s.width*s.height*4,0)}

  /** 更新动画参数（reduced-motion 传 animationsStill()：视差/循环/闪烁全部静止）。 */
  private hour: number | null = null
  private skyBlendSprite: Sprite | null = null
  setHour(hour: number | null): void {
    if(this.hour === hour)return
    this.hour=hour;this.applySky();this.drawAmbientLayer();this.drawLightLayers();this.drawVignetteLayer();this.updateLightAlphas()
  }
  private get lightBlend(){
    if(this.hour===null)return {from:this.mode,to:this.mode,t:0}
    const blend=daylightBlend(this.hour)
    return this.mode==='rain'?{...blend,from:blend.from==='night'?'night' as const:'rain' as const,to:blend.to==='night'?'night' as const:'rain' as const}:blend
  }

  setAnimationProfile(profile: AnimationProfile): void {
    if (this.destroyed) return
    this.animationProfile = profile
  }

  /** 相机状态（视差层据此慢移）；null = 相机未启用（视差层回正）。 */
  setCamera(camera: CameraState | null): void {
    this.cameraValue = camera ? { x: camera.x, y: camera.y, zoom: camera.zoom } : null
  }

  /** 只切昼夜、保持当前天气（兼容旧调用）。 */
  setPhase(phase: HomePhase): void {
    this.setEnvironment(phase, this.weather)
  }

  /**
   * 切换昼夜 + 天气：只换天空纹理、重绘 ambient/vignette/灯光并调 alpha，
   * 不重建图层容器（weather 变化也走这里，保证不闪、不重排）。
   * 同一 phase+weather 重复调用是空操作（快照每 150ms 来一次）。
   */
  setEnvironment(phase: HomePhase, weather: HomeWeather = 'CLEAR'): void {
    if (this.destroyed) return
    if (this.visualsBuilt && phase === this.phase && weather === this.weather) return
    this.phase = phase
    this.weather = weather
    this.mode = modeForPhase(phase, weather)
    this.visualsBuilt = true
    this.applySky()
    this.drawAmbientLayer()
    this.drawLightLayers()
    this.drawVignetteLayer()
    this.updateLightAlphas()
  }

  /** 每帧：v1 窗帘/灯光 + v2 视差/水体/漂移/鸟/摆动/闪烁（只改 transform / alpha / 贴图帧）。 */
  tick(deltaMs: number): void {
    if (this.destroyed) return
    if (Number.isFinite(deltaMs) && deltaMs > 0) {
      this.elapsedMs += Math.min(MAX_STEP_MS, deltaMs)
    }
    this.updateCurtains()
    this.updateLightAlphas()
    this.updateAnimatedLayers()
  }

  /** 销毁引用；容器已挂到 stage 时由 Application.destroy 统一回收。 */
  destroy(): void {
    if (this.destroyed) return
    this.destroyed = true
    this.curtainPanels.length = 0
    this.lightEntries.length = 0
    this.bulbEntries.length = 0
    this.groups.clear()
    this.skySprite = null
    this.stringSprite = null
    this.ambient = null
    this.lights = null
    this.vignette = null
    for (const texture of this.createdFrames) texture.destroy(false)
    this.createdFrames.length = 0
    if (!this.attached) {
      this.back.destroy({ children: true })
      this.over.destroy({ children: true })
    }
  }

  // ------------------------------------------------------------------ 构建

  /** 按 layerOrder 的 z 建图层容器；只建本类负责的图片层 + LIGHTING。 */
  private createLayerGroups(): void {
    this.back.sortableChildren = true
    this.over.sortableChildren = true
    const used = new Set<string>(this.manifest.layers.map((layer) => layer.layer))
    used.add('LIGHTING')
    for (const entry of this.manifest.layerOrder) {
      if (!used.has(entry.name)) continue
      if (this.groups.has(entry.name)) continue
      const z = Number.isFinite(entry.z) ? entry.z : 0
      const group = new Container()
      group.label = entry.name
      group.zIndex = z
      group.sortableChildren = true
      this.groups.set(entry.name, group)
      ;(this.sideFor(z) === 'over' ? this.over : this.back).addChild(group)
    }
  }

  private sideFor(z: number): 'back' | 'over' {
    if (z >= OVERLAY_Z && z < DOM_OVERLAY_Z) return 'over'
    return 'back'
  }

  /** layers.json 的尺寸贴合虚拟画布；HOME 24×16 时 scale 恒为 1。 */
  private applyTransform(): void {
    const fit = fitLayerScale(this.manifest.size, this.virtual)
    this.fitScaleValue = Math.max(0.0001, fit.scale)
    for (const container of [this.back, this.over]) {
      container.position.set(fit.offsetX, fit.offsetY)
      container.scale.set(fit.scale)
    }
  }

  private buildImageLayers(): void {
    for (const def of this.manifest.layers) {
      if (def.id === 'sky') {
        this.skyLayerDef = def
        this.skySprite = this.addSprite(
          def,
          skyAssetForPhase(this.manifest, this.phase, this.weather),
        )
        continue
      }
      if (def.id === 'curtains') {
        this.curtainLayerDef = def
        this.buildCurtains(def)
        continue
      }
      if (def.id === 'string-lights') {
        this.stringLayerDef = def
        this.stringSprite = this.addSprite(def)
        continue
      }
      const animation = def.animation
      if (animation && this.buildAnimatedLayer(def, animation)) continue
      this.addSprite(def)
    }
  }

  /** v2 动画层分发；返回 true 表示已由动画构建器接管（不再画普通精灵）。 */
  private buildAnimatedLayer(def: HomeLayerDef, animation: HomeLayerAnimation): boolean {
    switch (animation.type) {
      case 'WATER':
        this.buildWaterLayer(def, animation)
        return true
      case 'BIRD':
        this.buildBirdLayer(def, animation)
        return true
      case 'PARALLAX':
      case 'DRIFT':
      case 'WAVE':
      case 'SWAY':
      case 'FLOAT':
      case 'TWINKLE': {
        const kind: AnimatedLayerEntry['kind'] =
          animation.type === 'PARALLAX'
            ? 'parallax'
            : animation.type === 'DRIFT'
              ? 'drift'
              : animation.type === 'TWINKLE'
                ? 'twinkle'
                : animation.type === 'FLOAT'
                  ? 'float'
                  : 'sway'
        const sprite = this.addSprite(def)
        if (!sprite) return true
        this.registerAnimatedLayer(def, sprite, animation, kind)
        return true
      }
      case 'WATER_GLINT': {
        const sprite = this.addSprite(def)
        if (!sprite) return true
        this.registerAnimatedLayer(def, sprite, animation, 'glint')
        return true
      }
      default:
        return false
    }
  }

  private registerAnimatedLayer(
    def: HomeLayerDef,
    sprite: Sprite,
    animation: HomeLayerAnimation,
    kind: AnimatedLayerEntry['kind'],
  ): void {
    const entry: AnimatedLayerEntry = {
      def,
      sprite,
      animation,
      kind,
      baseX: def.x,
      baseY: def.y,
      baseAlpha: sprite.alpha,
    }
    if (kind === 'parallax') {
      const factor = effectiveParallaxFactor(this.manifest, def.id, false)
      entry.factorX = factor?.factorX ?? animation.factorX ?? 0.5
      entry.factorY = factor?.factorY ?? animation.factorY ?? 0.5
      if (this.parallaxFactorValue === 0) this.parallaxFactorValue = entry.factorX
    }
    this.animatedEntries.push(entry)
  }

  /** WATER：按 assetPattern 载入 2–3 帧，tick 时逐帧切贴图（整数步进）。 */
  private buildWaterLayer(def: HomeLayerDef, animation: HomeLayerAnimation): void {
    const frameCount = Math.floor(
      animation.frames ?? this.manifest.water?.frames ?? 0,
    )
    const periodMs = animation.periodMs ?? this.manifest.water?.periodMs ?? 0
    const sources = expandAssetPattern(animation.assetPattern, frameCount)
    const frames: Texture[] = []
    for (const src of sources) {
      const texture = this.textureFor(src)
      if (texture) frames.push(texture)
    }
    if (frames.length === 0) {
      const fallback = this.addSprite(def)
      if (!fallback) return
      this.waterLayer = { sprite: fallback, frames: [], periodMs, frame: 0 }
      this.waterFrameValue = 0
      return
    }
    const sprite = this.addSprite(def, sources[0])
    if (!sprite) return
    sprite.texture = frames[0]!
    this.waterLayer = { sprite, frames, periodMs, frame: 0 }
    this.waterFrameValue = 0
  }

  /** BIRD：一个 BIRD 图层可含 count 只鸟，每只按 seed+i 的确定性路径循环飞行。 */
  private buildBirdLayer(def: HomeLayerDef, animation: HomeLayerAnimation): void {
    const spec = birdAnimationSpec(animation, {
      x: 0,
      y: 0,
      width: this.manifest.size.width,
      height: this.manifest.size.height,
    })
    if (!spec) return
    const group = this.groupFor(def)
    if (!group) return
    const sources = expandAssetPattern(animation.assetPattern, spec.count)
    const sprites: Sprite[] = []
    for (let index = 0; index < spec.count; index++) {
      const texture = this.textureFor(sources[index] ?? def.src)
      if (!texture) continue
      const sprite = new Sprite(texture)
      sprite.position.set(def.x, def.y)
      sprite.width = def.width
      sprite.height = def.height
      sprite.zIndex = def.z
      group.addChild(sprite)
      sprites.push(sprite)
    }
    if (sprites.length === 0) return
    this.birdLayers.push({
      sprites,
      animation,
      bounds: spec.bounds,
      periodMs: spec.periodMs,
      seed: spec.seed,
    })
  }

  private buildCurtains(def: HomeLayerDef): void {
    const layer = this.groupFor(def)
    if (!layer) return
    const source = this.textureFor(def.src)
    const regions = def.animation?.regions
    if (!source || !regions) {
      // 没有切图信息时退化为整张窗帘（不摆动，也不会崩）
      this.addSprite(def)
      return
    }
    const rod = regions['rod']
    if (rod)
      this.addSubSprite(layer, source, rod, def.x + rod.x, def.y + rod.y, def.z, (sprite) => {
        sprite.anchor.set(0, 0)
      })
    const panels: Array<[HomeLayerRegion | undefined, number]> = [
      [regions['left'], 0],
      [regions['right'], CURTAIN_PANEL_PHASE_OFFSET],
    ]
    for (const [region, phaseOffset] of panels) {
      if (!region) continue
      this.addSubSprite(
        layer,
        source,
        region,
        def.x + region.x + region.width / 2,
        def.y + region.y,
        def.z,
        (sprite) => {
          // 顶部中心为轴：底部水平偏移 = height * sin(rotation)
          sprite.anchor.set(0.5, 0)
          this.curtainPanels.push({ sprite, height: Math.max(1, region.height), phaseOffset })
        },
      )
    }
  }

  private buildLightingLayers(): void {
    const group = this.groups.get('LIGHTING')
    if (!group) return
    this.ambient = new Graphics()
    const lights = new Container()
    // 加色叠加：Pixi 8 的容器 blendMode 会下发给子节点
    lights.blendMode = 'add'
    this.lights = lights
    this.vignette = new Graphics()
    group.addChild(this.ambient, lights, this.vignette)

    for (const light of this.manifest.lighting.lights) {
      const graphics = new Graphics()
      lights.addChild(graphics)
      this.lightEntries.push({ light, graphics })
    }
    for (const bulb of this.manifest.lighting.stringLights.bulbs) {
      const graphics = new Graphics()
      lights.addChild(graphics)
      this.bulbEntries.push({ bulb, graphics })
    }
  }

  private groupFor(def: HomeLayerDef): Container | null {
    const group = this.groups.get(def.layer)
    if (group) return group
    return null
  }

  /**
   * 图片层按 x/y 左上角 1:1 摆放（generate.py 与四张预览都是这样合成的；
   * layers.json 的 anchor 只描述窗帘子区域的摆动轴，见 buildCurtains）。
   */
  private addSprite(def: HomeLayerDef, src: string = def.src, alpha = 1): Sprite | null {
    const layer = this.groupFor(def)
    const texture = this.textureFor(src)
    if (!layer || !texture) return null
    const sprite = new Sprite(texture)
    sprite.position.set(def.x, def.y)
    sprite.width = def.width
    sprite.height = def.height
    sprite.alpha = alpha
    sprite.zIndex = def.z
    layer.addChild(sprite)
    return sprite
  }

  private addSubSprite(
    layer: Container,
    source: Texture,
    region: HomeLayerRegion,
    x: number,
    y: number,
    zIndex: number,
    configure: (sprite: Sprite) => void,
  ): Sprite {
    const frame = new Texture({
      source: source.source,
      frame: new Rectangle(region.x, region.y, region.width, region.height),
    })
    this.createdFrames.push(frame)
    const sprite = new Sprite(frame)
    sprite.position.set(x, y)
    sprite.zIndex = zIndex
    configure(sprite)
    layer.addChild(sprite)
    return sprite
  }

  private textureFor(src: string): Texture | null {
    return this.textures.get(src) ?? null
  }

  // ------------------------------------------------------------ phase 相关

  private applySky(): void {
    const sprite = this.skySprite
    if (!sprite) return
    const src = skyAssetForPhase(this.manifest, this.phase, this.weather)
    const exact = this.textureFor(src)
    const texture = exact ?? (this.skyLayerDef ? this.textureFor(this.skyLayerDef.src) : null)
    if (!texture) return
    sprite.texture = texture
    if(this.skyBlendSprite)this.skyBlendSprite.alpha=0
    if(this.hour!==null&&this.mode!=='rain'){
      const blend=this.lightBlend
      const phase=(m:string)=>m==='night'?'NIGHT':m==='dusk'?'DUSK':'DAY'
      const a=this.textureFor(skyAssetForPhase(this.manifest,phase(blend.from),this.weather))
      const b=this.textureFor(skyAssetForPhase(this.manifest,phase(blend.to),this.weather))
      if(a&&b){
        sprite.texture=a
        if(!this.skyBlendSprite){this.skyBlendSprite=new Sprite(b);sprite.parent?.addChild(this.skyBlendSprite);this.skyBlendSprite.position.copyFrom(sprite.position);this.skyBlendSprite.width=sprite.width;this.skyBlendSprite.height=sprite.height;this.skyBlendSprite.zIndex=sprite.zIndex+.001}
        this.skyBlendSprite.texture=b;this.skyBlendSprite.alpha=blend.t
      }
    }
    this.skySrc = exact ? src : (this.skyLayerDef?.src ?? src)
  }

  private drawAmbientLayer(): void {
    const graphics = this.ambient
    if (!graphics) return
    const blend=this.lightBlend
    const style = mixStyle(ambientStyle(this.manifest.lighting,blend.from),ambientStyle(this.manifest.lighting,blend.to),blend.t)
    const { width, height } = this.manifest.size
    graphics.clear()
    if (style.alpha <= 0) return
    graphics.rect(0, 0, width, height).fill({ color: hexToInt(style.color), alpha: style.alpha })
  }

  private drawVignetteLayer(): void {
    const graphics = this.vignette
    if (!graphics) return
    const blend=this.lightBlend
    const style = mixStyle(vignetteStyle(this.manifest.lighting,blend.from),vignetteStyle(this.manifest.lighting,blend.to),blend.t)
    const { width, height } = this.manifest.size
    graphics.clear()
    if (style.alpha <= 0) return
    const color = hexToInt(style.color)
    for (let i = 0; i < VIGNETTE_RINGS; i++) {
      const alpha = style.alpha * Math.pow(1 - i / VIGNETTE_RINGS, 2.2)
      if (alpha <= 0.0005) continue
      graphics.rect(i, i, width - 2 * i, 1).fill({ color, alpha })
      graphics.rect(i, height - 1 - i, width - 2 * i, 1).fill({ color, alpha })
      graphics.rect(i, i, 1, height - 2 * i).fill({ color, alpha })
      graphics.rect(width - 1 - i, i, 1, height - 2 * i).fill({ color, alpha })
    }
  }

  private drawLightLayers(): void {
    for (const entry of this.lightEntries) this.drawLight(entry.light, entry.graphics)
    for (const entry of this.bulbEntries) {
      const bulb = entry.bulb
      entry.graphics.clear()
      this.drawPoint(entry.graphics, bulb.x, bulb.y, bulb.radius, hexToInt(bulb.color), 2)
    }
  }

  private drawLight(light: HomeLightDef, graphics: Graphics): void {
    graphics.clear()
    const blend=this.lightBlend
    const color = hexToInt(mixColor(light.color[blend.from]??'#FFFFFF',light.color[blend.to]??'#FFFFFF',blend.t))
    switch (light.kind) {
      case 'POINT':
        this.drawPoint(graphics, light.x ?? 0, light.y ?? 0, light.radius ?? 0, color, 1.8)
        break
      case 'AREA':
        this.drawArea(graphics, light, color)
        break
      case 'SHAFT':
        this.drawShaft(graphics, light, color)
        break
      case 'LEAK':
        this.drawLeak(graphics, light, color)
        break
      default:
        break
    }
  }

  /** 径向加色光斑：用逐像素环叠出 `(1 - d/R)^power`，与 generate.py 的 _radial_patch 同式。 */
  private drawPoint(
    graphics: Graphics,
    x: number,
    y: number,
    radius: number,
    color: number,
    power: number,
  ): void {
    if (radius <= 0) return
    const steps = Math.max(6, Math.min(120, Math.round(radius)))
    for (let i = steps; i >= 1; i--) {
      const outer = (radius * i) / steps
      const inner = (radius * (i - 1)) / steps
      const alpha = lightFalloff(inner / radius, power) - lightFalloff(outer / radius, power)
      if (alpha <= 0.002) continue
      graphics.circle(x, y, outer).fill({ color, alpha })
    }
  }

  /**
   * 窗口溢光：围绕窗洞矩形向外扩散的光环。
   * 契约要求不能把窗洞里的天空再照亮一次，所以用「环」而不是「圆斑 + 挖洞」，
   * 加色混合下挖洞无法减去已经加上的光。
   */
  private drawArea(graphics: Graphics, light: HomeLightDef, color: number): void {
    const x = light.x ?? 0
    const y = light.y ?? 0
    const width = light.width ?? 0
    const height = light.height ?? 0
    const radius = light.radius ?? 0
    if (width <= 0 || height <= 0 || radius <= 0) return
    const halfW = width / 2
    const halfH = height / 2
    const paint = (left: number, top: number, w: number, h: number, distance: number): void => {
      const alpha = lightFalloff(distance / radius, 1.8)
      if (alpha <= 0.002) return
      graphics.rect(left, top, w, h).fill({ color, alpha })
    }
    // 上/下逐行外扩，覆盖四角
    const rows = Math.round(radius - halfH)
    for (let d = 1; d <= rows; d++) {
      const distance = halfH + d - 0.5
      paint(x - d, y - d, width + 2 * d, 1, distance)
      paint(x - d, y + height + d - 1, width + 2 * d, 1, distance)
    }
    // 左/右只覆盖窗洞高度，避免与上下行重叠
    const cols = Math.round(radius - halfW)
    for (let d = 1; d <= cols; d++) {
      const distance = halfW + d - 0.5
      paint(x - d, y, 1, height, distance)
      paint(x + width + d - 1, y, 1, height, distance)
    }
  }

  /** 地面光带：水平 16px 羽化 + 垂直线性衰减 + 窗棂十字暗影。 */
  private drawShaft(graphics: Graphics, light: HomeLightDef, color: number): void {
    const polygon = light.polygon
    if (!polygon || polygon.length < 3) return
    let minY = Number.POSITIVE_INFINITY
    let maxY = Number.NEGATIVE_INFINITY
    for (const point of polygon) {
      const py = point[1] ?? 0
      minY = Math.min(minY, py)
      maxY = Math.max(maxY, py)
    }
    if (!Number.isFinite(minY) || !Number.isFinite(maxY) || maxY <= minY) return
    const pattern = light.shaftPattern
    const bandY = pattern ? minY + (maxY - minY) * pattern.horizontalBandAt : Number.NaN
    for (let y = minY; y < maxY; y += SHAFT_ROW_HEIGHT) {
      const yc = y + SHAFT_ROW_HEIGHT / 2
      const hits = this.polygonHits(polygon, yc)
      if (hits.length < 2) continue
      const t = (y - minY) / (maxY - minY)
      let fade = shaftVerticalFade(t)
      if (pattern && Number.isFinite(bandY) && Math.abs(yc - bandY) <= 1) fade *= 0.86
      if (fade <= 0.002) continue
      for (let i = 0; i + 1 < hits.length; i += 2) {
        const xa = hits[i]!
        const xb = hits[i + 1]!
        if (xb - xa <= 0.5) continue
        this.fillFeatheredSpan(graphics, xa, xb, y, color, fade, pattern)
      }
    }
  }

  private polygonHits(polygon: number[][], yc: number): number[] {
    const hits: number[] = []
    for (let i = 0; i < polygon.length; i++) {
      const a = polygon[i]
      const b = polygon[(i + 1) % polygon.length]
      if (!a || !b) continue
      const ax = a[0] ?? 0
      const ay = a[1] ?? 0
      const bx = b[0] ?? 0
      const by = b[1] ?? 0
      if (by === ay) continue
      if ((ay <= yc && by > yc) || (by <= yc && ay > yc)) {
        hits.push(ax + ((yc - ay) / (by - ay)) * (bx - ax))
      }
    }
    hits.sort((left, right) => left - right)
    return hits
  }

  private fillFeatheredSpan(
    graphics: Graphics,
    xa: number,
    xb: number,
    y: number,
    color: number,
    fade: number,
    pattern: HomeShaftPattern | undefined,
  ): void {
    const span = xb - xa
    const feather = Math.min(SHAFT_FEATHER_PX, span / 2)
    const column = 2
    const paint = (left: number, width: number, alpha: number): void => {
      if (width <= 0 || alpha <= 0.002) return
      graphics.rect(left, y, width, SHAFT_ROW_HEIGHT).fill({ color, alpha })
    }
    // 左右羽化：按 2px 列取边缘距离
    for (let x = xa; x < xa + feather - 0.001; x += column) {
      const center = x + column / 2
      const edge = Math.min(center - xa, xb - center)
      paint(x, Math.min(column, xb - x), fade * shaftFeather(edge, SHAFT_FEATHER_PX))
    }
    for (let x = xb - feather; x < xb - 0.001; x += column) {
      const center = x + column / 2
      const edge = Math.min(center - xa, xb - center)
      paint(x, Math.min(column, xb - x), fade * shaftFeather(edge, SHAFT_FEATHER_PX))
    }
    // 中央：保留窗棂十字暗影（竖梃 + 一条横档）
    const c0 = xa + feather
    const c1 = xb - feather
    if (c1 - c0 <= 0.5) return
    const mullion = (pattern?.mullionWidth ?? 3) / 2
    const shadow = 1 - (pattern?.shadowRatio ?? 0)
    const mid = (xa + xb) / 2
    const segments: Array<[number, number, number]> = [
      [c0, Math.min(c1, mid - mullion), 1],
      [Math.max(c0, mid - mullion), Math.min(c1, mid + mullion), shadow],
      [Math.max(c0, mid + mullion), c1, 1],
    ]
    for (const [start, end, factor] of segments) {
      paint(start, end - start, fade * factor)
    }
  }

  /** 门缝光：顶部最亮、向下线性变暗（generate.py 的 LEAK 分支）。 */
  private drawLeak(graphics: Graphics, light: HomeLightDef, color: number): void {
    const x = light.x ?? 0
    const y = light.y ?? 0
    const width = light.width ?? 0
    const height = light.height ?? 0
    if (width <= 0 || height <= 0) return
    for (let row = 0; row < height; row++) {
      const alpha = 1 - row / height
      if (alpha <= 0.002) continue
      graphics.rect(x, y + row, width, 1).fill({ color, alpha })
    }
  }

  // -------------------------------------------------------------- 每帧更新

  private updateCurtains(): void {
    const animation = this.curtainLayerDef?.animation
    if (!animation || this.curtainPanels.length === 0) return
    const period = Math.max(1, animation.periodMs ?? 5200)
    for (const panel of this.curtainPanels) {
      const offset = curtainSwayPx(animation, this.elapsedMs + panel.phaseOffset * period)
      panel.sprite.rotation = offset / panel.height
    }
  }

  /**
   * v2 动画层每帧更新（纯函数在 core/animations）：
   * PARALLAX 用相机位移、WATER 按整数帧切贴图、DRIFT 循环横移、
   * WAVE/SWAY/FLOAT 摆动、TWINKLE 亮度、WATER_GLINT 高光呼吸。
   * `animationProfile.waterPeriodMs === 0`（animationsStill）视为 reduced-motion：全部冻结。
   */
  private updateAnimatedLayers(): void {
    const profile = this.animationProfile
    const still = profile.waterPeriodMs <= 0
    const time = this.elapsedMs
    const camera = this.cameraValue
    for (const entry of this.animatedEntries) {
      switch (entry.kind) {
        case 'parallax': {
          const factor = effectiveParallaxFactor(this.manifest, entry.def.id, still)
          if (!factor || !camera || still) {
            entry.sprite.position.set(entry.baseX, entry.baseY)
            break
          }
          const offset = parallaxWorldOffset(camera, factor.factorX, factor.factorY)
          entry.sprite.position.set(
            entry.baseX + offset.x / this.fitScaleValue,
            entry.baseY + offset.y / this.fitScaleValue,
          )
          break
        }
        case 'drift': {
          const speed = still
            ? 0
            : (entry.animation.speedPxPerSec ?? profile.driftSpeedPxPerSec)
          const span = entry.animation.spanPx ?? this.manifest.size.width
          const offset = driftOffset(time, speed, span)
          const horizontal = (entry.animation.axis ?? 'x') !== 'y'
          entry.sprite.position.set(
            entry.baseX + (horizontal ? -offset : 0),
            entry.baseY + (horizontal ? 0 : -offset),
          )
          break
        }
        case 'sway':
        case 'float': {
          const amplitude = still
            ? 0
            : (entry.animation.amplitudePx ?? entry.animation.amplitude ?? 0)
          const period = entry.animation.periodMs ?? profile.swayPeriodMs
          const offset = swayOffset(time, amplitude, period, entry.animation.phase ?? 0)
          const vertical = (entry.animation.axis ?? 'y') !== 'x'
          entry.sprite.position.set(
            entry.baseX + (vertical ? 0 : offset),
            entry.baseY + (vertical ? offset : 0),
          )
          break
        }
        case 'twinkle': {
          const amplitude = still
            ? 0
            : (entry.animation.amplitude ?? 0.15)
          const period = entry.animation.periodMs ?? profile.twinklePeriodMs
          const factor = twinkleFactor(time, period, amplitude, entry.animation.phase ?? 0)
          entry.sprite.alpha = clamp01(entry.baseAlpha * factor)
          break
        }
        case 'glint': {
          const wave = still ? 0 : waterGlintAlphaAt(this.manifest, time, false)
          const glint = this.manifest.water?.glint
          const amplitude = glint && Number.isFinite(glint.amplitude) ? (glint.amplitude ?? 0.25) : 0.25
          entry.sprite.alpha = clamp01(entry.baseAlpha * (1 + amplitude * (wave * 2 - 1)))
          break
        }
      }
    }
    const water = this.waterLayer
    if (water && water.frames.length > 1 && water.periodMs > 0) {
      const frame = still ? 0 : waterFrameIndex(time, water.frames.length, water.periodMs)
      if (frame !== water.frame) {
        water.frame = frame
        const texture = water.frames[frame]
        if (texture) water.sprite.texture = texture
      }
      this.waterFrameValue = frame
    }
    for (const layer of this.birdLayers) {
      const period = still ? 0 : layer.periodMs
      for (let index = 0; index < layer.sprites.length; index++) {
        const sprite = layer.sprites[index]!
        const pose = birdPath(time, layer.bounds, period, layer.seed + index)
        const scaleX = Math.abs(sprite.scale.x) || 1
        sprite.position.set(pose.x, pose.y)
        sprite.scale.x = pose.flip ? -scaleX : scaleX
      }
    }
  }

  private updateLightAlphas(): void {
    const timeMs = this.animationProfile.waterPeriodMs===0?0:this.elapsedMs
    const mode = this.mode
    const blend=this.lightBlend
    const mix=(a:number,b:number)=>a+(b-a)*blend.t
    for (const entry of this.lightEntries) {
      let alpha = mix(lightIntensityAt(entry.light,blend.from,timeMs),lightIntensityAt(entry.light,blend.to,timeMs))
      if (entry.light.kind === 'SHAFT') {
        // 光带随云影整体慢抖动，避免像贴纸
        const cloud =
          1 + CLOUD_SWAY_AMPLITUDE * Math.sin((2 * Math.PI * timeMs) / CLOUD_SWAY_PERIOD_MS)
        alpha *= cloud
      }
      this.applyAlpha(entry.graphics, alpha)
    }
    for (const entry of this.bulbEntries) {
      this.applyAlpha(entry.graphics, mix(bulbIntensityAt(entry.bulb,blend.from,timeMs),bulbIntensityAt(entry.bulb,blend.to,timeMs)))
    }
    const stringSprite = this.stringSprite
    if (stringSprite && this.stringLayerDef) {
      stringSprite.alpha = mix(stringLightsOpacity(this.stringLayerDef,blend.from),stringLightsOpacity(this.stringLayerDef,blend.to))
    }
  }

  private applyAlpha(graphics: Graphics, value: number): void {
    const alpha = Number.isFinite(value) ? Math.min(1, Math.max(0, value)) : 0
    graphics.alpha = alpha
    graphics.visible = alpha > 0.002
  }
}

// ------------------------------------------------------------------ 加载

/** 收集需要预载的 PNG：图层 src + v2 动画帧模板展开 + 天空图（byMode / resolve / fallback）。 */
export function collectSceneSources(manifest: HomeLayersManifest): string[] {
  const sources = new Set<string>()
  const add = (src: string | undefined): void => {
    if (typeof src === 'string' && src.length > 0) sources.add(src)
  }
  for (const layer of manifest.layers) {
    add(layer.src)
    const animation = layer.animation
    if (!animation || typeof animation.assetPattern !== 'string') continue
    const count =
      animation.type === 'WATER'
        ? (animation.frames ?? manifest.water?.frames ?? 0)
        : animation.type === 'BIRD'
          ? (animation.count ?? 1)
          : 0
    for (const src of expandAssetPattern(animation.assetPattern, count)) add(src)
  }
  for (const asset of Object.values(manifest.sky?.assets ?? {})) add(asset?.src)
  for (const rule of manifest.sky?.resolve ?? []) add(rule.asset)
  for (const src of Object.values(manifest.sky?.byMode ?? {})) add(src)
  add(manifest.sky?.fallback)
  return [...sources]
}

/** 兼容 M1 旧名（单测/工具脚本用）。 */
export function collectHomeSources(manifest: HomeLayersManifest): string[] {
  return collectSceneSources(manifest)
}

function baseUrlRoot(): string {
  const base = import.meta.env.BASE_URL ?? '/'
  return base.replace(/\/+$/, '')
}

/** 场景素材根 URL（含 BASE_URL），如 `/scene/garden`。 */
function defaultSceneBaseUrl(code: string): string {
  return `${baseUrlRoot()}/${sceneAssetDir(code)}`
}

/**
 * 加载多场景 layers.json（v1 HOME / v2 户外）与素材 PNG：
 * - 图层主图失败 → 整体抛错，调用方退回旧程序化背景（不白屏）；
 * - 可选动画帧（water/bird 模板）单张失败 → 跳过该帧，不阻塞整场景。
 */
export async function loadSceneBackdrop(
  options: SceneBackdropLoadOptions,
): Promise<SceneBackdrop> {
  const code = options.code ?? 'HOME'
  const assetDir = (options.baseUrl ?? defaultSceneBaseUrl(code)).replace(/\/+$/, '')
  const layersUrl = options.layersUrl
    ? `${baseUrlRoot()}/${options.layersUrl.replace(/^\/+/, '')}`
    : `${assetDir}/layers.json`
  const fetchImpl = options.fetchImpl ?? globalThis.fetch.bind(globalThis)
  const response = await fetchImpl(layersUrl)
  if (!response.ok) throw new Error(`scene ${code} layers.json ${response.status}`)
  const raw: unknown = await response.json()
  const manifest = parseSceneLayersManifest(raw)
  if (!manifest) throw new Error(`scene ${code} layers.json 结构不符`)
  const sources = collectSceneSources(manifest)
  const textures = new Map<string, Texture>()
  await Promise.all(
    sources.map(async (src) => {
      try {
        const texture = await Assets.load<Texture>(`${assetDir}/${src}`)
        // 像素素材：只允许 nearest，不能线性插值
        texture.source.scaleMode = 'nearest'
        textures.set(src, texture)
      } catch {
        // 可选帧缺失先跳过；主图层缺失在下面统一判定并回退旧背景
      }
    }),
  )
  const missingPrimary = manifest.layers.some(
    (layer) => layer.src.length > 0 && !textures.has(layer.src) && !layer.animation?.assetPattern,
  )
  if (missingPrimary) throw new Error(`scene ${code} 素材不完整`)
  return new SceneBackdrop({
    code,
    manifest,
    textures,
    virtual: options.virtual,
    phase: options.phase ?? 'DAY',
    weather: options.weather ?? 'CLEAR',
    animationProfile: options.animationProfile,
  })
}

/** 兼容 M1 旧名（渲染器旧调用点/单测）。 */
export const loadHomeBackdrop = loadSceneBackdrop

/** 兼容 M1 旧类名。 */
export { SceneBackdrop as HomeBackdrop }

function clamp01(value: number): number {
  if (!Number.isFinite(value)) return 0
  return Math.min(1, Math.max(0, value))
}

/** 把 `DayPhase`（可空）归一成背景需要的档位。 */
export function backdropPhase(phase: DayPhase | null | undefined): HomePhase {
  return phase ?? 'DAY'
}
