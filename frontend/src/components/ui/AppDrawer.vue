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
import { ref } from 'vue'
const touchStart=ref<{x:number;y:number}|null>(null)
function start(event:TouchEvent){const p=event.touches[0];if(p)touchStart.value={x:p.clientX,y:p.clientY}}
function finish(event:TouchEvent){const p=event.changedTouches[0],start=touchStart.value;if(p&&start&&p.clientY-start.y>90&&Math.abs(p.clientX-start.x)<60)open.value=false;touchStart.value=null}

withDefaults(
  defineProps<{ title: string; description?: string; side?: 'right' | 'bottom' | 'left'; width?: string }>(),
  { side: 'right', width: 'min(420px, 100vw)' },
)

const open = defineModel<boolean>('open', { default: false })
</script>

<template>
  <DialogRoot :open="open" @update:open="open = $event">
    <DialogPortal>
      <!--
        与 AppDialog 相同：Presence 负责等退场动画播完再卸载，
        force-mount 让 Overlay/Content 在 [data-state='closed'] 期间保持挂载做反向动画。
      -->
      <Presence :present="open">
        <DialogOverlay force-mount class="app-drawer__overlay" />
      </Presence>
      <Presence :present="open">
        <DialogContent force-mount class="app-drawer" :class="'app-drawer--' + side" :style="side === 'bottom' ? {} : { width }">
          <header class="app-drawer__head" @touchstart.passive="start" @touchend.passive="finish">
            <div>
              <DialogTitle class="app-drawer__title">{{ title }}</DialogTitle>
              <DialogDescription v-if="description" class="app-drawer__desc">{{ description }}</DialogDescription>
            </div>
            <DialogClose as-child>
              <button class="app-drawer__close" aria-label="关闭面板">×</button>
            </DialogClose>
          </header>
          <div class="app-drawer__body">
            <slot />
          </div>
          <footer v-if="$slots.footer" class="app-drawer__footer">
            <slot name="footer" />
          </footer>
        </DialogContent>
      </Presence>
    </DialogPortal>
  </DialogRoot>
</template>

<style scoped>
.app-drawer__overlay {
  position: fixed;
  inset: 0;
  z-index: var(--pr-z-drawer);
  background: rgba(8, 10, 14, 0.7);
  animation: app-drawer-fade-in 120ms steps(3);
}

.app-drawer__overlay[data-state='closed'] {
  animation: app-drawer-fade-out 120ms steps(3) forwards;
  pointer-events: none;
}

.app-drawer {
  position: fixed;
  z-index: calc(var(--pr-z-drawer) + 1);
  display: flex;
  flex-direction: column;
  background: var(--pr-surface);
  border: 2px solid var(--pr-line-strong);
  box-shadow: var(--pr-shadow-modal);
}

.app-drawer--right {
  top: 0;
  right: 0;
  bottom: 0;
  border-right: none;
  animation: app-drawer-in-right 150ms steps(4);
}

.app-drawer--left {
  top: 0;
  left: 0;
  bottom: 0;
  border-left: none;
  animation: app-drawer-in-left 150ms steps(4);
}

.app-drawer--bottom {
  left: 0;
  right: 0;
  bottom: 0;
  max-height: 82vh;
  border-bottom: none;
  animation: app-drawer-in-bottom 150ms steps(4);
}

/* 退场：与进场相反方向滑出，播完由 Presence 卸载 */
.app-drawer--right[data-state='closed'] {
  animation: app-drawer-out-right 140ms steps(4) forwards;
  pointer-events: none;
}
.app-drawer--left[data-state='closed'] {
  animation: app-drawer-out-left 140ms steps(4) forwards;
  pointer-events: none;
}
.app-drawer--bottom[data-state='closed'] {
  animation: app-drawer-out-bottom 140ms steps(4) forwards;
  pointer-events: none;
}

.app-drawer__head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--pr-space-3);
  padding: var(--pr-space-4);
  border-bottom: 2px solid var(--pr-line);
  background: var(--pr-surface-2);
}

.app-drawer__title {
  font-family: var(--pr-font-display);
  font-size: 18px;
  color: var(--pr-lamp);
}

.app-drawer__desc {
  margin-top: 4px;
  color: var(--pr-muted);
  font-size: var(--pr-fs-xs);
}

.app-drawer__close {
  width: 28px;
  height: 28px;
  border: 2px solid var(--pr-line-strong);
  color: var(--pr-muted);
  font-size: 18px;
  line-height: 1;
  background: var(--pr-bg-deep);
}

.app-drawer__body {
  flex: 1;
  overflow-y: auto;
  padding: var(--pr-space-4);
}

.app-drawer__footer {
  padding: var(--pr-space-3) var(--pr-space-4);
  border-top: 2px solid var(--pr-line);
  background: var(--pr-bg);
}

@keyframes app-drawer-fade-in {
  from {
    opacity: 0;
  }
}
@keyframes app-drawer-fade-out {
  to {
    opacity: 0;
  }
}
@keyframes app-drawer-in-right {
  from {
    transform: translateX(100%);
  }
}
@keyframes app-drawer-in-left {
  from {
    transform: translateX(-100%);
  }
}
@keyframes app-drawer-in-bottom {
  from {
    transform: translateY(100%);
  }
}
@keyframes app-drawer-out-right {
  to {
    transform: translateX(100%);
    opacity: 0;
  }
}
@keyframes app-drawer-out-left {
  to {
    transform: translateX(-100%);
    opacity: 0;
  }
}
@keyframes app-drawer-out-bottom {
  to {
    transform: translateY(100%);
    opacity: 0;
  }
}
</style>

<style scoped>
@media(max-width:768px){.app-drawer{width:100vw!important;max-height:100dvh;inset:0!important;border:0}.app-drawer__head{padding-top:max(20px,env(safe-area-inset-top));touch-action:pan-x}.app-drawer__body{overscroll-behavior:contain}.app-drawer__close{width:40px;height:40px}}
</style>
