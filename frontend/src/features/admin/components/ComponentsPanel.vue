<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useQuery } from '@tanstack/vue-query'
import AppButton from '@/components/ui/AppButton.vue'
import AppEmpty from '@/components/ui/AppEmpty.vue'
import AppIcon from '@/components/ui/AppIcon.vue'
import AppSelect from '@/components/ui/AppSelect.vue'
import AppSpinner from '@/components/ui/AppSpinner.vue'
import AppTag from '@/components/ui/AppTag.vue'
import PixelSprite from '@/components/pixel/PixelSprite.vue'
import { adminApi } from '@/api/admin'
import { queryKeys } from '@/queries/keys'
import { useUiStore } from '@/stores/ui'
import { errorMessage } from '@/lib/errors'
import { CATEGORY_LABELS } from '@/lib/roomStyles'
import { COMPONENT_STATUS_LABELS, statusTone } from '../lib/labels'
import AdminPager from './AdminPager.vue'

const PAGE_SIZE = 20
const statusOptions = [
  { value: 'ALL', label: '全部状态' },
  { value: 'ACTIVE', label: '已发布' },
  { value: 'DRAFT', label: '草稿' },
  { value: 'HIDDEN', label: '已隐藏' },
]

const ui = useUiStore()
const status = ref('ALL')
const page = ref(1)
const pending = ref<{ id: number; kind: 'hide' | 'restore' } | null>(null)

const { data, isPending, isError, error, refetch } = useQuery({
  queryKey: computed(() => [...queryKeys.adminComponents(status.value), page.value] as const),
  queryFn: () => adminApi.components(status.value, page.value, PAGE_SIZE),
})

const records = computed(() => data.value?.records ?? [])
const total = computed(() => data.value?.total ?? 0)
const errorText = computed(() => errorMessage(error.value))

watch(status, () => {
  page.value = 1
})

function previewScale(width: number, height: number): number {
  const longest = Math.max(width, height, 1)
  return Math.max(1, Math.floor(64 / longest))
}

async function toggleComponent(id: number, hidden: boolean) {
  if (pending.value !== null) return
  const kind: 'hide' | 'restore' = hidden ? 'restore' : 'hide'
  pending.value = { id, kind }
  try {
    if (hidden) await adminApi.restoreComponent(id)
    else await adminApi.hideComponent(id)
    await refetch()
    ui.toast(hidden ? '组件已恢复' : '组件已隐藏', 'success')
  } catch (err) {
    ui.toast(errorMessage(err), 'error')
  } finally {
    pending.value = null
  }
}
</script>

<template>
  <section class="admin-panel" aria-label="组件管理">
    <div class="admin-panel__toolbar">
      <AppSelect v-model="status" label="组件状态" :options="statusOptions" />
      <AppButton variant="ghost" size="sm" @click="refetch()">刷新</AppButton>
    </div>

    <AppSpinner v-if="isPending" label="组件加载中" />
    <div v-else-if="isError" class="admin-panel__error" role="alert">
      <p>{{ errorText }}</p>
      <AppButton variant="ghost" size="sm" @click="refetch()">重试</AppButton>
    </div>
    <AppEmpty
      v-else-if="records.length === 0"
      title="没有符合条件的组件"
      description="换个状态筛选，或等工坊里有新作品。"
    />
    <ul v-else class="admin-list">
      <li v-for="component in records" :key="component.id" class="admin-row">
        <div class="admin-row__preview" aria-hidden="true">
          <PixelSprite :pixel="component.pixel" :scale="previewScale(component.width, component.height)" />
        </div>
        <div class="admin-row__main">
          <div class="admin-row__head">
            <span class="admin-row__title">{{ component.name }}</span>
            <AppTag tone="blue">{{ CATEGORY_LABELS[component.category] ?? component.category }}</AppTag>
            <AppTag :tone="statusTone(component.status)">
              {{ COMPONENT_STATUS_LABELS[component.status] ?? component.status }}
            </AppTag>
          </div>
          <p class="admin-row__meta">
            作者 {{ component.author.nickname }} · 使用 {{ component.usageCount }} 次 · {{ component.width }}×{{ component.height }}
          </p>
        </div>
        <div class="admin-row__actions">
          <AppButton
            v-if="component.status !== 'DRAFT'"
            size="sm"
            :variant="component.status === 'HIDDEN' ? 'bevel' : 'danger'"
            :loading="pending?.id === component.id"
            :disabled="pending !== null"
            @click="toggleComponent(component.id, component.status === 'HIDDEN')"
          >
      <template #icon><AppIcon name="brush" :size="22" /></template>
            {{ component.status === 'HIDDEN' ? '恢复' : '隐藏' }}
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
  align-items: center;
  gap: var(--pr-space-3);
  padding: var(--pr-space-3);
  border: 2px solid var(--pr-line);
  background: var(--pr-surface);
  border-radius: var(--pr-radius);
  flex-wrap: wrap;
}

.admin-row__preview {
  width: 84px;
  height: 84px;
  flex: none;
  display: flex;
  align-items: center;
  justify-content: center;
  overflow: hidden;
  border: 2px solid var(--pr-line);
  background: var(--pr-bg-deep);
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
