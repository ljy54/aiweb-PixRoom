<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { RouterLink } from 'vue-router'
import { useQuery } from '@tanstack/vue-query'
import AppButton from '@/components/ui/AppButton.vue'
import AppEmpty from '@/components/ui/AppEmpty.vue'
import AppIcon from '@/components/ui/AppIcon.vue'
import AppSelect from '@/components/ui/AppSelect.vue'
import AppSpinner from '@/components/ui/AppSpinner.vue'
import AppTag from '@/components/ui/AppTag.vue'
import { adminApi } from '@/api/admin'
import { queryKeys } from '@/queries/keys'
import { useUiStore } from '@/stores/ui'
import { errorMessage } from '@/lib/errors'
import { formatDate } from '@/lib/format'
import { POST_STATUS_LABELS, POST_TYPE_LABELS, statusTone } from '../lib/labels'
import AdminPager from './AdminPager.vue'

const PAGE_SIZE = 20
const statusOptions = [
  { value: 'ALL', label: '全部状态' },
  { value: 'ACTIVE', label: '正常' },
  { value: 'HIDDEN', label: '已隐藏' },
]

const ui = useUiStore()
const status = ref('ALL')
const page = ref(1)
const pending = ref<{ id: number; kind: 'hide' | 'restore' } | null>(null)

const { data, isPending, isError, error, refetch } = useQuery({
  queryKey: computed(() => [...queryKeys.adminPosts(status.value), page.value] as const),
  queryFn: () => adminApi.posts(status.value, page.value, PAGE_SIZE),
})

const records = computed(() => data.value?.records ?? [])
const total = computed(() => data.value?.total ?? 0)
const errorText = computed(() => errorMessage(error.value))

watch(status, () => {
  page.value = 1
})

async function togglePost(id: number, hidden: boolean) {
  if (pending.value !== null) return
  const kind: 'hide' | 'restore' = hidden ? 'restore' : 'hide'
  pending.value = { id, kind }
  try {
    if (hidden) await adminApi.restorePost(id)
    else await adminApi.hidePost(id)
    await refetch()
    ui.toast(hidden ? '帖子已恢复' : '帖子已隐藏', 'success')
  } catch (err) {
    ui.toast(errorMessage(err), 'error')
  } finally {
    pending.value = null
  }
}
</script>

<template>
  <section class="admin-panel" aria-label="帖子管理">
    <div class="admin-panel__toolbar">
      <AppSelect v-model="status" label="帖子状态" :options="statusOptions" />
      <AppButton variant="ghost" size="sm" @click="refetch()">刷新</AppButton>
    </div>

    <AppSpinner v-if="isPending" label="帖子加载中" />
    <div v-else-if="isError" class="admin-panel__error" role="alert">
      <p>{{ errorText }}</p>
      <AppButton variant="ghost" size="sm" @click="refetch()">重试</AppButton>
    </div>
    <AppEmpty
      v-else-if="records.length === 0"
      title="没有符合条件的帖子"
      description="换个状态筛选，或等社区有新内容。"
    />
    <ul v-else class="admin-list">
      <li v-for="post in records" :key="post.id" class="admin-row">
        <div class="admin-row__thumb" aria-hidden="true">
          <img
            v-if="post.coverUrl"
            class="admin-row__image pixelated"
            :src="post.coverUrl"
            :alt="post.title + ' 的封面图'"
            loading="lazy"
          />
          <span v-else class="admin-row__placeholder">
            {{ POST_TYPE_LABELS[post.type] ?? post.type }}
          </span>
        </div>
        <div class="admin-row__main">
          <div class="admin-row__head">
            <AppTag tone="blue">{{ POST_TYPE_LABELS[post.type] ?? post.type }}</AppTag>
            <RouterLink class="admin-row__title admin-row__link" :to="'/post/' + post.id">
              {{ post.title }}
            </RouterLink>
            <AppTag :tone="statusTone(post.status)">{{ POST_STATUS_LABELS[post.status] ?? post.status }}</AppTag>
          </div>
          <p class="admin-row__meta">
            作者 {{ post.author.nickname }} · 赞 {{ post.likeCount }} · 评论 {{ post.commentCount }} ·
            {{ formatDate(post.createdAt) }}
          </p>
        </div>
        <div class="admin-row__actions">
          <AppButton
            size="sm"
            :variant="post.status === 'HIDDEN' ? 'bevel' : 'danger'"
            :loading="pending?.id === post.id"
            :disabled="pending !== null"
            @click="togglePost(post.id, post.status === 'HIDDEN')"
          >
      <template #icon><AppIcon name="grid" :size="22" /></template>
            {{ post.status === 'HIDDEN' ? '恢复' : '隐藏' }}
          </AppButton>
        </div>
      </li>
    </ul>

    <AdminPager
      v-if="!isPending && !isError && total > 0"
      :page="page"
      :page-size="PAGE_SIZE"
      :total="total"
      @change="page = $event"
    />
  </section>
</template>

<style scoped>
.admin-panel {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-3);
}

.admin-panel__toolbar {
  display: flex;
  align-items: flex-end;
  gap: var(--pr-space-3);
  flex-wrap: wrap;
}

.admin-panel__error {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: var(--pr-space-2);
  padding: var(--pr-space-4);
  border: 2px dashed var(--pr-danger);
  color: var(--pr-danger);
}

.admin-list {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-3);
}

.admin-row {
  display: flex;
  align-items: flex-start;
  gap: var(--pr-space-3);
  padding: var(--pr-space-3);
  border: 2px solid var(--pr-line);
  background: var(--pr-surface);
  border-radius: var(--pr-radius);
  flex-wrap: wrap;
}

.admin-row__thumb {
  width: 84px;
  height: 63px;
  flex: none;
  display: flex;
  align-items: center;
  justify-content: center;
  overflow: hidden;
  border: 2px solid var(--pr-line);
  background: var(--pr-bg-deep);
}

.admin-row__image {
  width: 100%;
  height: 100%;
  object-fit: cover;
  image-rendering: pixelated;
}

.admin-row__placeholder {
  color: var(--pr-muted);
  font-family: var(--pr-font-display);
  font-size: 13px;
}

.admin-row__main {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-1);
  min-width: 0;
  flex: 1 1 320px;
}

.admin-row__head {
  display: flex;
  align-items: center;
  gap: var(--pr-space-2);
  flex-wrap: wrap;
}

.admin-row__title {
  color: var(--pr-text);
  font-size: 15px;
  overflow-wrap: anywhere;
}

.admin-row__link:hover {
  color: var(--pr-lamp);
  text-decoration: underline;
}

.admin-row__meta {
  color: var(--pr-muted-2);
  font-size: 13px;
}

.admin-row__actions {
  display: flex;
  align-items: center;
  gap: var(--pr-space-2);
}
</style>
