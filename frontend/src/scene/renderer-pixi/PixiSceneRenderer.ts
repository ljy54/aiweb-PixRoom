import { ScenePerformance } from './scenePerformance'
import { sceneFpsLimit } from '../core/quality'
import { readCamera, saveCamera, cameraStorageKey } from '../core/stageOverlay'
import { atlasColumns, atlasFrames, loadPetAtlas, petAtlasImage, petClip, petDisplayFacing, type PetAtlas, type PetForm } from '../core/petAtlas'
import { PlacementRenderer } from './placementRenderer'
import {
  AnimatedSprite,
  Application,
  Assets,
  Container,
  Graphics,
  Rectangle,
  Sprite,
  Texture,
} from 'pixi.js'
import type { Ticker } from 'pixi.js'
import type { PixelData } from '@/types/api'
import type { PetPose } from '@/lib/petPose'
import { rotatePixel } from '@/lib/pixel'
import type { SceneSnapshot } from '@/scene/core/types'
import { LruCache, pixelSignature } from '@/scene/core/assetCache'
import {
  approachTint,
  approachVec,
  tintFromHex,
  tintSettled,
  tintToHex,
} from '@/scene/core/interpolate'
import type { Tint, Vec2 } from '@/scene/core/interpolate'
import {
  cameraCanvasSize,
  clampViewportCamera,
  panViewportCamera,
  viewportCameraDefaults,
  zoomViewportCamera,
} from '@/scene/core/camera'
import type { CameraState, CameraViewport } from '@/scene/core/camera'
import { VPX_PER_CELL } from '@/scene/manifests/home'
import { resolveAnimations } from '@/scene/core/animations'
import { weatherFxFor } from '@/scene/core/particles'
import type { FxKind, ParticleBounds } from '@/scene/core/particles'
import { drawFloorPattern, drawWallPattern } from './backdropPatterns'
import { backdropPhase, loadSceneBackdrop } from './homeBackdrop'
import type { SceneBackdrop } from './homeBackdrop'
import {
  HOME_CAMERA_FALLBACK,
  cameraViewportFor,
  isHomePhase,
  normalizeHomeWeather,
} from './homeLayers'
import type {
  HomeCameraSpec,
  HomeMode,
  HomePhase,
  HomeWeather,
  SceneEffectsMask,
} from './homeLayers'
import { pixelToCanvas } from './pixelTexture'
import { SceneFx } from './sceneFx'
import type { SceneFxSummary } from './sceneFx'
import { phaseTint } from './tints'

/** 舞台虚拟分辨率（1 vpx = 1 像素基准单位）。 */
export interface VirtualSize {
  width: number
  height: number
}

/** 供 dev/e2e 断言：布局重建次数与当前天空/光照档（weather 只换图，不重建布局）。 */
export interface PixiSceneStats {
  textureBytes: number
  renderedForm: "WHALE" | "HUMANOID" | null
  fallbackReason: string | null
  petForm: string
  petClip: string
  petFacing: string
  fpsLimit: number
  readyMs: number
  frameCount: number
  parts: number
  animatedParts: number
  layoutRebuilds: number
  /** A+C 分层背景是否已接管（false = 仍用旧程序化背景）。 */
  homeBackdrop: boolean
  /** 当前天空图（layers.json 文件名），如 `sky-rain.png`。 */
  sky: string
  mode: HomeMode
  phase: HomePhase
  weather: HomeWeather
  /** 当前相机（HOME 视口相机；非 HOME 场景为默认值）。 */
  camera: CameraState
  /** 环境粒子摘要（kind/count/reducedMotion），供 dev/e2e 断言。 */
  fx: SceneFxSummary
  /** 已加载分层背景的场景 code（'' = 未加载/降级到程序化背景）。 */
  backdrop: string
  /** 当前场景的天气粒子裁剪策略（'' = 尚未加载背景）。 */
  effectsMask: SceneEffectsMask | ''
  /** 水体当前帧序号（-1 = 无 WATER 图层）。 */
  waterFrame: number
  /** 主视差层系数（0 = 无视差/静止）。 */
  parallaxFactor: number
  /** prefers-reduced-motion 是否生效。 */
  reducedMotion: boolean
}

type PetSheetKey = PetForm | 'legacy'
const LEGACY_WHALE_ATLAS: PetAtlas = {
  frameWidth: 32, frameHeight: 32, anchor: { x: 16, y: 32 }, fps: 8,
  rows: [{ direction: 'side', clips: [{ name: 'idle', from: 0, count: 4, loop: true }] }],
}
const TICKER_FPS = 60
/** 与原 DOM 舞台一致：地板占舞台高度的 43%。 */
const FLOOR_RATIO = 0.43
/** 宠物位置收敛时间常数（毫秒）；legacy 用 200ms CSS 过渡。 */
const PET_TAU_MS = 80
/** 昼夜 tint 收敛时间常数（毫秒）。 */
const TINT_TAU_MS = 180

