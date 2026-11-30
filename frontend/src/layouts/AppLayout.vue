<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { useUiStore } from '@/stores/ui'
import AppIcon from '@/components/ui/AppIcon.vue'

const auth = useAuthStore()
const ui = useUiStore()
const router = useRouter()
const route = useRoute()

const navItems = [
  { to: '/room', label: '房间', icon: 'home' },
  { to: '/studio', label: '工坊', icon: 'brush' },
  { to: '/explore', label: '探索', icon: 'compass' },
  { to: '/pet', label: '宠物', icon: 'whale' },
  { to: '/me', label: '我的', icon: 'user' },
]

const initials = computed(() => (auth.user?.nickname ?? '?').slice(0, 1))

async function logout() {
  await auth.logout()
  ui.toast('已退出登录', 'success')
  await router.push('/login')
}

// ---- 导航滑动指示器 ----------------------------------------------------
// 位置/宽度由当前 active 链接相对容器的 rect 计算，写入容器的 --nav-x/--nav-w；
// 指示器本身只做 transform/width 的 steps(4) 滑动，纯装饰（aria-hidden）。
const topnavEl = ref<HTMLElement | null>(null)
const mobileNavEl = ref<HTMLElement | null>(null)
const topnavIndicatorVisible = ref(false)
const mobileNavIndicatorVisible = ref(false)

let resizeFrame = 0
let disposed = false
let navResizeObserver: ResizeObserver | null = null

/** 把容器内 active 链接的偏移/宽度写进容器 CSS 变量；返回是否应显示指示器 */
function syncNavIndicator(container: HTMLElement | null, activeSelector: string): boolean {
  if (!container) return false
  const activeLink = container.querySelector<HTMLElement>(activeSelector)
  const containerRect = container.getBoundingClientRect()
  if (!activeLink || containerRect.width === 0) return false
  const activeRect = activeLink.getBoundingClientRect()
  if (activeRect.width === 0) return false
  container.style.setProperty('--nav-x', `${Math.round(activeRect.left - containerRect.left)}px`)
  container.style.setProperty('--nav-w', `${Math.round(activeRect.width)}px`)
  return true
}

function syncNavIndicators() {
  topnavIndicatorVisible.value = syncNavIndicator(topnavEl.value, '.topnav__link--active')
  mobileNavIndicatorVisible.value = syncNavIndicator(mobileNavEl.value, '.mobile-nav__link--active')
  // 滑块位置同样依赖链接几何：resize / 字体换入后一并重算
  syncFluidNav()
}

/** resize/ResizeObserver/字体加载会改变链接几何，合并到一帧内重算 */
function scheduleNavSync() {
  if (disposed || resizeFrame !== 0) return
  resizeFrame = requestAnimationFrame(() => {
    resizeFrame = 0
    syncNavIndicators()
  })
}

// ---- 桌面导航 fluid 滑块（P1）------------------------------------------
// 交互模式参考 LeiBox fluid-tooltip（只参考模式，代码自写）：hover / 键盘 focus
// 在导航项间移动时，2px 硬边滑块跟到目标位置并按目标宽度伸缩；离开导航区淡出。
// 纯装饰（aria-hidden），与底部 active 指示器共存：滑块跟指针，指示器跟路由。
const fluidVisible = ref(false)
let hoverNavLink: HTMLElement | null = null
let focusNavLink: HTMLElement | null = null

function navLinkFrom(target: EventTarget | null): HTMLElement | null {
  return target instanceof Element ? target.closest<HTMLElement>('.topnav__link') : null
}

/** 键盘焦点项：只有 :focus-visible（Tab/键盘）才让滑块跟随；
 *  点击链接产生的普通 focus 不算，避免指针离开后滑块残留。 */
function focusedNavLink(): HTMLElement | null {
  return focusNavLink && focusNavLink.matches(':focus-visible') ? focusNavLink : null
}

