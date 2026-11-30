<!-- Bevel button mechanism adapted from Uiverse.io by barisdogansutcu (MIT) — https://uiverse.io/barisdogansutcu/heavy-dragon-15 -->
<script setup lang="ts">
withDefaults(
  defineProps<{
    variant?: 'primary' | 'ghost' | 'danger' | 'soft' | 'lamp' | 'bevel'
    size?: 'sm' | 'md' | 'lg'
    loading?: boolean
    disabled?: boolean
    type?: 'button' | 'submit'
    block?: boolean
  }>(),
  { variant: 'primary', size: 'md', loading: false, disabled: false, type: 'button', block: false },
)

defineEmits<{ click: [event: MouseEvent] }>()
</script>

<template>
  <button
    :type="type"
    class="app-button"
    :class="['app-button--' + variant, 'app-button--' + size, { 'app-button--block': block }]"
    :disabled="disabled || loading"
    @click="$emit('click', $event)"
  >
    <!-- loading 态：3 个像素方块依次亮灭（step-2 阶跃），沿用 disabled 语义与 aria-hidden -->
    <span v-if="loading" class="app-button__pixels" aria-hidden="true">
      <i
        v-for="index in 3"
        :key="index"
        class="app-button__pixel"
        :style="{ animationDelay: (index - 1) * 90 + 'ms' }"
      />
    </span>
    <slot />
  </button>
</template>

<style scoped>
.app-button {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: var(--pr-space-2);
  border: 2px solid transparent;
  border-radius: var(--pr-radius);
  font-family: var(--pr-font-display);
  font-size: var(--pr-fs-sm);
  letter-spacing: 0.04em;
  line-height: 1;
  white-space: nowrap;
  transition:
    transform var(--pr-dur-fast) var(--pr-ease-step-2),
    box-shadow var(--pr-dur-fast) var(--pr-ease-step-2),
    background-color var(--pr-transition),
    border-color var(--pr-transition),
    color var(--pr-transition);
}

.app-button--sm {
  padding: 7px 10px;
  font-size: var(--pr-fs-xs);
}
.app-button--md {
  padding: 10px 16px;
}
.app-button--lg {
  padding: 14px 22px;
  font-size: var(--pr-fs-md);
}

.app-button--block {
  width: 100%;
}

.app-button--primary {
  background: var(--pr-lamp);
  border-color: var(--pr-lamp-soft);
  color: #1c1608;
  box-shadow: 3px 3px 0 rgba(0, 0, 0, 0.35);
}
.app-button--primary:hover:not(:disabled) {
  background: var(--pr-lamp-soft);
  transform: translate(-1px, -1px);
}

.app-button--soft {
  background: var(--pr-surface-2);
  border-color: var(--pr-line-strong);
  color: var(--pr-text);
}
.app-button--soft:hover:not(:disabled) {
  border-color: var(--pr-mint);
  color: var(--pr-mint);
}

.app-button--ghost {
  background: transparent;
  border-color: var(--pr-line);
  color: var(--pr-muted);
}
.app-button--ghost:hover:not(:disabled) {
  border-color: var(--pr-line-strong);
  color: var(--pr-text);
}

.app-button--danger {
  background: transparent;
  border-color: rgba(239, 107, 107, 0.5);
  color: var(--pr-danger);
}
.app-button--danger:hover:not(:disabled) {
  background: rgba(239, 107, 107, 0.12);
  border-color: var(--pr-danger);
}

.app-button--lamp {
  background: transparent;
  border-color: rgba(242, 193, 78, 0.55);
  color: var(--pr-lamp);
}
.app-button--lamp:hover:not(:disabled) {
  background: rgba(242, 193, 78, 0.12);
}

/* XP 立体（bevel）按钮：Uiverse 机制的 token 化重着色版本。
   左侧/上方亮边 + 右侧/下方暗边 = 4 层 inset 阴影；outline 1px dotted 内缩 4px 模拟 XP 焦点框；
   :active 交换明暗并下沉 2px；只动 transform/box-shadow，90ms steps(2) 阶跃。 */
.app-button--bevel {
  background: var(--pr-surface-2);
  border-color: var(--pr-bg-deep);
  color: var(--pr-text);
  outline: 1px dotted var(--pr-line-strong);
  outline-offset: -4px;
  box-shadow:
    inset -1px -1px var(--pr-bg-deep),
    inset 1px 1px color-mix(in srgb, var(--pr-line-strong) 65%, var(--pr-text) 35%),
    inset -2px -2px var(--pr-line),
    inset 2px 2px var(--pr-line-strong);
  transition:
    transform var(--pr-dur-fast) var(--pr-ease-step-2),
    box-shadow var(--pr-dur-fast) var(--pr-ease-step-2),
    background-color var(--pr-transition);
}

.app-button--bevel:hover:not(:disabled) {
  background: var(--pr-surface-3);
}

/* 按压机制：交换亮/暗 inset 阴影 + 整体下沉 2px（覆盖通用 :active 的 3px 位移） */
.app-button.app-button--bevel:active:not(:disabled) {
  transform: translateY(2px);
  box-shadow:
    inset -1px -1px color-mix(in srgb, var(--pr-line-strong) 65%, var(--pr-text) 35%),
    inset 1px 1px var(--pr-bg-deep),
    inset -2px -2px var(--pr-line-strong),
    inset 2px 2px var(--pr-line);
}

/* 保留全局 focus-visible 焦点环（bevel 的 outline 会覆盖零优先级全局规则） */
.app-button--bevel:focus-visible {
  outline: 2px solid var(--pr-mint);
  outline-offset: 3px;
}

/* 按压：所有变体统一下沉 3px + 内嵌硬阴影（像素手感），放在变体之后确保覆盖 */
.app-button:active:not(:disabled) {
  transform: translate(3px, 3px);
  box-shadow: inset 0 2px 0 color-mix(in srgb, #000 35%, transparent);
}

.app-button:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}

/* loading：3 个 4×4 像素方块，steps(2) 亮灭，依次错开 90ms */
.app-button__pixels {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  width: 18px;
  height: 8px;
  flex: none;
}

.app-button__pixel {
  width: 4px;
  height: 4px;
  background: currentColor;
  animation: app-button-pixel 0.72s var(--pr-ease-step-2) infinite;
}

@keyframes app-button-pixel {
  0%,
  100% {
    opacity: 0.2;
  }
  50% {
    opacity: 1;
  }
}

@media (prefers-reduced-motion: reduce) {
  .app-button__pixel {
    animation: none;
    opacity: 1;
  }
}
</style>
