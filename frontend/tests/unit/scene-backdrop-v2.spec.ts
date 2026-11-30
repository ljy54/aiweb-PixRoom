import { describe, expect, it } from 'vitest'
import {
  birdAnimationSpec,
  effectiveParallaxFactor,
  expandAssetPattern,
  parseSceneLayersManifest,
  parallaxLayerSpecs,
  particleMaskFor,
  sceneAssetDir,
  sceneLayersUrl,
  waterFrameAt,
  waterGlintAlphaAt,
} from '@/scene/renderer-pixi/homeLayers'
import type { HomeLayersManifest } from '@/scene/renderer-pixi/homeLayers'
import rawHomeLayers from '../../public/scene/home/layers.json'

const homeManifest = rawHomeLayers as unknown as HomeLayersManifest

/** v2 户外最小 manifest（模拟 task-21 产出的 GARDEN 契约；故意省略 sky/lighting）。 */
const gardenV2 = {
  version: 2,
  scene: 'GARDEN',
  size: { width: 384, height: 256 },
  effectsMask: 'screen',
  camera: {
    viewport: { width: 320, height: 224 },
    default: { x: 32, y: 16 },
    bounds: { minX: 0, minY: 0, maxX: 64, maxY: 32 },
    scales: [2, 3, 4],
    defaultScale: 3,
  },
  parallax: {
    reference: 'camera',
    layers: [{ id: 'treeline', factorX: 0.35, factorY: 0.2 }],
    stillFactor: 0,
  },
  water: {
    frames: 3,
    periodMs: 1400,
    glint: { periodMs: 2600, amplitude: 0.25, phase: 0.2 },
  },
  unknownTopLevel: { ignored: true },
  layers: [
    {
      id: 'treeline',
      layer: 'PARALLAX_FAR',
      z: -5,
      src: 'treeline.png',
      x: 0,
      y: 0,
      width: 384,
      height: 120,
      animation: { type: 'PARALLAX', factorX: 0.35, factorY: 0.2, unknownField: 1 },
    },
    {
      id: 'pond',
      layer: 'WATER',
      z: 18,
      src: 'pond.png',
      x: 24,
      y: 120,
      width: 120,
      height: 64,
      animation: { type: 'WATER', frames: 3, periodMs: 1400, assetPattern: 'water-{n}.png' },
    },
    {
      id: 'glint',
      layer: 'WATER_GLINT',
      z: 22,
      src: 'glint.png',
      x: 24,
      y: 120,
      width: 120,
      height: 64,
      animation: { type: 'WATER_GLINT' },
    },
    {
      id: 'clouds',
      layer: 'PARALLAX_NEAR',
      z: 5,
      src: 'clouds.png',
      x: 0,
      y: 0,
      width: 384,
      height: 96,
      animation: { type: 'DRIFT', speedPxPerSec: 6, spanPx: 384, axis: 'x' },
    },
    {
      id: 'gulls',
      layer: 'EFFECTS',
      z: 85,
      src: 'gull.png',
      x: 0,
      y: 0,
      width: 12,
      height: 8,
      animation: {
        type: 'BIRD',
        bounds: { x: 0, y: 20, width: 384, height: 120 },
        periodMs: 9000,
        count: 2,
        seed: 7,
        assetPattern: 'gull-{i}.png',
      },
    },
    {
      id: 'lantern',
      layer: 'STATIC_FURNITURE',
      z: 50,
      src: 'lantern.png',
      x: 100,
      y: 100,
      width: 16,
      height: 16,
      animation: { type: 'FLOAT', amplitudePx: 2, periodMs: 3200, phase: 0.1 },
    },
  ],
}

