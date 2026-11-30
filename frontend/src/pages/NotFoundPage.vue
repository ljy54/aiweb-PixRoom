<!--
  Adapted from Uiverse.io by Praashoo7 (MIT) — https://uiverse.io/Praashoo7/fat-horse-65
  原元素：复古 CRT 电视 / 404 not found（作者 Praashoo7，元素页内嵌 MIT 许可文本）。
  这里复用其「天线 + 电视外壳 + 屏幕 + 右侧旋钮/喇叭 + 底座」结构与 CSS 片段思路，
  并按 PixRoom 像素语言适配（不是重写）：
  - 圆角统一 ≤2px（去掉原本 10–15px 大圆角与圆形旋钮/喇叭孔）；
  - 去掉 linear/repeating-radial/conic 渐变、background-blend-mode、彩色光晕与 blur，改为 tokens 纯色 + 2px 硬边 + --pr-shadow-modal；
  - 屏幕改为 --pr-bg-deep 暗屏 + 静态 repeating-linear-gradient 扫描线（不闪、不拦截点击）；
  - 屏幕内显示 404 / 标题 / 返回按钮，屏幕外保留原有可访问说明与路由语义。
  许可：MIT（Uiverse 片段可复用/改写，保留本署名）。
-->
<script setup lang="ts">
import { computed } from 'vue'
import { useRouter } from 'vue-router'
import AppButton from '@/components/ui/AppButton.vue'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const router = useRouter()
const isAuthed = computed(() => auth.isAuthed)

function goHome() {
  void router.push(isAuthed.value ? '/room' : '/')
}

function goExplore() {
  void router.push('/explore')
}
</script>

<template>
  <section class="page not-found" aria-labelledby="not-found-title">
    <div class="not-found__crt">
      <!-- 天线（装饰）：复用 Uiverse 的杆/底座结构，改为 2px 硬边像素杆 + 方块天线端 -->
      <div class="crt__antenna" aria-hidden="true">
        <span class="crt__rod crt__rod--left" />
        <span class="crt__rod crt__rod--right" />
        <span class="crt__tip crt__tip--left" />
        <span class="crt__tip crt__tip--right" />
        <span class="crt__antenna-base" />
      </div>

      <!-- 电视机身：屏幕 + 右侧旋钮/喇叭/电源灯控制区 -->
      <div class="crt__body">
        <div class="crt__display">
          <div class="crt__screen">
            <p class="crt__code" aria-hidden="true">404</p>
            <h1 id="not-found-title" class="crt__title">
              <span class="sr-only">404 · </span>这间房不存在
            </h1>
            <p class="crt__signal" aria-hidden="true">SIGNAL LOST · 信号中断</p>
            <div class="crt__actions">
              <AppButton size="lg" @click="goHome">{{ isAuthed ? '返回我的房间' : '返回首页' }}</AppButton>
              <AppButton v-if="isAuthed" variant="ghost" size="lg" @click="goExplore">去社区逛逛</AppButton>
            </div>
            <!-- 静态扫描线：低透明度覆盖屏幕，不闪、不拦截点击（§10 闪烁 ≤1Hz） -->
            <span class="crt__scanlines" aria-hidden="true" />
          </div>
        </div>

        <div class="crt__controls" aria-hidden="true">
          <span class="crt__knob" />
          <span class="crt__knob crt__knob--small" />
          <div class="crt__speaker">
            <span v-for="index in 4" :key="'speaker-' + index" class="crt__speaker-slot" />
          </div>
          <span class="crt__power" />
        </div>
      </div>

      <!-- 底座（装饰） -->
      <div class="crt__stand" aria-hidden="true">
        <span class="crt__foot" />
        <span class="crt__foot" />
      </div>
    </div>

    <!-- 屏幕外的无障碍说明：保留原有 404 文案语义 -->
    <p class="not-found__desc">
      页面可能被移动、删除，或者链接写错了。别担心，你的房间和宠物都还在。
    </p>
  </section>
</template>

<style scoped>
.page {
  min-height: 100vh;
  width: 100%;
  max-width: 720px;
  margin: 0 auto;
  padding: var(--pr-space-7) var(--pr-space-4);
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: var(--pr-space-2);
  text-align: center;
}

.not-found__crt {
  display: flex;
  flex-direction: column;
  align-items: center;
  width: min(100%, 600px);
}

/* ---- 天线 ------------------------------------------------------------- */
.crt__antenna {
  position: relative;
  width: 180px;
  height: 68px;
  margin-bottom: -2px;
}

.crt__rod {
  position: absolute;
  bottom: 0;
  left: 50%;
  width: 4px;
  height: 64px;
  background: var(--pr-line-strong);
  transform-origin: 50% 100%;
}

.crt__rod--left {
  transform: translateX(-50%) rotate(-32deg);
}

.crt__rod--right {
  transform: translateX(-50%) rotate(32deg);
}

/* 天线端方块不随杆旋转，保持像素方块观感 */
.crt__tip {
  position: absolute;
  top: 10px;
  width: 8px;
  height: 8px;
  background: var(--pr-lamp);
}

.crt__tip--left {
  left: calc(50% - 38px);
}

.crt__tip--right {
  left: calc(50% + 30px);
}