/** 量当前目标链接，把位置/宽度写进 .topnav 的 --fluid-x/--fluid-w；无目标则隐藏 */
function syncFluidNav() {
  const container = topnavEl.value
  const link = hoverNavLink ?? focusedNavLink()
  if (!container || !link) {
    fluidVisible.value = false
    return
  }
  const containerRect = container.getBoundingClientRect()
  const linkRect = link.getBoundingClientRect()
  if (containerRect.width === 0 || linkRect.width === 0) {
    fluidVisible.value = false
    return
  }
  container.style.setProperty('--fluid-x', `${Math.round(linkRect.left - containerRect.left)}px`)
  container.style.setProperty('--fluid-w', `${Math.round(linkRect.width)}px`)
  fluidVisible.value = true
}

/** 指针移到某个导航项（含图标/文字子节点）时滑块跟过去；落在空隙保持不动以免抖动 */
function onTopnavOver(event: MouseEvent) {
  const link = navLinkFrom(event.target)
  if (!link || link === hoverNavLink) return
  hoverNavLink = link
  syncFluidNav()
}

/** 指针离开导航区：没有键盘焦点时淡出 */
function onTopnavLeave() {
  hoverNavLink = null
  syncFluidNav()
}

/** 键盘 Tab / 程序聚焦进入导航项：滑块同步到焦点项 */
function onTopnavFocusIn(event: FocusEvent) {
  const link = navLinkFrom(event.target)
  if (!link) return
  focusNavLink = link
  syncFluidNav()
}

function onTopnavFocusOut(event: FocusEvent) {
  const next = event.relatedTarget
  if (next instanceof Node && topnavEl.value?.contains(next)) return
  focusNavLink = null
  syncFluidNav()
}

watch(
  () => route.fullPath,
  () => {
    // 等 RouterLink 的 active-class 更新到 DOM 之后再量
    void nextTick(syncNavIndicators)
  },
)

onMounted(() => {
  void nextTick(syncNavIndicators)
  window.addEventListener('resize', scheduleNavSync)
  // 像素字体是 font-display: swap，字体换入后链接宽度会变
  if (typeof document !== 'undefined' && 'fonts' in document) {
    void document.fonts.ready.then(() => {
      if (!disposed) syncNavIndicators()
    })
  }
  if (typeof ResizeObserver !== 'undefined') {
    navResizeObserver = new ResizeObserver(scheduleNavSync)
    if (topnavEl.value) navResizeObserver.observe(topnavEl.value)
    if (mobileNavEl.value) navResizeObserver.observe(mobileNavEl.value)
  }
})

onBeforeUnmount(() => {
  disposed = true
  window.removeEventListener('resize', scheduleNavSync)
  if (resizeFrame !== 0) cancelAnimationFrame(resizeFrame)
  navResizeObserver?.disconnect()
  navResizeObserver = null
})
</script>

<template>
  <div class="layout">
    <header class="topbar">
      <RouterLink to="/room" class="brand" aria-label="PixRoom 首页">
        <img class="brand__logo" src="/images/logo.png" alt="PixRoom 像素小屋 Logo" width="28" height="28" />
        <span class="brand__name">PixRoom</span>
        <span class="brand__sub">像素小屋</span>
      </RouterLink>

      <nav
        ref="topnavEl"
        class="topnav"
        aria-label="主导航"
        @mouseover="onTopnavOver"
        @mouseleave="onTopnavLeave"
        @focusin="onTopnavFocusIn"
        @focusout="onTopnavFocusOut"
      >
        <!-- fluid 滑块：跟随 hover / 键盘 focus 的 2px 硬边矩形（纯装饰） -->
        <span class="topnav__fluid" :class="{ 'is-visible': fluidVisible }" aria-hidden="true" />
        <RouterLink
          v-for="item in navItems"
          :key="item.to"
          :to="item.to"
          class="topnav__link"
          active-class="topnav__link--active"
        >
          <AppIcon :name="item.icon" :size="16" />
          <span>{{ item.label }}</span>
        </RouterLink>
        <RouterLink v-if="auth.isAdmin" to="/admin" class="topnav__link" active-class="topnav__link--active">
          <AppIcon name="shield" :size="16" />
          <span>管理</span>
        </RouterLink>
        <span class="topnav__indicator" :class="{ 'is-visible': topnavIndicatorVisible }" aria-hidden="true" />
      </nav>

      <div v-if="auth.user" class="topbar__user">
        <RouterLink to="/me" class="user-chip">
          <img v-if="auth.user.avatarUrl" class="user-chip__avatar" :src="auth.user.avatarUrl" :alt="auth.user.nickname + ' 的头像'" width="26" height="26" />
          <span v-else class="user-chip__avatar user-chip__avatar--initial">{{ initials }}</span>
          <span class="user-chip__name">{{ auth.user.nickname }}</span>
        </RouterLink>
        <button class="icon-button" aria-label="退出登录" title="退出登录" @click="logout">
          <AppIcon name="logout" :size="16" />
        </button>
      </div>
    </header>

    <main class="layout__main">
      <slot />
    </main>

    <nav ref="mobileNavEl" class="mobile-nav" aria-label="移动端导航">
      <RouterLink
        v-for="item in navItems"
        :key="'m-' + item.to"
        :to="item.to"
        class="mobile-nav__link"
        active-class="mobile-nav__link--active"
      >
        <AppIcon :name="item.icon" :size="20" />
        <span>{{ item.label }}</span>
      </RouterLink>
      <span class="mobile-nav__indicator" :class="{ 'is-visible': mobileNavIndicatorVisible }" aria-hidden="true" />
    </nav>
  </div>
