<script setup lang="ts">
import { useUiStore } from '@/stores/ui'

const ui = useUiStore()
</script>

<template>
  <Teleport to="body">
    <div class="app-toasts" aria-live="polite" aria-atomic="false">
      <TransitionGroup name="toast">
        <div
          v-for="toast in ui.toasts"
          :key="toast.id"
          class="app-toast"
          :class="'app-toast--' + toast.type"
          role="status"
        >
          <span class="app-toast__marker" aria-hidden="true" />
          <span>{{ toast.message }}</span>
          <button class="app-toast__close" aria-label="关闭提示" @click="ui.remove(toast.id)">×</button>
        </div>
      </TransitionGroup>
    </div>
  </Teleport>
</template>

<style scoped>
.app-toasts {
  position: fixed;
  right: var(--pr-space-4);
  bottom: var(--pr-space-4);
  z-index: var(--pr-z-toast);
  display: flex;
  flex-direction: column;
  gap: var(--pr-space-2);
  max-width: min(360px, 92vw);
}

.app-toast {
  display: flex;
  align-items: flex-start;
  gap: var(--pr-space-2);
  padding: 10px 12px;
  background: var(--pr-surface);
  border: 2px solid var(--pr-line-strong);
  box-shadow: var(--pr-shadow-pixel);
  color: var(--pr-text);
  font-size: var(--pr-fs-sm);
}

.app-toast__marker {
  width: 8px;
  height: 8px;
  margin-top: 6px;
  flex: none;
  background: var(--pr-blue);
}

.app-toast--success .app-toast__marker {
  background: var(--pr-success);
}
.app-toast--error .app-toast__marker {
  background: var(--pr-danger);
}

.app-toast__close {
  margin-left: auto;
  color: var(--pr-muted);
  font-size: 16px;
  line-height: 1;
}

/* 进场/退场：12px 位移 + 硬阴影（阴影由 .app-toast 的 --pr-shadow-pixel 提供），steps(4) */
.toast-enter-active,
.toast-leave-active {
  transition:
    transform var(--pr-dur-base) var(--pr-ease-step-4),
    opacity var(--pr-dur-base) var(--pr-ease-step-4);
}
.toast-enter-from,
.toast-leave-to {
  opacity: 0;
  transform: translateX(12px);
}
</style>
