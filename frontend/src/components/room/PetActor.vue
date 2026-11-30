<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { atlasColumns, atlasFrames, loadPetAtlas, petAtlasImage, petClip, petDisplayFacing, type PetAtlas, type PetForm } from '@/scene/core/petAtlas'
import { PET_STATE_LABELS } from '@/lib/petPose'
import type { PetFacing, PetState } from '@/lib/petPose'

const props = withDefaults(
  defineProps<{
    name?: string
    mood?: number
    small?: boolean
    state?: PetState
    facing?: PetFacing
    form?: PetForm
    clip?: string | null
  }>(),
  { name: '小鲸', mood: 70, small: false, state: 'IDLE', facing: 'right' },
)

const stateLabel = computed(() => PET_STATE_LABELS[props.state])
const resource = ref<{ form: PetForm; atlas: PetAtlas } | null>(null)
const frame = ref(0), reaction = ref(false)
let tick:ReturnType<typeof setInterval>|undefined, reactionTimer:ReturnType<typeof setTimeout>|undefined
let lastReaction=-Infinity

async function loadSprite(form: PetForm) {
  const atlas = await loadPetAtlas(form)
  const image = new Image()
  image.src = petAtlasImage(form)
  await image.decode()
  if (image.naturalWidth !== atlasColumns(atlas) * atlas.frameWidth ||
      image.naturalHeight !== atlas.rows.length * atlas.frameHeight) throw new Error('Invalid pet sheet')
  return { form, atlas }
}

watch(() => props.form ?? 'WHALE', async (form, _, onCleanup) => {
  let active = true
  onCleanup(() => { active = false })
  resource.value = null
  try {
    const sprite = await loadSprite(form).catch(error => {
      if (form === 'HUMANOID' && active) return loadSprite('WHALE')
      throw error
    })
    if (active) resource.value = sprite
  } catch {
    // The legacy sheet remains available through CSS.
  }
}, { immediate: true })

watch(resource, value => {
  clearInterval(tick)
  frame.value = 0
  if (!value) return
  const motion = window.matchMedia('(prefers-reduced-motion: reduce)')
  tick = setInterval(() => {
    if (motion.matches) frame.value = 0
    else if (!document.hidden) frame.value++
  }, 1000 / value.atlas.fps)
})
onBeforeUnmount(()=>{clearInterval(tick);clearTimeout(reactionTimer)})
function greet(){if(performance.now()-lastReaction<1500)return;lastReaction=performance.now();frame.value=0;reaction.value=true;clearTimeout(reactionTimer);reactionTimer=setTimeout(()=>reaction.value=false,1200)}
watch(() => [props.clip, props.state, props.facing, reaction.value], () => { frame.value = 0 })
const spriteStyle = computed(() => {
  if (!resource.value) return undefined
  const { form, atlas } = resource.value
  const facing = petDisplayFacing({ ...props, form, performing: !!props.clip })
  const sequence = atlasFrames(atlas, facing, petClip({ state: props.state, clip: reaction.value ? 'wave' : props.clip }))
  const count = sequence.columns.length
  const column = sequence.columns[sequence.clip.loop ? frame.value % count : Math.min(frame.value, count - 1)]!
  const columns = atlasColumns(atlas)
  const rows = atlas.rows.length
  return {
    backgroundImage: `url(${petAtlasImage(form)})`,
    backgroundSize: `${columns * 100}% ${rows * 100}%`,
    backgroundPosition: `${column / Math.max(1, columns - 1) * 100}% ${sequence.row / Math.max(1, rows - 1) * 100}%`,
    aspectRatio: `${atlas.frameWidth} / ${atlas.frameHeight}`,
    animation: 'none',
    transform: sequence.mirror ? 'scaleX(-1)' : 'none',
  }
})
</script>