/**
 * PixiJS 场景渲染器：`SceneSnapshot` 是唯一输入，内部不依赖 Vue。
 * 图层自下而上：backdrop（墙/地板）→ sceneBackdrop.back（分层背景 v1/v2）→
 * placements（可排序）→ tint（昼夜叠层）→ pet → fx → sceneBackdrop.over（前景 + 光照）。
 *
 * HOME 的新分层素材（`/scene/home/layers.json`）加载成功时接管墙/地/窗外景与昼夜光照，
 * 旧的程序化背景与全屏 tint 停用；素材缺失/加载失败时保持旧的 backdropPatterns 行为（不白屏）。
 *
 * 快照每 150ms 更新一次；布局不变时只更新宠物目标与 tint 目标，
 * 由 ticker 做指数插值，避免每次快照都重建精灵（legacy 的 CSS 过渡等价物）。
 */
export class PixiSceneRenderer {
  private app: Application | null = null
  private backdropLayer: Container | null = null
  private homeBackLayer: Container | null = null
  private placementLayer: Container | null = null
  private tintLayer: Container | null = null
  private petLayer: Container | null = null
  private fxLayer: Container | null = null
  private homeOverLayer: Container | null = null
  private sceneFx: SceneFx | null = null
  private sceneBackdrop: SceneBackdrop | null = null
  private sceneLoad: Promise<void> | null = null
  private loadedSceneCode = ''
  private loadingSceneCode = ''
  private failedSceneCode = ''
  private backdrop: Graphics | null = null
  private tint: Graphics | null = null
  private readonly textures = new LruCache<Texture>(256)
  /** LRU 淘汰会丢引用，销毁时需要逐张释放自己创建的纹理。 */
  private readonly createdTextures: Texture[] = []
  private textureKeys = new Map<Texture,string>()
  private activeTextures = new Set<Texture>()
  private startedAt=0
  private petSprite: AnimatedSprite | null = null
  private readonly petSheets = new Map<PetSheetKey, { atlas: PetAtlas; sheet: Texture }>()
  private readonly petSheetRequests = new Set<PetSheetKey>()
  private readonly petSheetFailures = new Set<PetSheetKey>()
  private readonly petFrames = new Map<string, Texture[]>()
  private petAnimationKey = ''
  private snapshot: SceneSnapshot | null = null
  private fullScene = false
  private virtual: VirtualSize = { width: 0, height: 0 }
  private ready = false
  private destroyed = false
  private layoutKey = ''
  private petTarget: Vec2 | null = null
  private petCurrent: Vec2 | null = null
  private petFacing: PetPose['facing'] = 'right'
  private tintTarget: Tint | null = null
  private tintCurrent: Tint | null = null
  private tintDrawnAlpha = -1
  private tickHandler: ((ticker: Ticker) => void) | null = null
  private worldLayer: Container | null = null
  private cameraSpec: HomeCameraSpec = HOME_CAMERA_FALLBACK
  private camera: CameraState = { x: 32, y: 16, zoom: 3 }
  private cameraEnabled = false
  private cameraInitialized = false
  private performanceCamera: CameraState | null = null
  private readonly cameraListeners = new Set<(camera: CameraState) => void>()
  /**
   * 供 dev/e2e 断言：布局重建次数、当前天空/光照档与相机；
   * weather 变化只换纹理与光照强度，不应增加 layoutRebuilds。
   */
  private performanceFx:ScenePerformance|null=null
  playSceneAnim(clip:string,x:number,y:number){if(this.fxLayer){this.performanceFx??=new ScenePerformance(this.fxLayer);this.performanceFx.play(clip,x,y)}}
  private partPlacements: PlacementRenderer[] = []
  playPartAnim(key:string,part:string,clip:string,opts?:{durationMs?:number}) { return this.partPlacements.find(p=>p.placement.key===key)?.play(part,clip,opts)??false }

  readonly stats: PixiSceneStats = {
    textureBytes:0,renderedForm:null,fallbackReason:null,petForm:'WHALE',petClip:'idle',petFacing:'right',fpsLimit:60,readyMs:0,frameCount:0,
    parts: 0, animatedParts: 0,
    layoutRebuilds: 0,
    homeBackdrop: false,
    sky: '',
    mode: 'day',
    phase: 'DAY',
    weather: 'CLEAR',
    camera: { x: 32, y: 16, zoom: 3 },
    fx: { kind: 'none', count: 0, reducedMotion: false },
    backdrop: '',
    effectsMask: '',
    waterFrame: -1,
    parallaxFactor: 0,
    reducedMotion: false,
  }

  private visibilityHandler = () => {
    if (document.hidden) this.app?.ticker.stop()
    else this.app?.ticker.start()
  }

