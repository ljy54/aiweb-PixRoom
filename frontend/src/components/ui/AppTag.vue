<script setup lang="ts">
withDefaults(
  defineProps<{ tone?: 'default' | 'lamp' | 'mint' | 'coral' | 'blue' | 'danger'; size?: 'sm' | 'md' }>(),
  { tone: 'default', size: 'sm' },
)
</script>

<template>
  <span class="app-tag" :class="['app-tag--' + tone, 'app-tag--' + size]"><slot /></span>
</template>

<style scoped>
.app-tag {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  border: 1px solid var(--pr-line-strong);
  border-radius: var(--pr-radius);
  color: var(--pr-muted);
  font-family: var(--pr-font-display);
  letter-spacing: 0.04em;
  white-space: nowrap;
}
.app-tag--sm {
  padding: 2px 6px;
  font-size: var(--pr-fs-2xs);
}
.app-tag--md {
  padding: 4px 8px;
  font-size: var(--pr-fs-xs);
}
.app-tag--lamp {
  border-color: rgba(242, 193, 78, 0.5);
  color: var(--pr-lamp);
}
.app-tag--mint {
  border-color: rgba(143, 211, 199, 0.5);
  color: var(--pr-mint);
}
.app-tag--coral {
  border-color: rgba(242, 131, 107, 0.5);
  color: var(--pr-coral);
}
.app-tag--blue {
  border-color: rgba(122, 167, 255, 0.5);
  color: var(--pr-blue);
}
.app-tag--danger {
  border-color: rgba(239, 107, 107, 0.5);
  color: var(--pr-danger);
}
</style>
