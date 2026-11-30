<script setup lang="ts">
import { ref, watch } from 'vue'
import AppButton from '@/components/ui/AppButton.vue'
import AppDialog from '@/components/ui/AppDialog.vue'
import AppTextarea from '@/components/ui/AppTextarea.vue'
import { REPORT_REASONS } from '@/lib/roomStyles'
import { useReport } from '../composables/useReport'

const props = withDefaults(
  defineProps<{
    targetId: number
    targetType?: 'POST' | 'COMPONENT' | 'USER'
  }>(),
  { targetType: 'POST' },
)

const open = defineModel<boolean>('open', { default: false })
const emit = defineEmits<{ submitted: [] }>()

const { submitting, submit } = useReport()
const reason = ref('SPAM')
const detail = ref('')

watch(open, (value) => {
  if (value) {
    reason.value = 'SPAM'
    detail.value = ''
  }
})

async function onSubmit() {
  const ok = await submit({
    targetType: props.targetType,
    targetId: props.targetId,
    reason: reason.value,
    detail: detail.value,
  })
  if (ok) {
    open.value = false
    emit('submitted')
  }
}
</script>

<template>
  <AppDialog
    v-model:open="open"
    title="举报这条内容"
    description="举报会提交给管理员审核；恶意举报会被记录。"
    width="min(480px, 94vw)"
  >
    <div class="report">
      <fieldset class="report__group">
        <legend class="report__legend">选择原因</legend>
        <label v-for="item in REPORT_REASONS" :key="item.id" class="report__option">
          <input v-model="reason" type="radio" name="report-reason" :value="item.id" />
          <span>{{ item.label }}</span>
        </label>
      </fieldset>
      <AppTextarea
        v-model="detail"
        label="补充说明（可选）"
        placeholder="补充具体情况，最多 500 字"
        :rows="3"
        :maxlength="500"
        :disabled="submitting"
      />
    </div>
    <template #footer>
      <AppButton variant="ghost" @click="open = false">取消</AppButton>
      <AppButton variant="danger" :loading="submitting" @click="onSubmit">提交举报</AppButton>
    </template>
  </AppDialog>
</template>

<style scoped>
.report {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-4);
}

.report__group {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-2);
  padding: 0;
  border: none;
}

.report__legend {
  margin-bottom: var(--pr-space-2);
  color: var(--pr-muted);
  font-family: var(--pr-font-display);
  font-size: 13px;
  letter-spacing: 0.08em;
}

.report__option {
  display: flex;
  align-items: center;
  gap: var(--pr-space-2);
  padding: var(--pr-space-2) var(--pr-space-3);
  border: 2px solid var(--pr-line);
  background: var(--pr-bg-deep);
  color: var(--pr-text);
  font-size: 14px;
  cursor: pointer;
}

.report__option:has(input:checked) {
  border-color: var(--pr-coral);
  color: var(--pr-coral);
}

.report__option input {
  accent-color: var(--pr-coral);
}
</style>
