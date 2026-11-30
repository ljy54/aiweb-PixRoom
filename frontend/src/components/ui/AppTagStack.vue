<!-- Stacked metadata interaction pattern (LeiBox stacked-metadata, MECHANISM ONLY — no copied code). Pixel re-implementation for PixRoom. -->
<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, useId, watch } from 'vue'
import AppTag from './AppTag.vue'

/** 叠放标签项：文案 + AppTag tone */
interface TagStackItem {
  text: string
  tone?: 'default' | 'lamp' | 'mint' | 'coral' | 'blue' | 'danger'
}

const props = withDefaults(
  defineProps<{
    tags: TagStackItem[]
    /** 叠放态最多显示几个标签，其余收进「+K」徽标（默认 2） */
    max?: number
    /** 读屏用的分组名，例如「组件标签」「记忆标签」 */
    label?: string
  }>(),
  { max: 2, label: '标签' },
)

const normalizedTags = computed<TagStackItem[]>(() =>
  props.tags
    .map((tag) => ({ text: tag.text.trim(), tone: tag.tone ?? 'default' }))
    .filter((tag) => tag.text.length > 0),
)

const isStack = computed(() => normalizedTags.value.length > 1)
const singleTag = computed(() => (normalizedTags.value.length === 1 ? normalizedTags.value[0]! : null))
const maxVisible = computed(() => Math.max(1, Math.floor(props.max)))
const visibleTags = computed(() => normalizedTags.value.slice(0, maxVisible.value))
const hiddenTags = computed(() => normalizedTags.value.slice(maxVisible.value))
const hiddenCount = computed(() => hiddenTags.value.length)
const textList = computed(() => normalizedTags.value.map((tag) => tag.text).join('、'))
const hiddenText = computed(() => hiddenTags.value.map((tag) => tag.text).join('、'))

const hovered = ref(false)
const focused = ref(false)
const pinned = ref(false)
const dismissed = ref(false)

/** 展开 = 悬停 / 键盘焦点 / 触摸点击固定（任一生效）；Esc 或再次点击可收起 */
const expanded = computed(
  () => isStack.value && !dismissed.value && (pinned.value || hovered.value || focused.value),
)

/** 触发按钮的可读名称包含全部标签文本，读屏不必依赖隐藏列表 */
const toggleLabel = computed(() => {
  const action = expanded.value ? '收起' : '展开'
  return `${action}（${props.label}）：${textList.value}`
})
const moreLabel = computed(() => `还有 ${hiddenCount.value} 个标签：${hiddenText.value}`)

const wrapperEl = ref<HTMLElement | null>(null)
const panelEl = ref<HTMLElement | null>(null)
const panelStyle = ref<Record<string, string>>({})
const panelId = `tag-stack-panel-${useId()}`

function canHover(): boolean {
  if (typeof window === 'undefined' || typeof window.matchMedia !== 'function') return true
  return window.matchMedia('(hover: hover)').matches
}

/** 浮出完整标签行：fixed 定位在叠放标签下方/上方，并夹在视口内（不撑破卡片、不产生页面滚动） */
function updatePanelPosition() {
  const wrapper = wrapperEl.value
  const panel = panelEl.value
  if (!wrapper || !panel) return
  const rect = wrapper.getBoundingClientRect()
  const panelWidth = panel.offsetWidth
  const panelHeight = panel.offsetHeight
  const gap = 6
  const vw = window.innerWidth
  const vh = window.innerHeight

  let top = rect.bottom + gap
  if (top + panelHeight > vh - 8 && rect.top - gap - panelHeight >= 8) {
    top = rect.top - gap - panelHeight
  }
  top = Math.max(8, Math.min(top, vh - panelHeight - 8))
  const left = Math.max(8, Math.min(rect.left, Math.max(8, vw - panelWidth - 8)))
  panelStyle.value = { left: `${Math.round(left)}px`, top: `${Math.round(top)}px` }
}

let tracking = false

function startTracking() {
  if (tracking) return
  tracking = true
  window.addEventListener('scroll', updatePanelPosition, true)
  window.addEventListener('resize', updatePanelPosition)
}

function stopTracking() {
  if (!tracking) return
  tracking = false
  window.removeEventListener('scroll', updatePanelPosition, true)
  window.removeEventListener('resize', updatePanelPosition)
}

watch(expanded, (value) => {
  if (value) {
    startTracking()
    void nextTick(updatePanelPosition)
  } else {
    stopTracking()
  }
})

function onMouseEnter() {
  if (!canHover()) return
  dismissed.value = false
  hovered.value = true
}

function onMouseLeave() {
  hovered.value = false
  dismissed.value = false
}

function onFocusIn() {
  dismissed.value = false
  focused.value = true
}

function onFocusOut(event: FocusEvent) {
  const next = event.relatedTarget as Node | null
  if (!next || !wrapperEl.value?.contains(next)) {
    focused.value = false
    dismissed.value = false
  }
}

/** 点击/Enter/Space 切换固定展开；已固定时再次触发收起（即使仍悬停/聚焦） */
function toggle() {
  if (!isStack.value) return
  if (pinned.value) {
    pinned.value = false
    dismissed.value = true
  } else {
    pinned.value = true
    dismissed.value = false
  }
}

/** Esc / 点击外部：收起 */
function dismiss() {
  pinned.value = false
  dismissed.value = true
}

function onDocumentPointerDown(event: PointerEvent) {
  const target = event.target as Node | null
  if (target && wrapperEl.value?.contains(target)) return
  if (pinned.value || expanded.value) dismiss()
}

onMounted(() => {
  void nextTick(updatePanelPosition)
  document.addEventListener('pointerdown', onDocumentPointerDown, true)
})

