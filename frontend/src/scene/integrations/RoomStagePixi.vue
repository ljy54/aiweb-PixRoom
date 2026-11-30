<script setup lang="ts">
import { stageOverlay, keyboardCell } from '@/scene/core/stageOverlay'
import { partBounds } from '@/scene/core/parts'
import type { InteractionTarget } from '@/scene/core/interaction'
import { InteractionBus } from '@/scene/core/interactionBus'
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import type { CSSProperties } from 'vue'
import type { CameraState } from '@/scene/core/camera'
import type { PixelComponent } from '@/types/component'
import type { PlacementDraft } from '@/types/room'
import type { WorldEnvironment } from '@/types/world'
import type { DayPhase } from '@/lib/dayPhase'
import type { PetPose } from '@/lib/petPose'
import PetBubble from '@/components/room/PetBubble.vue'
import SceneSurface from '@/scene/SceneSurface.vue'
import type { PixiSceneStats } from '@/scene/renderer-pixi/PixiSceneRenderer'
import { HOME_CAMERA_FALLBACK, cameraViewportFor } from '@/scene/renderer-pixi/homeLayers'
import { VPX_PER_CELL, buildHomeSnapshot, homeLampParts } from '@/scene/manifests/home'
import { dragMove, floorCellFromPoint } from '@/scene/core/roomDrag'

/** 与 legacy `RoomStage.vue` 完全一致的对外接口。 */
const props = withDefaults(
  defineProps<{
    width: number
    height: number
    wallStyle: string
    floorStyle: string
    placements: PlacementDraft[]
    components: PixelComponent[]
    selectedKey?: string | null
    editable?: boolean
    showPet?: boolean
    petName?: string
    petMood?: number
    cameraMode?: boolean
    /** 当前昼夜时段叠层；不传则不渲染叠层。 */
    dayPhase?: DayPhase | null
    /** 宠物自主行为姿态；为空时回退到固定位置。 */
    petPose?: PetPose | null
    /** 服务端环境/天气（M1c）；为空时按 dayPhase + 晴天渲染。 */
    environment?: WorldEnvironment | null
  }>(),
  {
    selectedKey: null,
    editable: false,
    showPet: true,
    petName: '小鲸',
    petMood: 70,
    cameraMode: false,
    dayPhase: 'NIGHT',
    petPose: null,
    environment: null,
  },
)

const emit = defineEmits<{
  select: [key: string | null]
  move: [key: string, x: number, y: number]
  'move-start': []
  'floor-click': [cell: { x: number; y: number }]
}>()

const feedback=ref<string|null>(null)
let feedbackTimer:ReturnType<typeof setTimeout>|undefined
const interactionBus=new InteractionBus(event=>{
 const key=event.target.key.split(':')[0]!
 if(event.target.kind==='pet'){feedback.value='pet';clearTimeout(feedbackTimer);feedbackTimer=setTimeout(()=>feedback.value=null,1500);return}
 const item=props.placements.find(p=>p.key===key)
 const component=props.components.find(c=>c.id===item?.componentId)
 const lampParts = component ? homeLampParts(component) : []
 const partKey = event.target.partKey
 if (lampParts.length) {
  const targets = partKey && lampParts.includes(partKey) ? [partKey] : lampParts
  for (const target of targets) sceneRef.value?.playPartAnim(key, target, 'toggle')
 } else {
  const parts = (component?.parts ?? []).filter((part) => !partKey || part.partKey === partKey)
  for (const part of parts) sceneRef.value?.playPartAnim(key, part.partKey, 'push')
 }
 feedback.value=key;clearTimeout(feedbackTimer);feedbackTimer=setTimeout(()=>feedback.value=null,1500)
 emit('select',key)
})
function performPlacement(placement:PlacementDraft){
 if(props.editable||props.cameraMode)return
 const target=interactionTargets.value.find(t=>t.key===placement.key)
 if(target)dispatchHit(target,'dom')
}
onBeforeUnmount(()=>{clearTimeout(feedbackTimer);interactionBus.clear()})

