<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'
import type { PetPose } from '@/lib/petPose'
import type { DayPhase } from '@/lib/dayPhase'
import type { Cell, WorldProposal, WorldScene } from '@/types/world'
import PetActor from '@/components/room/PetActor.vue'
import PetBubble from '@/components/room/PetBubble.vue'
import DayPhaseOverlay from '@/components/room/DayPhaseOverlay.vue'
import WorldAsset from './WorldAsset.vue'
import { spotLabelPriority, useSpotLabelFit } from './lib/spotLabelFit'

const props = defineProps<{
  scene: WorldScene
  pose: PetPose | null
  petName: string
  petMood: number
  phase: DayPhase
  preview?: WorldProposal | null
  choosing?: boolean
  selectedId?: string | null
  camera?: boolean
  stargazingEnabled?: boolean
}>()
const emit = defineEmits<{
  cell: [Cell]
  placement: [string]
  activity: [string]
  portal: [string]
}>()
const placements = computed(() => props.scene.placements.filter((item) => item.active))
const starDisabled = computed(() => props.stargazingEnabled === false)
const hasStargazingSpot = computed(() => props.scene.hotspots.some((spot) => spot.type === 'STARGAZE'))
/** 热点标签避让：与 pixi 舞台同一套逻辑，窄屏只隐藏放不下的文字，不缩字号。 */
const stage = ref<HTMLElement | null>(null)
const spotLabelEls = ref<(HTMLElement | null)[] | null>(null)
const { placements: spotLabelPlacements, refresh: refreshSpotLabels } = useSpotLabelFit(stage, spotLabelEls, {
  priority: (index) => spotLabelPriority(props.scene.hotspots[index]?.type),
})
watch([() => props.scene.code, () => props.camera, starDisabled], () => {
  void nextTick(refreshSpotLabels)
})
const poseStyle = computed(() =>
  props.pose
    ? {
        left: `${((props.pose.x + 0.5) / props.scene.width) * 100}%`,
        top: `${((props.pose.y + 1) / props.scene.height) * 100}%`,
      }
    : {},
)
function footprint(item: { x: number; y: number; width: number; height: number }) {
  return {
    left: `${(item.x / props.scene.width) * 100}%`,
    top: `${(item.y / props.scene.height) * 100}%`,
    width: `${(item.width / props.scene.width) * 100}%`,
    height: `${(item.height / props.scene.height) * 100}%`,
  }
}
function point(item: Cell) {
  return {
    left: `${((item.x + 0.5) / props.scene.width) * 100}%`,
    top: `${((item.y + 0.5) / props.scene.height) * 100}%`,
  }
}
function clickStage(event: MouseEvent) {
  if (props.camera || (event.target as HTMLElement).closest('button')) return
  const rect = (event.currentTarget as HTMLElement).getBoundingClientRect()
  emit('cell', {
    x: Math.min(
      props.scene.width - 1,
      Math.floor(((event.clientX - rect.left) / rect.width) * props.scene.width),
    ),
    y: Math.min(
      props.scene.height - 1,
      Math.floor(((event.clientY - rect.top) / rect.height) * props.scene.height),
    ),
  })
}
</script>

