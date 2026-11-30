<script setup lang="ts">
import { computed } from 'vue'
import { PET_SHEETS, type PetClipName, type PetKind } from './liveData'

/**
 * 精灵表宠物（首页 / 登录页用）：
 * - 只播 public/pet/*.json 里的第一行「朝下」剪辑，不引入 pixi，纯 background-position 逐帧；
 * - 逐帧用 steps() 量化，符合全站「位移/尺寸用 steps」的动效规范；
 * - 尺寸由父级 --px（一个原始像素 = 多少 CSS 像素）决定；fluid=false 时按 scale 固定像素。
 */
const props = withDefaults(
  defineProps<{
    kind?: PetKind
    clip?: PetClipName
    /** true：跟随父级的 --px（容器查询单位），房间舞台里自动按比例缩放 */
    fluid?: boolean
    /** fluid=false 时，一个原始像素对应多少 CSS 像素 */
    scale?: number
    /** 水平翻转（向左走） */
    flip?: boolean
  }>(),
  {
    kind: 'humanoid',
    clip: 'idle',
    fluid: true,
    scale: 1,
    flip: false,
  },
)

const sheet = computed(() => PET_SHEETS[props.kind])
const frames = computed(() => sheet.value.clips[props.clip])

const style = computed(() => {
  const current = sheet.value
  const clip = frames.value
  return {
    '--pet-sheet': `url(${current.src})`,
    '--pet-fw': String(current.frameW),
    '--pet-fh': String(current.frameH),
    '--pet-cols': String(current.cols),
    '--pet-row': String(current.row),
    '--pet-from': String(clip.from),
    '--pet-count': String(clip.count),
    '--pet-unit': props.fluid ? 'var(--px, 1px)' : `${props.scale}px`,
    '--pet-dur': `${(clip.count / current.fps).toFixed(2)}s`,
  }
})
</script>

<template>
  <span class="live-pet" :class="{ 'is-flipped': flip }" :style="style" :data-clip="clip">
    <span class="live-pet__frame" aria-hidden="true" />
  </span>
</template>

<style scoped>
.live-pet {
  display: inline-block;
  width: calc(var(--pet-fw) * var(--pet-unit));
  height: calc(var(--pet-fh) * var(--pet-unit));
  transform-origin: 50% 100%;
}

.live-pet.is-flipped {
  transform: scaleX(-1);
}

.live-pet__frame {
  display: block;
  width: 100%;
  height: 100%;
  background-image: var(--pet-sheet);
  background-repeat: no-repeat;
  background-size: calc(var(--pet-cols) * var(--pet-fw) * var(--pet-unit)) auto;
  /* 静态兜底：reduced-motion 时停在该剪辑的第一帧 */
  background-position: calc(var(--pet-from) * var(--pet-fw) * var(--pet-unit) * -1)
    calc(var(--pet-row) * var(--pet-fh) * var(--pet-unit) * -1);
  image-rendering: pixelated;
  animation: live-pet-clip var(--pet-dur) steps(var(--pet-count, 4), end) infinite;
}

@keyframes live-pet-clip {
  from {
    background-position-x: calc(var(--pet-from) * var(--pet-fw) * var(--pet-unit) * -1);
  }
  to {
    background-position-x: calc(
      (var(--pet-from) + var(--pet-count)) * var(--pet-fw) * var(--pet-unit) * -1
    );
  }
}

@media (prefers-reduced-motion: reduce) {
  .live-pet__frame {
    animation: none;
  }
}
</style>
