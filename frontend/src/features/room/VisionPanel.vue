<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { RouterLink } from 'vue-router'
import { useQueryClient } from '@tanstack/vue-query'
import { activitiesApi, visionApi, type PrivatePhoto, type VisionSource } from '@/api/activities'
import AppButton from '@/components/ui/AppButton.vue'
import AppConfirm from '@/components/ui/AppConfirm.vue'
import AppDialog from '@/components/ui/AppDialog.vue'
import { useTtsQueue } from './useTtsQueue'
import { activityErrorCode, activityErrorFrom, isActivityQuotaCode } from './activityError'
import { queryKeys } from '@/queries/keys'
import { useAuthStore } from '@/stores/auth'

const props = defineProps<{ snapshot?: () => Promise<string | undefined>; photo?: PrivatePhoto }>()
const open = defineModel<boolean>('open', { required: true })
const emit = defineEmits<{ speech: [string | null]; chat: [] }>()
const auth = useAuthStore()
const queryClient = useQueryClient()
const tts = useTtsQueue()
const { state: ttsState, error: ttsError, notice: ttsNotice } = tts
const mode = ref<'ROOM' | 'PHOTO'>('ROOM')
const photos = ref<PrivatePhoto[]>([])
const selected = ref<number | null>(null)
const busy = ref(false)
const libraryBusy = ref(false)
const libraryError = ref('')
const error = ref('')
const errorCode = ref<number | null>(null)
const comment = ref('')
const analysis = ref<{ id: number; photoId: number } | null>(null)
const saved = ref(false)
const saving = ref(false)
const saveError = ref('')
const deleting = ref<PrivatePhoto | null>(null)
const locked = computed(() => busy.value || saving.value)
const errorRetryable = computed(() => !isActivityQuotaCode(errorCode.value))
let generation = 0

function clearReply() {
  tts.cancel()
  comment.value = ''
  error.value = ''
  errorCode.value = null
  analysis.value = null
  saved.value = false
  saveError.value = ''
  emit('speech', null)
}

async function loadPhotos() {
  const ticket = generation
  libraryBusy.value = true
  libraryError.value = ''
  try {
    const items = await visionApi.photos()
    if (ticket !== generation) return
    photos.value = items
    if (!items.some(photo => photo.id === selected.value)) selected.value = null
  } catch (cause) {
    if (ticket === generation) libraryError.value = activityErrorFrom(cause)
  } finally {
    if (ticket === generation) libraryBusy.value = false
  }
}

function choose(next: 'ROOM' | 'PHOTO') {
  if (locked.value || mode.value === next) return
  mode.value = next
  clearReply()
  if (next === 'PHOTO' && !libraryBusy.value) void loadPhotos()
}

async function upload(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file) return
  libraryError.value = ''
  if (file.size > 5 * 1024 * 1024) { libraryError.value = '请选择 5 MB 以内的照片'; return }
  const ticket = generation
  const queryKey = queryKeys.privatePhotos(auth.user?.id)
  libraryBusy.value = true
  try {
    const photo = await visionApi.upload(file)
    void queryClient.invalidateQueries({ queryKey })
    if (ticket !== generation) return
    photos.value = [photo, ...photos.value]
    selected.value = photo.id
    clearReply()
  } catch (cause) {
    if (ticket === generation) libraryError.value = activityErrorFrom(cause)
  } finally {
    if (ticket === generation) libraryBusy.value = false
  }
}

async function remove() {
  const photo = deleting.value
  if (!photo || libraryBusy.value) return
  const ticket = generation
  const queryKey = queryKeys.privatePhotos(auth.user?.id)
  libraryBusy.value = true
  libraryError.value = ''
  try {
    await activitiesApi.remove(photo.id)
    void queryClient.invalidateQueries({ queryKey })
    if (ticket !== generation) return
    deleting.value = null
    photos.value = photos.value.filter(item => item.id !== photo.id)
    if (selected.value === photo.id) { selected.value = null; clearReply() }
  } catch (cause) {
    if (ticket === generation) libraryError.value = activityErrorFrom(cause)
  } finally {
    if (ticket === generation) libraryBusy.value = false
  }
}