describe('parseSceneLayersManifest（v1/v2 兼容解析）', () => {
  it('解析 HOME v1 真实 layers.json：字段完整、effectsMask 推断为 window', () => {
    const parsed = parseSceneLayersManifest(homeManifest)
    expect(parsed).not.toBeNull()
    expect(parsed!.version).toBe(1)
    expect(parsed!.scene).toBe('HOME')
    expect(parsed!.layers.length).toBe(homeManifest.layers.length)
    expect(parsed!.lighting.stringLights.bulbs).toHaveLength(12)
    expect(parsed!.sky.resolve).toHaveLength(4)
    expect(parsed!.camera).toMatchObject({ viewport: { width: 320, height: 224 } })
    expect(particleMaskFor(parsed!)).toBe('window')
    // SWAY 区域动画保留
    const curtains = parsed!.layers.find((layer) => layer.id === 'curtains')!
    expect(curtains.animation?.type).toBe('SWAY')
    expect(curtains.animation?.regions?.left).toEqual({ x: 8, y: 4, width: 26, height: 124 })
  })

  it('解析 v2 户外 manifest：缺省 sky/lighting 补齐、未知字段忽略、动画字段保留', () => {
    const parsed = parseSceneLayersManifest(gardenV2)
    expect(parsed).not.toBeNull()
    const manifest = parsed!
    expect(manifest.version).toBe(2)
    expect(manifest.scene).toBe('GARDEN')
    expect(manifest.effectsMask).toBe('screen')
    expect(manifest.sky).toEqual({ assets: {}, resolve: [], fallback: '', byMode: {} })
    expect(manifest.lighting).toMatchObject({ ambient: {}, vignette: {}, lights: [] })
    expect(manifest.lighting.stringLights.bulbs).toEqual([])
    expect(manifest.camera?.defaultScale).toBe(3)
    expect(manifest.water).toMatchObject({ frames: 3, periodMs: 1400 })
    expect(manifest.parallax?.layers).toEqual([{ id: 'treeline', factorX: 0.35, factorY: 0.2 }])
    // 省略 layerOrder 时按图层出现顺序推导
    expect(manifest.layerOrder.map((entry) => entry.name)).toEqual([
      'PARALLAX_FAR',
      'WATER',
      'WATER_GLINT',
      'PARALLAX_NEAR',
      'EFFECTS',
      'STATIC_FURNITURE',
    ])
    const trendline = manifest.layers[0]!
    expect(trendline.animation).toMatchObject({ type: 'PARALLAX', factorX: 0.35, factorY: 0.2 })
    expect('unknownField' in (trendline.animation as Record<string, unknown>)).toBe(false)
    expect('unknownTopLevel' in (manifest as unknown as Record<string, unknown>)).toBe(false)
    expect(particleMaskFor(manifest)).toBe('screen')
  })

  it('非法结构返回 null（由加载器降级到旧程序化背景）', () => {
    expect(parseSceneLayersManifest(null)).toBeNull()
    expect(parseSceneLayersManifest({})).toBeNull()
    expect(parseSceneLayersManifest({ size: { width: 0, height: 0 }, layers: [] })).toBeNull()
    expect(parseSceneLayersManifest({ size: { width: 384, height: 256 }, layers: [] })).toBeNull()
    expect(
      parseSceneLayersManifest({
        size: { width: 384, height: 256 },
        layers: [{ id: 'x', layer: 'L' }],
      }),
    ).toBeNull()
  })

  it('v2 非法 effectsMask 被忽略，回退到 windowOpening 推断', () => {
    const parsed = parseSceneLayersManifest({
      size: { width: 64, height: 64 },
      effectsMask: 'weird',
      windowOpening: { x: 1, y: 2, width: 10, height: 10 },
      layers: [
        { id: 'bg', layer: 'BACKDROP', z: 0, src: 'bg.png', x: 0, y: 0, width: 64, height: 64 },
      ],
    })
    expect(parsed).not.toBeNull()
    expect(parsed!.effectsMask).toBeUndefined()
    expect(particleMaskFor(parsed!)).toBe('window')
  })
})

