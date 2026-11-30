<script setup lang="ts">
import { computed, ref } from 'vue'
import { RouterLink } from 'vue-router'
import { useQueryClient } from '@tanstack/vue-query'
import { activitiesApi, visionApi, type PhotoInterpretation, type PrivatePhoto } from '@/api/activities'
import AppButton from '@/components/ui/AppButton.vue'
import AppConfirm from '@/components/ui/AppConfirm.vue'
import AppDialog from '@/components/ui/AppDialog.vue'
import AppEmpty from '@/components/ui/AppEmpty.vue'
import AppIcon from '@/components/ui/AppIcon.vue'
import AppSpinner from '@/components/ui/AppSpinner.vue'
import AppTag from '@/components/ui/AppTag.vue'
import { activityErrorFrom } from './activityError'
import { queryKeys } from '@/queries/keys'
import { usePrivatePhotosQuery } from '@/queries/usePrivatePhotos'
import { useAuthStore } from '@/stores/auth'
import { useUiStore } from '@/stores/ui'
import VisionPanel from './VisionPanel.vue'

const props = defineProps<{ compact?: boolean }>()
const photosQuery = usePrivatePhotosQuery()
const queryClient = useQueryClient()
const auth = useAuthStore()
const ui = useUiStore()
const photos = computed(() => photosQuery.data.value ?? [])
const visible = computed(() => props.compact ? photos.value.slice(0, 3) : photos.value)
const uploading = ref(false)
const uploadError = ref('')
const fileInput = ref<HTMLInputElement | null>(null)
const analysisPhoto = ref<PrivatePhoto>()
const analysisOpen = ref(false)
const historyPhoto = ref<PrivatePhoto | null>(null)
const historyOpen = ref(false)
const entries = ref<PhotoInterpretation[]>([])
const nextBeforeId = ref<number>()
const historyLoading = ref(false)
const historyError = ref('')
const deleting = ref<{ photo: PrivatePhoto; entry?: PhotoInterpretation } | null>(null)
const deletingBusy = ref(false)
let historyGeneration = 0

const dateLabel = new Intl.DateTimeFormat('zh-CN', { dateStyle: 'medium', timeStyle: 'short' })

async function upload(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file || uploading.value) return
  uploadError.value = ''
  if (file.size > 5 * 1024 * 1024) { uploadError.value = '请选择 5 MB 以内的照片'; return }
  const queryKey = queryKeys.privatePhotos(auth.user?.id)
  uploading.value = true
  try {
    await visionApi.upload(file)
    await queryClient.invalidateQueries({ queryKey })
  } catch (cause) {
    uploadError.value = activityErrorFrom(cause)
  } finally {
    uploading.value = false
  }
}

async function loadHistory(beforeId?: number) {
  const photo = historyPhoto.value
  if (!photo || historyLoading.value) return
  const generation = historyGeneration
  historyLoading.value = true
  historyError.value = ''
  try {
    const page = await visionApi.history(photo.id, beforeId)
    if (generation !== historyGeneration) return
    entries.value = beforeId === undefined ? page.entries : [...entries.value, ...page.entries]
    nextBeforeId.value = page.nextBeforeId
  } catch (cause) {
    if (generation === historyGeneration) historyError.value = activityErrorFrom(cause)
  } finally {
    if (generation === historyGeneration) historyLoading.value = false
  }
}

function openHistory(photo: PrivatePhoto) {
  ++historyGeneration
  historyPhoto.value = photo
  historyOpen.value = true
  entries.value = []
  nextBeforeId.value = undefined
  historyLoading.value = false
  void loadHistory()
}

function analyze(photo: PrivatePhoto) {
  analysisPhoto.value = photo
  analysisOpen.value = true
}

async function confirmDelete() {
  const target = deleting.value
  if (!target || deletingBusy.value) return
  const queryKey = queryKeys.privatePhotos(auth.user?.id)
  deletingBusy.value = true
  try {
    if (target.entry) {
      await visionApi.removeInterpretation(target.photo.id, target.entry.id)
      if (historyPhoto.value?.id === target.photo.id) entries.value = entries.value.filter(entry => entry.id !== target.entry?.id)
    } else {
      await activitiesApi.remove(target.photo.id)
      if (historyPhoto.value?.id === target.photo.id) historyOpen.value = false
    }
    deleting.value = null
    ui.toast(target.entry ? '解读已删除' : '照片已删除', 'success')
    await queryClient.invalidateQueries({ queryKey })
  } catch (cause) {
    ui.toast(activityErrorFrom(cause), 'error')
  } finally {
    deletingBusy.value = false
  }
}
</script>