<template>
  <div
    ref="stage"
    class="outdoor"
    :class="[
      'outdoor--' + scene.code.toLowerCase(),
      { 'outdoor--choosing': choosing, 'outdoor--camera': camera },
    ]"
    :aria-label="scene.name + '像素场景'"
    @click="clickStage"
  >
    <svg
      class="outdoor__landscape"
      viewBox="0 0 200 140"
      preserveAspectRatio="none"
      shape-rendering="crispEdges"
      aria-hidden="true"
    >
      <defs>
        <pattern id="world-grass" width="17" height="13" patternUnits="userSpaceOnUse">
          <rect width="17" height="13" fill="#42694b" />
          <path d="M3 8h1v2h1V7h1M12 3h2v1h-2M9 12h2" stroke="#638159" stroke-width=".8" />
        </pattern>
        <pattern id="world-sand" width="23" height="17" patternUnits="userSpaceOnUse">
          <rect width="23" height="17" fill="#c7ae7f" />
          <path d="M4 8h2M15 2h1M19 13h2M11 12h1" stroke="#a78f6e" stroke-width="1" />
        </pattern>
        <pattern id="world-water" width="35" height="18" patternUnits="userSpaceOnUse">
          <rect width="35" height="18" fill="#396f7d" />
          <path d="M3 7h12m9 8h11M18 2h9" stroke="#77aaa4" stroke-width="1" />
        </pattern>
      </defs>
      <g v-if="scene.code === 'GARDEN'">
        <rect width="200" height="140" fill="url(#world-grass)" />
        <path
          d="M0 81h51V67h48V49h44V0h17v56h-51v23H64v17H0zM93 73h17v67H93zM103 93h97v16h-97z"
          fill="#a6a180"
        />
        <path
          d="M0 83h51m2-12h46m0 8V54m15 45h86M99 115v25"
          stroke="#c5bea0"
          stroke-width="2"
          stroke-dasharray="6 9"
        />
        <path d="M4 13h129m36 0h27" stroke="#5e4c39" stroke-width="3" />
        <path
          d="M7 6v15m12-15v15m12-15v15m12-15v15m12-15v15m12-15v15m12-15v15m12-15v15m12-15v15m12-15v15m12-15v15m48-15v15m12-15v15m12-15v15"
          stroke="#b59c6a"
          stroke-width="3"
        />
        <g
          v-for="(tree, i) in [
            { x: 15, y: 27 },
            { x: 165, y: 28 },
            { x: 177, y: 113 },
            { x: 22, y: 110 },
          ]"
          :key="i"
          :transform="`translate(${tree.x} ${tree.y})`"
        >
          <path d="M8 15h5v16H8z" fill="#775139" />
          <path d="M3 8h16v4h5v12H-2V12h5z" fill="#254b39" />
          <path d="M2 4h17v15H-2V9h4z" fill="#467854" />
          <path d="M7 1h7v4H7zM0 9h7v4H0z" fill="#7a9a64" />
          <path d="M5 12h3v3H5zM15 8h3v3h-3z" fill="#e6af76" />
        </g>
        <path d="M58 23h55v20H58zM59 46h23v9H59z" fill="#5e5140" />
        <path
          v-for="x in [62, 72, 82, 92, 102]"
          :key="x"
          :d="`M${x} 38v-9m-3 4h6`"
          stroke="#9ab76f"
          stroke-width="2"
        />
        <path
          d="M65 28h3v3h-3zM75 26h3v3h-3zM85 29h3v3h-3zM95 26h3v3h-3zM105 28h3v3h-3z"
          fill="#e9b096"
        />
        <path
          d="M115 116h31v11h-31zM118 127v6m25-6v6"
          fill="#b38e61"
          stroke="#795a40"
          stroke-width="2"
        />
        <path d="M117 118h27m-27 4h27" stroke="#e0b57a" stroke-width="1" />
      </g>
      <g v-else>
        <rect width="200" height="140" fill="url(#world-sand)" />
        <path d="M88 0h112v102h-14V87h-17V71h-22V55h-18V38h-23V19H88z" fill="#e4d5ab" />
        <path d="M104 0h96v87h-15V72h-19V56h-18V39h-23V20h-21z" fill="url(#world-water)" />
        <path
          class="outdoor__wave"
          d="M103 4h10v14h16v18h21v16h20v16h18v16h12"
          stroke="#d1e6d1"
          stroke-width="3"
        />
        <path d="M139 2h61v47h-13V34h-19V19h-29z" fill="#325b70" />
        <path d="M2 99h39v8h47v10h34v23H0z" fill="#b59e73" />
        <path
          d="M0 105h36v8h46v11h31v16"
          stroke="#e0cb9e"
          stroke-width="2"
          stroke-dasharray="3 6"
        />
        <g transform="translate(17 16)">
          <path d="M8 14h4v27H8z" fill="#72553b" />
          <path d="M0 14h27V8h-5V4H6v4H0z" fill="#749365" />
          <path d="M2 15h7v5H2zM17 13h9v5h-9z" fill="#4e7858" />
        </g>
        <path d="M58 41h13v5h-3v4h-7v-4h-3zM143 104h10v4h-2v3h-6v-3h-2z" fill="#f1ddbc" />
        <path d="m65 42 1 6m81 57 1 4" stroke="#bb9c88" />
        <path d="M154 125h22v8h-24v-5h2zM177 115h10v12h-10z" fill="#7a8277" />
        <path d="M155 125h17v3h-17zM179 115h6v3h-6z" fill="#a7ac95" />
        <path d="M77 66h3v3h-3zM78 63v9m-4-4h9" stroke="#c4886f" stroke-width="2" />
      </g>
    </svg>
    <div
      v-if="choosing"
      class="outdoor__grid"
      aria-hidden="true"
      :style="{ '--cols': scene.width, '--rows': scene.height }"
    />
    <button
      v-for="item in placements"
      :key="item.id"
      class="outdoor__placement"
      :class="{ 'outdoor__placement--selected': selectedId === item.id }"
      :style="footprint(item)"
      :aria-label="item.name + '，查看或调整'"
      :disabled="camera"
      @click.stop="emit('placement', item.id)"
    >
      <WorldAsset :template="item.template" />
    </button>
    <button
      v-for="(spot, index) in scene.hotspots"
      v-show="!camera"
      :key="spot.type+'-'+index"
      class="outdoor__spot"
      :style="point(spot)"
      :aria-label="spot.name"
      :title="spot.type === 'STARGAZE' && starDisabled ? '夜幕降下后才能一起看星星' : spot.name"
      :aria-disabled="spot.type === 'STARGAZE' && starDisabled ? 'true' : undefined"
      :aria-describedby="spot.type === 'STARGAZE' && starDisabled ? 'stargaze-disabled-hint' : undefined"
      @click.stop="spot.type === 'STARGAZE' && starDisabled ? undefined : emit('activity', spot.type)"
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
      :style="point(portal)"
      :aria-label="'陪她去' + { HOME: '小屋', GARDEN: '花园', BEACH: '海边' }[portal.target]"
      @click.stop="emit('portal', portal.target)"
    >
      <span aria-hidden="true">↗</span>
    </button>
    <div v-if="preview" class="outdoor__preview" :style="footprint(preview)">
      <WorldAsset :template="preview.template" /><span
        >{{ preview.width }}×{{ preview.height }}</span
      >
    </div>
    <DayPhaseOverlay :phase="phase" />
    <div v-if="pose" class="outdoor__pet" :style="poseStyle">
      <PetBubble v-if="pose.bubble" :text="pose.bubble" /><PetActor
        :form="pose?.form"
        :clip="pose?.clip"
        :name="petName"
        :mood="petMood"
        :state="pose.state"
        :facing="pose.facing"
      />
    </div>
    <span class="outdoor__caption" aria-hidden="true">{{
      scene.code === 'GARDEN' ? 'THE LITTLE GARDEN' : 'A QUIET SHORE'
    }}</span>
  </div>
