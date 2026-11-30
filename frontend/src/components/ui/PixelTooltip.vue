<!-- Pixel tooltip technique adapted from Uiverse.io by barisdogansutcu (MIT) — https://uiverse.io/barisdogansutcu/plastic-dolphin-67 -->
<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, useId, watch } from 'vue'

const props = withDefaults(
  defineProps<{
    /** 提示文本；支持 \n 换行（例如「组件名 / 占地 / 图层」三段） */
    text?: string
    /** text 的别名，便于语义化调用 */
    label?: string
    placement?: 'top' | 'bottom'
  }>(),
  { text: '', label: '', placement: 'top' },
)

const displayText = computed(() => (props.text || props.label || '').trim())

const tooltipId = `pixel-tooltip-${useId()}`

const wrapperEl = ref<HTMLElement | null>(null)

const hovered = ref(false)
const focused = ref(false)
const touchOpen = ref(false)
const dismissed = ref(false)
const position = ref<{ left: number; top: number } | null>(null)

const visible = computed(
  () => !dismissed.value && displayText.value.length > 0 && (hovered.value || focused.value || touchOpen.value),
)

const bubbleStyle = computed<Record<string, string>>(() => {
  const pos = position.value
  if (!pos) return {} as Record<string, string>
  return { left: `${pos.left}px`, top: `${pos.top}px` }
})

/** 是否支持 hover（触摸设备不绑定 hover，避免 tap 后 hover 卡住浮层） */
function canHover(): boolean {
  if (typeof window === 'undefined' || typeof window.matchMedia !== 'function') return true
  return window.matchMedia('(hover: hover)').matches
}

/** 用触发元素（slot 根节点）的 viewport 矩形定位：顶部提示以自身底边贴住触发元素上方 8px */
function updatePosition() {
  const anchor = wrapperEl.value?.firstElementChild as HTMLElement | null
  if (!anchor) return
  const rect = anchor.getBoundingClientRect()
  if (rect.width === 0 && rect.height === 0) return
  const gap = 8
  // 50% 宽度居中会被视口裁切，按 max-width 的一半做安全边界
  const halfWidth = 120
  const center = rect.left + rect.width / 2
  const left = Math.min(Math.max(center, halfWidth + 4), window.innerWidth - halfWidth - 4)
  const top = props.placement === 'bottom' ? rect.bottom + gap : rect.top - gap
  position.value = { left, top }
}

/** aria-describedby 挂到真正的触发元素（slot 根 DOM 节点）上，保证读屏关联 */
function bindTriggerDescription() {
  const anchor = wrapperEl.value?.firstElementChild as HTMLElement | null
  if (!anchor) return
  if (!displayText.value) {
    anchor.removeAttribute('aria-describedby')
    return
  }
  const existing = anchor.getAttribute('aria-describedby') ?? ''
  if (existing.split(/\s+/).includes(tooltipId)) return
  anchor.setAttribute('aria-describedby', [existing, tooltipId].filter(Boolean).join(' '))
}

function show() {
  dismissed.value = false
}

function onMouseEnter() {
  if (!canHover()) return
  updatePosition()
  hovered.value = true
  show()
}

function onMouseLeave() {
  hovered.value = false
}

function onFocusIn() {
  updatePosition()
  focused.value = true
  show()
}

function onFocusOut(event: FocusEvent) {
  const next = event.relatedTarget as Node | null
  if (!next || !wrapperEl.value?.contains(next)) focused.value = false
}

/** 触摸/触控笔：长按 420ms 显示浮层（快速点按仍交给触发元素自身的业务 click，避免与「放入房间」冲突） */
let touchTimer: number | undefined

function clearTouchTimer() {
  if (touchTimer !== undefined) {
    window.clearTimeout(touchTimer)
    touchTimer = undefined
  }
}

function onPointerDown(event: PointerEvent) {
  if (event.pointerType === 'mouse') return
  dismissed.value = false
  if (touchOpen.value && visible.value) {
    // 浮层已打开：再次长按/点按关闭
    clearTouchTimer()
    touchOpen.value = false
    return
  }
  clearTouchTimer()
  touchTimer = window.setTimeout(() => {
    touchTimer = undefined
    updatePosition()
    touchOpen.value = true
  }, 420)
}

function onPointerUp() {
  clearTouchTimer()
}

function closeAll() {
  touchOpen.value = false
  hovered.value = false
  dismissed.value = true
}

/** 点击浮层与触发元素之外的区域关闭（capture 阶段先于业务 click） */
function onDocumentPointerDown(event: PointerEvent) {
  const target = event.target as Node | null
  if (target && wrapperEl.value?.contains(target)) return
  if (touchOpen.value) touchOpen.value = false
}

function onKeydown(event: KeyboardEvent) {
  if (event.key !== 'Escape' || !visible.value) return
  closeAll()
}

let listening = false