  /** 初始化 Pixi Application 与固定图层；重复调用无副作用。 */
  async init(canvas: HTMLCanvasElement, virtual: VirtualSize): Promise<void> {
    this.startedAt = performance.now()
    if (this.app || this.destroyed) return
    this.virtual = {
      width: Math.max(1, Math.round(virtual.width)),
      height: Math.max(1, Math.round(virtual.height)),
    }
    this.cameraSpec = HOME_CAMERA_FALLBACK
    this.camera = viewportCameraDefaults(cameraViewportFor(this.virtual))
    const app = new Application()
    await app.init({
      canvas,
      width: this.virtual.width,
      height: this.virtual.height,
      antialias: false,
      resolution: 1,
      autoDensity: false,
      backgroundAlpha: 0,
      // A different GPU/canvas backend must not silently bypass our static fallback.
      preference: ['webgl'],
    })
    if (this.destroyed) {
      app.destroy({ removeView: true, releaseGlobalResources: false }, { children: true })
      return
    }
    this.app = app
    this.backdropLayer = new Container()
    this.homeBackLayer = new Container()
    this.placementLayer = new Container()
    this.placementLayer.sortableChildren = true
    this.tintLayer = new Container()
    this.petLayer = new Container()
    this.fxLayer = new Container()
    this.sceneFx = new SceneFx()
    this.fxLayer.addChild(this.sceneFx.container)
    this.homeOverLayer = new Container()
    this.backdrop = new Graphics()
    this.tint = new Graphics()
    this.backdropLayer.addChild(this.backdrop)
    this.tintLayer.addChild(this.tint)
    // 新背景的 back（天空/墙/地/窗帘/串灯）在家具之下，
    // over（横梁/垂枝/环境色/灯光/暗角）在宠物之上，与 layers.json 的 z 序一致。
    // 相机：世界容器按 camera 平移/整数缩放，canvas 只渲染 320×224 视口（M1c）。
    this.worldLayer = new Container()
    this.worldLayer.addChild(
      this.backdropLayer,
      this.homeBackLayer,
      this.placementLayer,
      this.tintLayer,
      this.petLayer,
      this.fxLayer,
      this.homeOverLayer,
    )
    app.stage.addChild(this.worldLayer)
    this.tickHandler = (ticker: Ticker) => this.step(ticker.deltaMS)
    app.ticker.add(this.tickHandler)
    document.addEventListener('visibilitychange',this.visibilityHandler)
    app.ticker.maxFPS = sceneFpsLimit(location.search,navigator)
    this.stats.fpsLimit=app.ticker.maxFPS
    this.ready = true
    this.visibilityHandler()
    if (this.snapshot) this.apply(this.snapshot)
  }

  /** 应用快照；init 之前调用会暂存，初始化完成后补渲染。 */
  apply(snapshot: SceneSnapshot, fullScene = false): void {
    this.fullScene = fullScene
    this.snapshot = snapshot
    if (!this.ready || this.destroyed) return
    const key = this.layoutKeyFor(snapshot)
    if (key !== this.layoutKey) {
      this.layoutKey = key
      this.stats.layoutRebuilds += 1
      this.renderBackdrop(snapshot)
      this.renderPlacements(snapshot)
    }
    this.ensureSceneBackdrop(snapshot)
    if (this.sceneBackdrop) {
      // 新背景自带 ambient/vignette 与加色灯光：旧的全屏 tint 必须停用，避免双重压暗
      this.syncSceneBackdrop(snapshot)
      this.clearLegacyTint()
    } else {
      this.applyTintTarget(snapshot)
    }
    this.ensureCamera()
    this.applyCameraTransform()
    this.applyPet(snapshot)
    this.syncFx(snapshot)
  }

  /** extract 当前 stage 为 PNG Blob；渲染器不可用时返回 null。 */
  async capture(): Promise<Blob | null> {
    const app = this.app
    if (!app || !this.ready || this.destroyed) return null
    try {
      // 相机画布 = 视口 × 整数缩放（HOME 默认 960×672）；显式 frame 避免溢出/留白
      const source = app.renderer.extract.canvas({
        target: app.stage,
        frame: new Rectangle(0, 0, app.renderer.width, app.renderer.height),
      })
      const canvas = source as unknown as HTMLCanvasElement
      if (typeof canvas.toBlob !== 'function') return null
      return await new Promise<Blob | null>((resolve) => {
        canvas.toBlob((blob) => resolve(blob), 'image/png')
      })
    } catch {
      return null
    }
  }

  /** 销毁 Application、宠物帧纹理与像素纹理缓存，避免重复初始化泄漏。 */
  destroy(): void {
    if (this.destroyed) return
    this.destroyed = true
    document.removeEventListener('visibilitychange',this.visibilityHandler)
    for (const frames of this.petFrames.values()) for (const texture of frames) texture.destroy(false)
    this.petFrames.clear()
    this.petSheets.clear()
    this.ready = false
    this.snapshot = null
    const app = this.app
    app?.stop()
    if (app && this.tickHandler) app.ticker.remove(this.tickHandler)
    this.tickHandler = null
    this.app = null
    this.worldLayer = null
    this.cameraEnabled = false
    this.cameraInitialized = false
    this.cameraListeners.clear()
    // 新背景：只释放自己创建的裁剪纹理，容器交给 app.destroy 回收
    this.sceneBackdrop?.destroy()
    this.sceneBackdrop = null
    this.sceneLoad = null
    this.loadedSceneCode = ''
    this.loadingSceneCode = ''
    this.failedSceneCode = ''
    // 天气特效：释放 mask/粒子状态；container 交给 app.destroy 回收
    this.sceneFx?.destroy()
    this.sceneFx = null
    this.fxLayer = null
    this.homeBackLayer = null
    this.homeOverLayer = null
    this.backdropLayer = null
    this.performanceFx?.destroy();this.performanceFx=null
    this.partPlacements = []
    this.placementLayer = null
    this.tintLayer = null
    this.petLayer = null
    this.backdrop = null
    this.tint = null
    this.petSprite = null
    this.petTarget = null
    this.petCurrent = null
    this.tintTarget = null
    this.tintCurrent = null
    // Other mounted stages (world/camera) still use Pixi's shared pools. Boolean true
    // also clears those pools in Pixi 8.22, invalidating their active batch instructions.
    if (app) app.destroy({ removeView: true, releaseGlobalResources: false }, { children: true })
    for (const texture of this.createdTextures) texture.destroy(true)
    this.createdTextures.length = 0
    this.textures.clear()
    this.textureKeys.clear();this.activeTextures.clear()
    this.layoutKey = ''
  }

