<script setup lang="ts">
import { placementPixel } from '@/features/studio/colorSlots'
import { computed, onUnmounted, ref } from 'vue'
import type { PixelComponent } from '@/types/component'
import type { PlacementDraft } from '@/types/room'
import type { DayPhase } from '@/lib/dayPhase'
import type { PetPose } from '@/lib/petPose'
import PixelSprite from '@/components/pixel/PixelSprite.vue'
import PetActor from './PetActor.vue'
import PetBubble from './PetBubble.vue'
import DayPhaseOverlay from './DayPhaseOverlay.vue'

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
  },
)

const emit = defineEmits<{
  select: [key: string | null]
  move: [key: string, x: number, y: number]
  'move-start': []
  'floor-click': [cell: { x: number; y: number }]
}>()

const stage = ref<HTMLDivElement | null>(null)
const marker = ref<{ x: number; y: number } | null>(null)
let markerTimer: number | null = null

const markerStyle = computed<Record<string, string> | undefined>(() => {
  if (!marker.value) return undefined
  const gridWidth = Math.max(1, props.width)
  const gridHeight = Math.max(1, props.height)
  return {
    left: ((marker.value.x + 0.5) / gridWidth) * 100 + '%',
    top: ((marker.value.y + 0.5) / gridHeight) * 100 + '%',
  }
})

const componentMap = computed(() => new Map(props.components.map((item) => [item.id, item])))

/** 编辑网格线跟随房间尺寸：24×16 与 20×14 房间都用各自的格子数。 */
const gridStyle = computed<Record<string, string>>(() => {
  const gridWidth = Math.max(1, props.width)
  const gridHeight = Math.max(1, props.height)
  return { backgroundSize: `calc(100% / ${gridWidth}) calc(100% / ${gridHeight})` }
})

