<script setup lang="ts">
import { stageOverlay, keyboardCell } from '@/scene/core/stageOverlay'
import { InteractionBus } from '@/scene/core/interactionBus'
import type { InteractionTarget } from '@/scene/core/interaction'
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import type { CSSProperties } from 'vue'
import type { CameraState } from '@/scene/core/camera'
import type { DayPhase } from '@/lib/dayPhase'
import type { PetPose } from '@/lib/petPose'
import type { Cell, WorldEnvironment, WorldProposal, WorldScene } from '@/types/world'
import PetBubble from '@/components/room/PetBubble.vue'
import SceneSurface from '@/scene/SceneSurface.vue'
import WorldAsset from '@/features/world/WorldAsset.vue'
import { spotLabelPriority, useSpotLabelFit } from '@/features/world/lib/spotLabelFit'
import type { PixiSceneStats } from '@/scene/renderer-pixi/PixiSceneRenderer'
import { HOME_CAMERA_FALLBACK, cameraViewportFor } from '@/scene/renderer-pixi/homeLayers'
import { VPX_PER_CELL } from '@/scene/manifests/home'
import { buildGardenSnapshot } from '@/scene/manifests/garden'
import { buildBeachSnapshot } from '@/scene/manifests/beach'
import type { OutdoorStageInput } from '@/scene/manifests/garden'

/** 户外 pixi 舞台：canvas 画场景/宠物，DOM overlay 画摆件/热点/门户/预览/名字气泡。 */
const props = withDefaults(
  defineProps<{
    scene: WorldScene
    pose: PetPose | null
    petName: string
    petMood: number
    phase: DayPhase
    preview?: WorldProposal | null
    choosing?: boolean
    selectedId?: string | null
    camera?: boolean
    /** 服务端环境/天气（M2）；缺失时渲染器按 phase + 晴天回退。 */
    environment?: WorldEnvironment | null
    stargazingEnabled?: boolean
  }>(),
  {
    preview: null,
    choosing: false,
    selectedId: null,
    camera: false,
    environment: null,
  },
)
const emit = defineEmits<{
  cell: [Cell]
  placement: [string]
  activity: [string]
  portal: [string]
}>()

interface CaptureWindow extends Window {
  __pixroomSceneCapture?: () => Promise<Blob | null>
  __pixroomSceneStats?: () => PixiSceneStats | null
}

/** 空白拖拽超过该屏幕像素才算平移相机；未超过仍视作点地。 */
const PAN_THRESHOLD_PX = 6
/** 双指距离每变化该像素触发一档缩放。 */
const PINCH_STEP_PX = 40

const stage = ref<HTMLDivElement | null>(null)
const sceneRef = ref<InstanceType<typeof SceneSurface> | null>(null)
/** 热点标签：字号 12px 后同一片区域会互相压住，交给避让布局挑方位/隐藏（见 useSpotLabelFit）。 */
const spotLabelEls = ref<(HTMLElement | null)[] | null>(null)
const { placements: spotLabelPlacements, refresh: refreshSpotLabels } = useSpotLabelFit(stage, spotLabelEls, {
  priority: (index) => spotLabelPriority(props.scene.hotspots[index]?.type),
})
/** 相机（与 HOME 同一套 CameraState 语义；task-22 渲染器多场景化后自动启用）。 */
const cameraState = ref<CameraState>({
  x: HOME_CAMERA_FALLBACK.default.x,
  y: HOME_CAMERA_FALLBACK.default.y,
  zoom: HOME_CAMERA_FALLBACK.defaultScale,
})
/** 舞台显示尺寸：相机启用时为视口（320×224），否则为整场景（384×256）。 */
const stageSize = ref({ width: 384, height: 256 })
const cameraEnabled = ref(false)