<template>
  <section class="photo-album" :class="{ 'photo-album--compact': compact }" aria-label="私有相册">
    <header class="photo-album__head">
      <div>
        <p class="photo-album__eyebrow">PRIVATE ALBUM</p>
        <component :is="compact ? 'h2' : 'h1'">私有相册</component>
        <p class="photo-album__intro">把照片收在这里，也把小鲸看见的细节留在照片旁边。</p>
      </div>
      <div class="photo-album__actions">
        <AppTag tone="mint">{{ photos.length }} 张照片</AppTag>
        <RouterLink v-if="compact" class="photo-album__link" :to="{ name: 'album' }">打开私有相册 <span aria-hidden="true">→</span></RouterLink>
        <template v-else>
          <AppButton size="sm" :loading="uploading" :disabled="photos.length >= 50" @click="fileInput?.click()">
            <AppIcon name="camera" :size="15" /> 上传照片
          </AppButton>
          <input ref="fileInput" type="file" accept=".jpg,.jpeg,.png,.webp" aria-label="上传照片" hidden @change="upload" />
        </template>
      </div>
    </header>
    <p v-if="!compact" class="photo-album__help">仅你可见 · JPEG / PNG / WebP · 单张 5 MB 以内，最多 50 张</p>
    <p v-if="uploadError" class="photo-album__error" role="alert">{{ uploadError }}</p>
    <AppSpinner v-if="photosQuery.isPending.value" label="正在打开相册" />
    <AppEmpty v-else-if="photosQuery.isError.value" title="相册暂时打不开" :description="activityErrorFrom(photosQuery.error.value)">
      <template #action><AppButton size="sm" variant="soft" @click="photosQuery.refetch()">再试一次</AppButton></template>
    </AppEmpty>
    <AppEmpty v-else-if="!visible.length" title="相册还没有照片"
      :description="compact ? '上传一张照片，等小鲸来看。' : '上传第一张照片，再决定要不要留下小鲸的解读。'" />
    <div v-else class="photo-album__grid">
      <article v-for="photo in visible" :key="photo.id" class="photo-card">
        <button v-if="!compact" type="button" class="photo-card__frame photo-card__frame--button"
          :aria-label="'查看照片和解读 ' + photo.title" @click="openHistory(photo)">
          <img :src="visionApi.content(photo.id)" alt="" loading="lazy" />
        </button>
        <div v-else class="photo-card__frame"><img :src="visionApi.content(photo.id)" :alt="photo.title" loading="lazy" /></div>
        <div class="photo-card__caption">
          <h2 v-if="!compact">{{ photo.title }}</h2>
          <h3 v-else>{{ photo.title }}</h3>
          <template v-if="photo.latestInterpretation">
            <time :datetime="photo.latestInterpretation.savedAt">{{ dateLabel.format(new Date(photo.latestInterpretation.savedAt)) }}</time>
            <p class="photo-card__comment">{{ photo.latestInterpretation.comment }}</p>
          </template>
          <p v-else class="photo-card__muted">还没有保存解读</p>
          <footer v-if="!compact" class="photo-card__actions">
            <AppButton size="sm" variant="lamp" @click="analyze(photo)">让她看看</AppButton>
            <AppButton size="sm" variant="ghost" @click="openHistory(photo)">解读记录</AppButton>
            <button class="photo-card__delete" type="button" :aria-label="'删除照片 ' + photo.title" @click="deleting = { photo }">
              <AppIcon name="trash" :size="14" />
            </button>
          </footer>
        </div>
      </article>
    </div>

    <template v-if="!compact">
      <VisionPanel v-if="analysisPhoto" :key="analysisPhoto.id" v-model:open="analysisOpen" :photo="analysisPhoto" />
      <AppDialog v-model:open="historyOpen" :title="historyPhoto?.title ?? '解读记录'" description="照片与小鲸的解读记录" width="min(580px, 94vw)">
        <div v-if="historyPhoto" class="photo-history">
          <img class="photo-history__image" :src="visionApi.content(historyPhoto.id)" :alt="historyPhoto.title" />
          <AppSpinner v-if="historyLoading && !entries.length" label="正在翻看解读" />
          <p v-else-if="!entries.length && !historyError" class="photo-album__help">还没有保存解读。</p>
          <ol v-if="entries.length" class="photo-history__entries">
            <li v-for="entry in entries" :key="entry.id" class="photo-history__entry">
              <time :datetime="entry.savedAt">{{ dateLabel.format(new Date(entry.savedAt)) }}</time>
              <p>{{ entry.comment }}</p>
              <AppButton size="sm" variant="ghost" :disabled="historyLoading" @click="deleting = { photo: historyPhoto, entry }">删除记录</AppButton>
            </li>
          </ol>
          <p v-if="historyError" class="photo-album__error" role="alert">{{ historyError }}</p>
          <AppButton v-if="nextBeforeId !== undefined || historyError" size="sm" variant="soft" :loading="historyLoading" @click="loadHistory(nextBeforeId)">
            {{ historyError ? '再试一次' : '查看更早的解读' }}
          </AppButton>
        </div>
      </AppDialog>
      <AppConfirm :open="deleting !== null" :title="deleting?.entry ? '删除这条解读？' : '删除这张照片？'"
        :message="deleting?.entry ? '照片和其他解读会保留。' : '照片和它的解读记录会一起删除。'"
        :loading="deletingBusy" danger @update:open="value => { if (!value) deleting = null }" @confirm="confirmDelete" />
    </template>
  </section>
