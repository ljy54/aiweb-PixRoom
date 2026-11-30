import { describe, expect, it } from 'vitest'
import {
  HOME_CAMERA_FALLBACK,
  ambientStyle,
  bulbIntensityAt,
  curtainSwayPx,
  fitLayerScale,
  flickerFactorAt,
  hexToInt,
  isHomeLayersManifest,
  isHomePhase,
  isHomeWeather,
  layerById,
  lightFalloff,
  lightIntensityAt,
  modeForPhase,
  normalizeHomeWeather,
  resolveSkyAsset,
  shaftFeather,
  shaftVerticalFade,
  skyAssetForPhase,
  stringLightsOpacity,
  vignetteStyle,
} from '@/scene/renderer-pixi/homeLayers'
import type {
  HomeLayersManifest,
  HomeLayerDef,
  HomeLightingSpec,
  HomeSkySpec,
} from '@/scene/renderer-pixi/homeLayers'
import rawLayers from '../../public/scene/home/layers.json'

const sky: HomeSkySpec = {
  assets: {},
  resolve: [
    {
      id: 'rain',
      when: { weather: ['RAIN', 'SNOW'], phases: ['DAWN', 'DAY', 'DUSK', 'NIGHT'] },
      asset: 'sky-rain.png',
      priority: 100,
    },
    {
      id: 'night',
      when: {
        weather: ['CLEAR', 'CLOUDY', 'WIND', 'FOG', 'METEOR'],
        phases: ['NIGHT'],
      },
      asset: 'sky-night.png',
      priority: 50,
    },
    {
      id: 'dusk',
      when: { weather: ['CLEAR', 'CLOUDY', 'WIND', 'FOG'], phases: ['DUSK'] },
      asset: 'sky-dusk.png',
      priority: 40,
    },
    {
      id: 'day',
      when: { weather: ['CLEAR', 'CLOUDY', 'WIND', 'FOG'], phases: ['DAWN', 'DAY'] },
      asset: 'sky-day.png',
      priority: 10,
    },
  ],
  fallback: 'sky-night.png',
  byMode: {
    day: 'sky-day.png',
    dusk: 'sky-dusk.png',
    night: 'sky-night.png',
    rain: 'sky-rain.png',
  },
}

const lighting = {
  ambient: {
    day: { color: '#ffe3b8', alpha: 0.08 },
    dusk: { color: '#ff9a66', alpha: 0.12 },
    night: { color: '#1a2440', alpha: 0.46 },
    rain: { color: '#7d97ab', alpha: 0.26 },
  },
  vignette: {
    day: { color: '#2a211b', alpha: 0.07 },
    dusk: { color: '#2a1c26', alpha: 0.14 },
    night: { color: '#0b1220', alpha: 0.28 },
    rain: { color: '#1d2a33', alpha: 0.2 },
  },
  lights: [
    {
      id: 'floor-lamp-bedside',
      kind: 'POINT',
      x: 56,
      y: 170,
      radius: 80,
      color: { day: '#f2c14e', dusk: '#f2c14e', night: '#f2c14e', rain: '#f2c14e' },
      intensity: { day: 0, dusk: 0.5, night: 0.95, rain: 0.78 },
      flicker: { type: 'breath', periodMs: 3400, amplitude: 0.06, phase: 0 },
    },
    {
      id: 'rug-bounce',
      kind: 'POINT',
      x: 192,
      y: 220,
      radius: 96,
      color: { day: '#ffcf8a', dusk: '#ffcf8a', night: '#ffcf8a', rain: '#ffd8a0' },
      intensity: { day: 0.1, dusk: 0.14, night: 0.1, rain: 0.08 },
    },
  ],
  stringLights: {
    bulbs: [
      {
        index: 0,
        x: 16,
        y: 25,
        color: '#ffe6a3',
        radius: 22,
        intensity: { day: 0, dusk: 0.45, night: 0.85, rain: 0.6 },
        flicker: { type: 'twinkle', periodMs: 2400, amplitude: 0.22, phase: 0 },
      },
    ],
  },
} satisfies HomeLightingSpec

