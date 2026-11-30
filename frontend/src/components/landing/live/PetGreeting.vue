<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import LiveBubble from './LiveBubble.vue'
import LivePet from './LivePet.vue'
import { LOGIN_LINES } from './liveData'
import { prefersReducedMotion } from '@/motion'

/**
 * 登录 / 注册页的小鲸问候：鲸鱼精灵表 + 打字机气泡，10 秒换一句。
 * 页面在后台或 reduced-motion 时不轮播，避免无意义的定时器。
 */
const lines = LOGIN_LINES
const index = ref(0)
const line = computed(() => lines[index.value] ?? '')
const reduced = prefersReducedMotion()

let timer: number | undefined

onMounted(() => {
  if (reduced) return
  timer = window.setInterval(() => {
    if (document.hidden) return
    index.value = (index.value + 1) % lines.length
  }, 9000)
})

onBeforeUnmount(() => window.clearInterval(timer))
</script>

<template>
  <div class="pet-greeting">
    <LivePet class="pet-greeting__pet" kind="whale" clip="idle" :fluid="false" :scale="1" />
    <LiveBubble class="pet-greeting__bubble" :text="line" />
  </div>
</template>

<style scoped>
.pet-greeting {
  display: flex;
  align-items: flex-end;
  gap: var(--pr-space-2);
  margin-bottom: var(--pr-space-4);
}

.pet-greeting__pet {
  flex: none;
  animation: pet-greeting-float 3.6s steps(3, end) infinite alternate;
}

.pet-greeting__bubble {
  flex: 1 1 auto;
  min-width: 0;
}

@keyframes pet-greeting-float {
  from {
    transform: translateY(0);
  }
  to {
    transform: translateY(-3px);
  }
}

@media (max-width: 420px) {
  .pet-greeting__pet {
    display: none;
  }
}

@media (prefers-reduced-motion: reduce) {
  .pet-greeting__pet {
    animation: none;
  }
}
</style>