describe('场景路径与资产模板', () => {
  it('场景目录与 layers.json 路径', () => {
    expect(sceneAssetDir('HOME')).toBe('scene/home')
    expect(sceneAssetDir('GARDEN')).toBe('scene/garden')
    expect(sceneAssetDir('BEACH')).toBe('scene/beach')
    expect(sceneLayersUrl('BEACH')).toBe('scene/beach/layers.json')
    expect(sceneLayersUrl('garden')).toBe('scene/garden/layers.json')
  })

  it('expandAssetPattern：{n} 1-based / {i} 0-based / 无占位符返回空', () => {
    expect(expandAssetPattern('water-{n}.png', 3)).toEqual([
      'water-1.png',
      'water-2.png',
      'water-3.png',
    ])
    expect(expandAssetPattern('gull-{i}.png', 2)).toEqual(['gull-0.png', 'gull-1.png'])
    expect(expandAssetPattern('water.png', 3)).toEqual([])
    expect(expandAssetPattern('water-{n}.png', 0)).toEqual([])
    expect(expandAssetPattern(undefined, 3)).toEqual([])
    expect(expandAssetPattern('water-{n}.png', Number.NaN)).toEqual([])
  })
})

describe('v2 动画参数解析', () => {
  const manifest = parseSceneLayersManifest(gardenV2)!

  it('视差层：顶层 parallax.layers 与逐层 animation 合并，reduced-motion 走 stillFactor', () => {
    expect(parallaxLayerSpecs(manifest)).toEqual([
      { id: 'treeline', factorX: 0.35, factorY: 0.2 },
    ])
    expect(effectiveParallaxFactor(manifest, 'treeline')).toEqual({ factorX: 0.35, factorY: 0.2 })
    expect(effectiveParallaxFactor(manifest, 'treeline', true)).toEqual({ factorX: 0, factorY: 0 })
    expect(effectiveParallaxFactor(manifest, 'clouds')).toBeNull()
    expect(effectiveParallaxFactor(manifest, 'missing')).toBeNull()
  })

  it('水体：整数帧循环、周期边界回卷、reduced-motion 固定首帧、无水体 -1', () => {
    expect(waterFrameAt(manifest, 0)).toBe(0)
    expect(waterFrameAt(manifest, 1399)).toBe(0)
    expect(waterFrameAt(manifest, 1400)).toBe(1)
    expect(waterFrameAt(manifest, 2800)).toBe(2)
    expect(waterFrameAt(manifest, 4200)).toBe(0)
    expect(waterFrameAt(manifest, 1234, true)).toBe(0)
    expect(waterFrameAt(homeManifest, 1234)).toBe(-1)
  })

  it('水面高光：0..1、reduced-motion 为 0、无 glint 为 0', () => {
    expect(waterGlintAlphaAt(manifest, 1234)).toBeGreaterThanOrEqual(0)
    expect(waterGlintAlphaAt(manifest, 1234)).toBeLessThanOrEqual(1)
    expect(waterGlintAlphaAt(manifest, 1234)).toBe(waterGlintAlphaAt(manifest, 1234))
    expect(waterGlintAlphaAt(manifest, 1234, true)).toBe(0)
    expect(waterGlintAlphaAt(homeManifest, 1234)).toBe(0)
  })

  it('BIRD：数量/seed/周期/bounds 解析，缺省值兜底', () => {
    const gulls = manifest.layers.find((layer) => layer.id === 'gulls')!
    const spec = birdAnimationSpec(gulls.animation, { x: 0, y: 0, width: 384, height: 256 })
    expect(spec).toEqual({
      count: 2,
      seed: 7,
      periodMs: 9000,
      bounds: { x: 0, y: 20, width: 384, height: 120 },
    })
    expect(birdAnimationSpec(null, { x: 0, y: 0, width: 10, height: 10 })).toBeNull()
    const fallback = birdAnimationSpec(
      { type: 'BIRD' },
      { x: 0, y: 0, width: 384, height: 256 },
    )
    expect(fallback).toMatchObject({ count: 1, seed: 1, periodMs: 9000 })
  })
})