  /** 每帧：背景动画、宠物位置、tint 收敛与天气粒子。 */
  private step(deltaMS: number): void {
    if (!this.ready || this.destroyed) return
    this.stats.frameCount++
    const dt = Math.min(100, Math.max(0, deltaMS))
    for(const placement of this.partPlacements)placement.tick(dt,this.prefersReducedMotion())
    this.performanceFx?.tick(dt,this.prefersReducedMotion())
    this.sceneBackdrop?.tick(dt)
    this.stepPet(dt)
    this.stepTint(dt)
    this.sceneFx?.tick(dt)
  }

  private layoutKeyFor(snapshot: SceneSnapshot): string {
    return JSON.stringify([
      snapshot.code,
      snapshot.wallStyle,
      snapshot.floorStyle,
      snapshot.grid.width,
      snapshot.grid.height,
      snapshot.placements.map((placement) => [
        placement.key,
        placement.componentId,
        placement.x,
        placement.y,
        placement.w,
        placement.h,
        placement.rotation,
        placement.layer,
        placement.zIndex,
        pixelSignature(placement.pixel), placement.parts, placement.lampParts, placement.paletteOverride,
      ]),
    ])
  }

  /** 环境 phase：有 environment 用服务端值，缺失时沿用旧 dayPhase（固定晴天）。 */
  private environmentPhase(snapshot: SceneSnapshot): HomePhase {
    const phase = snapshot.environment?.phase
    return isHomePhase(phase) ? phase : backdropPhase(snapshot.dayPhase)
  }

  /** 环境天气：缺失/非法按晴天处理，旧快照/旧测试不受影响。 */
  private environmentWeather(snapshot: SceneSnapshot): HomeWeather {
    return normalizeHomeWeather(snapshot.environment?.weather)
  }

  /** 把 phase+weather、动画参数与相机同步到分层背景：只换纹理/光照/粒子，不重建图层。 */
  private syncSceneBackdrop(snapshot: SceneSnapshot): void {
    const backdrop = this.sceneBackdrop
    if (!backdrop) return
    const phase = this.environmentPhase(snapshot)
    const weather = this.environmentWeather(snapshot)
    const reducedMotion = this.prefersReducedMotion()
    backdrop.setEnvironment(phase, weather)
    const time=snapshot.environment?.serverTime
    // Explicit phase previews remain frozen; AUTO uses the server clock, rounded to a minute.
    const preview=snapshot.environment?.phaseOverride??(typeof localStorage!=='undefined'&&localStorage.getItem('pixroom:day-phase-override'))
    backdrop.setHour(time&&(!preview||preview==='AUTO')?Math.floor(((time+8*3600000)%86400000)/60000)/60:null)
    backdrop.setAnimationProfile(resolveAnimations(reducedMotion))
    backdrop.setCamera(this.cameraEnabled ? this.camera : null)
    this.stats.homeBackdrop = true
    this.stats.backdrop = backdrop.sceneCode
    this.stats.effectsMask = backdrop.effectsMask
    this.stats.sky = backdrop.currentSky
    this.stats.mode = backdrop.currentMode
    this.stats.phase = phase
    this.stats.weather = weather
    this.stats.waterFrame = backdrop.currentWaterFrame
    this.stats.parallaxFactor = backdrop.primaryParallaxFactor
    this.stats.reducedMotion = reducedMotion
    this.updateTextureBytes()
  }

  // -------------------------------------------------------------- 天气粒子

  /** 粒子用 4 档 phase（含 DAWN）；旧快照/缺失时退回 dayPhase。 */
  private fxPhase(snapshot: SceneSnapshot): string {
    const phase = snapshot.environment?.phase
    if (phase === 'DAWN' || phase === 'DAY' || phase === 'DUSK' || phase === 'NIGHT') return phase
    return backdropPhase(snapshot.dayPhase)
  }

  /** environment.seed 播种 mulberry32；缺失时用固定 1，保证旧快照也确定。 */
  private environmentSeed(snapshot: SceneSnapshot): number {
    const seed = snapshot.environment?.seed
    return typeof seed === 'number' && Number.isFinite(seed) ? seed : 1
  }

  private prefersReducedMotion(): boolean {
    if (typeof window === 'undefined' || typeof window.matchMedia !== 'function') return false
    return window.matchMedia('(prefers-reduced-motion: reduce)').matches
  }