const placements = computed(() => props.scene.placements.filter((item) => item.active))
const starDisabled = computed(() => props.stargazingEnabled === false)
const hasStargazingSpot = computed(() => props.scene.hotspots.some((spot) => spot.type === 'STARGAZE'))
// 场景/相机/白天提示变化后重新排布热点标签（尺寸或可用空间变了）
watch(
  [() => props.scene.code, cameraState, starDisabled],
  () => {
    void nextTick(refreshSpotLabels)
  },
  { deep: true },
)
const snapshot = computed(() => {
  const input: OutdoorStageInput = {
    scene: props.scene,
    petPose: props.pose ? {...props.pose,clip:feedback.value?.kind==='pet'?'wave':props.pose.clip} : null,
    dayPhase: props.phase,
    environment: props.environment,
  }
  return props.scene.code === 'GARDEN' ? buildGardenSnapshot(input) : buildBeachSnapshot(input)
})
const cameraViewport = computed(() =>
  cameraViewportFor({
    width: snapshot.value.grid.width * VPX_PER_CELL,
    height: snapshot.value.grid.height * VPX_PER_CELL,
  }),
)
const stageAspect = computed(() => `${stageSize.value.width} / ${stageSize.value.height}`)
const caption = computed(() => (props.scene.code === 'GARDEN' ? 'THE LITTLE GARDEN' : 'A QUIET SHORE'))

/** 场景像素 -> 舞台百分比（相机启用时按视口换算，否则整场景）。 */
const overlay=computed(()=>stageOverlay(cameraState.value,stageSize.value,snapshot.value.virtual,cameraEnabled.value))
function worldPercentX(px:number){return overlay.value.x(px)}
function worldPercentY(px:number){return overlay.value.y(px)}
function worldSizePercentX(px:number){return overlay.value.width(px)}
function worldSizePercentY(px:number){return overlay.value.height(px)}

function footprintStyle(item: { x: number; y: number; width: number; height: number }): CSSProperties {
  return {
    left: worldPercentX(item.x * VPX_PER_CELL) + '%',
    top: worldPercentY(item.y * VPX_PER_CELL) + '%',
    width: worldSizePercentX(item.width * VPX_PER_CELL) + '%',
    height: worldSizePercentY(item.height * VPX_PER_CELL) + '%',
  }
}
function pointStyle(item: Cell): CSSProperties {
  return {
    left: worldPercentX((item.x + 0.5) * VPX_PER_CELL) + '%',
    top: worldPercentY((item.y + 0.5) * VPX_PER_CELL) + '%',
  }
}
const gridStyle = computed<CSSProperties>(() => {
  const worldWidth = snapshot.value.grid.width * VPX_PER_CELL
  const worldHeight = snapshot.value.grid.height * VPX_PER_CELL
  const spanX = worldWidth - stageSize.value.width
  const spanY = worldHeight - stageSize.value.height
  return {
    backgroundSize: `${worldSizePercentX(worldWidth)}% ${worldSizePercentY(worldHeight)}%`,
    backgroundPosition: `${spanX > 0 ? (cameraState.value.x / spanX) * 100 : 0}% ${
      spanY > 0 ? (cameraState.value.y / spanY) * 100 : 0
    }%`,
  }
})

/** 宠物 DOM overlay：名字贴脚底、气泡浮在两格高精灵上方（本体在 canvas）。 */
const petAnchor = computed(() => {
  const pose = props.pose
  if (!pose) return null
  return {
    left: worldPercentX((pose.x + 0.5) * VPX_PER_CELL),
    top: worldPercentY((pose.y + 1) * VPX_PER_CELL),
  }
})
const petNameStyle = computed<CSSProperties | undefined>(() => {
  const anchor = petAnchor.value
  return anchor ? { left: anchor.left + '%', top: anchor.top + '%' } : undefined
})
const bubbleStyle = computed<CSSProperties | undefined>(() => {
  const anchor = petAnchor.value
  if (!anchor) return undefined
  return {
    left: anchor.left + '%',
    bottom: (100 - anchor.top) + worldSizePercentY((props.pose?.form==='HUMANOID'?48:32)) + '%',
    zIndex: 511,
    pointerEvents: 'none',
  }
})

