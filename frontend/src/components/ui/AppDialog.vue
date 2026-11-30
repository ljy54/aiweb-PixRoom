<script setup lang="ts">
import {
  DialogClose,
  DialogContent,
  DialogDescription,
  DialogOverlay,
  DialogPortal,
  DialogRoot,
  DialogTitle,
  Presence,
} from 'reka-ui'

withDefaults(
  defineProps<{ title: string; description?: string; width?: string }>(),
  { width: 'min(560px, 94vw)' },
)

const open = defineModel<boolean>('open', { default: false })
</script>

<template>
  <DialogRoot :open="open" @update:open="open = $event">
    <DialogPortal>
      <!--
        Presence 等关闭动画（[data-state='closed'] 反向动画）播完再卸载；
        Overlay/Content 用 force-mount 保持关闭期间挂载，卸载时序由外层 Presence 控制。
        外部 v-model:open 用法与焦点行为不变（焦点仍由 Reka 的 FocusScope 归还）。
      -->
      <Presence :present="open">
        <DialogOverlay force-mount class="app-dialog__overlay" />
      </Presence>
      <Presence :present="open">
        <DialogContent force-mount class="app-dialog" :style="{ width }">
          <header class="app-dialog__head">
            <div>
              <DialogTitle class="app-dialog__title">{{ title }}</DialogTitle>
              <DialogDescription v-if="description" class="app-dialog__desc">{{ description }}</DialogDescription>
            </div>
            <DialogClose as-child>
              <button class="app-dialog__close" aria-label="关闭对话框">
                <span aria-hidden="true">×</span>
              </button>
            </DialogClose>
          </header>
          <div class="app-dialog__body">
            <slot />
          </div>
          <footer v-if="$slots.footer" class="app-dialog__footer">
            <slot name="footer" />
          </footer>
        </DialogContent>
      </Presence>
    </DialogPortal>
  </DialogRoot>
</template>

<style scoped>
.app-dialog__overlay {
  position: fixed;
  inset: 0;
  z-index: var(--pr-z-dialog);
  background: rgba(8, 10, 14, 0.78);
  animation: app-dialog-fade-in 120ms steps(3);
}

.app-dialog__overlay[data-state='closed'] {
  animation: app-dialog-fade-out 120ms steps(3) forwards;
  pointer-events: none;
}

.app-dialog {
  position: fixed;
  z-index: calc(var(--pr-z-dialog) + 1);
  top: 50%;
  left: 50%;
  transform: translate(-50%, -50%);
  max-height: 88vh;
  overflow-y: auto;
  background: var(--pr-surface);
  border: 2px solid var(--pr-line-strong);
  border-radius: var(--pr-radius);
  box-shadow: var(--pr-shadow-modal);
  animation: app-dialog-pop-in 140ms steps(4);
}

.app-dialog[data-state='closed'] {
  animation: app-dialog-pop-out 120ms steps(3) forwards;
  pointer-events: none;
}

.app-dialog__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--pr-space-4);
  padding: var(--pr-space-4) var(--pr-space-5);
  border-bottom: 2px solid var(--pr-line);
  background: var(--pr-surface-2);
}

.app-dialog__title {
  margin: 0;
  font-family: var(--pr-font-display);
  font-size: 18px;
  color: var(--pr-lamp);
}

.app-dialog__desc {
  margin-top: 4px;
  color: var(--pr-muted);
  font-size: var(--pr-fs-xs);
}

.app-dialog__close {
  width: 28px;
  height: 28px;
  border: 2px solid var(--pr-line-strong);
  color: var(--pr-muted);
  font-size: 18px;
  line-height: 1;
  background: var(--pr-bg-deep);
}
.app-dialog__close:hover {
  color: var(--pr-text);
  border-color: var(--pr-coral);
}

.app-dialog__body {
  padding: var(--pr-space-5);
}

.app-dialog__footer {
  display: flex;
  justify-content: flex-end;
  gap: var(--pr-space-2);
  padding: var(--pr-space-4) var(--pr-space-5);
  border-top: 2px solid var(--pr-line);
  background: var(--pr-bg);
  /* 内容较长的弹窗（如 AI 接入设置）滚动时，保存/关闭按钮始终留在视野内。 */
  position: sticky;
  bottom: 0;
  z-index: 1;
}

@keyframes app-dialog-fade-in {
  from {
    opacity: 0;
  }
}

@keyframes app-dialog-fade-out {
  to {
    opacity: 0;
  }
}

@keyframes app-dialog-pop-in {
  from {
    transform: translate(-50%, -50%) scale(0.96);
    opacity: 0;
  }
}

@keyframes app-dialog-pop-out {
  to {
    transform: translate(-50%, -50%) scale(0.96);
    opacity: 0;
  }
}
</style>
