<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { prefersReducedMotion } from '@/motion'

/**
 * 像素气泡 + 打字机文本（首页房间 / 登录页问候共用）：
 * - 定时器逐字揭示，reduced-motion 直接给全文；
 * - 可见文本 aria-hidden，真正给读屏的是根节点的 aria-label（避免逐字朗读）。
 */
const props = withDefaults(
  defineProps<{
    text: string
    /** 每个字的毫秒数 */
    speed?: number
    label?: string
  }>(),
  {
    speed: 55,
    label: '小鲸',
  },
)

const shown = ref('')
let timer: ReturnType<typeof setInterval> | undefined

function stop(): void {
  if (timer !== undefined) {
    clearInterval(timer)
    timer = undefined
  }
}

function type(): void {
  stop()
  const full = props.text
  if (prefersReducedMotion()) {
    shown.value = full
    return
  }
  shown.value = ''
  let index = 0
  timer = setInterval(() => {
    index += 1
    shown.value = full.slice(0, index)
    if (index >= full.length) stop()
  }, props.speed)
}

const typing = computed(() => shown.value.length < props.text.length)

watch(() => props.text, type)
onMounted(type)
onBeforeUnmount(stop)
</script>

<template>
  <p class="live-bubble" :aria-label="text">
    <span v-if="label" class="live-bubble__label" aria-hidden="true">{{ label }}</span>
    <span class="live-bubble__text" aria-hidden="true">
      {{ shown }}<span v-if="typing" class="live-bubble__caret">▍</span>
    </span>
  </p>
</template>

<style scoped>
.live-bubble {
  position: relative;
  display: flex;
  flex-direction: column;
  gap: 2px;
  margin: 0;
  padding: 6px 8px 7px;
  border: 2px solid var(--pr-line-strong);
  background: var(--pr-surface-2);
  box-shadow: 3px 3px 0 rgba(0, 0, 0, 0.3);
  color: var(--pr-text);
  font-size: 12px;
  line-height: 1.5;
  min-height: 34px;
}

.live-bubble__label {
  font-family: var(--pr-font-display);
  font-size: 10px;
  letter-spacing: 0.16em;
  color: var(--pr-lamp);
}

.live-bubble__caret {
  color: var(--pr-mint);
  animation: live-bubble-caret 1s steps(2, end) infinite;
}

/* 像素小尾巴：8×8 方块只留右/下边框，形成阶梯状尖角 */
.live-bubble::after {
  content: '';
  position: absolute;
  left: 12px;
  bottom: -8px;
  width: 8px;
  height: 8px;
  background: var(--pr-surface-2);
  border-right: 2px solid var(--pr-line-strong);
  border-bottom: 2px solid var(--pr-line-strong);
}

@keyframes live-bubble-caret {
  from {
    opacity: 1;
  }
  to {
    opacity: 0;
  }
}

@media (prefers-reduced-motion: reduce) {
  .live-bubble__caret {
    display: none;
  }
}
</style>
