<script setup lang="ts">
import { RouterLink } from 'vue-router'
import LiveRoom from '@/components/landing/live/LiveRoom.vue'
import { LOGIN_LINES } from '@/components/landing/live/liveData'

/**
 * 登录 / 注册页外壳：
 * - 左侧从静态大图换成「活的房间」——花园场景按时段轮播，小鲸会自己动、自己说话；
 * - 场景用真实素材（/scene/garden/static-*.png + /pet/humanoid.png），不新增图片；
 * - 纵向排布：场景 → 文案 → 三条事实，矮屏也不会把卡片挤出视口。
 */
const lines = LOGIN_LINES
</script>

<template>
  <div class="auth-layout">
    <aside class="auth-layout__aside" aria-hidden="true">
      <div class="auth-layout__scene">
        <LiveRoom fill world="garden" :bubble-lines="lines" />
      </div>

      <div class="auth-layout__caption">
        <p class="auth-layout__eyebrow">PIXEL ROOM · AI PET</p>
        <h1 class="auth-layout__title">给 AI 宠物<br />一间你亲手布置的房间</h1>
        <p class="auth-layout__desc">
          布置像素房间、创作组件、拍下瞬间，把这一小块夜色分享给别人。
        </p>
      </div>

      <ul class="auth-layout__facts">
        <li>24×16 像素房间</li>
        <li>三处世界场景</li>
        <li>AI 自主生活与记忆</li>
      </ul>
    </aside>

    <main class="auth-layout__main">
      <RouterLink to="/" class="auth-layout__brand">
        <img
          src="/images/logo.png"
          alt="PixRoom Logo"
          width="32"
          height="32"
          class="auth-layout__logo"
        />
        <span>PixRoom</span>
        <small>像素小屋</small>
      </RouterLink>
      <div class="auth-layout__card pixel-frame">
        <slot />
      </div>
      <p class="auth-layout__foot">
        <RouterLink to="/">返回首页</RouterLink>
      </p>
    </main>
  </div>
</template>

<style scoped>
.auth-layout {
  min-height: 100vh;
  display: grid;
  grid-template-columns: minmax(0, 1.1fr) minmax(380px, 0.9fr);
  background: var(--pr-bg-deep);
}

.auth-layout__aside {
  display: flex;
  flex-direction: column;
  justify-content: center;
  gap: var(--pr-space-5);
  padding: clamp(24px, 3.4vw, 56px);
  border-right: 2px solid var(--pr-line);
  background:
    radial-gradient(
      900px 480px at 12% 0%,
      color-mix(in srgb, var(--pr-mint) 9%, transparent),
      transparent 64%
    ),
    radial-gradient(
      720px 420px at 92% 100%,
      color-mix(in srgb, var(--pr-lamp) 8%, transparent),
      transparent 66%
    ),
    var(--pr-bg);
}

.auth-layout__scene {
  position: relative;
  width: 100%;
  aspect-ratio: 3 / 2;
  max-height: 42vh;
  min-height: 200px;
  overflow: hidden;
  border: 2px solid var(--pr-line-strong);
  background: var(--pr-bg-deep);
  box-shadow: 8px 8px 0 rgba(0, 0, 0, 0.34);
}

.auth-layout__caption {
  max-width: 520px;
}

.auth-layout__eyebrow {
  font-family: var(--pr-font-display);
  color: var(--pr-lamp);
  letter-spacing: 0.24em;
  font-size: 13px;
  margin-bottom: var(--pr-space-3);
}

.auth-layout__title {
  font-size: clamp(26px, 2.6vw, 40px);
  color: var(--pr-text);
  text-shadow: 3px 3px 0 rgba(0, 0, 0, 0.45);
  line-height: 1.3;
}

.auth-layout__desc {
  margin-top: var(--pr-space-3);
  color: var(--pr-muted);
  max-width: 420px;
  font-size: 14px;
}

.auth-layout__facts {
  display: flex;
  flex-wrap: wrap;
  gap: var(--pr-space-2);
  margin: 0;
  padding: 0;
  list-style: none;
}

.auth-layout__facts li {
  padding: 2px 8px;
  border: 1px solid var(--pr-line-strong);
  background: color-mix(in srgb, var(--pr-bg-deep) 62%, transparent);
  color: var(--pr-muted-2);
  font-size: 12px;
}

.auth-layout__main {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: var(--pr-space-5);
  padding: var(--pr-space-6) var(--pr-space-4);
}

.auth-layout__brand {
  display: inline-flex;
  align-items: center;
  gap: var(--pr-space-2);
  font-family: var(--pr-font-display);
  font-size: 20px;
  color: var(--pr-lamp);
}

.auth-layout__brand small {
  color: var(--pr-muted-2);
  font-size: 12px;
}

.auth-layout__logo {
  image-rendering: pixelated;
}

.auth-layout__card {
  width: min(420px, 100%);
  padding: var(--pr-space-5);
}

.auth-layout__foot {
  display: flex;
  align-items: center;
  gap: var(--pr-space-2);
  color: var(--pr-muted-2);
  font-size: 13px;
}

@media (max-width: 900px) {
  .auth-layout {
    grid-template-columns: 1fr;
  }

  .auth-layout__aside {
    display: none;
  }

  .auth-layout__main {
    min-height: 100vh;
  }
}
</style>