.crt__antenna-base {
  position: absolute;
  left: 50%;
  bottom: 0;
  width: 64px;
  height: 14px;
  background: var(--pr-surface-3);
  border: 2px solid var(--pr-line-strong);
  border-radius: var(--pr-radius);
  transform: translateX(-50%);
}

/* ---- 电视机身 --------------------------------------------------------- */
.crt__body {
  position: relative;
  display: flex;
  align-items: stretch;
  gap: var(--pr-space-3);
  width: 100%;
  padding: var(--pr-space-3);
  background: var(--pr-surface);
  border: 2px solid var(--pr-line-strong);
  border-radius: var(--pr-radius);
  box-shadow: var(--pr-shadow-modal);
}

.crt__display {
  flex: 1;
  min-width: 0;
  padding: 6px;
  background: var(--pr-surface-2);
  border: 2px solid var(--pr-line);
  border-radius: var(--pr-radius);
}

.crt__screen {
  position: relative;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: var(--pr-space-2);
  min-height: clamp(240px, 30vw, 300px);
  padding: var(--pr-space-4) var(--pr-space-3);
  overflow: hidden;
  text-align: center;
  background: var(--pr-bg-deep);
  border: 2px solid var(--pr-line-strong);
  border-radius: var(--pr-radius);
}

.crt__code {
  font-family: var(--pr-font-display);
  font-size: clamp(64px, 9vw, 104px);
  line-height: 1;
  letter-spacing: 0.08em;
  color: var(--pr-lamp);
  text-shadow: 4px 4px 0 var(--pr-bg);
}

.crt__title {
  color: var(--pr-text);
  font-size: clamp(20px, 3vw, 28px);
}

.crt__signal {
  font-family: var(--pr-font-display);
  font-size: 12px;
  letter-spacing: 0.18em;
  color: var(--pr-mint);
}

.crt__actions {
  display: flex;
  align-items: center;
  justify-content: center;
  flex-wrap: wrap;
  gap: var(--pr-space-2);
  margin-top: var(--pr-space-2);
}

/* 静态扫描线：只做视觉覆盖，无动画 */
.crt__scanlines {
  position: absolute;
  inset: 0;
  background: repeating-linear-gradient(
    0deg,
    color-mix(in srgb, var(--pr-line-strong) 55%, transparent) 0 2px,
    transparent 2px 4px
  );
  opacity: 0.16;
  pointer-events: none;
}

/* ---- 右侧控制区（旋钮/喇叭/电源灯，均装饰）--------------------------- */
.crt__controls {
  flex: none;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: var(--pr-space-2);
  width: 72px;
  padding: var(--pr-space-1) 0;
}

.crt__knob {
  position: relative;
  width: 24px;
  height: 24px;
  background: var(--pr-surface-3);
  border: 2px solid var(--pr-line-strong);
  border-radius: var(--pr-radius);
}

.crt__knob::after {
  content: '';
  position: absolute;
  inset: 7px;
  background: var(--pr-line-strong);
}

.crt__knob--small {
  width: 18px;
  height: 18px;
}

.crt__knob--small::after {
  inset: 5px;
}

.crt__speaker {
  display: flex;
  flex-direction: column;
  gap: 4px;
  width: 100%;
  margin-top: auto;
}

.crt__speaker-slot {
  height: 4px;
  background: var(--pr-bg-deep);
  border: 1px solid var(--pr-line);
}

.crt__power {
  width: 8px;
  height: 8px;
  background: var(--pr-mint);
  border: 2px solid var(--pr-line-strong);
}

/* ---- 底座 ------------------------------------------------------------- */
.crt__stand {
  display: flex;
  justify-content: space-between;
  width: 100%;
  padding: 0 16%;
  height: 16px;
  margin-top: -2px;
}

.crt__foot {
  width: 56px;
  height: 100%;
  background: var(--pr-surface-2);
  border: 2px solid var(--pr-line-strong);
  border-top: none;
}

/* ---- 屏幕外说明 ------------------------------------------------------- */
.not-found__desc {
  max-width: 560px;
  margin-top: var(--pr-space-2);
  color: var(--pr-muted);
  font-size: 15px;
}

@media (max-width: 640px) {
  .page {
    padding: var(--pr-space-6) var(--pr-space-3);
  }

  .crt__body {
    gap: var(--pr-space-2);
    padding: var(--pr-space-2);
  }

  .crt__display {
    padding: 4px;
  }

  .crt__screen {
    min-height: clamp(220px, 54vw, 260px);
    padding: var(--pr-space-3) var(--pr-space-2);
  }

  .crt__controls {
    width: 56px;
  }

  .crt__knob {
    width: 20px;
    height: 20px;
  }

  .crt__knob::after {
    inset: 5px;
  }

  .crt__knob--small {
    width: 16px;
    height: 16px;
  }

  .crt__knob--small::after {
    inset: 4px;
  }

  .crt__foot {
    width: 44px;
  }
}

/* 390px 档：按钮改纵向铺满，避免横向溢出 */
@media (max-width: 420px) {
  .crt__actions {
    flex-direction: column;
    width: 100%;
  }

  .crt__actions > * {
    width: 100%;
  }

  .crt__code {
    font-size: clamp(56px, 16vw, 72px);
  }
}
</style>
