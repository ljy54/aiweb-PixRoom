<script setup lang="ts">
import { computed, onUnmounted, watch } from 'vue'
import { RouterView, useRoute } from 'vue-router'
import AppLayout from './layouts/AppLayout.vue'
import AuthLayout from './layouts/AuthLayout.vue'
import AppToast from './components/ui/AppToast.vue'
import { markMotionSettled, resetMotionSettled } from './motion'

const route = useRoute()

const layout = computed(() => {
  switch (route.meta.layout) {
    case 'auth':
      return AuthLayout
    case 'app':
      return AppLayout
    default:
      return 'div'
  }
})

// 路由进入动画 180ms，留余量后给 <html> 打 settle 标记（供测试/截图等待）。
// 取 240ms 保证从路由切换算起 260ms 内一定可观察到标记；
// landing（layout=blank）由首页自己做 ~700ms 首屏编排，这里用 700ms 兜底，保证也有标记。
const APP_SETTLE_DELAY = 240
const LANDING_SETTLE_DELAY = 700
let settleTimer: ReturnType<typeof setTimeout> | undefined

function scheduleSettle(): void {
  if (settleTimer !== undefined) clearTimeout(settleTimer)
  const delay = route.meta.layout === 'blank' ? LANDING_SETTLE_DELAY : APP_SETTLE_DELAY
  settleTimer = setTimeout(() => {
    settleTimer = undefined
    markMotionSettled()
  }, delay)
}

// 路由切换（含首次进入）先清标，再在下一帧计时；保证测试等待的是新页面的动画结束
watch(
  () => route.fullPath,
  () => {
    resetMotionSettled()
    if (settleTimer !== undefined) {
      clearTimeout(settleTimer)
      settleTimer = undefined
    }
    requestAnimationFrame(scheduleSettle)
  },
  { immediate: true },
)

onUnmounted(() => {
  if (settleTimer !== undefined) clearTimeout(settleTimer)
})
</script>

<template>
  <component :is="layout" class="app-shell">
    <RouterView v-slot="{ Component }">
      <!-- 只做进入、不做退场：landing（layout=blank）不加 .page-view，由首页自身编排 -->
      <component
        :is="Component"
        :key="route.path"
        :class="{ 'page-view': route.meta.layout === 'app' || route.meta.layout === 'auth' }"
      />
    </RouterView>
  </component>
  <AppToast />
</template>