</template>

<style scoped>
.outdoor {
  position: relative;
  isolation: isolate;
  width: 100%;
  aspect-ratio: 20/14;
  border: 2px solid var(--pr-line-strong);
  overflow: hidden;
  background: #42694b;
  box-shadow: 6px 6px 0 #0005;
  user-select: none;
}
.outdoor__landscape {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  image-rendering: pixelated;
  pointer-events: none;
}
.outdoor__grid {
  position: absolute;
  inset: 0;
  z-index: 30;
  background-image:
    linear-gradient(#f4f1e835 1px, transparent 1px),
    linear-gradient(90deg, #f4f1e835 1px, transparent 1px);
  background-size: calc(100% / var(--cols)) calc(100% / var(--rows));
  pointer-events: none;
}
.outdoor--choosing {
  cursor: crosshair;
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
/* 避让布局的四个方位（与 pixi 舞台共用 useSpotLabelFit 的结论） */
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
.outdoor__preview .world-asset {
  opacity: 0.7;
}
.outdoor__preview span {
  position: absolute;
  bottom: -20px;
  left: 0;
  background: var(--pr-bg-deep);
  color: var(--pr-lamp);
  font: 13px var(--pr-font-display);
  padding: 2px 4px;
}
.outdoor__pet {
  position: absolute;
  z-index: 510;
  width: 9%;
  transform: translate(-50%, -100%);
  pointer-events: none;
}
.outdoor__caption {
  position: absolute;
  bottom: 9px;
  left: 10px;
  z-index: 501;
  font: 12px var(--pr-font-display);
  letter-spacing: 0.15em;
  color: #f2e5c6bb;
  pointer-events: none;
}
.outdoor__wave {
  animation: wave-tide 5s steps(3) infinite;
}
@keyframes wave-tide {
  50% {
    transform: translate(-2px, 2px);
    opacity: 0.6;
  }
}
@media (max-width: 640px) {
  .outdoor__pet {
    width: 12%;
  }
  .outdoor__spot-label {
    font-size: 12px;
  }
  .outdoor__caption {
    font-size: 12px;
  }
}
@media (prefers-reduced-motion: reduce) {
  .outdoor__wave {
    animation: none;
  }
}
</style>
