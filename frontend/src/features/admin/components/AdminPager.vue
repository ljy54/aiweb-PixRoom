<script setup lang="ts">
import { computed } from 'vue'
import AppButton from '@/components/ui/AppButton.vue'

const props = defineProps<{ page: number; pageSize: number; total: number }>()
const emit = defineEmits<{ change: [page: number] }>()

const totalPages = computed(() => Math.max(1, Math.ceil(props.total / Math.max(1, props.pageSize))))
</script>

<template>
  <div class="pager">
    <AppButton variant="ghost" size="sm" :disabled="page <= 1" @click="emit('change', page - 1)">
      上一页
    </AppButton>
    <span class="pager__info">第 {{ page }} / {{ totalPages }} 页 · 共 {{ total }} 条</span>
    <AppButton variant="ghost" size="sm" :disabled="page >= totalPages" @click="emit('change', page + 1)">
      下一页
    </AppButton>
  </div>
</template>

<style scoped>
.pager {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: var(--pr-space-3);
  flex-wrap: wrap;
  padding-top: var(--pr-space-3);
}

.pager__info {
  color: var(--pr-muted);
  font-family: var(--pr-font-display);
  font-size: 13px;
}
</style>