</template>

<style scoped>
.photo-album { display: grid; gap: 14px; max-width: 100%; min-width: 0; padding: clamp(14px, 2vw, 22px); border: 2px solid var(--pr-line); background: var(--pr-surface); }
.photo-album__head, .photo-album__actions, .photo-card__actions { display: flex; align-items: center; justify-content: space-between; flex-wrap: wrap; gap: 8px; }
.photo-album__head { align-items: flex-start; }
.photo-album__head h1, .photo-album__head h2 { margin: 2px 0 0; font-size: clamp(20px, 3vw, 28px); }
.photo-album--compact .photo-album__head h2 { font-size: clamp(18px, 2vw, 24px); }
.photo-album__eyebrow { margin: 0; font: 12px var(--pr-font-display); letter-spacing: .2em; color: var(--pr-lamp); }
.photo-album__intro, .photo-album__help, .photo-album__error { margin: 3px 0 0; font-size: 13px; color: var(--pr-muted); }
.photo-album__error { color: var(--pr-coral); }
.photo-album__link { padding: 6px 8px; border: 1px solid var(--pr-line-strong); color: var(--pr-lamp); font: 13px var(--pr-font-display); }
.photo-album__link:hover { border-color: var(--pr-lamp); }
.photo-album__grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(min(100%, 230px), 1fr)); gap: 12px; align-items: start; }
.photo-card { min-width: 0; padding: 6px; border: 1px solid var(--pr-line-strong); background: var(--pr-surface-2); box-shadow: 2px 2px var(--pr-bg-deep); }
.photo-card__frame { display: block; width: 100%; padding: 0; border: 1px solid var(--pr-line); background: var(--pr-bg-deep); }
.photo-card__frame--button { cursor: pointer; }
.photo-card__frame--button:hover { border-color: var(--pr-mint); }
.photo-card__frame img { display: block; width: 100%; max-width: 100%; aspect-ratio: 16 / 10; object-fit: cover; }
.photo-card__caption { display: grid; gap: 6px; padding: 8px 4px 4px; overflow-wrap: anywhere; }
.photo-card__caption h2, .photo-card__caption h3 { font-size: 16px; margin: 0; }
.photo-card__caption time, .photo-history__entry time { color: var(--pr-lamp); font: 12px var(--pr-font-mono, monospace); }
.photo-card__comment, .photo-card__muted { margin: 0; font-size: 13px; line-height: 1.65; }
.photo-card__comment { padding-left: 8px; border-left: 2px solid var(--pr-mint); }
.photo-album--compact .photo-card__comment { display: -webkit-box; -webkit-line-clamp: 2; -webkit-box-orient: vertical; overflow: hidden; }
.photo-card__muted { color: var(--pr-muted); }
.photo-card__actions { justify-content: flex-start; margin-top: 4px; }
.photo-card__delete { margin-left: auto; min-width: 30px; min-height: 28px; border: 1px solid var(--pr-line); background: transparent; color: var(--pr-muted); cursor: pointer; }
.photo-card__delete:hover { color: var(--pr-coral); border-color: var(--pr-coral); }
.photo-history { display: grid; gap: 12px; }
.photo-history__image { width: 100%; max-width: 100%; max-height: 38vh; object-fit: contain; background: var(--pr-bg-deep); }
.photo-history__entries { display: grid; gap: 8px; margin: 0; padding: 0; list-style: none; }
.photo-history__entry { display: grid; gap: 6px; justify-items: start; padding: 10px; background: var(--pr-surface-2); border-left: 2px solid var(--pr-mint); }
.photo-history__entry p { margin: 0; line-height: 1.65; overflow-wrap: anywhere; }
</style>