function startPositionTracking() {
  if (listening) return
  listening = true
  void nextTick(() => {
    updatePosition()
    bindTriggerDescription()
  })
  window.addEventListener('scroll', updatePosition, true)
  window.addEventListener('resize', updatePosition)
}

function stopPositionTracking() {
  if (!listening) return
  listening = false
  window.removeEventListener('scroll', updatePosition, true)
  window.removeEventListener('resize', updatePosition)
}

watch(visible, (isVisible) => {
  if (isVisible) startPositionTracking()
  else stopPositionTracking()
})

onMounted(() => {
  bindTriggerDescription()
  document.addEventListener('pointerdown', onDocumentPointerDown, true)
  window.addEventListener('keydown', onKeydown)
})

onBeforeUnmount(() => {
  clearTouchTimer()
  stopPositionTracking()
  document.removeEventListener('pointerdown', onDocumentPointerDown, true)
  window.removeEventListener('keydown', onKeydown)
})
</script>

<template>
  <span
    ref="wrapperEl"
    class="pixel-tooltip"
    @mouseenter="onMouseEnter"
    @mouseleave="onMouseLeave"
    @focusin="onFocusIn"
    @focusout="onFocusOut"
    @pointerdown="onPointerDown"
    @pointerup="onPointerUp"
    @pointercancel="onPointerUp"
    @pointerleave="onPointerUp"
  >
    <slot />
    <Teleport to="body">
      <span
        v-if="visible"
        :id="tooltipId"
        class="pixel-tooltip__bubble"
        :class="`pixel-tooltip__bubble--${placement}`"
        :style="bubbleStyle"
        role="tooltip"
      >
        <!-- 原创 16×16 像素气泡图标（自绘，非任何第三方 IP 美术） -->
        <svg class="pixel-tooltip__icon" width="12" height="12" viewBox="0 0 16 16" aria-hidden="true" focusable="false">
          <g class="pixel-tooltip__icon-body">
            <rect x="3" y="1" width="10" height="1" />
            <rect x="2" y="2" width="1" height="7" />
            <rect x="13" y="2" width="1" height="7" />
            <rect x="3" y="9" width="10" height="1" />
            <rect x="5" y="10" width="2" height="1" />
            <rect x="5" y="11" width="1" height="2" />
          </g>
          <g class="pixel-tooltip__icon-dots">
            <rect x="6" y="5" width="1" height="1" />
            <rect x="8" y="5" width="1" height="1" />
            <rect x="10" y="5" width="1" height="1" />
          </g>
        </svg>
        <span class="pixel-tooltip__text">{{ displayText }}</span>
      </span>
    </Teleport>
  </span>
</template>

<style scoped>
.pixel-tooltip {
  display: inline-flex;
  min-width: 0;
}

/* 2px 硬边 + 像素硬阴影；不缩放，避免糊边 */
.pixel-tooltip__bubble {
  position: fixed;
  z-index: var(--pr-z-toast);
  display: inline-flex;
  align-items: flex-start;
  gap: 6px;
  max-width: min(240px, calc(100vw - 24px));
  padding: 7px 9px;
  background: var(--pr-surface);
  border: 2px solid var(--pr-line-strong);
  border-radius: var(--pr-radius);
  box-shadow: var(--pr-shadow-pixel);
  color: var(--pr-text);
  font-family: var(--pr-font-display);
  font-size: var(--pr-fs-2xs);
  line-height: 1.5;
  pointer-events: none;
}

.pixel-tooltip__bubble--top {
  /* 出现位移动画：从 translateY(-8px) 处 steps(3) 落到锚点上方 8px */
  transform: translate(-50%, -100%);
  animation: pixel-tooltip-in-top var(--pr-dur-base) steps(3, end);
}

.pixel-tooltip__bubble--bottom {
  transform: translate(-50%, 0);
  animation: pixel-tooltip-in-bottom var(--pr-dur-base) steps(3, end);
}

@keyframes pixel-tooltip-in-top {
  from {
    opacity: 0;
    transform: translate(-50%, calc(-100% - 8px));
  }
  to {
    opacity: 1;
    transform: translate(-50%, -100%);
  }
}

@keyframes pixel-tooltip-in-bottom {
  from {
    opacity: 0;
    transform: translate(-50%, 8px);
  }
  to {
    opacity: 1;
    transform: translate(-50%, 0);
  }
}

.pixel-tooltip__text {
  white-space: pre-line;
  overflow-wrap: anywhere;
}

.pixel-tooltip__icon {
  flex: none;
  margin-top: 1px;
  shape-rendering: crispEdges;
  image-rendering: pixelated;
}

.pixel-tooltip__icon-body {
  fill: var(--pr-lamp);
}

.pixel-tooltip__icon-dots {
  fill: var(--pr-mint);
}

@media (prefers-reduced-motion: reduce) {
  .pixel-tooltip__bubble {
    animation: none !important;
  }
}
</style>
