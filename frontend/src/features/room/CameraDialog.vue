<script setup lang="ts">
import { onBeforeUnmount, ref, watch } from 'vue'
import { finishPhoto } from '@/scene/core/photo'
import AppDialog from '@/components/ui/AppDialog.vue'
import AppButton from '@/components/ui/AppButton.vue'
import AppInput from '@/components/ui/AppInput.vue'
import AppTextarea from '@/components/ui/AppTextarea.vue'
import CameraFrame from '@/components/room/CameraFrame.vue'
import RoomStage from '@/components/room/RoomStage.vue'
import RoomStagePixi from '@/scene/integrations/RoomStagePixi.vue'
import { currentPixiScene } from '@/scene/pixiFlag'
import { mediaApi } from '@/api/media'
import { communityApi } from '@/api/community'
import { useUiStore } from '@/stores/ui'
import { errorMessage } from '@/lib/errors'
import type { Room } from '@/types/room'
import type { PlacementDraft } from '@/types/room'
import type { PixelComponent } from '@/types/component'
import type { Pet } from '@/types/pet'
import type { WorldEnvironment } from '@/types/world'
import type { DayPhase } from '@/lib/dayPhase'
import type { PetPose } from '@/lib/petPose'

const props = defineProps<{
  room: Room | null
  pet: Pet | null
  placements: PlacementDraft[]
  components: PixelComponent[]
  wallStyle: string
  floorStyle: string
  /** 打开相机时冻结的时段，保证取景与成片一致。 */
  dayPhase: DayPhase
  /** 打开相机时冻结的宠物姿态（气泡也会一起进画面）。 */
  petPose: PetPose | null
  /** The whale is only photographed here when she was actually in this scene. */
  showPet?: boolean
  /** 房间当前环境/天气（M1c）：pixi 舞台据此换天空与光照；legacy 路径忽略。 */
  environment?: WorldEnvironment | null
}>()

const emit = defineEmits<{ published: [postId: number] }>()

const open = defineModel<boolean>('open', { default: false })
const ui = useUiStore()

const captureRoot = ref<HTMLElement | null>(null)
/** M1c：pixi 渲染器在相机对话框里也用 Pixi，并改用 extract 截图（不是 DOM 截图）。 */
const pixiRenderer = currentPixiScene()
const pixiStageRef = ref<InstanceType<typeof RoomStagePixi> | null>(null)
const step = ref<'capture' | 'preview' | 'publish'>('capture')
const frame = ref<'night' | 'lamp' | 'sticker'>('night')
const includeName=ref(true)
const previewUrl = ref('')
const imageBlob = ref<Blob | null>(null)
const busy = ref(false)
const errorText = ref('')
const title = ref('')
const caption = ref('')
const postType = ref<'MOMENT' | 'ROOM'>('MOMENT')

const frames = [
  { id: 'night', label: '深夜蓝框' },
  { id: 'lamp', label: '暖灯框' },
  { id: 'sticker', label: '拼贴框' },
] as const

watch(open, (value) => {
  if (value) {
    step.value = 'capture'
    busy.value = false
    errorText.value = ''
    title.value = '小鲸的夜灯角落'
    caption.value = '今天把房间重新布置了一下。'
    postType.value = 'MOMENT'
    revokePreview()
    imageBlob.value = null
  } else {
    revokePreview()
  }
})

function revokePreview() {
  if (previewUrl.value) {
    URL.revokeObjectURL(previewUrl.value)
    previewUrl.value = ''
  }
}

async function capture() {
  busy.value = true
  errorText.value = ''
  try {
    // M1c：pixi 路径直接 extract 相机取景（纯 canvas 场景，不含 DOM 气泡/名字）；legacy 保留 html-to-image
    let blob: Blob | null
    if (pixiRenderer) {
      blob = (await pixiStageRef.value?.capture()) ?? null
    } else {
      const node = captureRoot.value
      if (!node) return
      const { toBlob } = await import('html-to-image')
      blob = await toBlob(node, {
        pixelRatio: 2,
        backgroundColor: '#10131a',
        cacheBust: true,
      })
    }
    if (!blob) throw new Error('图片生成失败，请重试')
    blob=await finishPhoto(blob,{frame:frame.value,name:includeName.value?props.pet?.name:undefined})
    imageBlob.value = blob
    revokePreview()
    previewUrl.value = URL.createObjectURL(blob)
    step.value = 'preview'
  } catch (error) {
    errorText.value = errorMessage(error)
  } finally {
    busy.value = false
  }
}

function retake() {
  step.value = 'capture'
}

function toPublish() {
  if (!imageBlob.value) return
  step.value = 'publish'
}

async function publish() {
  if (!props.room || !imageBlob.value) return
  if (!title.value.trim()) {
    errorText.value = '请填写标题'
    return
  }
  busy.value = true
  errorText.value = ''
  try {
    const media = await mediaApi.upload(imageBlob.value, 'POST', 'pixroom-shot.png')
    const post = await communityApi.create({
      type: postType.value,
      title: title.value.trim(),
      caption: caption.value.trim(),
      roomId: props.room.id,
      mediaId: media.id,
      petId: props.pet?.id ?? null,
    })
    ui.toast('发布成功，已经出现在探索页', 'success')
    emit('published', post.id)
    open.value = false
  } catch (error) {
    errorText.value = errorMessage(error)
  } finally {
    busy.value = false
  }
}

onBeforeUnmount(revokePreview)
</script>