const interactionTargets=computed<InteractionTarget[]>(()=>{
 const targets:InteractionTarget[]=[]
 for(const placement of props.placements){
  const c=props.components.find(c=>c.id===placement.componentId);if(!c)continue
  const rotated=placement.rotation===90||placement.rotation===270
  const w=rotated?c.footprintH:c.footprintW,h=rotated?c.footprintW:c.footprintH
  const x=(placement.x+w/2)*16-(rotated?c.height:c.width)/2,y=(placement.y+h)*16-(rotated?c.width:c.height)
  targets.push({key:placement.key,x,y,width:rotated?c.height:c.width,height:rotated?c.width:c.height,kind:'body'})
  for(const p of c.parts??[]){const b=partBounds(p,c.width,c.height,placement.rotation);targets.push({key:placement.key+':'+p.partKey,partKey:p.partKey,x:x+b.x,y:y+b.y,width:b.width,height:b.height,kind:'part',movable:p.role==='MOVABLE'})}
 }
 if(props.petPose)targets.push({key:'pet',kind:'pet',x:(props.petPose.x-.5)*16,y:(props.petPose.y+1)*16-(props.petPose.form==='HUMANOID'?48:32),width:32,height:props.petPose.form==='HUMANOID'?48:32})
 return targets
})
function dispatchHit(target:InteractionTarget,source:'dom'|'canvas'){
 if(props.editable||props.cameraMode)return
 interactionBus.dispatch(target,source,performance.now(),window.matchMedia('(prefers-reduced-motion: reduce)').matches)
}
function hitStyle(target:InteractionTarget):CSSProperties{return {left:worldPercentX(target.x)+'%',top:worldPercentY(target.y)+'%',width:worldSizePercentX(target.width)+'%',height:worldSizePercentY(target.height)+'%'}}

interface CaptureWindow extends Window {
  __pixroomSceneCapture?: () => Promise<Blob | null>
  __pixroomSceneStats?: () => PixiSceneStats | null
}

/** 空白处拖拽超过该屏幕像素才算平移相机；未超过仍视作点地。 */
const PAN_THRESHOLD_PX = 6
/** 点地 marker 显示时长（与 legacy 一致）。 */
const MARKER_MS = 900

const stage = ref<HTMLDivElement | null>(null)
const sceneRef = ref<InstanceType<typeof SceneSurface> | null>(null)
const marker = ref<{ x: number; y: number } | null>(null)
let markerTimer: number | null = null

/** M1c 相机：视口 320×224 在 24×16 场景内（layers.json.camera）；DOM 热点层与 canvas 同步。 */
const camera = ref<CameraState>({
  x: HOME_CAMERA_FALLBACK.default.x,
  y: HOME_CAMERA_FALLBACK.default.y,
  zoom: HOME_CAMERA_FALLBACK.defaultScale,
})
const cameraViewport = computed(() =>
  cameraViewportFor({
    width: Math.max(1, props.width) * VPX_PER_CELL,
    height: Math.max(1, props.height) * VPX_PER_CELL,
  }),
)
/** 编辑时显示完整网格，预览时使用相机视口。 */
const stageStyle = computed<CSSProperties>(() => ({
  aspectRatio: props.editable
    ? `${props.width} / ${props.height}`
    : `${cameraViewport.value.viewportWidth} / ${cameraViewport.value.viewportHeight}`,
}))

/** 场景像素 -> 舞台百分比（相机窗口内）；DOM 热点/宠物/气泡都走这套换算。 */
const overlay=computed(()=>stageOverlay(camera.value,{width:cameraViewport.value.viewportWidth,height:cameraViewport.value.viewportHeight},snapshot.value.virtual,!props.editable))
function worldPercentX(px:number){return overlay.value.x(px)}
function worldPercentY(px:number){return overlay.value.y(px)}
function worldSizePercentX(px:number){return overlay.value.width(px)}
function worldSizePercentY(px:number){return overlay.value.height(px)}

function onCameraChange(value: CameraState): void {
  camera.value = value
}

/** 渲染器唯一输入：与 legacy 相同 props 换算出的纯数据快照。 */
const snapshot = computed(() =>
  buildHomeSnapshot({
    width: props.width,
    height: props.height,
    wallStyle: props.wallStyle,
    floorStyle: props.floorStyle,
    placements: props.placements,
    components: props.components,
    // 隐藏宠物时快照也不含宠物，避免 canvas 上出现幽灵宠物
    petPose: props.showPet && props.petPose ? {...props.petPose,clip:feedback.value==='pet'?'wave':props.petPose.clip} : null,
    dayPhase: props.dayPhase,
    // 环境/天气传给渲染器：天空与光照随 weather+phase 切换
    environment: props.environment,
  }),
)

