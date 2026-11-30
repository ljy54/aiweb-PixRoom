<script setup lang="ts">
withDefaults(defineProps<{ text: string; tone?: 'default' | 'lamp' }>(), { tone: 'default' })
</script>

<template>
  <div class="pet-bubble" :class="'pet-bubble--' + tone" role="status">
    <span v-if="tone === 'lamp'" class="pet-bubble__spark" aria-hidden="true">✦</span>
    <span class="pet-bubble__text">{{ text }}</span>
  </div>
</template>

<style scoped>
.pet-bubble {
  position: absolute;
  bottom: calc(100% + var(--pr-space-2));
  left: 50%;
  z-index: 3;
  transform: translateX(-50%);
  min-width: 88px;
  max-width: 176px;
  padding: 6px 9px;
  border: 2px solid var(--pr-line-strong);
  background: var(--pr-surface);
  box-shadow: var(--pr-shadow-pixel);
  animation: pet-bubble-pop 160ms steps(3);
}

.pet-bubble--lamp {
  border-color: var(--pr-lamp);
  box-shadow: 2px 2px 0 rgba(242, 193, 78, 0.35);
}

/* 夜间彩蛋：金色气泡左上角的星点 */
.pet-bubble__spark {
  position: absolute;
  top: -9px;
  left: -7px;
  color: var(--pr-lamp);
  font-size: 12px;
  text-shadow: 1px 1px 0 var(--pr-bg-deep);
  animation: pet-spark 2s steps(2) infinite;
}

@keyframes pet-spark {
  0%,
  100% {
    opacity: 0.45;
    transform: translateY(1px);
  }
  50% {
    opacity: 1;
    transform: translateY(-2px);
  }
}

.pet-bubble__text {
  display: block;
  color: var(--pr-text);
  font-family: var(--pr-font-display);
  font-size: 12px;
  line-height: 1.6;
  text-align: center;
  overflow-wrap: anywhere;
}

/* 像素小尾巴 */
.pet-bubble::after {
  content: '';
  position: absolute;
  left: 50%;
  bottom: -7px;
  width: 8px;
  height: 8px;
  transform: translateX(-50%) rotate(45deg);
  background: var(--pr-surface);
  border-right: 2px solid var(--pr-line-strong);
  border-bottom: 2px solid var(--pr-line-strong);
}

@keyframes pet-bubble-pop {
  from {
    opacity: 0;
    transform: translateX(-50%) translateY(4px);
  }
}

@media (prefers-reduced-motion: reduce) {
  .pet-bubble,
  .pet-bubble__spark {
    animation: none;
  }
}
</style>