</template>

<style scoped>
.layout {
  min-height: 100vh;
  display: flex;
  flex-direction: column;
}

.topbar {
  position: sticky;
  top: 0;
  z-index: var(--pr-z-header);
  height: var(--pr-header-h);
  display: flex;
  align-items: center;
  gap: var(--pr-space-5);
  padding: 0 var(--pr-space-4);
  background: var(--pr-bg);
  border-bottom: 2px solid var(--pr-line);
}

.brand {
  display: inline-flex;
  align-items: center;
  gap: var(--pr-space-2);
  flex: none;
}

.brand__logo {
  image-rendering: pixelated;
}

.brand__name {
  font-family: var(--pr-font-display);
  font-size: 18px;
  color: var(--pr-lamp);
  letter-spacing: 0.06em;
}

.brand__sub {
  color: var(--pr-muted-2);
  font-size: 12px;
  letter-spacing: 0.08em;
}

.topnav {
  position: relative;
  display: flex;
  align-items: center;
  gap: 2px;
  height: 100%;
}

.topnav__link {
  position: relative;
  z-index: 1;
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 100%;
  padding: 0 var(--pr-space-3);
  color: var(--pr-muted);
  border-bottom: 2px solid transparent;
  transition:
    color var(--pr-transition),
    border-color var(--pr-transition),
    background-color var(--pr-transition);
}

/* hover 底色交给 fluid 滑块承担，避免不透明背景盖住滑块 */
.topnav__link:hover {
  color: var(--pr-text);
  background: transparent;
}

.topnav__link--active {
  color: var(--pr-lamp);
  background: rgba(242, 193, 78, 0.06);
}

/* 桌面导航 fluid 滑块：hover / 键盘 focus 跟随目标链接并按目标宽度伸缩。
   由 --fluid-x/--fluid-w 驱动（JS 量链接 rect 写入），2px 硬边、无胶囊、无渐变；
   位移/宽度 steps(4)，离开时 opacity steps(2) 淡出；reduced-motion 由 token + base.css 瞬时。 */
.topnav__fluid {
  position: absolute;
  left: 0;
  top: 50%;
  z-index: 0;
  width: var(--fluid-w, 0px);
  height: 36px;
  margin-top: -18px;
  border: 2px solid var(--pr-line-strong);
  border-radius: var(--pr-radius);
  background: var(--pr-surface-3);
  transform: translateX(var(--fluid-x, 0px));
  opacity: 0;
  pointer-events: none;
  transition:
    transform var(--pr-dur-base) var(--pr-ease-step-4),
    width var(--pr-dur-base) var(--pr-ease-step-4),
    opacity var(--pr-dur-fast) var(--pr-ease-step-2);
}

.topnav__fluid.is-visible {
  opacity: 1;
}

