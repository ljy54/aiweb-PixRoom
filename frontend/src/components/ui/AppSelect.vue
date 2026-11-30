<script setup lang="ts">
withDefaults(
  defineProps<{
    label?: string
    options: Array<{ value: string; label: string }>
    disabled?: boolean
  }>(),
  { disabled: false },
)

const model = defineModel<string>({ default: '' })
</script>

<template>
  <label class="app-field">
    <span v-if="label" class="app-field__label">{{ label }}</span>
    <select v-model="model" class="app-field__input" :disabled="disabled">
      <option v-for="option in options" :key="option.value" :value="option.value">
        {{ option.label }}
      </option>
    </select>
  </label>
</template>

<style scoped>
.app-field {
  display: flex;
  flex-direction: column;
  gap: 6px;
}
.app-field__label {
  font-family: var(--pr-font-display);
  font-size: var(--pr-fs-xs);
  color: var(--pr-muted);
  letter-spacing: 0.08em;
}
.app-field__input {
  width: 100%;
  padding: 10px 12px;
  background: var(--pr-bg-deep);
  border: 2px solid var(--pr-line);
  border-radius: var(--pr-radius);
  color: var(--pr-text);
}
.app-field__input:focus {
  border-color: var(--pr-lamp);
  outline: none;
}
</style>
