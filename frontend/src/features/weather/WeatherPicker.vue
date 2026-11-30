<script setup lang="ts">
import { ref } from 'vue'
import { worldApi } from '@/api/world'
import { useUiStore } from '@/stores/ui'
import { errorMessage } from '@/lib/errors'
import type { EnvironmentSelection, WorldEnvironment, WorldSnapshot } from '@/types/world'
import { WEATHER_OPTIONS, PHASE_OPTIONS, environmentSelection } from './options'
const props = defineProps<{ environment?: WorldEnvironment | null; legacy?: boolean }>()
const emit = defineEmits<{ saved: [snapshot: WorldSnapshot] }>()
const saving = ref(false),
  error = ref(''),
  ui = useUiStore()
async function save(change: EnvironmentSelection) {
  if (saving.value) return
  saving.value = true
  error.value = ''
  try {
    emit('saved', await worldApi.setEnvironment(environmentSelection(props.environment, change)))
  } catch (cause) {
    error.value = errorMessage(cause)
    ui.toast(error.value, 'error')
  } finally {
    saving.value = false
  }
}
</script>
<template>
  <section class="weather-picker" aria-label="天气与时段">
    <div v-if="!legacy" class="weather-picker__row" role="group" aria-label="天气选择">
      <span class="weather-picker__label">天气</span>
      <button
        v-for="option in WEATHER_OPTIONS"
        :key="option.value"
        type="button"
        :disabled="saving || !environment"
        :aria-pressed="(environment?.weatherOverride ?? 'AUTO') === option.value"
        @click="save({ weather: option.value })"
      >
        {{ option.label }}
      </button>
    </div>
    <div class="weather-picker__row room-toolbar__group--phase" role="group" aria-label="房间时段">
      <span class="weather-picker__label">时段</span>
      <button
        v-for="option in PHASE_OPTIONS"
        :key="option.value"
        type="button"
        :disabled="
          saving ||
          !environment ||
          (environment?.weatherOverride === 'METEOR' && option.value !== 'NIGHT')
        "
        :aria-pressed="(environment?.phaseOverride ?? 'AUTO') === option.value"
        @click="save({ phase: option.value })"
      >
        {{ option.label }}
      </button>
    </div>
    <div class="weather-picker__status">
      <span v-if="saving" role="status">保存中…</span>
      <span v-if="environment?.weatherOverride && environment.weatherOverride !== 'AUTO'"
        >手动天气</span
      >
      <span v-if="environment?.phaseOverride && environment.phaseOverride !== 'AUTO'"
        >手动时段</span
      >
      <button
        v-if="environment?.manual"
        type="button"
        :disabled="saving"
        @click="save({ reset: true })"
      >
        恢复自动
      </button>
      <span v-if="environment?.weatherOverride === 'METEOR'">流星使用夜晚时段</span>
      <span v-if="legacy">旧渲染器仅支持时段</span>
    </div>
    <p v-if="error" role="alert">{{ error }}</p>
  </section>
</template>
<style scoped>
.weather-picker {
  display: grid;
  gap: 8px;
  min-width: 0;
  max-width: 100%;
}
.weather-picker__row {
  display: flex;
  gap: 5px;
  align-items: center;
  flex-wrap: wrap;
}
.weather-picker__label {
  color: var(--pr-muted);
  font-size: 13px;
  margin-right: 3px;
}
.weather-picker button {
  padding: 5px 9px;
  border: 1px solid var(--pr-line-strong);
  background: var(--pr-bg-deep);
  color: var(--pr-muted);
  font: inherit;
  font-size: 13px;
  cursor: pointer;
}
.weather-picker button[aria-pressed='true'] {
  color: var(--pr-lamp);
  border-color: var(--pr-lamp);
  background: var(--pr-surface-2);
}
.weather-picker button:disabled {
  opacity: 0.45;
  cursor: default;
}
.weather-picker button:focus-visible {
  outline: 2px solid var(--pr-mint);
  outline-offset: 3px;
}
.weather-picker__status {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  align-items: center;
  font-size: 13px;
  color: var(--pr-mint);
}
.weather-picker__status:empty {
  display: none;
}
.weather-picker__status button {
  color: var(--pr-mint);
}
.weather-picker p {
  font-size: 13px;
  color: var(--pr-coral);
}
</style>
