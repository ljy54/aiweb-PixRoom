<script setup lang="ts">
withDefaults(defineProps<{ title: string; description?: string; icon?: string }>(), { icon: 'grid' })
</script>

<template>
  <div class="app-empty">
    <div class="app-empty__icon" aria-hidden="true">
      <slot name="icon">
        <span>{{ icon === 'grid' ? '▦' : icon }}</span>
      </slot>
    </div>
    <h3 class="app-empty__title">{{ title }}</h3>
    <p v-if="description" class="app-empty__desc">{{ description }}</p>
    <div v-if="$slots.action" class="app-empty__action">
      <slot name="action" />
    </div>
  </div>
</template>

<style scoped>
.app-empty {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: var(--pr-space-3);
  padding: var(--pr-space-7) var(--pr-space-4);
  border: 2px dashed var(--pr-line);
  background: var(--pr-surface);
  text-align: center;
}
.app-empty__icon {
  width: 48px;
  height: 48px;
  display: grid;
  place-items: center;
  border: 2px solid var(--pr-line-strong);
  color: var(--pr-lamp);
  font-size: 22px;
  background: var(--pr-bg);
}
.app-empty__title {
  font-family: var(--pr-font-display);
  font-size: var(--pr-fs-md);
  color: var(--pr-text);
}
.app-empty__desc {
  max-width: 420px;
  color: var(--pr-muted);
  font-size: var(--pr-fs-sm);
}
</style>