const manifest = {
  version: 1,
  scene: 'HOME',
  size: { width: 384, height: 256 },
  layerOrder: [{ name: 'SKY', z: 0 }],
  layers: [
    { id: 'sky', layer: 'SKY', z: 0, src: 'sky-day.png', x: 140, y: 40, width: 112, height: 88 },
  ],
  sky,
  lighting,
} as unknown as HomeLayersManifest

const curtainLayer = {
  id: 'curtains',
  layer: 'WINDOW_DRESSING',
  z: 45,
  src: 'curtains.png',
  x: 112,
  y: 26,
  width: 168,
  height: 128,
  animation: {
    type: 'SWAY',
    axis: 'bottom',
    amplitudePx: 2,
    periodMs: 5200,
    phase: 0,
    regions: {
      left: { x: 8, y: 4, width: 26, height: 124 },
      right: { x: 134, y: 4, width: 26, height: 124 },
      rod: { x: 0, y: 0, width: 168, height: 12 },
    },
  },
} satisfies HomeLayerDef

const stringLayer = {
  id: 'string-lights',
  layer: 'STRING_LIGHTS',
  z: 46,
  src: 'string-lights.png',
  x: 12,
  y: 16,
  width: 300,
  height: 36,
  opacityByMode: { day: 0.55, dusk: 0.85, night: 1, rain: 1 },
} satisfies HomeLayerDef

describe('homeLayers 天空选图', () => {
  it('phase 映射到 4 档视觉模式', () => {
    expect(modeForPhase('DAY')).toBe('day')
    expect(modeForPhase('DUSK')).toBe('dusk')
    expect(modeForPhase('NIGHT')).toBe('night')
  })

  it('晴天下 DAY/DAWN→day、DUSK→dusk、NIGHT→night', () => {
    expect(resolveSkyAsset(sky, 'DAY', 'CLEAR')).toBe('sky-day.png')
    // DAWN 不是 DayPhase，但契约要求复用 day 天空，这里直接验证规则数据
    expect(resolveSkyAsset(sky, 'DAY', 'CLOUDY')).toBe('sky-day.png')
    expect(resolveSkyAsset(sky, 'DUSK', 'CLEAR')).toBe('sky-dusk.png')
    expect(resolveSkyAsset(sky, 'NIGHT', 'CLEAR')).toBe('sky-night.png')
  })

  it('雨/雪优先压过 phase', () => {
    expect(resolveSkyAsset(sky, 'DAY', 'RAIN')).toBe('sky-rain.png')
    expect(resolveSkyAsset(sky, 'NIGHT', 'SNOW')).toBe('sky-rain.png')
  })

  it('未命中任何规则时用 fallback', () => {
    expect(resolveSkyAsset(sky, 'DAY', 'METEOR')).toBe('sky-night.png')
  })

  it('真实 layers.json 的天空规则与契约一致', () => {
    const real = rawLayers as unknown as HomeLayersManifest
    expect(skyAssetForPhase(real, 'DAY')).toBe('sky-day.png')
    expect(skyAssetForPhase(real, 'DUSK')).toBe('sky-dusk.png')
    expect(skyAssetForPhase(real, 'NIGHT')).toBe('sky-night.png')
    expect(real.sky.resolve.map((rule) => rule.priority)).toEqual([100, 50, 40, 10])
  })
})

describe('homeLayers 罩色', () => {
  it('ambient / vignette 按 mode 取值', () => {
    expect(ambientStyle(lighting, 'night')).toEqual({ color: '#1a2440', alpha: 0.46 })
    expect(vignetteStyle(lighting, 'dusk')).toEqual({ color: '#2a1c26', alpha: 0.14 })
    expect(ambientStyle(lighting, 'day').alpha).toBe(0.08)
  })

  it('真实 layers.json 的夜间罩色与契约 §5.2 一致', () => {
    const real = rawLayers as unknown as HomeLayersManifest
    expect(ambientStyle(real.lighting, 'night')).toEqual({ color: '#1a2440', alpha: 0.46 })
    expect(vignetteStyle(real.lighting, 'night')).toEqual({ color: '#0b1220', alpha: 0.28 })
  })
})

