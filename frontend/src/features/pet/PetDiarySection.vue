<script setup lang="ts">
import { computed, ref } from 'vue'
import { RouterLink } from 'vue-router'
import { useQueryClient } from '@tanstack/vue-query'
import AppButton from '@/components/ui/AppButton.vue'
import AppConfirm from '@/components/ui/AppConfirm.vue'
import AppEmpty from '@/components/ui/AppEmpty.vue'
import AppSpinner from '@/components/ui/AppSpinner.vue'
import AppTag from '@/components/ui/AppTag.vue'
import AppIcon from '@/components/ui/AppIcon.vue'
import DiaryEditorDialog from './DiaryEditorDialog.vue'
import { usePetDiaryQuery } from '@/queries/usePetDiary'
import { queryKeys } from '@/queries/keys'
import { petApi } from '@/api/pet'
import { useUiStore } from '@/stores/ui'
import { errorMessage } from '@/lib/errors'
import type { DiaryMood, PetDiaryEntry } from '@/types/diary'

const props = withDefaults(defineProps<{ compact?: boolean; limit?: number; title?: string }>(), {
  compact: false,
  limit: 0,
  title: '',
})

const ui = useUiStore()
const queryClient = useQueryClient()
const editorOpen = ref(false)
const editingDraft = ref<PetDiaryEntry | null>(null)
function editDraft(entry: PetDiaryEntry | null = null) {
  editingDraft.value = entry
  editorOpen.value = true
}
const deleting = ref<PetDiaryEntry | null>(null)
const deletingLoading = ref(false)
const publishingId = ref<number | null>(null)

const queryLimit = computed(() => (props.compact ? props.limit || 3 : 50))
const diaryQuery = usePetDiaryQuery(queryLimit.value)
const entries = computed(() => diaryQuery.data.value ?? [])

const moodMeta: Record<DiaryMood, { label: string; tone: 'lamp' | 'mint' | 'coral' | 'blue' }> = {
  HAPPY: { label: '开心', tone: 'lamp' },
  CALM: { label: '平静', tone: 'mint' },
  TIRED: { label: '有点累', tone: 'blue' },
  EXCITED: { label: '兴奋', tone: 'coral' },
}

function dateLabel(value: string): string {
  const parts = value.split('-')
  if (parts.length !== 3) return value
  return parts[1] + ' 月 ' + parts[2] + ' 日'
}

function fullDateLabel(value: string): string {
  return value.replaceAll('-', '.')
}

async function onSaved() {
  await queryClient.invalidateQueries({ queryKey: queryKeys.petDiary })
}
async function publishDraft(entry: PetDiaryEntry) {
  if (publishingId.value !== null) return
  publishingId.value = entry.id
  try {
    await petApi.publishDiaryDraft(entry.id)
    ui.toast('草稿已确认成日记', 'success')
    await queryClient.invalidateQueries({ queryKey: queryKeys.petDiary })
  } catch (e) {
    ui.toast(errorMessage(e), 'error')
  } finally {
    publishingId.value = null
  }
}
async function confirmDelete() {
  if (!deleting.value) return
  deletingLoading.value = true
  try {
    await petApi.deleteDiary(deleting.value.id)
    ui.toast('日记已删除', 'success')
    deleting.value = null
    await queryClient.invalidateQueries({ queryKey: queryKeys.petDiary })
  } catch (e) {
    ui.toast(errorMessage(e), 'error')
  } finally {
    deletingLoading.value = false
  }
}
</script>