onBeforeUnmount(() => {
  stopTracking()
  document.removeEventListener('pointerdown', onDocumentPointerDown, true)
})
</script>

<template>
  <span
    v-if="isStack"
    ref="wrapperEl"
    class="app-tag-stack"
    :class="{ 'app-tag-stack--expanded': expanded }"
    @mouseenter="onMouseEnter"
    @mouseleave="onMouseLeave"
    @focusin="onFocusIn"
    @focusout="onFocusOut"
    @keydown.esc="dismiss"
  >
    <!-- 叠放视觉（纯装饰，读屏走下方完整列表与按钮 aria-label） -->
    <span class="app-tag-stack__compact" aria-hidden="true">
      <AppTag
        v-for="(tag, index) in visibleTags"
        :key="'c-' + index + '-' + tag.text"
        class="app-tag-stack__compact-tag"
        :class="{ 'app-tag-stack__compact-tag--stacked': index > 0 }"
        :tone="tag.tone"
      >
        {{ tag.text }}
      </AppTag>
    </span>
    <span
      v-if="hiddenCount > 0"
      class="app-tag-stack__more"
      :class="{ 'app-tag-stack__more--hidden': expanded }"
      :aria-label="moreLabel"
    >
      +{{ hiddenCount }}
    </span>

    <button
      type="button"
      class="app-tag-stack__toggle"
      :aria-expanded="expanded"
      :aria-controls="panelId"
      :aria-label="toggleLabel"
      @click="toggle"
    />

    <!-- 完整标签列表：始终在 DOM 中可被读屏；视觉上默认透明，展开时浮出，不改变卡片高度 -->
    <Teleport to="body">
      <span
        ref="panelEl"
        :id="panelId"
        class="app-tag-stack__panel"
        :class="{ 'app-tag-stack__panel--open': expanded }"
        :style="panelStyle"
        role="group"
        :aria-label="props.label + '：' + textList"
      >
        <AppTag
          v-for="(tag, index) in normalizedTags"
          :key="'p-' + index + '-' + tag.text"
          class="app-tag-stack__tag"
          :tone="tag.tone"
        >
          {{ tag.text }}
        </AppTag>
      </span>
    </Teleport>
  </span>

  <!-- 单标签：不强上叠放/展开，保持普通 AppTag -->
  <span v-else-if="singleTag" class="app-tag-stack-single">
    <AppTag :tone="singleTag.tone">{{ singleTag.text }}</AppTag>
  </span>
</template>

<style scoped>
.app-tag-stack {
  position: relative;
  display: inline-flex;
  align-items: center;
  max-width: 100%;
  min-width: 0;
  vertical-align: middle;
}

/* 叠放视觉：首标签 + 后续标签负 margin 叠压、轻微上移，营造堆叠层次 */
.app-tag-stack__compact {
  display: inline-flex;
  align-items: center;
  min-width: 0;
}

.app-tag-stack__compact-tag {
  position: relative;
}

.app-tag-stack__compact-tag--stacked {
  margin-left: -6px;
  transform: translateY(-2px);
  background: var(--tag-stack-bg, var(--pr-bg));
}

/* 「+K」徽标：带 aria-label，展开时视觉隐藏但仍在 DOM 中 */
.app-tag-stack__more {
  display: inline-flex;
  align-items: center;
  margin-left: 4px;
  padding: 2px 5px;
  border: 1px dashed var(--pr-line-strong);
  border-radius: var(--pr-radius);
  color: var(--pr-muted);
  background: var(--pr-bg-deep);
  font-family: var(--pr-font-display);
  font-size: var(--pr-fs-2xs);
  line-height: 1.4;
  white-space: nowrap;
}

.app-tag-stack__more--hidden {
  opacity: 0;
}

/* 透明按钮盖住叠放区域：键盘可达、aria-expanded 开关；不改变视觉 */
.app-tag-stack__toggle {
  position: absolute;
  inset: 0;
  z-index: 2;
  width: 100%;
  height: 100%;
  padding: 0;
  border: 0;
  background: transparent;
  cursor: pointer;
}

/* 完整标签行：fixed 浮层，不参与卡片布局（展开不跳高），由 JS 夹在视口内 */
.app-tag-stack__panel {
  position: fixed;
  z-index: var(--pr-z-header);
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px;
  width: max-content;
  max-width: min(320px, calc(100vw - 32px));
  padding: 5px;
  border: 2px solid var(--pr-line-strong);
  border-radius: var(--pr-radius);
  background: var(--pr-surface);
  box-shadow: var(--pr-shadow-pixel);
  opacity: 0;
  pointer-events: none;
}

.app-tag-stack__panel--open {
  opacity: 1;
  animation: app-tag-stack-panel-in 120ms steps(3, end);
}

/* 展开：标签以 margin-left 阶跃过渡成完整标签行（120ms steps(3)） */
.app-tag-stack__panel .app-tag-stack__tag {
  transition: margin-left 120ms steps(3, end);
}

.app-tag-stack__panel--open .app-tag-stack__tag {
  animation: app-tag-stack-spread 120ms steps(3, end) both;
}

@keyframes app-tag-stack-panel-in {
  from {
    opacity: 0;
  }
  to {
    opacity: 1;
  }
}

@keyframes app-tag-stack-spread {
  from {
    margin-left: -6px;
  }
  to {
    margin-left: 0;
  }
}

.app-tag-stack-single {
  display: inline-flex;
  align-items: center;
  max-width: 100%;
}

@media (prefers-reduced-motion: reduce) {
  .app-tag-stack__panel--open,
  .app-tag-stack__panel--open .app-tag-stack__tag {
    animation: none;
  }
}
</style>