const feedback=ref<InteractionTarget|null>(null)
let feedbackTimer:ReturnType<typeof setTimeout>|undefined
const bus=new InteractionBus(event=>{
 const water=event.target.kind==='water'||event.target.type==='TOUCH_WATER'
 const swing=event.target.key==='swing'||event.target.type==='SIT_SWING'
 if(water)sceneRef.value?.playSceneAnim('water',12.5*16,5.8*16)
 if(swing)sceneRef.value?.playSceneAnim('swing',19.5*16,9.5*16)
 feedback.value=event.target
 clearTimeout(feedbackTimer)
 feedbackTimer=setTimeout(()=>{feedback.value=null},1500)
 // Immediate visual feedback is independent of the formal server activity.
 if(event.resolved)emit('activity',event.resolved.spec.type)
})
const interactionTargets=computed<InteractionTarget[]>(()=>[
 ...props.scene.hotspots.map((spot,index)=>({key:'spot-'+index,x:spot.x,y:spot.y,width:1,height:1,kind:'body' as const,type:spot.type,interaction:spot.interaction})),
 ...(props.scene.code==='BEACH'?[{key:'water',x:0,y:0,width:24,height:6,kind:'water' as const}]:[]),
 ...(props.scene.code==='GARDEN'?[{key:'swing',x:18,y:8,width:3,height:2,kind:'part' as const,movable:true,partKey:'seat'}]:[]),
 ...(props.pose?[{key:'pet',x:props.pose.x,y:props.pose.y-1,width:1,height:2,kind:'pet' as const}]:[]),
])
function perform(target:InteractionTarget,source:'dom'|'canvas'='dom'){
 if(target.type==='STARGAZE'&&props.stargazingEnabled===false)return
 bus.dispatch(target,source,performance.now(),window.matchMedia('(prefers-reduced-motion: reduce)').matches)
}
onBeforeUnmount(()=>{clearTimeout(feedbackTimer);bus.clear()})

// ---------------------------------------------------------------- 相机手势

interface PanState {
  pointerId: number
  startX: number
  startY: number
  lastX: number
  lastY: number
  moved: boolean
}

let pan: PanState | null = null
/** 拖拽平移/双指缩放后的 click 不应再触发点地。 */
let suppressClick = false
const activePointers = new Map<number, { x: number; y: number }>()
let pinchDistance = 0

/** 相机手势只在渲染器支持户外相机、且非相机/选择模式下启用。 */
function canDragCamera(): boolean {
  return cameraEnabled.value && !props.camera && !props.choosing
}

function pointerPair(): [{ x: number; y: number }, { x: number; y: number }] | null {
  const values = [...activePointers.values()]
  if (values.length < 2) return null
  return [values[0]!, values[1]!]
}
function pointerDistance(): number {
  const pair = pointerPair()
  if (!pair) return 0
  return Math.hypot(pair[0].x - pair[1].x, pair[0].y - pair[1].y)
}
function markClickSuppressed(): void {
  suppressClick = true
  window.setTimeout(() => {
    suppressClick = false
  }, 0)
}

