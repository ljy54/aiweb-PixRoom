<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import type { CameraState } from '@/scene/core/camera'
import type { ScenePlacementView, SceneSnapshot } from '@/scene/core/types'
import { PixiSceneRenderer } from '@/scene/renderer-pixi/PixiSceneRenderer'
import type { PixiSceneStats } from '@/scene/renderer-pixi/PixiSceneRenderer'
import PixelSprite from '@/components/pixel/PixelSprite.vue'
import PetActor from '@/components/room/PetActor.vue'
import { readCamera, stageOverlay } from '@/scene/core/stageOverlay'

const props = defineProps<{ snapshot: SceneSnapshot; fullScene?: boolean }>()
/** 相机变化（HOME 视口相机启用后由渲染器推送，Vue 覆盖层据此同步 DOM 热点）。 */
const emit = defineEmits<{ 'camera-change': [camera: CameraState] }>()

const canvas = ref<HTMLCanvasElement | null>(null)
const surface=ref<HTMLElement|null>(null)
const fallback=ref(false)
const staticCamera=ref(readCamera(props.snapshot.code)??{x:32,y:16,zoom:3})
const fallbackViewport = { width: 320, height: 224 }
const staticOverlay = computed(() => stageOverlay(staticCamera.value, fallbackViewport, props.snapshot.virtual, !props.fullScene))
const renderSize = ref(props.snapshot.virtual)
const stageStyle = computed(() => {
  const { width, height } = stageSize()
  return { aspectRatio: `${width} / ${height}` }
})
function enableFallback() {
  fallback.value = true
  emit('camera-change', staticCamera.value)
}

function staticPlacementStyle(p: ScenePlacementView) {
  const rotated = p.rotation === 90 || p.rotation === 270
  const width = rotated ? p.pixel.height : p.pixel.width
  const height = rotated ? p.pixel.width : p.pixel.height
  const overlay = staticOverlay.value
  return {
    position: 'absolute' as const,
    width: overlay.width(width) + '%',
    height: overlay.height(height) + '%',
    left: overlay.x((p.x + p.w / 2) * 16 - width / 2) + '%',
    top: overlay.y((p.y + p.h) * 16 - height) + '%',
  }
}
let renderer: PixiSceneRenderer | null = null
let disposed = false

/** 相机/场景尺寸变化后同步舞台比例并通知 DOM 覆盖层。 */
function syncStage(): void {
  const instance = renderer
  if (!instance) return
  renderSize.value = instance.stageSize()
  emit('camera-change', instance.cameraState)
}

onMounted(async () => {
  if(new URLSearchParams(location.search).get('renderer')==='static'){enableFallback();return}
  const element = canvas.value
  if (!element) return
  const instance = new PixiSceneRenderer()
  renderer = instance
  try {
    await instance.init(element, props.snapshot.virtual)
  } catch {
    instance.destroy()
    renderer = null
    enableFallback()
    return
  }
  if (disposed) {
    instance.destroy()
    return
  }
  instance.setCameraListener(syncStage)
  instance.apply(props.snapshot, props.fullScene)
  syncStage()
})

watch(
  () => [props.snapshot, props.fullScene] as const,
  ([snapshot, fullScene]) => {
    renderer?.apply(snapshot, fullScene)
    syncStage()
  },
  { deep: true },
)

onBeforeUnmount(() => {
  disposed = true
  renderer?.setCameraListener(null)
  renderer?.destroy()
  renderer = null
})

/** 截取当前舞台（相机视口）为 PNG Blob；渲染器未就绪时返回 null。 */
async function capture(): Promise<Blob | null> {
  if (fallback.value) {
    const scene = surface.value?.querySelector<HTMLElement>('.scene-surface__static')
    if (!scene) return null
    const { toBlob } = await import('html-to-image')
    return toBlob(scene, {
      pixelRatio: 2,
      style: { position: 'relative', width: scene.clientWidth + 'px', height: scene.clientHeight + 'px' },
      filter: node => !(node instanceof Element && node.matches('[role=status],.pet-actor__name')),
    })
  }
  return (await renderer?.capture()) ?? null
}

/** dev/e2e 用：观察布局重建次数、天空/光照档与当前相机。 */
function stats(): PixiSceneStats | null {
  return renderer?.stats ?? null
}

/** 当前相机（未启用时为默认值）。 */
function camera(): CameraState | null {
  return renderer?.cameraState ?? null
}