async function see() {
  if (locked.value) return
  const ticket = generation
  busy.value = true
  clearReply()
  try {
    let source: VisionSource
    if (mode.value === 'ROOM') {
      const snapshotBase64 = await props.snapshot?.().catch(() => undefined)
      if (ticket !== generation) return
      if (!snapshotBase64) throw new Error('她现在看不清房间，可以重试或改用文字聊天。')
      source = { source: 'ROOM', snapshotBase64 }
    } else {
      if (selected.value === null) return
      source = { source: 'PHOTO', photoMediaId: selected.value }
    }
    const result = await visionApi.see(source)
    if (ticket !== generation) return
    comment.value = result.comment
    if (source.source === 'PHOTO' && result.analysisId) {
      analysis.value = { id: result.analysisId, photoId: source.photoMediaId }
    }
    emit('speech', result.comment)
    tts.speak(result.comment, result.tts)
  } catch (cause) {
    if (ticket === generation) {
      errorCode.value = activityErrorCode(cause)
      error.value = activityErrorFrom(cause)
    }
  } finally {
    if (ticket === generation) busy.value = false
  }
}

async function saveInterpretation() {
  const entry = analysis.value
  if (!entry || locked.value || saved.value) return
  const ticket = generation
  const queryKey = queryKeys.privatePhotos(auth.user?.id)
  saving.value = true
  saveError.value = ''
  try {
    const record = await visionApi.saveInterpretation(entry.photoId, entry.id, comment.value)
    void queryClient.invalidateQueries({ queryKey })
    if (ticket !== generation) return
    photos.value = photos.value.map(photo => photo.id === entry.photoId ? { ...photo, latestInterpretation: record } : photo)
    saved.value = true
  } catch (cause) {
    if (ticket === generation) saveError.value = activityErrorFrom(cause)
  } finally {
    if (ticket === generation) saving.value = false
  }
}

watch(open, shown => {
  ++generation
  clearReply()
  busy.value = false
  libraryBusy.value = false
  saving.value = false
  deleting.value = null
  if (shown) {
    mode.value = props.photo ? 'PHOTO' : 'ROOM'
    photos.value = []
    selected.value = props.photo?.id ?? null
  }
}, { flush: 'sync', immediate: true })
onBeforeUnmount(() => { ++generation })
</script>

<template>
  <AppDialog v-model:open="open" title="让她看看" width="min(510px, 94vw)"
    :description="photo ? '点发送后，这张照片会发给你配置的模型服务。你可以在看到解读后选择是否保存。'
      : '点发送后，图片会发给你配置的模型服务。房间截图不会保存，上传的照片只在你的私有相册里。'">
    <section class="vision" :data-tts-state="ttsState">
      <div v-if="!photo" class="vision__sources" role="group" aria-label="图片来源">
        <AppButton size="sm" :variant="mode === 'ROOM' ? 'lamp' : 'soft'" :aria-pressed="mode === 'ROOM'" :disabled="locked" @click="choose('ROOM')">房间截图</AppButton>
        <AppButton size="sm" :variant="mode === 'PHOTO' ? 'lamp' : 'soft'" :aria-pressed="mode === 'PHOTO'" :disabled="locked" @click="choose('PHOTO')">我的照片</AppButton>
      </div>
      <div v-if="mode === 'ROOM'" class="vision__note">截取当前小屋画面，隐去操作界面。</div>
      <figure v-else-if="photo" class="vision__preview">
        <img :src="visionApi.content(photo.id)" :alt="photo.title" />
        <figcaption>{{ photo.title }}</figcaption>
      </figure>
      <template v-else>
        <RouterLink class="vision__link" :to="{ name: 'album' }">打开私有相册 →</RouterLink>
        <label class="vision__upload">
          <span>上传照片 <small>JPEG / PNG / WebP · 5 MB</small></span>
          <input type="file" accept=".jpg,.jpeg,.png,.webp" :disabled="locked || libraryBusy" @change="upload" />
        </label>
        <div v-if="libraryError" class="vision__actions">
          <p role="alert" class="vision__error">{{ libraryError }}</p>
          <AppButton size="sm" variant="soft" :disabled="locked || libraryBusy" @click="loadPhotos">刷新相册</AppButton>
        </div>
        <p v-if="!photos.length" class="vision__note">{{ libraryBusy ? '正在加载相册…' : '相册里还没有照片。' }}</p>
        <ul v-else class="vision__photos">
          <li v-for="item in photos" :key="item.id" class="vision__photo">
            <button type="button" :aria-pressed="selected === item.id" :disabled="locked || libraryBusy"
              @click="selected = item.id; clearReply()">
              <img :src="visionApi.content(item.id)" alt="" loading="lazy" />
              <strong>{{ item.title }}</strong>
            </button>
            <AppButton size="sm" variant="ghost" :disabled="locked || libraryBusy" :aria-label="'删除 ' + item.title" @click="deleting = item">删除</AppButton>
          </li>
        </ul>
      </template>
      <div aria-live="polite">
        <p v-if="comment" class="vision__comment">{{ comment }}</p>
        <p v-if="analysis && !saved && !saveError" class="vision__note">点「保存解读」就能和照片一起回看。</p>
        <p v-if="saved" class="vision__saved" role="status">解读已保存到私有相册。</p>
        <p v-if="saveError" class="vision__error" role="alert">{{ saveError }}</p>
        <p v-if="comment && (ttsError || ttsNotice)" class="vision__note">{{ ttsError || ttsNotice }}</p>
        <p v-if="error" role="alert" class="vision__error">{{ error }}</p>
      </div>
      <div class="vision__actions">
        <AppButton v-if="analysis && !saved" variant="lamp" size="sm" :loading="saving" @click="saveInterpretation">保存解读</AppButton>
        <AppButton :variant="analysis ? 'soft' : 'lamp'" size="sm" :loading="busy" :disabled="saving || busy || isActivityQuotaCode(errorCode) || (mode === 'PHOTO' && (selected === null || libraryBusy))" @click="see">
          {{ error && errorRetryable ? '再试一次' : analysis ? '重新解读' : mode === 'ROOM' ? '发送房间截图' : '发送选中的照片' }}
        </AppButton>
        <AppButton v-if="ttsState !== 'idle'" size="sm" variant="soft" @click="tts.cancel">停止朗读</AppButton>
        <AppButton v-if="error && !photo" variant="ghost" size="sm" @click="open = false; emit('chat')">改用文字聊天</AppButton>
      </div>
    </section>
  </AppDialog>
  <AppConfirm :open="deleting !== null" title="删除这张照片？" message="照片和它的解读记录会一起删除。" danger
    :loading="libraryBusy" @update:open="value => { if (!value) deleting = null }" @confirm="remove" />
