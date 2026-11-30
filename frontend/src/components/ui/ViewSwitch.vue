<script setup lang="ts">
/**
 * 通用像素分段视图切换控件（P1：探索页 Feed 三视图 / 个人页两视图共用）。
 * - 纯展示控件：只 emit `update:modelValue`，布局切换、FLIP、切换锁由页面负责；
 * - `aria-pressed` 表达选中态；原生 button 保证 Tab + Enter/Space 键盘可达、焦点不丢；
 * - `disabled` 仅做 aria-disabled + 忽略点击（切换动画期间防连点），不卸载 DOM、不抢焦点。
 */
export interface ViewSwitchOption {
  value: string
  label: string
}

const props = withDefaults(
  defineProps<{
    modelValue: string
    options: ViewSwitchOption[]
    /** 无障碍组名，如「切换 Feed 视图」 */
    label?: string
    disabled?: boolean
  }>(),
  { label: '切换视图', disabled: false },
)

const emit = defineEmits<{ 'update:modelValue': [value: string] }>()

function select(value: string): void {
  if (props.disabled || value === props.modelValue) return
  emit('update:modelValue', value)
}
</script>

<template>
  <div class="view-switch" role="group" :aria-label="label">
    <button
      v-for="option in options"
      :key="option.value"
      type="button"
      class="view-switch__btn"
      :class="{ 'view-switch__btn--active': modelValue === option.value }"
      :aria-pressed="modelValue === option.value"
      :aria-disabled="disabled ? 'true' : undefined"
      @click="select(option.value)"
    >
      {{ option.label }}
    </button>
  </div>
</template>

<style scoped>
/* 像素分段控件：2px 硬边、方块选中底，样式沿用 tokens.css 变量 */
.view-switch {
  display: inline-flex;
  align-items: stretch;
  min-width: 0;
  border: 2px solid var(--pr-line-strong);
  background: var(--pr-bg-deep);
}

.view-switch__btn {
  padding: 6px 12px;
  border: none;
  border-right: 2px solid var(--pr-line);
  background: transparent;
  color: var(--pr-muted);
  font-family: var(--pr-font-display);
  font-size: var(--pr-fs-xs);
  letter-spacing: 0.04em;
  line-height: 1.4;
  white-space: nowrap;
  cursor: pointer;
  transition:
    background-color var(--pr-dur-fast) var(--pr-ease-step-2),
    color var(--pr-dur-fast) var(--pr-ease-step-2);
}

.view-switch__btn:last-child {
  border-right: none;
}

.view-switch__btn--active {
  background: var(--pr-lamp);
  color: var(--pr-bg-deep);
}

.view-switch__btn[aria-disabled='true'] {
  cursor: progress;
}

@media (hover: hover) and (pointer: fine) {
  .view-switch__btn:not(.view-switch__btn--active):hover {
    color: var(--pr-text);
  }
}

@media (prefers-reduced-motion: reduce) {
  .view-switch__btn {
    transition: none;
  }
}
</style>
