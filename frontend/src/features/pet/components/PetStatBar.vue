<script setup lang="ts">
import { computed } from 'vue'
import { clamp } from '@/lib/format'

const props = withDefaults(
  defineProps<{
    label: string
    value: number
    tone?: 'lamp' | 'mint' | 'coral' | 'blue' | 'danger'
    hint?: string
  }>(),
  { tone: 'mint' },
)

const safeValue = computed(() => Math.round(clamp(props.value, 0, 100)))
</script>

<template>
  <div class="stat">
    <div class="stat__head">
      <span class="stat__label">{{ label }}</span>
      <span class="stat__value">{{ safeValue }}%</span>
    </div>
    <div
      class="stat__track"
      role="progressbar"
      :aria-label="label"
      :aria-valuenow="safeValue"
      aria-valuemin="0"
      aria-valuemax="100"
    >
      <div class="stat__fill" :class="'stat__fill--' + tone" :style="{ width: safeValue + '%' }" />
    </div>
    <p v-if="hint" class="stat__hint">{{ hint }}</p>
  </div>
</template>

<style scoped>
.stat {
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-1);
}

.stat__head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: var(--pr-space-2);
}

.stat__label {
  color: var(--pr-muted);
  font-size: 13px;
  font-family: var(--pr-font-display);
  letter-spacing: 0.06em;
}

.stat__value {
  color: var(--pr-text);
  font-size: 13px;
  font-family: var(--pr-font-display);
}

.stat__track {
  height: 10px;
  border: 2px solid var(--pr-line);
  background: var(--pr-bg-deep);
  overflow: hidden;
}

.stat__fill {
  height: 100%;
  transition: width var(--pr-transition);
}

.stat__fill--lamp {
  background: var(--pr-lamp);
}
.stat__fill--mint {
  background: var(--pr-mint);
}
.stat__fill--coral {
  background: var(--pr-coral);
}
.stat__fill--blue {
  background: var(--pr-blue);
}
.stat__fill--danger {
  background: var(--pr-danger);
}

.stat__hint {
  color: var(--pr-muted-2);
  font-size: 12px;
}
</style>
