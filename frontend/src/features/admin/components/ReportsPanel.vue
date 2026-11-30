<script setup lang="ts">
import { computed, ref, watch } from 'vue'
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
import {
  REPORT_REASON_LABELS,
  REPORT_STATUS_LABELS,
  TARGET_TYPE_LABELS,
  statusTone,
} from '../lib/labels'
import AdminPager from './AdminPager.vue'

const PAGE_SIZE = 20
const statusOptions = [
  { value: 'OPEN', label: '待处理' },
  { value: 'ALL', label: '全部状态' },
  { value: 'RESOLVED', label: '已处理' },
  { value: 'REJECTED', label: '已驳回' },
]

const ui = useUiStore()
const status = ref('OPEN')
const page = ref(1)
const pendingId = ref<number | null>(null)

const { data, isPending, isError, error, refetch } = useQuery({
  queryKey: computed(() => [...queryKeys.adminReports(status.value), page.value] as const),
  queryFn: () => adminApi.reports(status.value, page.value, PAGE_SIZE),
})

const records = computed(() => data.value?.records ?? [])
const total = computed(() => data.value?.total ?? 0)
const errorText = computed(() => errorMessage(error.value))

watch(status, () => {
  page.value = 1
})

async function resolveReport(id: number, action: 'RESOLVED' | 'REJECTED') {
  if (pendingId.value !== null) return
  pendingId.value = id
  try {
    await adminApi.resolveReport(id, action)
    await refetch()
    ui.toast(action === 'RESOLVED' ? '举报已标记为已处理' : '举报已驳回', 'success')
  } catch (err) {
    ui.toast(errorMessage(err), 'error')
  } finally {
    pendingId.value = null
  }
}
</script>

<template>
  <section class="admin-panel" aria-label="举报处理">
    <div class="admin-panel__toolbar">
      <AppSelect v-model="status" label="举报状态" :options="statusOptions" />
      <AppButton variant="ghost" size="sm" @click="refetch()">刷新</AppButton>
    </div>

    <AppSpinner v-if="isPending" label="举报加载中" />
    <div v-else-if="isError" class="admin-panel__error" role="alert">
      <p>{{ errorText }}</p>
      <AppButton variant="ghost" size="sm" @click="refetch()">重试</AppButton>
    </div>
    <AppEmpty
      v-else-if="records.length === 0"
      title="没有符合条件的举报"
      description="社区很干净，或者换个状态筛选看看。"
    />
    <ul v-else class="admin-list">
      <li v-for="report in records" :key="report.id" class="admin-row">
        <div class="admin-row__main">
          <div class="admin-row__head">
            <AppTag tone="coral">{{ TARGET_TYPE_LABELS[report.targetType] ?? report.targetType }}</AppTag>
            <span class="admin-row__title">#{{ report.targetId }} · {{ REPORT_REASON_LABELS[report.reason] ?? report.reason }}</span>
            <AppTag :tone="statusTone(report.status)">{{ REPORT_STATUS_LABELS[report.status] ?? report.status }}</AppTag>
          </div>
          <p v-if="report.detail" class="admin-row__detail">{{ report.detail }}</p>
          <p class="admin-row__meta">
            举报人 {{ report.reporterNickname }} · {{ formatDate(report.createdAt) }}
          </p>
        </div>
        <div v-if="report.status === 'OPEN'" class="admin-row__actions">
          <AppButton
            size="sm"
            variant="danger"
            :loading="pendingId === report.id"
            :disabled="pendingId !== null"
            @click="resolveReport(report.id, 'RESOLVED')"
          >
      <template #icon><AppIcon name="shield" :size="22" /></template>
            标记已处理
          </AppButton>
          <AppButton
            size="sm"
            variant="bevel"
            :disabled="pendingId !== null"
            @click="resolveReport(report.id, 'REJECTED')"
          >
            驳回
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
  justify-content: space-between;
  gap: var(--pr-space-3);
  padding: var(--pr-space-3);
  border: 2px solid var(--pr-line);
  background: var(--pr-surface);
  border-radius: var(--pr-radius);
  flex-wrap: wrap;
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

.admin-row__detail {
  color: var(--pr-muted);
  font-size: 14px;
  white-space: pre-wrap;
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
  flex-wrap: wrap;
}
</style>