/** 拖拽平移（屏幕像素），返回钳制后的相机。 */
function panCamera(dxPx: number, dyPx: number): CameraState | null {
  return renderer?.panCameraBy(dxPx, dyPx) ?? null
}

/** 缩放一档（2/3/4），锚点为屏幕坐标；返回缩放后的相机。 */
function zoomCamera(delta: number, anchorX?: number, anchorY?: number): CameraState | null {
  return renderer?.zoomCamera(delta, anchorX, anchorY) ?? null
}

/** 舞台显示尺寸（视口，不含 zoom）。 */
function stageSize(): { width: number; height: number } {
  if (props.fullScene) return props.snapshot.virtual
  return fallback.value ? fallbackViewport : renderSize.value
}

function playPartAnim(key:string,part:string,clip:string,opts?:{durationMs?:number}) {return renderer?.playPartAnim(key,part,clip,opts)??false}

function playSceneAnim(clip:string,x:number,y:number){renderer?.playSceneAnim(clip,x,y)}
function resetCamera(){if(renderer){renderer.resetCamera();syncStage()}else{staticCamera.value={x:32,y:16,zoom:3};emit('camera-change',staticCamera.value)}}
function panKey(event:KeyboardEvent){if(!event.altKey)return;const moves:Record<string,[number,number]>={ArrowLeft:[16,0],ArrowRight:[-16,0],ArrowUp:[0,16],ArrowDown:[0,-16]};const delta=moves[event.key];if(delta){event.preventDefault();panCamera(delta[0]*3,delta[1]*3)}}

defineExpose({ playSceneAnim, playPartAnim, capture, stats, camera, panCamera, zoomCamera, stageSize })
</script>

<template>
  <div ref="surface" class="scene-surface" :data-scene-renderer="fallback?'static':'pixi'" :style="stageStyle" :aria-label="snapshot.code+' 场景；Alt 加方向键平移相机'" @keydown="panKey">
    <canvas v-show="!fallback" ref="canvas" class="scene-surface__canvas" aria-hidden="true" />
    <div v-if="fallback" class="scene-surface__static" aria-label="静态节能画面">
      <img :src="`/scene/${snapshot.code.toLowerCase()}/static-${snapshot.environment?.weather==='RAIN'?'rain':snapshot.dayPhase==='NIGHT'?'night':snapshot.dayPhase==='DUSK'?'dusk':'day'}.png`" alt="" :style="{width:staticOverlay.width(snapshot.virtual.width)+'%',height:staticOverlay.height(snapshot.virtual.height)+'%',left:staticOverlay.x(0)+'%',top:staticOverlay.y(0)+'%'}" />
      <PixelSprite v-for="p in snapshot.placements" :key="p.key" :pixel="p.pixel" :rotation="p.rotation" :natural="false" :style="staticPlacementStyle(p)" />
      <PetActor v-if="snapshot.pet" :form="snapshot.pet.form" :state="snapshot.pet.state" :facing="snapshot.pet.facing" :clip="snapshot.pet.clip" small :style="{position:'absolute',width:staticOverlay.width(32)+'%',left:staticOverlay.x((snapshot.pet.x+.5)*16-16)+'%',bottom:100-staticOverlay.y((snapshot.pet.y+1)*16)+'%'}" />
    </div>
    <slot />
    <div v-if="!fallback && !fullScene" class="scene-surface__controls"><button type="button" aria-label="缩小相机" @click.stop="zoomCamera(-1)">−</button><button type="button" aria-label="放大相机" @click.stop="zoomCamera(1)">＋</button><button type="button" @click.stop="resetCamera">重置相机</button></div>
  </div>
</template>

<style scoped>
.scene-surface {
  position: relative;
  width: 100%;
  overflow: hidden;
}

.scene-surface__canvas {
  display: block;
  width: 100%;
  height: 100%;
  image-rendering: pixelated;
}
.scene-surface__static{position:absolute;inset:0;overflow:hidden;background:#29394b;pointer-events:none}.scene-surface__static>img{position:absolute;max-width:none;image-rendering:pixelated}.scene-surface__controls{position:absolute;right:8px;bottom:8px;z-index:530;display:flex;gap:3px}.scene-surface__controls button{padding:5px 8px;background:#10131aee;border:1px solid #a0c1e8;color:#f8f5ee;font-size:12px;cursor:pointer}.scene-surface__controls button:focus-visible{outline:2px solid #a9d8d2;outline-offset:2px}
</style>