<template>
  <AppDialog v-model:open="open" title="房间相机" description="把宠物和房间拍成一张可以分享的照片" width="min(860px, 96vw)">
    <div class="camera">
      <div v-if="step === 'capture'" class="camera__capture">
        <div ref="captureRoot" class="camera__shot">
          <CameraFrame :frame="frame" :label="'房间取景 · ' + (frames.find((item) => item.id === frame)?.label ?? '')">
            <RoomStagePixi
              v-if="pixiRenderer"
              ref="pixiStageRef"
              :width="room?.width ?? 24"
              :height="room?.height ?? 16"
              :wall-style="wallStyle"
              :floor-style="floorStyle"
              :placements="placements"
              :components="components"
              :show-pet="showPet !== false"
              :pet-name="pet?.name"
              :pet-mood="pet?.mood"
              :camera-mode="true"
              :day-phase="dayPhase"
              :pet-pose="petPose"
              :environment="environment"
            />
            <RoomStage
              v-else
              :width="room?.width ?? 24"
              :height="room?.height ?? 16"
              :wall-style="wallStyle"
              :floor-style="floorStyle"
              :placements="placements"
              :components="components"
              :show-pet="showPet !== false"
              :pet-name="pet?.name"
              :pet-mood="pet?.mood"
              :camera-mode="true"
              :day-phase="dayPhase"
              :pet-pose="petPose"
            />
          </CameraFrame>
        </div>
        <div class="camera__frames" role="group" aria-label="相框选择">
          <button
            v-for="item in frames"
            :key="item.id"
            class="camera__frame-button"
            :class="{ 'camera__frame-button--active': frame === item.id }"
            type="button"
            @click="frame = item.id"
          >
            {{ item.label }}
          </button>
        </div>
        <label class="camera__hint"><input v-model="includeName" type="checkbox" /> 照片叠加宠物名字与所选相框</label>
        <p class="camera__hint">成片记录场景与宠物；临时对话气泡不会印在照片上。</p>
      </div>

      <div v-else class="camera__preview">
        <img :src="previewUrl" alt="房间照片预览" class="camera__preview-image pixelated" />
      </div>

      <div v-if="step === 'publish'" class="camera__form">
        <div class="camera__types" role="group" aria-label="发布类型">
          <button
            class="camera__type"
            :class="{ 'camera__type--active': postType === 'MOMENT' }"
            type="button"
            @click="postType = 'MOMENT'"
          >
            作为「瞬间」发布
          </button>
          <button
            class="camera__type"
            :class="{ 'camera__type--active': postType === 'ROOM' }"
            type="button"
            @click="postType = 'ROOM'"
          >
            作为「房间」发布
          </button>
        </div>
        <AppInput v-model="title" label="标题" :maxlength="60" placeholder="给这张照片起个名字" />
        <AppTextarea v-model="caption" label="文案（可选）" :maxlength="500" :rows="3" placeholder="写点什么……" />
      </div>

      <p v-if="errorText" class="camera__error" role="alert">{{ errorText }}</p>
    </div>

    <template #footer>
      <div class="camera__actions">
        <AppButton v-if="step === 'capture'" variant="ghost" @click="open = false">取消</AppButton>
        <AppButton v-if="step === 'capture'" :loading="busy" @click="capture">拍照</AppButton>
        <AppButton v-if="step === 'preview'" variant="ghost" @click="retake">重新取景</AppButton>
        <AppButton v-if="step === 'preview'" @click="toPublish">下一步：写文案</AppButton>
        <AppButton v-if="step === 'publish'" variant="ghost" @click="step = 'preview'">上一步</AppButton>
        <AppButton v-if="step === 'publish'" :loading="busy" @click="publish">发布到社区</AppButton>
      </div>
    </template>
  </AppDialog>
</template>

<style scoped>
.camera {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-4);
}

.camera__shot {
  padding: var(--pr-space-3);
  background: var(--pr-bg-deep);
  border: 2px solid var(--pr-line);
}

.camera__frames {
  display: flex;
  gap: var(--pr-space-2);
  margin-top: var(--pr-space-3);
}

.camera__frame-button {
  padding: 6px 10px;
  border: 2px solid var(--pr-line);
  color: var(--pr-muted);
  font-family: var(--pr-font-display);
  font-size: 12px;
}

.camera__frame-button--active {
  border-color: var(--pr-lamp);
  color: var(--pr-lamp);
}

.camera__preview {
  display: grid;
  place-items: center;
  padding: var(--pr-space-3);
  background: var(--pr-bg-deep);
  border: 2px solid var(--pr-line);
}

.camera__preview-image {
  max-height: 52vh;
  border: 2px solid var(--pr-line-strong);
  object-fit: contain;
  image-rendering: pixelated;
}

.camera__types {
  display: flex;
  gap: var(--pr-space-2);
}

.camera__type {
  flex: 1;
  padding: 8px;
  border: 2px solid var(--pr-line);
  color: var(--pr-muted);
  font-family: var(--pr-font-display);
  font-size: 13px;
}

.camera__type--active {
  border-color: var(--pr-mint);
  color: var(--pr-mint);
  background: rgba(143, 211, 199, 0.08);
}

.camera__form {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-3);
}

.camera__error {
  padding: 8px 10px;
  border: 2px solid rgba(239, 107, 107, 0.5);
  color: var(--pr-danger);
  font-size: 13px;
}

.camera__actions {
  display: flex;
  justify-content: flex-end;
  gap: var(--pr-space-2);
}
</style>
