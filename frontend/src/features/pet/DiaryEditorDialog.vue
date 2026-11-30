<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useQuery } from '@tanstack/vue-query'
import AppDialog from '@/components/ui/AppDialog.vue'
import AppButton from '@/components/ui/AppButton.vue'
import AppInput from '@/components/ui/AppInput.vue'
import AppTextarea from '@/components/ui/AppTextarea.vue'
import AppSelect from '@/components/ui/AppSelect.vue'
import AppSpinner from '@/components/ui/AppSpinner.vue'
import AppEmpty from '@/components/ui/AppEmpty.vue'
import { communityApi } from '@/api/community'
import { mediaApi } from '@/api/media'
import { petApi } from '@/api/pet'
import { useUiStore } from '@/stores/ui'
import { errorMessage } from '@/lib/errors'
import type { DiaryMood, PetDiaryEntry } from '@/types/diary'

const emit = defineEmits<{ saved: [entry: PetDiaryEntry] }>()
const props = defineProps<{ draft?: PetDiaryEntry | null }>()
const open = defineModel<boolean>('open', { default: false })
const ui = useUiStore()

const moodOptions = [
  { value: '', label: '不记录心情' },
  { value: 'HAPPY', label: '开心' },
  { value: 'CALM', label: '平静' },
  { value: 'TIRED', label: '有点累' },
  { value: 'EXCITED', label: '兴奋' },
]

type AttachMode = 'none' | 'moment' | 'photo'

const title = ref('')
const content = ref('')
const mood = ref('')
const diaryDate = ref('')
const attachMode = ref<AttachMode>('none')
const selectedPostId = ref<number | null>(null)
const mediaId = ref<number | null>(null)
const previewUrl = ref('')
const uploading = ref(false)
const submitting = ref(false)
const error = ref('')
const fileInput = ref<HTMLInputElement | null>(null)

const myMomentsQuery = useQuery({
  queryKey: ['posts', 'mine', 'MOMENT'] as const,
  queryFn: () => communityApi.myPosts('MOMENT', 1, 30),
  enabled: computed(() => open.value && attachMode.value === 'moment'),
})
const myMoments = computed(() => myMomentsQuery.data.value?.records ?? [])

/** 共同活动生成的草稿标题以“一起听歌/一起读书/一起看星星 · …”开头，据此显示来源。 */
const draftSource = computed(() => {
  const title = props.draft?.title ?? ''
  if (title.startsWith('一起听歌')) return '听歌'
  if (title.startsWith('一起读书')) return '读书'
  if (title.startsWith('一起看星星')) return '观星'
  return '普通'
})
const dialogTitle = computed(() =>
  props.draft ? `编辑${draftSource.value}日记草稿` : '写一篇养宠日记',
)

function today() {
  const now = new Date()
  const month = String(now.getMonth() + 1).padStart(2, '0')
  const day = String(now.getDate()).padStart(2, '0')
  return now.getFullYear() + '-' + month + '-' + day
}

watch(open, (value) => {
  if (value) {
    title.value = props.draft?.title ?? ''
    content.value = props.draft?.content ?? ''
    mood.value = props.draft ? (props.draft.mood ?? '') : 'CALM'
    diaryDate.value = props.draft?.diaryDate ?? today()
    attachMode.value = props.draft?.postId ? 'moment' : props.draft?.mediaId ? 'photo' : 'none'
    selectedPostId.value = props.draft?.postId ?? null
    mediaId.value = props.draft?.mediaId ?? null
    revokePreview()
    previewUrl.value = props.draft?.coverUrl ?? ''
    error.value = ''
  }
})

function revokePreview() {
  if (previewUrl.value.startsWith('blob:')) URL.revokeObjectURL(previewUrl.value)
}

function chooseMode(mode: AttachMode) {
  attachMode.value = mode
  error.value = ''
  if (mode !== 'moment') selectedPostId.value = null
  if (mode !== 'photo') {
    mediaId.value = null
    revokePreview()
    previewUrl.value = ''
  }
}

function selectMoment(postId: number, coverUrl: string | null) {
  selectedPostId.value = postId
  revokePreview()
  previewUrl.value = coverUrl ?? ''
}

async function onFileChange(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  if (!file) return
  if (!['image/png', 'image/jpeg'].includes(file.type)) {
    error.value = '只支持 PNG / JPEG'
    input.value = ''
    return
  }
  if (file.size > 5 * 1024 * 1024) {
    error.value = '图片不能超过 5MB'
    input.value = ''
    return
  }
  uploading.value = true
  error.value = ''
  try {
    const uploaded = await mediaApi.upload(file, 'POST', 'diary.png')
    revokePreview()
    mediaId.value = uploaded.id
    previewUrl.value = uploaded.url
  } catch (e) {
    error.value = errorMessage(e)
  } finally {
    uploading.value = false
    input.value = ''
  }
}