/* reduced-motion：瞬时定位，不播 steps 滑动（token 归零 + base.css 总开关的双保险） */
@media (prefers-reduced-motion: reduce) {
  .topnav__fluid {
    transition: none;
  }
}

/* 桌面导航指示条：由 --nav-x/--nav-w 驱动，切换路由时阶跃滑动 */
.topnav__indicator {
  position: absolute;
  left: 0;
  bottom: 0;
  z-index: 2;
  width: var(--nav-w, 0px);
  height: 2px;
  background: var(--pr-lamp);
  transform: translateX(var(--nav-x, 0px));
  opacity: 0;
  pointer-events: none;
  transition:
    transform var(--pr-dur-route) var(--pr-ease-step-4),
    width var(--pr-dur-route) var(--pr-ease-step-4),
    opacity var(--pr-dur-fast) linear;
}

.topnav__indicator.is-visible {
  opacity: 1;
}

.topbar__user {
  margin-left: auto;
  display: flex;
  align-items: center;
  gap: var(--pr-space-2);
}

.user-chip {
  display: inline-flex;
  align-items: center;
  gap: var(--pr-space-2);
  padding: 4px 8px 4px 4px;
  border: 1px solid var(--pr-line);
  background: var(--pr-surface);
  color: var(--pr-text);
  font-size: 13px;
}

.user-chip__avatar {
  width: 26px;
  height: 26px;
  border: 1px solid var(--pr-line-strong);
  image-rendering: pixelated;
  object-fit: cover;
}

.user-chip__avatar--initial {
  display: grid;
  place-items: center;
  background: var(--pr-mint);
  color: var(--pr-bg-deep);
  font-family: var(--pr-font-display);
}

.icon-button {
  display: grid;
  place-items: center;
  width: 30px;
  height: 30px;
  border: 1px solid var(--pr-line);
  color: var(--pr-muted);
  background: var(--pr-surface);
}
.icon-button:hover {
  color: var(--pr-coral);
  border-color: var(--pr-coral);
}

.layout__main {
  flex: 1;
  width: 100%;
  max-width: 1440px;
  margin: 0 auto;
  padding: var(--pr-space-5) var(--pr-space-4) var(--pr-space-7);
}

.mobile-nav {
  display: none;
}

/* 移动端导航指示条：当前项顶部 2px 短条，同一套 CSS 变量 */
.mobile-nav__indicator {
  position: absolute;
  left: 0;
  top: 0;
  width: var(--nav-w, 0px);
  height: 2px;
  background: var(--pr-lamp);
  transform: translateX(var(--nav-x, 0px));
  opacity: 0;
  pointer-events: none;
  transition:
    transform var(--pr-dur-route) var(--pr-ease-step-4),
    width var(--pr-dur-route) var(--pr-ease-step-4),
    opacity var(--pr-dur-fast) linear;
}

.mobile-nav__indicator.is-visible {
  opacity: 1;
}

@media (max-width: 900px) {
  .topnav {
    display: none;
  }

  /* ≤900px 不新增 hover 行为：移动端沿用 .mobile-nav__indicator */
  .topnav__fluid {
    display: none;
  }

  .layout__main {
    padding: var(--pr-space-3) var(--pr-space-3) 76px;
  }

  .brand__sub {
    display: none;
  }
}

@media (max-width: 640px) {
  .mobile-nav {
    position: fixed;
    left: 0;
    right: 0;
    bottom: 0;
    z-index: var(--pr-z-header);
    display: flex;
    justify-content: space-around;
    padding: 6px 4px calc(6px + env(safe-area-inset-bottom));
    background: var(--pr-bg);
    border-top: 2px solid var(--pr-line);
  }

  .mobile-nav__link {
    display: flex;
    flex-direction: column;
    align-items: center;
    gap: 2px;
    min-width: 52px;
    padding: 4px;
    color: var(--pr-muted);
    font-size: 12px;
    font-family: var(--pr-font-display);
  }

  .mobile-nav__link--active {
    color: var(--pr-lamp);
  }

  .user-chip__name {
    display: none;
  }
}
</style>