  /**
   * 粒子场：由已加载背景的 effectsMask 决定（窗口场景=窗洞 mask，户外=全屏），
   * 不按场景 code 写死；背景未就绪时先不画，避免猜错裁剪区域。
   */
  private fxFieldFor(
    _snapshot: SceneSnapshot,
    _kind: FxKind,
  ): { bounds: ParticleBounds; clipRect: ParticleBounds | null } | null {
    const full: ParticleBounds = {
      x: 0,
      y: 0,
      width: this.virtual.width,
      height: this.virtual.height,
    }
    const backdrop = this.sceneBackdrop
    if (!backdrop) return null
    if (backdrop.effectsMask === 'screen') return { bounds: full, clipRect: null }
    const opening = backdrop.windowOpening
    if (!opening) return null
    const rect: ParticleBounds = {
      x: opening.x,
      y: opening.y,
      width: opening.width,
      height: opening.height,
    }
    return { bounds: rect, clipRect: rect }
  }

  /** weather/phase 变化只更新粒子状态与统计，不触碰布局（layoutRebuilds 不变）。 */
  private syncFx(snapshot: SceneSnapshot): void {
    const fx = this.sceneFx
    if (!fx) return
    const weather = this.environmentWeather(snapshot)
    const phase = this.fxPhase(snapshot)
    const kind = weatherFxFor(weather, phase)
    const field = this.fxFieldFor(snapshot, kind)
    const full: ParticleBounds = {
      x: 0,
      y: 0,
      width: this.virtual.width,
      height: this.virtual.height,
    }
    fx.apply({
      kind: field ? kind : 'none',
      seed: this.environmentSeed(snapshot),
      bounds: field?.bounds ?? full,
      clipRect: field?.clipRect ?? null,
      reducedMotion: this.prefersReducedMotion(),
      countScale: this.app?.ticker.maxFPS===30?.5:1,
    })
    this.stats.fx = fx.summary
  }

  // ------------------------------------------------------------------ 相机

  /** 相机可见窗口规格：由 layers.json.camera 提供（HOME 与启用相机的户外场景一致）。 */
  private cameraViewport(): CameraViewport {
    return cameraViewportFor(
      { width: this.virtual.width, height: this.virtual.height },
      this.cameraSpec,
    )
  }

  /** 首次应用快照时按契约初始化相机（默认居中 32,16 / zoom 3）。 */
  private ensureCameraInitialized(): void {
    if (this.cameraInitialized) return
    this.camera = clampViewportCamera(readCamera(this.snapshot?.code??'HOME')??viewportCameraDefaults(this.cameraViewport()),this.cameraViewport())
    this.cameraInitialized = true
  }

  /**
   * 相机是否启用由分层背景 manifest 决定（layers.json.camera 存在即启用），
   * 不再按场景 code 硬编码；户外未配置 camera 时保持无相机（整场景渲染）。
   */
  private ensureCamera(): void {
    const backdrop = this.sceneBackdrop
    if (!this.fullScene && backdrop?.hasCamera) {
      this.cameraSpec = backdrop.camera
      this.cameraEnabled = true
      this.ensureCameraInitialized()
      return
    }
    this.cameraEnabled = false
  }

  /** 相机变换：世界容器按 zoom 缩放、按 x/y 平移；canvas 尺寸 = 视口 × zoom。 */
  private applyCameraTransform(): void {
    const app = this.app
    const world = this.worldLayer
    if (!app || !world) return
    if (!this.cameraEnabled) {
      world.position.set(0, 0)
      world.scale.set(1)
      if (
        app.renderer.width !== this.virtual.width ||
        app.renderer.height !== this.virtual.height
      ) {
        app.renderer.resize(this.virtual.width, this.virtual.height)
      }
      this.stats.camera = { ...this.camera }
      this.sceneBackdrop?.setCamera(null)
      return
    }
    const spec = this.cameraViewport()
    this.camera = clampViewportCamera(this.camera, spec)
    const { width, height } = cameraCanvasSize(this.camera, spec)
    if (app.renderer.width !== width || app.renderer.height !== height) {
      app.renderer.resize(width, height)
    }
    world.scale.set(this.camera.zoom)
    world.position.set(-this.camera.x * this.camera.zoom, -this.camera.y * this.camera.zoom)
    this.stats.camera = { ...this.camera }
    // 视差层每帧/每次相机变化都基于该相机位置
    this.sceneBackdrop?.setCamera(this.camera)
  }

  private emitCamera(): void {
    const camera = this.cameraState
    if(this.cameraInitialized&&this.snapshot&&!this.performanceCamera)saveCamera(this.snapshot.code,camera)
    for (const listener of this.cameraListeners) listener(camera)
  }

  /** 舞台在页面里的显示尺寸（视口，不含 zoom）：SceneSurface 用它对齐 DOM 层比例。 */
  stageSize(): { width: number; height: number } {
    if (!this.cameraEnabled) return { width: this.virtual.width, height: this.virtual.height }
    const spec = this.cameraViewport()
    return { width: spec.viewportWidth, height: spec.viewportHeight }
  }

  get cameraState(): CameraState {
    return { ...this.camera }
  }

  isCameraEnabled(): boolean {
    return this.cameraEnabled
  }

  /** 注册相机变化监听（SceneSurface 转发给 Vue 覆盖层）。 */
  setCameraListener(listener: ((camera: CameraState) => void) | null): void {
    this.cameraListeners.clear()
    if (listener) this.cameraListeners.add(listener)
  }