const componentMap = computed(() => new Map(props.components.map((item) => [item.id, item])))

const markerStyle = computed<Record<string, string> | undefined>(() => {
  if (!marker.value) return undefined
  return {
    left: worldPercentX((marker.value.x + 0.5) * VPX_PER_CELL) + '%',
    top: worldPercentY((marker.value.y + 0.5) * VPX_PER_CELL) + '%',
  }
})

const gridStyle = computed<CSSProperties>(() => ({
  backgroundSize: `${100 / props.width}% ${100 / props.height}%`,
}))

/** 宠物 DOM 层锚点：canvas 里宠物精灵以格子底部中心为锚点（32×32 vpx = 2×2 格）。 */
const petAnchor = computed<{ left: number; top: number } | null>(() => {
  const pose = props.petPose
  if (!pose) return null
  return {
    left: worldPercentX((pose.x + 0.5) * VPX_PER_CELL),
    top: worldPercentY((pose.y + 1) * VPX_PER_CELL),
  }
})

const petNameStyle = computed<CSSProperties | undefined>(() => {
  const anchor = petAnchor.value
  if (!anchor) return undefined
  return { left: anchor.left + '%', top: anchor.top + '%' }
})

/** 气泡贴在两格高的宠物精灵上方，避免和 canvas 里的宠物重叠。 */
const bubbleStyle = computed<CSSProperties | undefined>(() => {
  const anchor = petAnchor.value
  if (!anchor) return undefined
  return {
    left: anchor.left + '%',
    bottom: (100 - anchor.top) + worldSizePercentY((props.petPose?.form==='HUMANOID'?48:32)) + '%',
    zIndex: 511,
    pointerEvents: 'none',
  }
})

interface DragState {
  key: string
  component: PixelComponent
  startX: number
  startY: number
  originX: number
  originY: number
  rect: DOMRect
  rotated: boolean
}

let drag: DragState | null = null

function dimensions(component: PixelComponent, rotation: number) {
  const rotated = rotation === 90 || rotation === 270
  return rotated
    ? { w: component.footprintH, h: component.footprintW }
    : { w: component.footprintW, h: component.footprintH }
}

function placementStyle(placement: PlacementDraft): CSSProperties {
  const component = componentMap.value.get(placement.componentId)
  if (!component) return {}
  const { w, h } = dimensions(component, placement.rotation)
  return {
    left: worldPercentX(placement.x * VPX_PER_CELL) + '%',
    top: worldPercentY(placement.y * VPX_PER_CELL) + '%',
    width: worldSizePercentX(w * VPX_PER_CELL) + '%',
    height: worldSizePercentY(h * VPX_PER_CELL) + '%',
    zIndex: 100 + placement.layer * 100 + placement.y * 2 + (placement.zIndex % 2),
  }
}

function onPlacementPointerDown(event: PointerEvent, placement: PlacementDraft) {
  if(props.editable)emit('select', placement.key)
  if (!props.editable || event.button !== 0) return
  const component = componentMap.value.get(placement.componentId)
  const target = event.currentTarget as HTMLButtonElement
  const element = target.parentElement
  if (!component || !element) return
  const rotated = placement.rotation === 90 || placement.rotation === 270
  drag = {
    key: placement.key,
    component,
    startX: event.clientX,
    startY: event.clientY,
    originX: placement.x,
    originY: placement.y,
    rect: element.getBoundingClientRect(),
    rotated,
  }
  emit('move-start')
  target.setPointerCapture(event.pointerId)
  event.preventDefault()
}

function onPlacementPointerMove(event: PointerEvent) {
  if (!drag) return
  const next = dragMove(
    { x: drag.originX, y: drag.originY },
    { dx: event.clientX - drag.startX, dy: event.clientY - drag.startY },
    { gridW: props.width, gridH: props.height, rectW: drag.rect.width, rectH: drag.rect.height },
    { w: drag.component.footprintW, h: drag.component.footprintH },
    drag.rotated,
  )
  emit('move', drag.key, next.x, next.y)
}