async function submit() {
  if (!content.value.trim()) {
    error.value = '写点什么再保存吧'
    return
  }
  submitting.value = true
  error.value = ''
  try {
    const payload = {
      title: title.value.trim() || null,
      content: content.value.trim(),
      mood: (mood.value || null) as DiaryMood | null,
      diaryDate: diaryDate.value || null,
      mediaId: attachMode.value === 'photo' ? mediaId.value : null,
      postId: attachMode.value === 'moment' ? selectedPostId.value : null,
    }
    const entry = props.draft ? await petApi.updateDiaryDraft(props.draft.id, payload) : await petApi.createDiary(payload)
    ui.toast('日记已保存', 'success')
    emit('saved', entry)
    open.value = false
  } catch (e) {
    error.value = errorMessage(e)
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <AppDialog v-model:open="open" :title="dialogTitle" description="记录今天和小鲸的日常，也可以放一张房间瞬间" width="min(680px, 95vw)">
    <div class="diary-form">
      <div class="diary-form__row">
        <AppInput v-model="diaryDate" label="日期" type="date" />
        <AppSelect v-model="mood" label="今天的心情" :options="moodOptions" />
      </div>
      <AppInput v-model="title" label="标题（可选）" :maxlength="60" placeholder="例如：把窗边的角落重新布置了" />
      <AppTextarea v-model="content" label="日记正文" :rows="5" :maxlength="1000" placeholder="今天和小鲸发生了什么？" />

      <div class="diary-form__attach">
        <span class="diary-form__label">附加内容</span>
        <div class="diary-form__tabs" role="tablist" aria-label="附加内容类型">
          <button type="button" role="tab" :aria-selected="attachMode === 'none'" :class="{ active: attachMode === 'none' }" @click="chooseMode('none')">不附加</button>
          <button type="button" role="tab" :aria-selected="attachMode === 'moment'" :class="{ active: attachMode === 'moment' }" @click="chooseMode('moment')">放入我的瞬间</button>
          <button type="button" role="tab" :aria-selected="attachMode === 'photo'" :class="{ active: attachMode === 'photo' }" @click="chooseMode('photo')">上传照片</button>
        </div>
      </div>

      <div v-if="attachMode === 'moment'" class="diary-form__moments">
        <AppSpinner v-if="myMomentsQuery.isPending.value" label="读取我的瞬间" />
        <AppEmpty
          v-else-if="myMoments.length === 0"
          title="还没有发布过瞬间"
          description="先去房间用相机拍一张照片，发布后就能放进日记。"
        />
        <div v-else class="diary-form__moment-grid">
          <button
            v-for="moment in myMoments"
            :key="moment.id"
            type="button"
            class="diary-form__moment"
            :class="{ 'diary-form__moment--active': selectedPostId === moment.id }"
            @click="selectMoment(moment.id, moment.coverUrl)"
          >
            <img v-if="moment.coverUrl" :src="moment.coverUrl" :alt="moment.title" class="diary-form__moment-img" />
            <span class="diary-form__moment-title">{{ moment.title }}</span>
          </button>
        </div>
      </div>

      <div v-if="attachMode === 'photo'" class="diary-form__photo">
        <input ref="fileInput" type="file" accept="image/png,image/jpeg" class="sr-only" @change="onFileChange" />
        <AppButton v-if="!previewUrl" size="sm" :loading="uploading" @click="fileInput?.click()">选择照片</AppButton>
        <div v-else class="diary-form__photo-preview">
          <img :src="previewUrl" alt="日记照片预览" class="diary-form__photo-img pixelated" />
          <AppButton size="sm" variant="ghost" @click="chooseMode('photo')">重新选择</AppButton>
        </div>
      </div>

      <div v-else-if="previewUrl" class="diary-form__photo-preview">
        <img :src="previewUrl" alt="已选择的瞬间封面" class="diary-form__photo-img pixelated" />
      </div>

      <p v-if="error" class="diary-form__error" role="alert">{{ error }}</p>
    </div>

    <template #footer>
      <AppButton variant="ghost" @click="open = false">取消</AppButton>
      <AppButton :loading="submitting" :disabled="uploading" @click="submit">保存日记</AppButton>
    </template>
  </AppDialog>
</template>

<style scoped>
.diary-form {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-3);
}

.diary-form__row {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: var(--pr-space-3);
}

.diary-form__attach {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.diary-form__label {
  font-family: var(--pr-font-display);
  font-size: 13px;
  color: var(--pr-muted);
  letter-spacing: 0.08em;
}

.diary-form__tabs {
  display: flex;
  gap: 4px;
  flex-wrap: wrap;
}

.diary-form__tabs button {
  padding: 6px 10px;
  border: 2px solid var(--pr-line);
  color: var(--pr-muted);
  font-size: 13px;
}

.diary-form__tabs button.active {
  border-color: var(--pr-lamp);
  color: var(--pr-lamp);
  background: rgba(242, 193, 78, 0.08);
}

.diary-form__moments {
  padding: var(--pr-space-2);
  border: 2px solid var(--pr-line);
  background: var(--pr-bg-deep);
}

.diary-form__moment-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(120px, 1fr));
  gap: 6px;
  max-height: 240px;
  overflow-y: auto;
}

.diary-form__moment {
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 4px;
  border: 2px solid var(--pr-line);
  background: var(--pr-surface);
  color: var(--pr-text);
  font-size: 12px;
  text-align: left;
}

.diary-form__moment--active {
  border-color: var(--pr-mint);
}

.diary-form__moment-img {
  width: 100%;
  aspect-ratio: 16 / 10;
  object-fit: cover;
  image-rendering: pixelated;
}

.diary-form__moment-title {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.diary-form__photo-preview {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-2);
  align-items: flex-start;
}

.diary-form__photo-img {
  max-width: 280px;
  max-height: 200px;
  border: 2px solid var(--pr-line);
  object-fit: contain;
  image-rendering: pixelated;
}

.diary-form__error {
  padding: 8px 10px;
  border: 2px solid rgba(239, 107, 107, 0.5);
  color: var(--pr-danger);
  font-size: 13px;
}

@media (max-width: 560px) {
  .diary-form__row {
    grid-template-columns: 1fr;
  }
}
</style>