  resetCamera(): CameraState {
    try {localStorage.removeItem(cameraStorageKey(this.snapshot?.code??'HOME'))}catch{}
    this.camera=viewportCameraDefaults(this.cameraViewport());this.applyCameraTransform();this.emitCamera();return this.cameraState
  }

  /** 拖拽平移（屏幕像素）：内容跟随指针，返回钳制后的相机。 */
  panCameraBy(dxPx: number, dyPx: number): CameraState {
    if (!this.cameraEnabled) return this.cameraState
    this.camera = panViewportCamera(this.camera, this.cameraViewport(), dxPx, dyPx)
    this.applyCameraTransform()
    this.emitCamera()
    return this.cameraState
  }

  /** 滚轮/双指缩放一档（整数档 2/3/4），锚点为屏幕坐标。 */
  zoomCamera(delta: number, anchorX?: number, anchorY?: number): CameraState {
    if (!this.cameraEnabled) return this.cameraState
    this.camera = zoomViewportCamera(this.camera, this.cameraViewport(), delta, anchorX, anchorY)
    this.applyCameraTransform()
    this.emitCamera()
    return this.cameraState
  }

  private renderBackdrop(snapshot: SceneSnapshot): void {
    const backdrop = this.backdrop
    if (!backdrop) return
    // 分层背景已接管：旧的程序化墙地不再绘制（也避免布局变化时把它画回来）
    if (this.sceneBackdrop) {
      backdrop.clear()
      backdrop.visible = false
      return
    }
    const { width, height } = this.virtual
    const floorTop = Math.max(1, Math.round(height * (1 - FLOOR_RATIO)))
    backdrop.visible = true
    backdrop.clear()
    drawWallPattern(backdrop, snapshot.wallStyle, width, floorTop)
    drawFloorPattern(backdrop, snapshot.floorStyle, floorTop, width, height - floorTop)
  }

  /**
   * 按 snapshot.code 异步加载 `scene/<code>/layers.json` 分层背景（HOME = scene/home）。
   * 同一场景只加载一次；切换场景时销毁旧背景重新加载；失败一次后该场景保持旧程序化背景降级。
   */
  private ensureSceneBackdrop(snapshot: SceneSnapshot): void {
    const code = snapshot.code
    if (!code) return
    if (this.loadedSceneCode === code || this.loadingSceneCode === code) return
    if (this.failedSceneCode === code) return
    const back = this.homeBackLayer
    const over = this.homeOverLayer
    if (!back || !over) return

    // 切换场景：销毁旧背景的容器与引用，相机/视差在 ready 后按新 manifest 重建
    this.detachSceneBackdrop()

    this.loadingSceneCode = code
    const phase: HomePhase = this.environmentPhase(snapshot)
    this.sceneLoad = loadSceneBackdrop({
      code,
      virtual: this.virtual,
      phase,
      weather: this.environmentWeather(snapshot),
      animationProfile: resolveAnimations(this.prefersReducedMotion()),
    })
      .then((backdrop) => {
        if (this.destroyed) {
          backdrop.destroy()
          return
        }
        backdrop.markAttached()
        back.addChild(backdrop.back)
        over.addChild(backdrop.over)
        this.sceneBackdrop = backdrop
        this.loadedSceneCode = backdrop.sceneCode
        this.loadingSceneCode = ''
        this.onSceneBackdropReady()
      })
      .catch(() => {
        // 素材缺失/网络失败：不白屏、不崩，继续用旧程序化背景
        this.loadingSceneCode = ''
        this.failedSceneCode = code
      })
  }

  /** 移除并销毁旧场景背景（切换场景/销毁时用）。 */
  private detachSceneBackdrop(): void {
    const backdrop = this.sceneBackdrop
    const back = this.homeBackLayer
    const over = this.homeOverLayer
    if (back) for (const child of back.removeChildren()) child.destroy({ children: true })
    if (over) for (const child of over.removeChildren()) child.destroy({ children: true })
    if (backdrop) backdrop.destroy()
    this.sceneBackdrop = null
    this.loadedSceneCode = ''
    this.stats.homeBackdrop = false
    this.stats.backdrop = ''
    this.stats.effectsMask = ''
    this.stats.waterFrame = -1
    this.stats.parallaxFactor = 0
    this.cameraInitialized = false
  }

  private onSceneBackdropReady(): void {
    this.stats.readyMs=performance.now()-this.startedAt
    this.updateTextureBytes()
    const backdrop = this.backdrop
    if (backdrop) {
      backdrop.clear()
      backdrop.visible = false
    }
    // 新背景自带 ambient/lights/vignette，旧全屏 tint 必须停掉
    this.clearLegacyTint()
    // layers.json.camera 为准：有 camera 才启用相机（HOME/已确认的户外场景）
    this.ensureCamera()
    const snapshot = this.snapshot
    if (snapshot) this.syncSceneBackdrop(snapshot)
    // 背景就绪后才知道裁剪策略/动画层：补同步一次粒子与相机视差
    if (snapshot) this.syncFx(snapshot)
    this.applyCameraTransform()
    if (this.cameraEnabled) this.emitCamera()
  }

