<script setup lang="ts">
import { RouterLink } from 'vue-router'
import AppButton from '@/components/ui/AppButton.vue'
import SpriteSheetPlayer from '@/components/pixel/SpriteSheetPlayer.vue'

/**
 * 结尾 CTA + 挥手小鲸 + footer（计划 Task 11 / 设计稿 §7.2）：
 * - 小鲸挥手用新裁的 humanoid-wave.png（3 帧、192×96，≤8KB，整数倍放大），
 *   CSS spritesheet steps(3) 循环；reduced-motion 时停在第一帧；
 * - 主按钮 hover 4 个像素星点闪一次（200ms，非循环）；
 * - footer 文案与 meta 沿用原首页。
 */
const sparks = [
  { x: '-14px', y: '-12px' },
  { x: '16px', y: '-10px' },
  { x: '-12px', y: '14px' },
  { x: '18px', y: '12px' },
]
</script>

<template>
  <section id="cta" class="landing-section cta" aria-labelledby="cta-title">
    <div v-reveal class="cta__panel">
      <div class="cta__copy">
        <p class="landing-section__eyebrow">START</p>
        <h2 id="cta-title" class="cta__title">现在就给小鲸布置一间房</h2>
        <p class="cta__desc">
          从一间空房开始，摆上第一盏夜灯；等宠物入住，再把这一小块夜色分享给别人。
        </p>

        <div class="cta__actions">
          <span class="cta__primary">
            <RouterLink to="/register">
              <AppButton size="lg">创建我的房间</AppButton>
            </RouterLink>
            <i
              v-for="(spark, index) in sparks"
              :key="index"
              class="cta__spark"
              :style="{ '--spark-x': spark.x, '--spark-y': spark.y }"
              aria-hidden="true"
            />
          </span>
          <RouterLink to="/login">
            <AppButton size="lg" variant="ghost">已有账号，登录</AppButton>
          </RouterLink>
        </div>
      </div>

      <div class="cta__pet" aria-hidden="true">
        <SpriteSheetPlayer
          src="/images/pet/humanoid-wave.png"
          :frame-width="64"
          :frame-height="96"
          :frames="3"
          :fps="10"
          :scale="2"
        />
        <span class="cta__pet-label">小鲸 · 挥手</span>
      </div>
    </div>

    <footer class="cta__footer">
      <p>PixRoom · 像素小屋。原创像素素材，字体使用 Fusion Pixel（OFL）。第三方依赖许可见仓库说明。</p>
      <p class="cta__footer-meta">Vue 3 · Spring Boot 3 · MySQL 8 · 本地部署</p>
    </footer>
  </section>
</template>

<style scoped>
.cta__panel {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto;
  gap: var(--pr-space-6);
  align-items: center;
  padding: var(--pr-space-6);
  border: 2px solid var(--pr-line-strong);
  background: var(--pr-surface);
  box-shadow: var(--pr-shadow-pixel);
}

.cta__title {
  margin-top: var(--pr-space-3);
  font-size: clamp(24px, 3vw, 36px);
  color: var(--pr-text);
}

.cta__desc {
  margin-top: var(--pr-space-3);
  max-width: 560px;
  color: var(--pr-muted);
  font-size: 15px;
}

.cta__actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--pr-space-3);
  margin-top: var(--pr-space-5);
}

/* 主按钮容器：4 个像素星点 hover 时闪一次（一次性 200ms，非循环） */
.cta__primary {
  position: relative;
  display: inline-flex;
}

.cta__spark {
  position: absolute;
  left: 50%;
  top: 50%;
  width: 3px;
  height: 3px;
  background: var(--pr-lamp-soft);
  opacity: 0;
  pointer-events: none;
}

@media (hover: hover) and (pointer: fine) {
  .cta__primary:hover .cta__spark {
    animation: cta-spark 200ms var(--pr-ease-step-2) 1 both;
  }
}

@keyframes cta-spark {
  0% {
    opacity: 1;
    transform: translate(0, 0);
  }
  100% {
    opacity: 0;
    transform: translate(var(--spark-x), var(--spark-y));
  }
}

.cta__pet {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: var(--pr-space-2);
  padding: var(--pr-space-3) var(--pr-space-4);
  border: 2px solid var(--pr-line);
  background: var(--pr-bg-deep);
}

.cta__pet-label {
  font-family: var(--pr-font-display);
  font-size: 12px;
  letter-spacing: 0.16em;
  color: var(--pr-muted-2);
}

.cta__footer {
  margin-top: var(--pr-space-7);
  padding: var(--pr-space-6) 0 var(--pr-space-2);
  border-top: 2px solid var(--pr-line);
  color: var(--pr-muted-2);
  font-size: 13px;
  text-align: center;
}

.cta__footer-meta {
  margin-top: var(--pr-space-2);
  color: var(--pr-line-strong);
  font-family: var(--pr-font-display);
  letter-spacing: 0.12em;
}

@media (max-width: 900px) {
  .cta__panel {
    grid-template-columns: 1fr;
  }

  .cta__pet {
    justify-self: start;
    flex-direction: row;
    align-items: flex-end;
    gap: var(--pr-space-3);
  }
}

@media (max-width: 520px) {
  .cta__panel {
    padding: var(--pr-space-4);
  }

  .cta__actions {
    flex-direction: column;
    align-items: stretch;
  }

  .cta__actions :deep(.app-button) {
    width: 100%;
  }

  .cta__primary :deep(.app-button) {
    width: 100%;
  }

  .cta__primary {
    display: flex;
  }
}

@media (prefers-reduced-motion: reduce) {
  .cta__primary:hover .cta__spark {
    animation: none !important;
    opacity: 0;
  }
}
</style>