describe('homeLayers 灯光强度', () => {
  const lamp = lighting.lights[0]!

  it('无闪烁时等于基准强度', () => {
    const rug = lighting.lights[1]!
    expect(lightIntensityAt(rug, 'night', 0)).toBeCloseTo(0.1, 6)
    expect(lightIntensityAt(rug, 'day', 1234)).toBeCloseTo(0.1, 6)
  })

  it('breath 按 1 + amplitude*sin 呼吸', () => {
    // t = period/4 时 sin=1
    expect(lightIntensityAt(lamp, 'night', 3400 / 4)).toBeCloseTo(0.95 * 1.06, 6)
    // t = 3/4 period 时 sin=-1
    expect(lightIntensityAt(lamp, 'night', (3400 * 3) / 4)).toBeCloseTo(0.95 * 0.94, 6)
    // 白天关灯
    expect(lightIntensityAt(lamp, 'day', 0)).toBe(0)
  })

  it('闪烁系数公式与契约 §5.3 一致', () => {
    const flicker = { type: 'flicker', periodMs: 1900, amplitude: 0.12, phase: 0.5 }
    expect(flickerFactorAt(null, 900)).toBe(1)
    expect(flickerFactorAt(flicker, 0)).toBeCloseTo(1 + 0.12 * Math.sin(Math.PI), 6)
    expect(flickerFactorAt(flicker, 1900 / 4)).toBeCloseTo(
      1 + 0.12 * Math.sin(2 * Math.PI * 0.75),
      6,
    )
  })

  it('串灯逐颗错开 37ms 相位', () => {
    const bulb = lighting.stringLights.bulbs[0]!
    // index=0：t=2400/4 时 sin=1
    expect(bulbIntensityAt(bulb, 'night', 600)).toBeCloseTo(0.85 * 1.22, 6)
    // 白天不亮
    expect(bulbIntensityAt(bulb, 'day', 600)).toBe(0)
  })

  it('真实 layers.json 的落地灯分档：白天 0 / 夜里最亮', () => {
    const real = rawLayers as unknown as HomeLayersManifest
    const bedside = real.lighting.lights.find((light) => light.id === 'floor-lamp-bedside')!
    const desk = real.lighting.lights.find((light) => light.id === 'floor-lamp-desk')!
    // M3 收尾：两盏落地灯的夜间强度从 0.95/1.0 降到 0.5/0.58，避免宠物站灯下被加色光洗成纯白
    expect(bedside.intensity.day).toBe(0)
    expect(bedside.intensity.night).toBe(0.5)
    expect(desk.intensity.night).toBe(0.58)
    for (const lamp of [bedside, desk]) {
      for (const timeMs of [0, 850, 1550, 2550, 3600]) {
        expect(lightIntensityAt(lamp, 'night', timeMs)).toBe(lamp.intensity.night)
      }
    }
    expect(real.lighting.lights.find((light) => light.id === 'window-spill')!.kind).toBe('AREA')
    expect(real.lighting.stringLights.bulbs).toHaveLength(12)
  })
})