  /** 立即清掉旧的全屏 tint（分层背景下不再叠加，避免双重压暗）。 */
  private clearLegacyTint(): void {
    const graphics = this.tint
    if (!graphics) return
    if (!this.tintTarget && !this.tintCurrent && this.tintDrawnAlpha === 0) {
      graphics.visible = false
      return
    }
    this.tintTarget = null
    this.tintCurrent = null
    this.drawTint(null)
  }

  private renderPlacements(snapshot: SceneSnapshot): void {
    const layer = this.placementLayer
    if (!layer) return
    for (const child of layer.removeChildren()) child.destroy({children:true})
    this.activeTextures.clear()
    this.partPlacements=snapshot.placements.map(p=>new PlacementRenderer(p,(pixel,rotation)=>this.textureFor(pixel,rotation)))
    for(const placement of this.partPlacements)layer.addChild(placement.container)
    this.stats.parts=this.partPlacements.reduce((n,p)=>n+p.parts,0)
    this.stats.animatedParts=this.partPlacements.reduce((n,p)=>n+p.animatedParts,0)
    this.textures.clear()
    for(let i=this.createdTextures.length-1;i>=0;i--){const texture=this.createdTextures[i]!;if(!this.activeTextures.has(texture)){texture.destroy(true);this.textureKeys.delete(texture);this.createdTextures.splice(i,1)}else this.textures.set(this.textureKeys.get(texture)!,texture)}
    this.updateTextureBytes()
  }

  private applyTintTarget(snapshot: SceneSnapshot): void {
    const value = phaseTint(snapshot.dayPhase)
    if (!value) {
      // 没有时段：淡出到透明；已有目标时才改写，避免每帧新对象。
      if (this.tintTarget && this.tintTarget.alpha !== 0) {
        this.tintTarget = { ...this.tintTarget, alpha: 0 }
      }
      return
    }
    const next = tintFromHex(value.color, value.alpha)
    if (!this.tintTarget || !tintSettled(this.tintTarget, next, 0.0001)) {
      this.tintTarget = next
    }
  }

  private stepTint(dt: number): void {
    const graphics = this.tint
    if (!graphics) return
    // 分层背景使用自己的 ambient/vignette，旧全屏 tint 不再参与合成
    if (this.sceneBackdrop) return
    const target = this.tintTarget
    if (!this.tintCurrent) {
      if (!target || target.alpha <= 0) {
        if (this.tintDrawnAlpha !== 0) this.drawTint(null)
        return
      }
      // 首次出现：从透明淡入
      this.tintCurrent = { ...target, alpha: 0 }
    }
    const settledTarget = target ?? { ...this.tintCurrent, alpha: 0 }
    const next = approachTint(this.tintCurrent, settledTarget, dt, TINT_TAU_MS)
    if (tintSettled(next, settledTarget)) {
      this.tintCurrent = { ...settledTarget }
      this.drawTint(settledTarget.alpha <= 0 ? null : settledTarget)
      if (!target || settledTarget.alpha <= 0) {
        this.tintCurrent = null
        this.tintTarget = null
      }
      return
    }
    this.tintCurrent = next
    this.drawTint(next)
  }

  private drawTint(tint: Tint | null): void {
    const graphics = this.tint
    if (!graphics) return
    if (!tint || tint.alpha <= 0.003) {
      graphics.visible = false
      this.tintDrawnAlpha = 0
      return
    }
    graphics.visible = true
    graphics.clear()
    graphics
      .rect(0, 0, this.virtual.width, this.virtual.height)
      .fill({ color: tintToHex(tint), alpha: tint.alpha })
    this.tintDrawnAlpha = tint.alpha
  }

