<script setup lang="ts">
import AppButton from './AppButton.vue'
import AppDialog from './AppDialog.vue'

withDefaults(
  defineProps<{ title: string; message: string; confirmText?: string; cancelText?: string; danger?: boolean; loading?: boolean }>(),
  { confirmText: '确认', cancelText: '取消', danger: false, loading: false },
)

const open = defineModel<boolean>('open', { default: false })
const emit = defineEmits<{ confirm: [] }>()
</script>

<template>
  <AppDialog v-model:open="open" :title="title" :description="message" width="min(440px, 92vw)">
    <div class="app-confirm__actions">
      <AppButton variant="ghost" @click="open = false">{{ cancelText }}</AppButton>
      <AppButton :variant="danger ? 'danger' : 'primary'" :loading="loading" @click="emit('confirm')">
        {{ confirmText }}
      </AppButton>
    </div>
  </AppDialog>
</template>

<style scoped>
.app-confirm__actions {
  display: flex;
  justify-content: flex-end;
  gap: var(--pr-space-2);
}
</style>