<template>
  <section class="diary" :class="{ 'diary--compact': compact }" :aria-label="title || '养宠日记'">
    <header class="diary__head">
      <div>
        <p class="diary__eyebrow">PET DIARY</p>
        <h2 class="diary__title">{{ title || '和小鲸一起记下日常' }}</h2>
        <p class="diary__desc">把布置房间、喂食、拍照的瞬间写进日记，之后可以回看照片，也能点进关联的瞬间。</p>
      </div>
      <div class="diary__actions">
        <AppTag tone="mint">{{ entries.length }} 篇</AppTag>
        <AppButton size="sm" @click="editDraft()">写日记</AppButton>
      </div>
    </header>

    <div v-if="diaryQuery.isPending.value" class="diary__state"><AppSpinner label="翻开日记本" /></div>
    <AppEmpty
      v-else-if="entries.length === 0"
      title="日记本还是空白"
      description="记录今天的一次布置、一次喂食，或者把刚发布的瞬间放进来。"
    >
      <template #action>
        <AppButton @click="editDraft()">写下第一篇</AppButton>
      </template>
    </AppEmpty>
    <div v-else class="diary__list">
      <article v-for="entry in entries" :key="entry.id" class="diary-card">
        <div class="diary-card__head">
          <span class="diary-card__date">{{ compact ? dateLabel(entry.diaryDate) : fullDateLabel(entry.diaryDate) }}</span>
          <AppTag v-if="entry.mood" :tone="moodMeta[entry.mood].tone">{{ moodMeta[entry.mood].label }}</AppTag>
          <AppTag v-if="entry.draft" tone="lamp">草稿</AppTag>
        </div>

        <RouterLink
          v-if="entry.coverUrl && entry.postId"
          :to="'/post/' + entry.postId"
          class="diary-card__cover-link"
          :aria-label="'打开日记关联的瞬间：' + (entry.postTitle ?? '')"
        >
          <img :src="entry.coverUrl" :alt="entry.postTitle ?? '日记照片'" class="diary-card__cover pixelated" loading="lazy" />
        </RouterLink>
        <div v-else-if="entry.coverUrl" class="diary-card__cover-wrap">
          <img :src="entry.coverUrl" alt="日记照片" class="diary-card__cover pixelated" loading="lazy" />
        </div>

        <h3 v-if="entry.title" class="diary-card__title">{{ entry.title }}</h3>
        <p class="diary-card__content" :class="{ 'diary-card__content--clamp': compact }">{{ entry.content }}</p>

        <footer class="diary-card__foot">
          <RouterLink v-if="entry.postId" :to="'/post/' + entry.postId" class="diary-card__link">
            {{ entry.postTitle ? '来自瞬间：' + entry.postTitle : '查看关联瞬间' }} →
          </RouterLink>
          <span v-else class="diary-card__hint">日常记录</span>
          <AppButton v-if="entry.draft" size="sm" variant="ghost" @click="editDraft(entry)">编辑草稿</AppButton>
          <AppButton v-if="entry.draft" size="sm" variant="lamp" :loading="publishingId === entry.id" :disabled="publishingId !== null" @click="publishDraft(entry)">确认成日记</AppButton>
          <button class="diary-card__delete" type="button" :aria-label="'删除日记：' + (entry.title ?? entry.diaryDate)" @click="deleting = entry">
            <AppIcon name="trash" :size="13" />
          </button>
        </footer>
      </article>
    </div>

    <DiaryEditorDialog v-model:open="editorOpen" :draft="editingDraft" @saved="onSaved" />
    <AppConfirm
      :open="deleting !== null"
      title="删除这篇日记？"
      :message="'删除后无法恢复：' + (deleting?.title ?? deleting?.diaryDate ?? '')"
      confirm-text="删除"
      :danger="true"
      :loading="deletingLoading"
      @update:open="(value) => { if (!value) deleting = null }"
      @confirm="confirmDelete"
    />
  </section>
</template>

<style scoped>
.diary {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-3);
  padding: var(--pr-space-4);
  border: 2px solid var(--pr-line);
  background: var(--pr-surface);
}

.diary__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--pr-space-3);
  flex-wrap: wrap;
}

.diary__eyebrow {
  font-family: var(--pr-font-display);
  font-size: 12px;
  letter-spacing: 0.24em;
  color: var(--pr-lamp);
}

.diary__title {
  margin-top: 2px;
  font-size: clamp(18px, 2vw, 24px);
}

.diary__desc {
  margin-top: 4px;
  color: var(--pr-muted);
  font-size: 13px;
  max-width: 620px;
}

.diary__actions {
  display: flex;
  align-items: center;
  gap: var(--pr-space-2);
}

.diary__state {
  padding: var(--pr-space-4);
}

/* 日记最多回看 50 篇：卡片区自己滚动，避免整页变成超长瀑布。 */
.diary__list {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(240px, 1fr));
  gap: var(--pr-space-3);
  max-height: min(54vh, 460px);
  overflow-y: auto;
  overscroll-behavior: contain;
  padding-right: 4px;
}

.diary-card {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-2);
  padding: var(--pr-space-3);
  border: 2px solid var(--pr-line);
  background: var(--pr-bg-deep);
}

.diary-card__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--pr-space-2);
}

.diary-card__date {
  font-family: var(--pr-font-display);
  font-size: 13px;
  color: var(--pr-mint);
}

.diary-card__cover {
  width: 100%;
  aspect-ratio: 4 / 3;
  object-fit: cover;
  border: 1px solid var(--pr-line);
  image-rendering: pixelated;
}

.diary-card__cover-link {
  display: block;
}

.diary-card__title {
  font-family: var(--pr-font-display);
  font-size: 16px;
  color: var(--pr-text);
}

.diary-card__content {
  color: var(--pr-muted);
  font-size: 14px;
  white-space: pre-wrap;
}

.diary-card__content--clamp {
  display: -webkit-box;
  -webkit-line-clamp: 3;
  line-clamp: 3;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.diary-card__foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--pr-space-2);
  margin-top: auto;
  padding-top: var(--pr-space-2);
  border-top: 1px solid var(--pr-line);
}

.diary-card__link {
  color: var(--pr-lamp);
  font-size: 12px;
}

.diary-card__hint {
  color: var(--pr-muted-2);
  font-size: 12px;
}

.diary-card__delete {
  display: grid;
  place-items: center;
  width: 26px;
  height: 26px;
  border: 1px solid var(--pr-line);
  color: var(--pr-muted);
}

.diary-card__delete:hover {
  color: var(--pr-danger);
  border-color: var(--pr-danger);
}

.diary--compact .diary__desc {
  max-width: 520px;
}

.diary--compact .diary__list {
  grid-template-columns: repeat(auto-fill, minmax(220px, 1fr));
}

@media (max-width: 560px) {
  .diary__list {
    grid-template-columns: 1fr;
  }
}
</style>