</template>

<style scoped>
.vision { display: grid; gap: 12px; min-width: 0; max-width: 100%; }
.vision__sources, .vision__actions { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
.vision__note, .vision__error { font-size: 13px; overflow-wrap: anywhere; }
.vision__note, .vision__upload small { color: var(--pr-muted); }
/* 原生 small 默认字号会掉到 11px 左右，这里抬到 12px 可读下限 */
.vision__upload small { font-size: 12px; }
.vision__error { color: var(--pr-coral); }
.vision__saved { color: var(--pr-mint); font-size: 13px; }
.vision__link { justify-self: start; color: var(--pr-lamp); font-size: 13px; }
.vision__preview { display: grid; gap: 6px; margin: 0; color: var(--pr-muted); overflow-wrap: anywhere; }
.vision__preview img { display: block; width: 100%; max-width: 100%; max-height: 32vh; object-fit: contain; background: var(--pr-bg-deep); }
.vision [aria-live] { display: grid; gap: 6px; }
.vision__upload { display: grid; gap: 6px; padding: 8px; border: 1px dashed var(--pr-line-strong); }
.vision__upload input { width: 100%; min-width: 0; }
.vision__photos { margin: 0; padding: 0; list-style: none; display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 8px; max-height: 36vh; overflow-y: auto; }
.vision__photo { min-width: 0; border: 1px solid var(--pr-line-strong); background: var(--pr-surface-2); }
.vision__photo > button:first-child { display: grid; width: 100%; gap: 5px; padding: 4px; background: transparent; border: 2px solid transparent; color: var(--pr-text); text-align: left; cursor: pointer; }
.vision__photo > button[aria-pressed='true'] { border-color: var(--pr-lamp); }
.vision__photo > button:focus-visible { outline: 2px solid var(--pr-mint); outline-offset: -2px; }
.vision__photo img { display: block; width: 100%; max-width: 100%; aspect-ratio: 4 / 3; object-fit: contain; background: var(--pr-bg-deep); }
.vision__photo strong { padding-inline: 2px; font-size: 13px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.vision p { margin: 0; }
.vision__comment { padding: 8px 12px; border-left: 3px solid var(--pr-mint); background: var(--pr-surface-2); line-height: 1.65; overflow-wrap: anywhere; }
</style>