function onStagePointerDown(event: PointerEvent) {
  if (!canDragCamera() || event.button !== 0) return
  const target = event.target as HTMLElement | null
  if (target?.closest('button')) return
  activePointers.set(event.pointerId, { x: event.clientX, y: event.clientY })
  ;(event.currentTarget as HTMLElement).setPointerCapture(event.pointerId)
  if (activePointers.size >= 2) {
    pinchDistance = pointerDistance()
    pan = null
    return
  }
  pan = {
    pointerId: event.pointerId,
    startX: event.clientX,
    startY: event.clientY,
    lastX: event.clientX,
    lastY: event.clientY,
    moved: false,
  }
}
function onStagePointerMove(event: PointerEvent) {
  const pointer = activePointers.get(event.pointerId)
  if (!pointer) return
  pointer.x = event.clientX
  pointer.y = event.clientY
  if (activePointers.size >= 2) {
    const distance = pointerDistance()
    if (pinchDistance <= 0) {
      pinchDistance = distance
      return
    }
    if (Math.abs(distance - pinchDistance) < PINCH_STEP_PX) return
    const pair = pointerPair()
    const rect = stage.value?.getBoundingClientRect()
    if (pair && rect) {
      const next = sceneRef.value?.zoomCamera(
        distance > pinchDistance ? 1 : -1,
        (pair[0].x + pair[1].x) / 2 - rect.left,
        (pair[0].y + pair[1].y) / 2 - rect.top,
      )
      if (next) cameraState.value = next
    }
    pinchDistance = distance
    markClickSuppressed()
    return
  }
  const state = pan
  if (!state || state.pointerId !== event.pointerId) return
  if (!state.moved) {
    const distance = Math.hypot(event.clientX - state.startX, event.clientY - state.startY)
    if (distance < PAN_THRESHOLD_PX) return
    state.moved = true
  }
  const dx = event.clientX - state.lastX
  const dy = event.clientY - state.lastY
  state.lastX = event.clientX
  state.lastY = event.clientY
  const next = sceneRef.value?.panCamera(dx, dy)
  if (next) cameraState.value = next
}
function onStagePointerUp(event: PointerEvent) {
  activePointers.delete(event.pointerId)
  if (activePointers.size < 2) pinchDistance = 0
  const state = pan
  if (!state || state.pointerId !== event.pointerId) return
  if (state.moved) markClickSuppressed()
  pan = null
}
function onStageWheel(event: WheelEvent) {
  if (!canDragCamera()) return
  event.preventDefault()
  const rect = stage.value?.getBoundingClientRect()
  if (!rect?.width || !rect.height) return
  const next = sceneRef.value?.zoomCamera(
    event.deltaY > 0 ? -1 : 1,
    event.clientX - rect.left,
    event.clientY - rect.top,
  )
  if (next) cameraState.value = next
}

/** 点地问：相机/整场景两种模式都换算回场景格；摆件/热点/门户按钮直通。 */
function onStageClick(event: MouseEvent) {
  if (suppressClick) {
    suppressClick = false
    return
  }
  if (props.camera) return
  const target = event.target as HTMLElement | null
  if (target?.closest('button')) return
  const element = stage.value
  if (!element) return
  const rect = element.getBoundingClientRect()
  if (!rect.width || !rect.height) return
  const fx = (event.clientX - rect.left) / rect.width
  const fy = (event.clientY - rect.top) / rect.height
  const worldX = cameraEnabled.value ? cameraState.value.x + fx * stageSize.value.width : fx * stageSize.value.width
  const worldY = cameraEnabled.value ? cameraState.value.y + fy * stageSize.value.height : fy * stageSize.value.height
  const x = Math.min(
    snapshot.value.grid.width - 1,
    Math.max(0, Math.floor(worldX / VPX_PER_CELL)),
  )
  const y = Math.min(
    snapshot.value.grid.height - 1,
    Math.max(0, Math.floor(worldY / VPX_PER_CELL)),
  )
  const hit=bus.hitTest(worldX/VPX_PER_CELL,worldY/VPX_PER_CELL,interactionTargets.value)
  if(hit){perform(hit,'canvas');return}
  emit('cell', { x, y })
}

// -------------------------------------------------------------- 相机/尺寸同步

function syncStage(): void {
  const instance = sceneRef.value
  if (!instance) return
  const size = instance.stageSize()
  stageSize.value = size
  cameraEnabled.value =
    size.width !== snapshot.value.virtual.width || size.height !== snapshot.value.virtual.height
  const current = instance.camera()
  if (current) cameraState.value = current
}
function onCameraChange(value: CameraState): void {
  cameraState.value = value
  syncStage()
}

/** 相机对话框/私有世界拍照用：截取当前取景（extract）。 */
async function capture(): Promise<Blob | null> {
  return (await sceneRef.value?.capture()) ?? null
}
defineExpose({ capture })

