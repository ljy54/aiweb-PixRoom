<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { RouterLink } from 'vue-router'
import AppIcon from '@/components/ui/AppIcon.vue'
import { prefersReducedMotion } from '@/motion'

/**
 * 首页吸顶导航（计划 Task 9）：
 * - 滚动 >24px 加 is-scrolled（硬边底色加深，时长用 token）；
 * - 顶部 2px 像素进度条按滚动百分比推进（量化到 20 档，transform:scaleX 实现）；
 * - 锚点点击按 reduced-motion 决定平滑滚动；scrollspy 给当前区块链接加 is-active。
 */
interface LandingSection {
  id: string
  label: string
}

const props = defineProps<{ sections: LandingSection[] }>()

const navEl = ref<HTMLElement | null>(null)
const scrolled = ref(false)
const activeId = ref('')

let rafId = 0
let ticking = false

/** 滚动监听：进度条 + is-scrolled + 当前区块，统一 rAF 限流 */
function update(): void {
  ticking = false
  const scrollY = window.scrollY
  const scrollable = document.documentElement.scrollHeight - window.innerHeight
  const raw = scrollable > 0 ? scrollY / scrollable : 0
  // 量化到 1/20，让进度条一格一格跳
  const progress = Math.min(1, Math.max(0, Math.round(raw * 20) / 20))
  navEl.value?.style.setProperty('--scroll-progress', String(progress))
  scrolled.value = scrollY > 24

  let current = ''
  for (const section of props.sections) {
    const el = document.getElementById(section.id)
    if (!el) continue
    if (el.getBoundingClientRect().top <= 120) current = section.id
  }
  activeId.value = current
}

function onScroll(): void {
  if (ticking) return
  ticking = true
  rafId = requestAnimationFrame(update)
}

/** 锚点：JS 控制平滑/瞬时滚动，保留原生 href 供无 JS 与键盘使用 */
function onAnchorClick(event: MouseEvent, id: string): void {
  const el = document.getElementById(id)
  if (!el) return
  event.preventDefault()
  el.scrollIntoView({ behavior: prefersReducedMotion() ? 'auto' : 'smooth', block: 'start' })
  history.replaceState(null, '', '#' + id)
  activeId.value = id
}

onMounted(() => {
  update()
  window.addEventListener('scroll', onScroll, { passive: true })
  window.addEventListener('resize', onScroll)
})

onBeforeUnmount(() => {
  window.removeEventListener('scroll', onScroll)
  window.removeEventListener('resize', onScroll)
  cancelAnimationFrame(rafId)
})
</script>

<template>
  <header ref="navEl" class="landing-nav" :class="{ 'is-scrolled': scrolled }">
    <span class="landing-nav__progress" aria-hidden="true" />
    <div class="landing-nav__inner">
      <RouterLink to="/" class="landing-nav__brand">
        <img
          src="/images/logo.png"
          alt="PixRoom 像素小屋 Logo"
          width="32"
          height="32"
          class="pixelated"
        />
        <span>PixRoom</span>
        <small>像素小屋</small>
      </RouterLink>

      <nav class="landing-nav__links" aria-label="页面导航">
        <a
          v-for="section in sections"
          :key="section.id"
          :href="'#' + section.id"
          class="landing-nav__link"
          :class="{ 'is-active': activeId === section.id }"
          :aria-current="activeId === section.id ? 'page' : undefined"
          @click="onAnchorClick($event, section.id)"
        >
          {{ section.label }}
        </a>
        <RouterLink to="/login" class="landing-nav__login">登录</RouterLink>
        <RouterLink to="/register" class="landing-nav__cta">
          <AppIcon name="grid" :size="14" />
          开始布置
        </RouterLink>
      </nav>
    </div>
  </header>
</template>

<style scoped>
.landing-nav {
  position: sticky;
  top: 0;
  z-index: var(--pr-z-header);
  background: var(--pr-bg-deep);
  border-bottom: 2px solid var(--pr-line);
  transition: box-shadow var(--pr-dur-fast) var(--pr-ease-step-2);
}

.landing-nav.is-scrolled {
  box-shadow: 0 2px 0 color-mix(in srgb, var(--pr-lamp) 22%, transparent);
}

/* 顶部 2px 滚动进度条：纯装饰，只做 transform */
.landing-nav__progress {
  position: absolute;
  left: 0;
  right: 0;
  bottom: -2px;
  height: 2px;
  background: var(--pr-lamp);
  transform: scaleX(var(--scroll-progress, 0));
  transform-origin: left center;
  transition: transform var(--pr-dur-fast) var(--pr-ease-step-2);
  pointer-events: none;
}

.landing-nav__inner {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--pr-space-4);
  height: 64px;
  max-width: 1240px;
  margin: 0 auto;
  padding: 0 var(--pr-space-6);
}

.landing-nav__brand {
  display: inline-flex;
  align-items: center;
  gap: var(--pr-space-2);
  font-family: var(--pr-font-display);
  font-size: 18px;
  color: var(--pr-lamp);
}

.landing-nav__brand small {
  color: var(--pr-muted-2);
  font-size: 12px;
}

.landing-nav__links {
  display: flex;
  align-items: center;
  gap: var(--pr-space-4);
  font-family: var(--pr-font-display);
  font-size: 14px;
  color: var(--pr-muted);
}

/* 当前区块链接：像素下划线（2px 实心条，不做圆角/渐变） */
.landing-nav__link {
  position: relative;
  padding: 4px 2px;
  color: inherit;
}

.landing-nav__link::after {
  content: '';
  position: absolute;
  left: 0;
  right: 0;
  bottom: 0;
  height: 2px;
  background: var(--pr-lamp);
  transform: scaleX(0);
  transform-origin: left center;
  transition: transform var(--pr-dur-fast) var(--pr-ease-step-2);
}

.landing-nav__link:hover,
.landing-nav__link.is-active {
  color: var(--pr-text);
}

.landing-nav__link.is-active::after {
  transform: scaleX(1);
}

.landing-nav__login {
  color: var(--pr-mint);
}

.landing-nav__cta {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 8px 14px;
  background: var(--pr-lamp);
  border: 2px solid var(--pr-lamp-soft);
  color: var(--pr-bg-deep) !important;
  box-shadow: 3px 3px 0 rgba(0, 0, 0, 0.35);
  transition:
    transform var(--pr-dur-fast) var(--pr-ease-step-2),
    box-shadow var(--pr-dur-fast) var(--pr-ease-step-2);
}

.landing-nav__cta:hover {
  transform: translate(-2px, -2px);
  box-shadow: 5px 5px 0 rgba(0, 0, 0, 0.35);
  color: var(--pr-bg-deep) !important;
}

.landing-nav__cta:active {
  transform: translate(1px, 1px);
  box-shadow: 1px 1px 0 rgba(0, 0, 0, 0.35);
}

@media (max-width: 900px) {
  .landing-nav__inner {
    padding: 0 var(--pr-space-4);
  }

  .landing-nav__link,
  .landing-nav__login {
    display: none;
  }

  .landing-nav__brand small {
    display: none;
  }
}

@media (max-width: 400px) {
  .landing-nav__cta {
    padding: 8px 10px;
  }
}
</style>