function onPlacementPointerUp() {
  drag = null
}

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
/** 当前按下的指针（双指缩放用）。 */
const activePointers = new Map<number, { x: number; y: number }>()
/** 双指距离每变化该像素触发一档缩放，避免抖动；整数档由渲染器钳制。 */
const PINCH_STEP_PX = 40
let pinchDistance = 0

/** 相机只在非编辑、非相机模式可用：编辑模式优先家具拖拽。 */
function canDragCamera(): boolean {
  return !props.editable && !props.cameraMode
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

/** 拖拽/缩放后的 click 不触发点地；click 在 pointerup 之后同步触发，下一轮事件循环复位。 */
function markClickSuppressed(): void {
  suppressClick = true
  window.setTimeout(() => {
    suppressClick = false
  }, 0)
}

function onStagePointerDown(event: PointerEvent) {
  if (!canDragCamera() || event.button !== 0) return
  const target = event.target as HTMLElement | null
  if (target?.closest('.room-placement')) return
  activePointers.set(event.pointerId, { x: event.clientX, y: event.clientY })
  ;(event.currentTarget as HTMLElement).setPointerCapture(event.pointerId)
  if (activePointers.size >= 2) {
    // 双指：进入缩放，取消单指平移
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
    // 双指缩放：距离变化超过一档阈值才换整数档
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
      if (next) camera.value = next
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
  if (next) camera.value = next
}

function onStagePointerUp(event: PointerEvent) {
  activePointers.delete(event.pointerId)
  if (activePointers.size < 2) pinchDistance = 0
  const state = pan
  if (!state || state.pointerId !== event.pointerId) return
  if (state.moved) markClickSuppressed()
  pan = null
}

/** 滚轮按整数档缩放（向下滚缩小、向上滚放大）；锚点为鼠标位置。 */
function onStageWheel(event: WheelEvent) {
  if (!canDragCamera()) return
  event.preventDefault()
  const element = stage.value
  if (!element) return
  const rect = element.getBoundingClientRect()
  if (!rect.width || !rect.height) return
  const next = sceneRef.value?.zoomCamera(
    event.deltaY > 0 ? -1 : 1,
    event.clientX - rect.left,
    event.clientY - rect.top,
  )
  if (next) camera.value = next
}

/** 与 legacy 相同的点地逻辑：编辑模式先取消选中，睡眠中不移动宠物；坐标按相机换算。 */
function onStageClick(event: MouseEvent) {
  if (suppressClick) {
    suppressClick = false
    return
  }
  if (props.cameraMode) return
  const target = event.target as HTMLElement | null
  if (target?.closest('.room-placement')) return
  if (props.editable && props.selectedKey) {
    emit('select', null)
    return
  }
  if (!props.petPose) return
  if (props.petPose.state === 'SLEEP') return
  const element = stage.value
  if (!element) return
  const rect = element.getBoundingClientRect()
  if (!rect.width || !rect.height) return
  const spec = cameraViewport.value
  const fx = (event.clientX - rect.left) / rect.width
  const fy = (event.clientY - rect.top) / rect.height
  const worldX = props.editable ? fx * spec.sceneWidth : camera.value.x + fx * spec.viewportWidth
  const worldY = props.editable ? fy * spec.sceneHeight : camera.value.y + fy * spec.viewportHeight
  const hit=interactionBus.hitTest(worldX,worldY,interactionTargets.value)
  if(hit&&!props.editable){dispatchHit(hit,'canvas');return}
  const cell = floorCellFromPoint(
    worldX / (Math.max(1, props.width) * VPX_PER_CELL),
    worldY / (Math.max(1, props.height) * VPX_PER_CELL),
    props.width,
    props.height,
  )
  if (!cell) return
  marker.value = cell
  if (markerTimer !== null) window.clearTimeout(markerTimer)
  markerTimer = window.setTimeout(() => {
    markerTimer = null
    marker.value = null
  }, MARKER_MS)
  emit('floor-click', cell)
}

/** 相机对话框用：截取当前取景（extract）。 */
async function capture(): Promise<Blob | null> {
  return (await sceneRef.value?.capture()) ?? null
}

defineExpose({ capture })

onMounted(() => {
  if (import.meta.env.DEV) {
    ;(window as CaptureWindow).__pixroomSceneCapture = () =>
      sceneRef.value?.capture() ?? Promise.resolve(null)
    ;(window as CaptureWindow).__pixroomSceneStats = () => sceneRef.value?.stats() ?? null
  }
  // 首帧后同步渲染器实际相机（HOME 默认 32,16,zoom3），DOM 热点/宠物层随即对齐
  void nextTick(() => {
    const current = sceneRef.value?.camera()
    if (current) camera.value = current
  })
})

onBeforeUnmount(() => {
  if (markerTimer !== null) window.clearTimeout(markerTimer)
  if (import.meta.env.DEV) {
    delete (window as CaptureWindow).__pixroomSceneCapture
    delete (window as CaptureWindow).__pixroomSceneStats
  }
})

const keyCell=ref({x:12,y:11}),keyActive=ref(false)
function keyboardFloor(event:KeyboardEvent){
 if(event.target!==event.currentTarget)return
 if(event.altKey){const d:Record<string,[number,number]>={ArrowLeft:[48,0],ArrowRight:[-48,0],ArrowUp:[0,48],ArrowDown:[0,-48]};const delta=d[event.key];if(delta){event.preventDefault();sceneRef.value?.panCamera(...delta)}return}
 const next=keyboardCell(event.key,keyCell.value,{width:props.width,height:props.height})
 if(next){event.preventDefault();keyCell.value=next;keyActive.value=true}
 else if(event.key==='Enter'||event.key===' '){event.preventDefault();emit('floor-click',keyCell.value)}
}

</script>

<template>
  <div
    ref="stage" tabindex="0" role="group" @keydown="keyboardFloor"
    aria-description="方向键选择地面，Enter 前往；Tab 选择物件，Alt 加方向键平移相机"
    class="room-stage-pixi"
    :class="{
      'room-stage-pixi--editable': editable,
      'room-stage-pixi--camera': cameraMode,
      'room-stage-pixi--draggable': !editable && !cameraMode,
    }"
    :style="stageStyle"
    :data-pet-form="petPose?.form"
    :data-pet-clip="petPose?.clip"
    :data-pet-x="petPose?.x"
    :data-pet-y="petPose?.y"
    :data-grid-width="width"
    :data-grid-height="height"
    :data-camera-x="camera.x"
    :data-camera-y="camera.y"
    :data-camera-zoom="camera.zoom"
    @click="onStageClick"
    @pointerdown="onStagePointerDown"
    @pointermove="onStagePointerMove"
    @pointerup="onStagePointerUp"
    @pointercancel="onStagePointerUp"
    @wheel="onStageWheel"
  >
    <SceneSurface :key="snapshot.code" ref="sceneRef" :snapshot="snapshot" :full-scene="editable" @camera-change="onCameraChange">
      <span v-if="keyActive" class="keyboard-cell" :style="{left:worldPercentX(keyCell.x*16)+'%',top:worldPercentY(keyCell.y*16)+'%',width:worldSizePercentX(16)+'%',height:worldSizePercentY(16)+'%'}" aria-hidden="true" />
      <div v-if="editable" class="room-stage-pixi__grid" :style="gridStyle" aria-hidden="true" />

      <button
        v-for="placement in placements"
        :key="placement.key"
        class="room-placement"
        :class="{ 'room-placement--selected': selectedKey === placement.key && editable, 'room-placement--feedback': feedback===placement.key }"
        :style="placementStyle(placement)"
        :data-placement-key="placement.key"
        :data-component-id="placement.componentId"
        :data-layer="placement.layer"
        :aria-label="componentMap.get(placement.componentId)?.name ?? '家具'"
        :data-testid="'perform-placement-'+placement.key"
        @click.stop="performPlacement(placement)"
        @pointerdown.stop="onPlacementPointerDown($event, placement)"
        @pointermove="onPlacementPointerMove"
        @pointerup="onPlacementPointerUp"
        @pointercancel="onPlacementPointerUp"
      />

      <button v-for="target in interactionTargets.filter(t=>t.kind==='part'||t.kind==='pet')" v-show="!editable&&!cameraMode" :key="target.key" class="part-hit" :style="hitStyle(target)" :aria-label="target.kind==='pet'?'和小鲸打招呼':'轻触部件 '+target.partKey" :data-testid="'perform-part-'+target.key" @click.stop="dispatchHit(target,'dom')" />
      <span v-if="feedback==='pet'" :style="petNameStyle" class="pet-feedback" role="status">你好呀！</span>
      <span v-if="showPet && petPose?.musicEnergy && petPose.musicEnergy > 0.08"
        :style="{ ...bubbleStyle, opacity: Math.min(1, petPose.musicEnergy + 0.25) }"
        class="listening-notes" aria-hidden="true">♪ ♫</span>
      <div v-if="marker" class="room-stage-pixi__move-marker" :style="markerStyle" aria-hidden="true" />

      <PetBubble
        v-if="showPet && petPose?.bubble"
        :text="petPose?.bubble ?? ''"
        :tone="petPose?.bubbleTone ?? 'default'"
        :style="bubbleStyle"
      />
      <span
        v-if="showPet && petPose"
        class="room-stage-pixi__pet-name"
        :style="petNameStyle"
        :title="petName + '（心情 ' + petMood + '）'"
      >
        {{ petName }}
      </span>
    </SceneSurface>
  </div>
</template>

<style scoped>
.keyboard-cell{position:absolute;border:2px solid #f8f5ee;z-index:530;pointer-events:none;box-shadow:0 0 0 2px #10131a}

.part-hit {position:absolute;z-index:504;padding:0;background:transparent;border:0;cursor:pointer}
.part-hit:focus-visible{outline:2px solid var(--pr-lamp)}
.pet-feedback{position:absolute;z-index:520;background:var(--pr-bg-deep);color:var(--pr-lamp);padding:4px;pointer-events:none}

.room-placement {border:0;background:transparent;padding:0;cursor:pointer}
.room-placement:focus-visible {outline:2px solid var(--pr-lamp)}
.room-placement--feedback {box-shadow:0 0 0 2px #ffe6a3,inset 0 0 12px #ffe6a344}

.room-stage-pixi {
  position: relative;
  /* 创建独立堆叠上下文，避免房间内高 z-index 精灵盖住对话框/顶栏 */
  isolation: isolate;
  z-index: 0;
  width: 100%;
  overflow: hidden;
  border: 2px solid var(--pr-line-strong);
  box-shadow: 6px 6px 0 rgba(0, 0, 0, 0.32);
  user-select: none;
}

.room-stage-pixi__grid {
  position: absolute;
  inset: 0;
  pointer-events: none;
  background-image:
    linear-gradient(rgba(244, 241, 232, 0.07) 1px, transparent 1px),
    linear-gradient(90deg, rgba(244, 241, 232, 0.07) 1px, transparent 1px);
}

.room-placement {
  position: absolute;
  cursor: grab;
  touch-action: none;
}

.room-stage-pixi--camera .room-placement {
  cursor: default;
}

/* 非编辑模式：空白处拖拽平移相机 */
.room-stage-pixi--draggable {
  cursor: grab;
  touch-action: none;
}

.room-placement--selected {
  outline: 2px solid var(--pr-lamp);
  outline-offset: 2px;
  background: rgba(242, 193, 78, 0.08);
}

.room-stage-pixi__move-marker {
  position: absolute;
  z-index: 505;
  width: 3.2%;
  min-width: 10px;
  aspect-ratio: 1;
  transform: translate(-50%, -50%);
  border: 2px solid var(--pr-mint);
  background: rgba(143, 211, 199, 0.18);
  box-shadow: 0 0 0 2px rgba(143, 211, 199, 0.12);
  pointer-events: none;
  animation: room-stage-pixi-marker 900ms steps(3) forwards;
}

.room-stage-pixi__move-marker::after {
  content: '';
  position: absolute;
  inset: 34%;
  background: var(--pr-mint);
}

.room-stage-pixi__pet-name {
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

@keyframes room-stage-pixi-marker {
  0% {
    opacity: 0;
    transform: translate(-50%, -50%) scale(0.6);
  }
  20% {
    opacity: 1;
  }
  100% {
    opacity: 0;
    transform: translate(-50%, -50%) scale(1.3);
  }
}

@media (prefers-reduced-motion: reduce) {
  .room-stage-pixi__move-marker {
    animation: none;
  }
}
</style>