describe('homeLayers 窗帘 / 串灯图层', () => {
  it('SWAY 在 1/4 周期达到 +amplitude，3/4 达到 -amplitude', () => {
    const animation = curtainLayer.animation!
    expect(curtainSwayPx(animation, 0)).toBeCloseTo(0, 6)
    expect(curtainSwayPx(animation, 5200 / 4)).toBeCloseTo(2, 6)
    expect(curtainSwayPx(animation, (5200 * 3) / 4)).toBeCloseTo(-2, 6)
    expect(curtainSwayPx(null, 900)).toBe(0)
    expect(curtainSwayPx({ type: 'TWINKLE' }, 900)).toBe(0)
  })

  it('窗帘参数与真实 layers.json 一致（bottom 轴 ±2px / 5200ms）', () => {
    const real = rawLayers as unknown as HomeLayersManifest
    const def = layerById(real, 'curtains')!
    expect(def.animation).toMatchObject({
      type: 'SWAY',
      axis: 'bottom',
      amplitudePx: 2,
      periodMs: 5200,
    })
    expect(def.animation?.regions?.left).toEqual({ x: 8, y: 4, width: 26, height: 124 })
    expect(def.animation?.regions?.rod).toEqual({ x: 0, y: 0, width: 168, height: 12 })
  })

  it('串灯整体不透明度按 mode 取 opacityByMode', () => {
    expect(stringLightsOpacity(stringLayer, 'day')).toBe(0.55)
    expect(stringLightsOpacity(stringLayer, 'night')).toBe(1)
    expect(stringLightsOpacity(undefined, 'night')).toBe(1)
    expect(
      stringLightsOpacity({ ...stringLayer, opacityByMode: undefined, opacity: 0.4 }, 'day'),
    ).toBe(0.4)
  })
})

describe('homeLayers 光照几何纯函数', () => {
  it('径向衰减：中心 1、边缘 0、半程 0.5^1.8', () => {
    expect(lightFalloff(0)).toBe(1)
    expect(lightFalloff(1)).toBe(0)
    expect(lightFalloff(0.5)).toBeCloseTo(Math.pow(0.5, 1.8), 6)
    expect(lightFalloff(-1)).toBe(1)
    expect(lightFalloff(2)).toBe(0)
  })

  it('光带垂直衰减与边缘羽化端点正确', () => {
    expect(shaftVerticalFade(0)).toBe(1)
    expect(shaftVerticalFade(1)).toBe(0)
    expect(shaftVerticalFade(0.5)).toBeCloseTo(Math.pow(0.5, 1.4), 6)
    expect(shaftFeather(0)).toBe(0)
    expect(shaftFeather(16)).toBe(1)
    expect(shaftFeather(32)).toBe(1)
    expect(shaftFeather(4)).toBeCloseTo(Math.pow(0.25, 0.7), 6)
  })

  it('颜色解析支持 #rgb / #rrggbb / 非法回退', () => {
    expect(hexToInt('#ffe3b8')).toBe(0xffe3b8)
    expect(hexToInt('ffe3b8')).toBe(0xffe3b8)
    expect(hexToInt('#abc')).toBe(0xaabbcc)
    expect(hexToInt('nope')).toBe(0xffffff)
    expect(hexToInt(undefined, 0x123456)).toBe(0x123456)
  })

  it('图层贴合虚拟画布：HOME 24×16 为 1:1', () => {
    expect(fitLayerScale({ width: 384, height: 256 }, { width: 384, height: 256 })).toEqual({
      scale: 1,
      offsetX: 0,
      offsetY: 0,
    })
    expect(fitLayerScale({ width: 384, height: 256 }, { width: 768, height: 512 })).toEqual({
      scale: 2,
      offsetX: 0,
      offsetY: 0,
    })
    const shrunk = fitLayerScale({ width: 384, height: 256 }, { width: 320, height: 224 })
    expect(shrunk.scale).toBeCloseTo(320 / 384, 6)
    expect(shrunk.offsetX).toBeCloseTo(0, 6)
    expect(shrunk.offsetY).toBeCloseTo(5.3333, 3)
  })
})

