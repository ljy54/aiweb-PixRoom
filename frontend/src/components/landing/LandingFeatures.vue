<script setup lang="ts">
import AppIcon from '@/components/ui/AppIcon.vue'

/**
 * 能力三卡（计划 Task 9 / 设计稿 §7.2）：
 * 3 卡错峰 reveal（0/80/160ms）；hover 抬起 -2px + 硬阴影加深；
 * 桌面端卡间一条虚线像素连接线（aria-hidden，静态）。
 */
interface Feature {
  icon: string
  title: string
  text: string
}

const features: Feature[] = [
  {
    icon: 'whale',
    title: 'AI 宠物',
    text: '小鲸会自己出行、自己说话，饿了累了都有状态；你说过的话它会记下来，下次见面还认得。',
  },
  {
    icon: 'home',
    title: '像素房间',
    text: '24×16 侧视房间，小屋 / 花园 / 海边三处世界，七种天气与四个时段随时切换。',
  },
  {
    icon: 'brush',
    title: '工坊与社区',
    text: '16×16 画布画一件自己的家具，拍下瞬间发到探索页；别人可以一键使用组件、复刻房间。',
  },
]
</script>

<template>
  <section id="features" class="landing-section features" aria-labelledby="features-title">
    <header v-reveal class="landing-section__head">
      <p class="landing-section__eyebrow">FEATURES</p>
      <h2 id="features-title" class="landing-section__title">宠物、房间、社区，连成一条循环</h2>
      <p class="landing-section__desc">
        宠物是关系，房间是舞台，工坊与社区是内容来源 —— 三块拼在一起，房间才会一直有新鲜事。
      </p>
    </header>

    <div class="features__grid">
      <span class="features__connector" aria-hidden="true" />
      <article
        v-for="(feature, index) in features"
        :key="feature.title"
        v-reveal="index * 80"
        class="features__card"
      >
        <div class="features__icon">
          <AppIcon :name="feature.icon" :size="26" />
        </div>
        <h3 class="features__title">{{ feature.title }}</h3>
        <p class="features__text">{{ feature.text }}</p>
      </article>
    </div>
  </section>
</template>

<style scoped>
.features__grid {
  position: relative;
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: var(--pr-space-4);
}

/* 桌面端虚线连接线：位于图标中心高度（卡片 padding 24 + 图标 24 = 48px），卡片盖在其上 */
.features__connector {
  position: absolute;
  left: 8%;
  right: 8%;
  top: 48px;
  border-top: 2px dashed var(--pr-line-strong);
  opacity: 0.7;
  pointer-events: none;
}

.features__card {
  position: relative;
  z-index: 1;
  padding: var(--pr-space-5);
  border: 2px solid var(--pr-line);
  background: var(--pr-surface);
  box-shadow: var(--pr-shadow-pixel);
  transition:
    transform var(--pr-dur-fast) var(--pr-ease-step-2),
    box-shadow var(--pr-dur-fast) var(--pr-ease-step-2),
    border-color var(--pr-transition);
}

.features__icon {
  display: grid;
  place-items: center;
  width: 48px;
  height: 48px;
  border: 2px solid var(--pr-line-strong);
  color: var(--pr-lamp);
  background: var(--pr-bg-deep);
}

.features__title {
  margin-top: var(--pr-space-4);
}

.features__text {
  margin-top: var(--pr-space-2);
  color: var(--pr-muted);
  font-size: 14px;
}

/* 只在有真 hover 的桌面指针设备上抬起，触屏不抖 */
@media (hover: hover) and (pointer: fine) {
  .features__card:hover {
    transform: translate(calc(-1 * var(--pr-motion-lift)), calc(-1 * var(--pr-motion-lift)));
    border-color: var(--pr-line-strong);
    box-shadow: 6px 6px 0 rgba(0, 0, 0, 0.36);
  }
}

@media (max-width: 900px) {
  .features__grid {
    grid-template-columns: 1fr;
  }

  .features__connector {
    display: none;
  }
}
</style>