onMounted(() => {
  if (import.meta.env.DEV) {
    ;(window as CaptureWindow).__pixroomSceneCapture = capture
    ;(window as CaptureWindow).__pixroomSceneStats = () => sceneRef.value?.stats() ?? null
  }
  void nextTick(syncStage)
})
onBeforeUnmount(() => {
  if (import.meta.env.DEV) {
    delete (window as CaptureWindow).__pixroomSceneStats
    delete (window as CaptureWindow).__pixroomSceneCapture
  }
})

const keyCell=ref({x:12,y:11}),keyActive=ref(false)
function keyboardFloor(event:KeyboardEvent){
 if(event.target!==event.currentTarget)return
 if(event.altKey){const d:Record<string,[number,number]>={ArrowLeft:[48,0],ArrowRight:[-48,0],ArrowUp:[0,48],ArrowDown:[0,-48]};const delta=d[event.key];if(delta){event.preventDefault();sceneRef.value?.panCamera(...delta)}return}
 const next=keyboardCell(event.key,keyCell.value,{width:props.scene.width,height:props.scene.height})
 if(next){event.preventDefault();keyCell.value=next;keyActive.value=true}
 else if(event.key==='Enter'||event.key===' '){event.preventDefault();emit('cell',keyCell.value)}
}

</script>

<template>
  <div
    ref="stage" tabindex="0" role="group" @keydown="keyboardFloor"
    aria-description="方向键选择地面，Enter 前往；Tab 选择物件，Alt 加方向键平移相机"
    class="outdoor outdoor--pixi"
    :class="[
      'outdoor--' + scene.code.toLowerCase(),
      { 'outdoor--choosing': choosing, 'outdoor--camera': camera, 'outdoor--draggable': canDragCamera() },
    ]"
    :style="{ aspectRatio: stageAspect }"
    data-stage-renderer="pixi"
    :data-current-scene="scene.code"
    :data-camera-x="cameraState.x"
    :data-camera-y="cameraState.y"
    :data-camera-zoom="cameraState.zoom"
    :data-camera-enabled="cameraEnabled"
    :data-pet-form="pose?.form"
    :data-pet-clip="pose?.clip"
    :data-pet-x="pose?.x"
    :data-pet-y="pose?.y"
    :aria-label="scene.name + '像素场景'"
    @click="onStageClick"
    @pointerdown="onStagePointerDown"
    @pointermove="onStagePointerMove"
    @pointerup="onStagePointerUp"
    @pointercancel="onStagePointerUp"
    @wheel="onStageWheel"
  >
    <SceneSurface :key="snapshot.code" ref="sceneRef" :snapshot="snapshot" @camera-change="onCameraChange">
      <span v-if="keyActive" class="keyboard-cell" :style="{left:worldPercentX(keyCell.x*16)+'%',top:worldPercentY(keyCell.y*16)+'%',width:worldSizePercentX(16)+'%',height:worldSizePercentY(16)+'%'}" aria-hidden="true" />
      <button v-for="target in interactionTargets.filter(t=>!t.type)" :key="target.key" class="performance-hit" :style="footprintStyle(target)" :aria-label="target.kind==='water'?'轻触水面':target.kind==='pet'?'和小鲸打招呼':'轻推秋千'" :data-testid="'perform-'+target.key" @click.stop="perform(target)" />
      <span v-if="feedback" class="performance-feedback" :class="{'performance-feedback--water':feedback.kind==='water'}" :style="pointStyle(feedback.kind==='water'?{x:12,y:5}:feedback)" data-testid="performance-feedback" role="status">{{ feedback.kind==='water'?'◌':feedback.kind==='pet'?'你好呀！':'♪' }}</span>
      <div v-if="choosing" class="outdoor__grid" :style="gridStyle" aria-hidden="true" />

      <button
        v-for="item in placements"
        :key="item.id"
        class="outdoor__placement"
        :class="{ 'outdoor__placement--selected': selectedId === item.id }"
        :style="footprintStyle(item)"
        :aria-label="item.name + '，查看或调整'"
        :disabled="camera"
        @click.stop="emit('placement', item.id)"
      >
        <WorldAsset :template="item.template" />
      </button>

      <button
        v-for="(spot, index) in scene.hotspots"
        v-show="!camera"
        :key="spot.type + '-' + index"
        class="outdoor__spot"
        :style="pointStyle(spot)"
        :aria-label="spot.name"
        :title="spot.type === 'STARGAZE' && starDisabled ? '夜幕降下后才能一起看星星' : spot.name"
        :aria-disabled="spot.type === 'STARGAZE' && starDisabled ? 'true' : undefined"
        :aria-describedby="spot.type === 'STARGAZE' && starDisabled ? 'stargaze-disabled-hint' : undefined"
        @click.stop="spot.type === 'STARGAZE' && starDisabled ? undefined : perform(interactionTargets[index]!)"
        :data-testid="'interaction-'+spot.type"
      >
        <span class="outdoor__spot-dot" /><span
          ref="spotLabelEls"
          class="outdoor__spot-label"
          :class="spotLabelPlacements[index] ? 'outdoor__spot-label--' + spotLabelPlacements[index] : ''"
          >{{ spot.name }}</span
        >
      </button>
      <p v-if="starDisabled && hasStargazingSpot && !camera" id="stargaze-disabled-hint" class="outdoor__hint">
        夜幕降下后才能一起看星星。
      </p>

      <button
        v-for="portal in scene.portals"
        v-show="!camera"
        :key="portal.target"
        class="outdoor__portal"
        :style="pointStyle(portal)"
        :aria-label="'陪她去' + { HOME: '小屋', GARDEN: '花园', BEACH: '海边' }[portal.target]"
        @click.stop="emit('portal', portal.target)"
      >
        <span aria-hidden="true">↗</span>
      </button>

      <div v-if="preview" class="outdoor__preview" :style="footprintStyle(preview)">
        <WorldAsset :template="preview.template" /><span
          >{{ preview.width }}×{{ preview.height }}</span
        >
      </div>

      <PetBubble
        v-if="pose?.bubble"
        :text="pose.bubble"
        :tone="pose.bubbleTone ?? 'default'"
        :style="bubbleStyle"
      />
      <span v-if="pose" class="outdoor__pet-name" :style="petNameStyle">{{ petName }}</span>

      <span class="outdoor__caption" aria-hidden="true">{{ caption }}</span>
    </SceneSurface>
  </div>