describe('homeLayers manifest 校验', () => {
  it('接受真实 layers.json', () => {
    expect(isHomeLayersManifest(rawLayers)).toBe(true)
  })

  it('拒绝缺字段/缺图层/缺光照的结构', () => {
    expect(isHomeLayersManifest(null)).toBe(false)
    expect(isHomeLayersManifest({})).toBe(false)
    expect(isHomeLayersManifest({ ...manifest, layers: [] })).toBe(false)
    expect(isHomeLayersManifest({ ...manifest, size: { width: 0, height: 0 } })).toBe(false)
    const noLighting = { ...manifest, lighting: { ambient: {}, vignette: {} } }
    expect(isHomeLayersManifest(noLighting)).toBe(false)
    const brokenLayer = { ...manifest, layers: [{ id: 'sky', layer: 'SKY', src: 'sky-day.png' }] }
    expect(isHomeLayersManifest(brokenLayer)).toBe(false)
  })
})

describe('homeLayers 天气与 phase 映射（M1c environment）', () => {
  it('RAIN/SNOW 用 rain 档，其余按 phase 归一', () => {
    expect(modeForPhase('DAY', 'RAIN')).toBe('rain')
    expect(modeForPhase('DUSK', 'SNOW')).toBe('rain')
    expect(modeForPhase('NIGHT', 'RAIN')).toBe('rain')
    expect(modeForPhase('DAWN', 'CLEAR')).toBe('day')
    expect(modeForPhase('DAY', 'CLOUDY')).toBe('day')
    expect(modeForPhase('NIGHT', 'FOG')).toBe('night')
    // 不传 weather 的旧调用保持晴天行为
    expect(modeForPhase('DUSK')).toBe('dusk')
  })

  it('phase / weather 运行时校验与缺省归一', () => {
    expect(isHomePhase('DAWN')).toBe(true)
    expect(isHomePhase('DAY')).toBe(true)
    expect(isHomePhase('nope')).toBe(false)
    expect(isHomePhase(null)).toBe(false)
    expect(isHomeWeather('RAIN')).toBe(true)
    expect(isHomeWeather('METEOR')).toBe(true)
    expect(isHomeWeather('SUNNY')).toBe(false)
    expect(isHomeWeather(undefined)).toBe(false)
    expect(normalizeHomeWeather('RAIN')).toBe('RAIN')
    expect(normalizeHomeWeather('SUNNY')).toBe('CLEAR')
    expect(normalizeHomeWeather(undefined)).toBe('CLEAR')
  })

  it('真实 layers.json：天气优先选 sky-rain，DAWN/NIGHT/DUSK 选图正确', () => {
    const real = rawLayers as unknown as HomeLayersManifest
    expect(skyAssetForPhase(real, 'DAY', 'RAIN')).toBe('sky-rain.png')
    expect(skyAssetForPhase(real, 'NIGHT', 'SNOW')).toBe('sky-rain.png')
    expect(skyAssetForPhase(real, 'DUSK', 'RAIN')).toBe('sky-rain.png')
    expect(skyAssetForPhase(real, 'DAWN', 'CLEAR')).toBe('sky-day.png')
    expect(skyAssetForPhase(real, 'DAY', 'CLOUDY')).toBe('sky-day.png')
    expect(skyAssetForPhase(real, 'DUSK', 'CLEAR')).toBe('sky-dusk.png')
    expect(skyAssetForPhase(real, 'NIGHT', 'CLEAR')).toBe('sky-night.png')
    expect(skyAssetForPhase(real, 'NIGHT', 'METEOR')).toBe('sky-night.png')
    // 非法天气值：规则不命中，回退 fallback
    expect(skyAssetForPhase(real, 'DAY', 'SUNNY' as never)).toBe('sky-night.png')
  })
})

describe('homeLayers 相机契约（M1c）', () => {
  it('真实 layers.json 的 camera 与兜底常量一致', () => {
    const real = rawLayers as unknown as HomeLayersManifest
    expect(real.camera).toMatchObject({
      viewport: { width: 320, height: 224 },
      default: { x: 32, y: 16 },
      bounds: { minX: 0, minY: 0, maxX: 64, maxY: 32 },
      scales: [2, 3, 4],
      defaultScale: 3,
    })
    expect(real.camera).toMatchObject(HOME_CAMERA_FALLBACK)
  })
})