/** 有 pose 时按网格换算成舞台百分比：格子底部中心为锚点。 */
const petPoseStyle = computed<Record<string, string> | undefined>(() => {
  const pose = props.petPose
  if (!pose) return undefined
  const gridWidth = Math.max(1, props.width)
  const gridHeight = Math.max(1, props.height)
  return {
    left: ((pose.x + 0.5) / gridWidth) * 100 + '%',
    top: ((pose.y + 1) / gridHeight) * 100 + '%',
    '--listen-sway': ((pose.musicEnergy ?? 0) * 8) + 'deg',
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

function placementStyle(placement: PlacementDraft) {
  const component = componentMap.value.get(placement.componentId)
  if (!component) return {}
  const { w, h } = dimensions(component, placement.rotation)
  return {
    left: (placement.x / props.width) * 100 + '%',
    top: (placement.y / props.height) * 100 + '%',
    width: (w / props.width) * 100 + '%',
    height: (h / props.height) * 100 + '%',
    zIndex: 100 + placement.layer * 100 + placement.y * 2 + (placement.zIndex % 2),
  }
}

function onPlacementPointerDown(event: PointerEvent, placement: PlacementDraft) {
  emit('select', placement.key)
  if (!props.editable || event.button !== 0) return
  const component = componentMap.value.get(placement.componentId)
  const element = stage.value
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
  ;(event.currentTarget as HTMLElement).setPointerCapture(event.pointerId)
  event.preventDefault()
}

function onPlacementPointerMove(event: PointerEvent) {
  if (!drag) return
  const cellW = drag.rect.width / props.width
  const cellH = drag.rect.height / props.height
  const dx = Math.round((event.clientX - drag.startX) / cellW)
  const dy = Math.round((event.clientY - drag.startY) / cellH)
  const w = drag.rotated ? drag.component.footprintH : drag.component.footprintW
  const h = drag.rotated ? drag.component.footprintW : drag.component.footprintH
  const x = Math.max(0, Math.min(props.width - w, drag.originX + dx))
  const y = Math.max(0, Math.min(props.height - h, drag.originY + dy))
  emit('move', drag.key, x, y)
}

function onPlacementPointerUp() {
  drag = null
}

function onStageClick(event: MouseEvent) {
  if (props.cameraMode) return
  const target = event.target as HTMLElement | null
  if (target?.closest('.room-placement')) return
  // 编辑模式下先处理“取消选中”，不要在取消选中时顺带把宠物叫走
  if (props.editable && props.selectedKey) {
    emit('select', null)
    return
  }
  if (!props.petPose) return
  // 睡眠中点击地板不唤醒，也不移动
  if (props.petPose.state === 'SLEEP') return
  const element = stage.value
  if (!element) return
  const rect = element.getBoundingClientRect()
  if (!rect.width || !rect.height) return
  const x = Math.floor(((event.clientX - rect.left) / rect.width) * props.width)
  const y = Math.floor(((event.clientY - rect.top) / rect.height) * props.height)
  if (x < 0 || y < 0 || x >= props.width || y >= props.height) return
  marker.value = { x, y }
  if (markerTimer !== null) window.clearTimeout(markerTimer)
  markerTimer = window.setTimeout(() => {
    markerTimer = null
    marker.value = null
  }, 900)
  emit('floor-click', { x, y })
}

onUnmounted(() => {
  if (markerTimer !== null) window.clearTimeout(markerTimer)
})
async function capture(): Promise<Blob | null> {
  if (!stage.value) return null
  const { toBlob } = await import('html-to-image')
  return toBlob(stage.value, {
    pixelRatio: 1,
    backgroundColor: '#10131a',
    filter: node => !(node instanceof Element) || !node.matches(
      'button, .pet-actor__name, .pet-bubble, .room-stage__grid, .room-stage__move-marker, .listening-notes',
    ),
  })
}

defineExpose({ capture })
</script>

<template>
  <div
    ref="stage"
    class="room-stage"
    :class="[
      'room-stage--wall-' + wallStyle,
      'room-stage--floor-' + floorStyle,
      { 'room-stage--editable': editable, 'room-stage--camera': cameraMode },
    ]"
    :style="{ aspectRatio: width + ' / ' + height }"
    @click="onStageClick"
  >
    <div class="room-stage__wall" aria-hidden="true" />
    <div class="room-stage__floor" aria-hidden="true" />
    <div class="room-stage__baseboard" aria-hidden="true" />
    <div v-if="editable" class="room-stage__grid" :style="gridStyle" aria-hidden="true" />

    <div
      v-for="placement in placements"
      :key="placement.key"
      class="room-placement"
      :class="{ 'room-placement--selected': selectedKey === placement.key && editable }"
      :style="placementStyle(placement)"
      :data-placement-key="placement.key"
      :data-component-id="placement.componentId"
      :data-layer="placement.layer"
      @click.stop
      @pointerdown.stop="onPlacementPointerDown($event, placement)"
      @pointermove="onPlacementPointerMove"
      @pointerup="onPlacementPointerUp"
      @pointercancel="onPlacementPointerUp"
    >
      <PixelSprite
        v-if="componentMap.get(placement.componentId)"
        :pixel="placementPixel(componentMap.get(placement.componentId)!,placement.paletteOverride)"
        :rotation="placement.rotation"
        :natural="false"
        class="room-placement__sprite"
      />
    </div>

    <DayPhaseOverlay v-if="dayPhase" :phase="dayPhase" />

    <div v-if="marker" class="room-stage__move-marker" :style="markerStyle" aria-hidden="true" />

    <div
      v-if="showPet"
      class="room-stage__pet"
      :class="{ 'room-stage__pet--pose': petPose, 'room-stage__pet--listening': petPose?.musicEnergy }"
      :style="petPose ? petPoseStyle : undefined"
    >
      <PetBubble v-if="petPose?.bubble" :text="petPose.bubble" :tone="petPose.bubbleTone ?? 'default'" />
      <span v-if="petPose?.musicEnergy && petPose.musicEnergy > 0.08"
        class="listening-notes" aria-hidden="true">♪ ♫</span>
      <PetActor
        :form="petPose?.form"
        :clip="petPose?.clip"
        :name="petName"
        :mood="petMood"
        :state="petPose?.state ?? 'IDLE'"
        :facing="petPose?.facing ?? 'right'"
      />
    </div>

    <slot />
  </div>
</template>

<style scoped>
.room-stage__pet--listening :deep(.pet-actor) {
  animation: room-listen-sway .9s ease-in-out infinite alternate;
}
@keyframes room-listen-sway {
  from { rotate: calc(-1 * var(--listen-sway)); }
  to { rotate: var(--listen-sway); }
}
@media (prefers-reduced-motion: reduce) {
  .room-stage__pet--listening :deep(.pet-actor) { animation: none; }
}
.room-stage {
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

.room-stage__wall {
  position: absolute;
  inset: 0 0 43% 0;
  background-color: var(--pr-wall-night);
}

.room-stage__floor {
  position: absolute;
  left: 0;
  right: 0;
  bottom: 0;
  height: 43%;
  background-color: var(--pr-floor-wood);
}

.room-stage__baseboard {
  position: absolute;
  left: 0;
  right: 0;
  bottom: 43%;
  height: 2.2%;
  background: #6a4d38;
  border-top: 2px solid #7a5a42;
  border-bottom: 2px solid #2c211b;
}

.room-stage--wall-night .room-stage__wall {
  background-image:
    radial-gradient(rgba(244, 241, 232, 0.07) 1px, transparent 1px),
    linear-gradient(180deg, rgba(255, 255, 255, 0.03), transparent 60%);
  background-size:
    24px 24px,
    100% 100%;
}

.room-stage--wall-dawn .room-stage__wall {
  background-color: var(--pr-wall-dawn);
  background-image:
    repeating-linear-gradient(90deg, rgba(255, 255, 255, 0.035) 0 6px, transparent 6px 26px),
    linear-gradient(180deg, rgba(242, 193, 78, 0.06), transparent 70%);
}

.room-stage--wall-garden .room-stage__wall {
  background-color: var(--pr-wall-garden);
  background-image:
    radial-gradient(circle at 12px 14px, rgba(143, 211, 199, 0.16) 2px, transparent 3px),
    radial-gradient(circle at 34px 30px, rgba(143, 211, 199, 0.1) 2px, transparent 3px);
  background-size: 56px 56px;
}

.room-stage--wall-star .room-stage__wall {
  background-color: var(--pr-wall-star);
  background-image:
    radial-gradient(1px 1px at 20px 24px, rgba(244, 241, 232, 0.5), transparent),
    radial-gradient(1px 1px at 64px 58px, rgba(242, 193, 78, 0.5), transparent),
    radial-gradient(1px 1px at 108px 30px, rgba(122, 167, 255, 0.45), transparent);
  background-size: 140px 100px;
}

.room-stage--floor-wood .room-stage__floor {
  background-color: var(--pr-floor-wood);
  background-image:
    repeating-linear-gradient(90deg, rgba(0, 0, 0, 0.16) 0 2px, transparent 2px 78px),
    repeating-linear-gradient(0deg, rgba(255, 255, 255, 0.04) 0 2px, transparent 2px 22px);
}

.room-stage--floor-tile .room-stage__floor {
  background-color: var(--pr-floor-tile);
  background-image:
    linear-gradient(rgba(255, 255, 255, 0.06) 2px, transparent 2px),
    linear-gradient(90deg, rgba(255, 255, 255, 0.06) 2px, transparent 2px);
  background-size: 32px 32px;
}

.room-stage--floor-carpet .room-stage__floor {
  background-color: var(--pr-floor-carpet);
  background-image: radial-gradient(rgba(255, 255, 255, 0.08) 1px, transparent 1px);
  background-size: 10px 10px;
}

.room-stage--floor-grass .room-stage__floor {
  background-color: var(--pr-floor-grass);
  background-image:
    radial-gradient(rgba(143, 211, 199, 0.14) 1px, transparent 1px),
    radial-gradient(rgba(244, 241, 232, 0.06) 1px, transparent 1px);
  background-size:
    12px 12px,
    18px 18px;
  background-position:
    0 0,
    6px 8px;
}

.room-stage__grid {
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

.room-stage--camera .room-placement {
  cursor: default;
}

.room-placement__sprite {
  width: 100%;
  height: 100%;
  object-fit: contain;
  image-rendering: pixelated;
  pointer-events: none;
}

.room-placement--selected {
  outline: 2px solid var(--pr-lamp);
  outline-offset: 2px;
  background: rgba(242, 193, 78, 0.08);
}

.room-stage__move-marker {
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
  animation: room-move-marker 900ms steps(3) forwards;
}

.room-stage__move-marker::after {
  content: '';
  position: absolute;
  inset: 34%;
  background: var(--pr-mint);
}

.room-stage__pet {
  position: absolute;
  left: 63%;
  bottom: 13%;
  width: 9%;
  /* 时段叠层(500) 之上、气泡在宠物内部再高一层 */
  z-index: 510;
  pointer-events: none;
}

.room-stage__pet--pose {
  bottom: auto;
  transform: translate(-50%, -100%);
  transition:
    left 200ms linear,
    top 200ms linear;
}

.room-stage__pet--pose :deep(.pet-bubble) {
  /*
   * 气泡是宠物 wrapper 的绝对定位子元素（不参与布局），
   * wrapper 的 bottom 固定在格子底部，避免气泡出现时宠物下沉。
   */
  position: absolute;
  left: 50%;
  bottom: calc(100% + var(--pr-space-2));
  transform: translateX(-50%);
}

@keyframes room-move-marker {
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
  .room-stage__pet--pose {
    transition: none;
  }

  .room-stage__move-marker {
    animation: none;
  }
}

@media (max-width: 640px) {
  .room-stage__pet {
    width: 12%;
  }
}
</style>