<template>
  <div
    class="pet-actor"
    role="button" tabindex="0" :aria-label="'和'+name+'打招呼'"
    @click.stop="greet" @keydown.enter.prevent="greet" @keydown.space.prevent="greet"
    :class="[
      'pet-actor--' + state.toLowerCase(),
      'pet-actor--facing-' + facing,
      { 'pet-actor--small': small, 'pet-actor--whale-atlas': resource?.form === 'WHALE' },
    ]"
    :title="name + '（' + stateLabel + '，心情 ' + mood + '）'"
  >
    <span v-if="state === 'SLEEP'" class="pet-actor__zzz" aria-hidden="true">Zzz</span>
    <span v-if="reaction" class="pet-actor__hello" role="status">你好呀！</span>
    <div
      class="pet-actor__sprite"
      :style="spriteStyle"
      role="img"
      :aria-label="name + ' 的像素精灵，' + stateLabel"
    />
    <span v-if="!small" class="pet-actor__name">{{ name }}</span>
  </div>
</template>

<style scoped>
.pet-actor {
  position: relative;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 2px;
  animation: pet-bob 1.6s steps(2) infinite;
}
.pet-actor:focus-visible{outline:2px solid var(--pr-mint);outline-offset:4px}.pet-actor__hello{position:absolute;bottom:100%;padding:4px 8px;white-space:nowrap;background:var(--pr-bg-deep);color:var(--pr-text);border:1px solid var(--pr-mint)}

.pet-actor--small {
  width: 44px;
}

.pet-actor__sprite {
  width: 100%;
  aspect-ratio: 1;
  background-image: url('/sprites/pet-whale.png');
  background-repeat: no-repeat;
  background-size: 400% 100%;
  image-rendering: pixelated;
  animation: pet-frames 0.9s steps(1) infinite;
  filter: drop-shadow(0 4px 0 rgba(0, 0, 0, 0.35));
  transition: transform 120ms steps(2);
}

/* 朝向：左右翻转；上下用轻微位移暗示 */
.pet-actor--facing-left .pet-actor__sprite {
  transform: scaleX(-1);
}

.pet-actor--facing-up .pet-actor__sprite {
  transform: translateY(-2px);
}

.pet-actor--facing-down .pet-actor__sprite {
  transform: translateY(1px);
}

/* 走路：更快的摆动与帧动画 */
.pet-actor--walk {
  animation: pet-bob 0.5s steps(2) infinite;
}

.pet-actor--walk .pet-actor__sprite {
  animation-duration: 0.45s;
}

/* 睡觉：变暗、静止，头顶飘 Zzz */
.pet-actor--sleep {
  animation: none;
}

.pet-actor--sleep .pet-actor__sprite {
  animation: none;
  background-position: 0 0;
  opacity: 0.62;
}

.pet-actor--sleep .pet-actor__name {
  color: var(--pr-muted-2);
}

.pet-actor__zzz {
  position: absolute;
  top: -10px;
  right: -6px;
  color: var(--pr-mint);
  font-family: var(--pr-font-display);
  font-size: 12px;
  letter-spacing: 0.08em;
  text-shadow: 1px 1px 0 var(--pr-bg-deep);
  animation: pet-zzz 2.4s steps(3) infinite;
}

/* 说话：轻轻点头 */
.pet-actor--talk {
  animation: pet-bob 0.8s steps(2) infinite;
}

.pet-actor--whale-atlas {
  animation: none;
}

.pet-actor--whale-atlas .pet-actor__sprite {
  opacity: 1;
}

.pet-actor__name {
  padding: 1px 6px;
  background: var(--pr-bg-deep);
  border: 1px solid var(--pr-line);
  color: var(--pr-mint);
  font-family: var(--pr-font-display);
  font-size: 12px;
  white-space: nowrap;
}

@keyframes pet-frames {
  0%,
  24% {
    background-position: 0% 0;
  }
  25%,
  49% {
    background-position: 33.333% 0;
  }
  50%,
  74% {
    background-position: 66.667% 0;
  }
  75%,
  100% {
    background-position: 100% 0;
  }
}

@keyframes pet-bob {
  0%,
  100% {
    transform: translateY(0);
  }
  50% {
    transform: translateY(-2px);
  }
}

@keyframes pet-zzz {
  0% {
    opacity: 0.35;
    transform: translateY(2px);
  }
  50% {
    opacity: 1;
    transform: translateY(-2px);
  }
  100% {
    opacity: 0.35;
    transform: translateY(2px);
  }
}

@media (prefers-reduced-motion: reduce) {
  .pet-actor,
  .pet-actor__sprite,
  .pet-actor__zzz {
    animation: none;
  }
}
</style>