  private applyPet(snapshot: SceneSnapshot): void {
    const pet = snapshot.pet
    this.stats.renderedForm = null
    this.stats.fallbackReason = null
    if (!pet) {
      this.petTarget = null
      this.petCurrent = null
      if (this.petSprite) {
        this.petSprite.destroy()
        this.petSprite = null
      }
      return
    }
    this.petTarget = {
      x: (pet.x + 0.5) * VPX_PER_CELL,
      y: (pet.y + 1) * VPX_PER_CELL,
    }
    if(this.cameraEnabled&&pet.performing&&!this.prefersReducedMotion()){
      this.performanceCamera??={...this.camera}
      const focused=clampViewportCamera({...this.camera,x:this.petTarget.x-this.cameraViewport().viewportWidth/2,y:this.petTarget.y-this.cameraViewport().viewportHeight*.72},this.cameraViewport())
      if(focused.x!==this.camera.x||focused.y!==this.camera.y){this.camera=focused;this.applyCameraTransform();this.emitCamera()}
    }else if(this.performanceCamera){this.camera=this.performanceCamera;this.performanceCamera=null;this.applyCameraTransform();this.emitCamera()}
    this.petFacing = petDisplayFacing(pet)
    this.stats.petFacing=this.petFacing
    this.stats.petForm=pet.form??'WHALE';this.stats.petClip=petClip(pet)
    let key: PetSheetKey = pet.form ?? 'WHALE'
    if (key === 'HUMANOID' && this.petSheetFailures.has(key)) {
      this.stats.fallbackReason = 'humanoid-atlas-unavailable'
      key = 'WHALE'
    }
    if (key === 'WHALE' && this.petSheetFailures.has(key)) {
      this.stats.fallbackReason ??= 'whale-atlas-unavailable'
      key = 'legacy'
    }
    const resource = this.petSheets.get(key)
    if (!resource) {
      if (this.petSprite) this.petSprite.visible = false
      this.loadPetSheet(key)
      return
    }

    const { atlas, sheet } = resource
    const sequence = atlasFrames(atlas, this.petFacing, this.stats.petClip)
    const animationKey = `${key}:${sequence.row}:${sequence.clip.name}`
    let frames = this.petFrames.get(animationKey)
    if (!frames) {
      const { frameWidth, frameHeight } = atlas
      frames = sequence.columns.map(column => new Texture({
        source: sheet.source,
        frame: new Rectangle(column * frameWidth, sequence.row * frameHeight, frameWidth, frameHeight),
      }))
      this.petFrames.set(animationKey, frames)
    }

    if (!this.petSprite) {
      this.petSprite = new AnimatedSprite({ textures: frames, autoUpdate: false })
      this.petLayer?.addChild(this.petSprite)
      this.petAnimationKey = ''
      this.petCurrent ??= { ...this.petTarget }
    }
    const sprite = this.petSprite
    if (animationKey !== this.petAnimationKey) {
      sprite.textures = frames
      sprite.loop = sequence.clip.loop
      sprite.animationSpeed = atlas.fps / TICKER_FPS
      sprite.gotoAndPlay(0)
      this.petAnimationKey = animationKey
    }
    sprite.visible = true
    sprite.anchor.set(atlas.anchor.x / atlas.frameWidth, atlas.anchor.y / atlas.frameHeight)
    const scale = 32 / atlas.frameWidth
    sprite.scale.set(sequence.mirror ? -scale : scale, scale)
    if (this.prefersReducedMotion()) sprite.gotoAndStop(0)
    else if (sequence.clip.loop && !sprite.playing) sprite.play()
    sprite.position.set(this.petCurrent?.x ?? this.petTarget.x, this.petCurrent?.y ?? this.petTarget.y)
    this.stats.renderedForm = key === 'legacy' ? 'WHALE' : key
  }

  private loadPetSheet(key: PetSheetKey): void {
    if (this.petSheetRequests.has(key)) return
    this.petSheetRequests.add(key)
    const metadata = key === 'legacy' ? Promise.resolve(LEGACY_WHALE_ATLAS) : loadPetAtlas(key)
    const url = key === 'legacy' ? '/sprites/pet-whale.png' : petAtlasImage(key)
    void Promise.all([metadata, Assets.load<Texture>(url)]).then(([atlas, sheet]) => {
      if (this.destroyed) return
      if (sheet.width !== atlasColumns(atlas) * atlas.frameWidth ||
          sheet.height !== atlas.rows.length * atlas.frameHeight) {
        throw new Error('Pet texture dimensions differ from atlas')
      }
      sheet.source.scaleMode = 'nearest'
      this.petSheets.set(key, { atlas, sheet })
      this.updateTextureBytes()
    }).catch(() => {
      this.petSheetFailures.add(key)
    }).finally(() => {
      if (this.snapshot) this.applyPet(this.snapshot)
    })
  }

  private updateTextureBytes(): void {
    let petBytes = 0
    for (const { sheet } of this.petSheets.values()) {
      petBytes += sheet.source.width * sheet.source.height * 4
    }
    const furnitureBytes = this.createdTextures.reduce((bytes, texture) =>
      bytes + texture.source.width * texture.source.height * 4, 0)
    this.stats.textureBytes = petBytes + furnitureBytes + (this.sceneBackdrop?.textureBytes ?? 0)
  }

  private stepPet(dt: number): void {
    const sprite = this.petSprite
    const target = this.petTarget
    if (!sprite || !target) return
    // Use the application ticker so visibility pause and the 30fps tier cover pet frames too.
    if (sprite.playing && !this.prefersReducedMotion()) sprite.update({deltaTime:dt/(1000/TICKER_FPS)} as Ticker)
    if (!this.petCurrent) this.petCurrent = { ...target }
    this.petCurrent = this.prefersReducedMotion()?{...target}:approachVec(this.petCurrent, target, dt, PET_TAU_MS)
    sprite.position.set(this.petCurrent.x, this.petCurrent.y)
    const energy = this.snapshot?.pet?.musicEnergy ?? 0
    sprite.rotation = this.prefersReducedMotion() ? 0 : Math.sin(performance.now() / 210) * energy * .14
  }

  /**
   * 像素纹理缓存：命中共用，未命中用签名做 key，失败返回透明占位纹理。
   * 先按 placement.rotation 旋转像素内容（与 legacy `PixelSprite` 一致），
   * 再以旋转后的像素签名入缓存，确保 0/90/180/270 不复用错误纹理。
   */
  private textureFor(pixel: PixelData, rotation: number): Texture {
    const rotated = rotation ? rotatePixel(pixel, rotation) : pixel
    const key = pixelSignature(rotated)
    const cached = this.textures.get(key)
    if (cached) {this.activeTextures.add(cached);return cached}
    const texture = Texture.from(pixelToCanvas(rotated))
    texture.source.scaleMode = 'nearest'
    this.textures.set(key, texture)
    this.createdTextures.push(texture)
    this.textureKeys.set(texture,key);this.activeTextures.add(texture)
    return texture
  }
}
