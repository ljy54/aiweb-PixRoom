<script setup lang="ts">
withDefaults(
  defineProps<{
    label?: string
    error?: string
    hint?: string
    type?: string
    placeholder?: string
    autocomplete?: string
    disabled?: boolean
    maxlength?: number
    /** 可访问名称（透传到原生 input；aria-label 属性会按 kebab-case 映射到本 prop） */
    ariaLabel?: string
    id?: string
  }>(),
  { type: 'text', disabled: false },
)

const model = defineModel<string>({ default: '' })
</script>

<template>
  <label class="app-field">
    <span v-if="label" class="app-field__label">{{ label }}</span>
    <input
      :id="id"
      v-model="model"
      class="app-field__input"
      :class="{ 'app-field__input--error': error }"
      :type="type"
      :placeholder="placeholder"
      :autocomplete="autocomplete"
      :disabled="disabled"
      :maxlength="maxlength"
      :aria-label="ariaLabel"
    />
    <span v-if="error" class="app-field__error" role="alert">{{ error }}</span>
    <span v-else-if="hint" class="app-field__hint">{{ hint }}</span>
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
  transition: border-color var(--pr-transition);
}

.app-field__input::placeholder {
  color: var(--pr-muted-2);
}

.app-field__input:focus {
  border-color: var(--pr-lamp);
  outline: none;
}

.app-field__input--error {
  border-color: var(--pr-danger);
}

.app-field__error {
  color: var(--pr-danger);
  font-size: var(--pr-fs-xs);
}

.app-field__hint {
  color: var(--pr-muted-2);
  font-size: var(--pr-fs-xs);
}
</style>