</template>

<style scoped>
.keyboard-cell{position:absolute;border:2px solid #f8f5ee;z-index:530;pointer-events:none;box-shadow:0 0 0 2px #10131a}

.performance-hit {position:absolute;z-index:45;border:0;background:transparent;cursor:pointer;padding:0}
.performance-hit:focus-visible {outline:2px solid var(--pr-lamp)}
.performance-feedback {position:absolute;z-index:520;color:#ffe6a3;font-size:24px;pointer-events:none;animation:perform-sway .6s ease-in-out infinite alternate;text-shadow:1px 1px #6b4a30}
.performance-feedback--water {color:#f4f1e8;font-size:38px;animation:perform-ripple 1.5s ease-out}
@keyframes perform-sway {from{transform:translate(-5px,-12px) rotate(-12deg)}to{transform:translate(5px,-16px) rotate(12deg)}}
@keyframes perform-ripple {from{transform:scale(.3);opacity:1}to{transform:scale(2);opacity:0}}
@media(prefers-reduced-motion:reduce){.performance-feedback{animation:none}}

.outdoor {
  position: relative;
  isolation: isolate;
  width: 100%;
  overflow: hidden;
  border: 2px solid var(--pr-line-strong);
  background: transparent;
  box-shadow: 6px 6px 0 #0005;
  user-select: none;
}
.outdoor--choosing {
  cursor: crosshair;
}
.outdoor--draggable {
  cursor: grab;
  touch-action: none;
}
.outdoor__grid {
  position: absolute;
  inset: 0;
  z-index: 30;
  background-image:
    linear-gradient(#f4f1e835 1px, transparent 1px),
    linear-gradient(90deg, #f4f1e835 1px, transparent 1px);
  pointer-events: none;
}
.outdoor__placement {
  position: absolute;
  z-index: 40;
  padding: 0;
  background: transparent;
  border: 0;
  cursor: pointer;
}
.outdoor__placement:hover,
.outdoor__placement:focus-visible,
.outdoor__placement--selected {
  outline: 2px solid var(--pr-lamp);
  outline-offset: 2px;
}
.outdoor__spot,
.outdoor__portal {
  position: absolute;
  transform: translate(-50%, -50%);
  z-index: 505;
  border: 1px solid #c6d5b6;
  background: #24392cd9;
  color: #f1e5bd;
  cursor: pointer;
}
.outdoor__spot {
  padding: 5px;
  min-width: 22px;
  min-height: 22px;
  box-shadow: 2px 2px 0 #13221b66;
}
.outdoor__spot[aria-disabled='true'] {
  opacity: .55;
  cursor: not-allowed;
}
.outdoor__spot[aria-disabled='true']:focus-visible {
  outline: 2px solid var(--pr-coral);
  outline-offset: 2px;
}
.outdoor__hint {
  position: absolute;
  z-index: 507;
  left: 50%;
  bottom: 8px;
  transform: translateX(-50%);
  max-width: min(90%, 300px);
  padding: 4px 8px;
  background: #17271fe8;
  color: #f1e5bd;
  font: 12px var(--pr-font-display);
  text-align: center;
  white-space: nowrap;
}
.outdoor__spot-dot {
  display: block;
  width: 5px;
  height: 5px;
  background: var(--pr-lamp);
}
.outdoor__spot-label {
  position: absolute;
  top: calc(100% + 4px);
  left: 50%;
  transform: translateX(-50%);
  padding: 2px 4px;
  background: #17271fe8;
  font: 12px var(--pr-font-display);
  white-space: nowrap;
}
/* 避让布局的四个方位：叠在热点上方 / 右侧 / 左侧；都放不下时只隐藏文字，圆点仍可点 */
.outdoor__spot-label--above {
  top: auto;
  bottom: calc(100% + 4px);
}
.outdoor__spot-label--right {
  top: 50%;
  left: calc(100% + 6px);
  transform: translateY(-50%);
}
.outdoor__spot-label--left {
  top: 50%;
  right: calc(100% + 6px);
  left: auto;
  transform: translateY(-50%);
}
.outdoor__spot-label--hidden {
  visibility: hidden;
}
.outdoor__portal {
  min-width: 26px;
  min-height: 26px;
  font-size: 18px;
}
.outdoor__preview {
  position: absolute;
  z-index: 506;
  background: #f2c14e30;
  border: 2px dashed var(--pr-lamp);
  pointer-events: none;
}
.outdoor__preview :deep(.world-asset) {
  opacity: 0.7;
}
.outdoor__preview span {
  position: absolute;
  bottom: -20px;
  left: 0;
  padding: 2px 4px;
  background: var(--pr-bg-deep);
  color: var(--pr-lamp);
  font: 13px var(--pr-font-display);
}
.outdoor__pet-name {
  position: absolute;
  z-index: 510;
  transform: translate(-50%, 6px);
  padding: 1px 6px;
  background: var(--pr-bg-deep);
  border: 1px solid var(--pr-line);
  color: var(--pr-mint);
  font-family: var(--pr-font-display);
  font-size: 12px;
  white-space: nowrap;
  pointer-events: none;
}
.outdoor__caption {
  position: absolute;
  bottom: 9px;
  left: 10px;
  z-index: 501;
  color: #f2e5c6bb;
  font: 12px var(--pr-font-display);
  letter-spacing: 0.15em;
  pointer-events: none;
}
@media (max-width: 640px) {
  /* 窄屏底部右侧是相机缩放/重置条：提示条抬到它上面，避免与按钮互相压住 */
  .outdoor__hint {
    bottom: 44px;
  }
  .outdoor__spot-label {
    font-size: 12px;
  }
  .outdoor__caption {
    font-size: 12px;
  }
}
</style>
