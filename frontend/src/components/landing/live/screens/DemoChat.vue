<script setup lang="ts">
/**
 * 演示卷 · ② 对话屏（纯展示，无 props、无可聚焦元素）
 *
 * 对应真实「小鲸对话页」：左侧宠物的回答 + 右侧用户气泡 + 长期记忆。
 * 一个 4.8s 循环：用户说「今天有点累」→ 小鲸打字中（三点）→ 回复逐字出现
 * → 记忆条滑入「已记住：你累了喜欢安静」→ 顶部状态一直是「AI 在线 · 可看图」。
 *
 * 动效：气泡位移用 steps()，透明度用 --pr-ease-out；逐字用 clip-path + steps(18)，
 * 不写 JS 计时器。reduced-motion 时所有动画被全局关掉，直接停在「话已经说完」的终态。
 */
</script>

<template>
  <div class="demo-screen chat">
    <span class="chat__dots pixel-dots" aria-hidden="true" />

    <div class="chat__panel">
      <header class="chat__head">
        <span class="chat__face" aria-hidden="true" />
        <div class="chat__who">
          <span class="chat__name">小鲸</span>
          <span class="chat__sub">住在你房间里的小家伙</span>
        </div>
        <span class="chat__status">
          <i aria-hidden="true" />
          AI 在线 · 可看图
        </span>
      </header>

      <div class="chat__thread">
        <span class="chat__date">今天 · 21:04</span>

        <div class="chat__row chat__row--user">
          <span class="chat__bubble chat__bubble--user">今天有点累</span>
        </div>

        <div class="chat__row chat__row--pet">
          <span class="chat__avatar" aria-hidden="true" />
          <div class="chat__stack">
            <span class="chat__bubble chat__bubble--pet chat__typing">
              <i aria-hidden="true" />
              <i aria-hidden="true" />
              <i aria-hidden="true" />
            </span>
            <span class="chat__bubble chat__bubble--pet chat__reply">
              <span class="chat__reply-text">那就把灯调暗一点。我陪你待会儿。</span>
            </span>
          </div>
        </div>

        <div class="chat__memory">
          <span class="chat__memory-icon" aria-hidden="true" />
          已记住：你累了喜欢安静
        </div>
      </div>

      <footer class="chat__composer">
        <span class="chat__input">说点什么…</span>
        <span class="chat__send">发送</span>
      </footer>
    </div>
  </div>
</template>

<style scoped>
.demo-screen {
  position: relative;
  width: 100%;
  height: 100%;
  overflow: hidden;
  isolation: isolate;
  container-type: inline-size;
  background: var(--pr-bg-deep);
  color: var(--pr-text);
  font-family: var(--pr-font-body);
  font-size: 13px;
  line-height: 1.45;
  --cycle: 4800ms;
  --screen-fs: clamp(11px, 1.75cqw, 13px);
  --screen-fs-sm: clamp(11px, 1.55cqw, 12px);
  --screen-fs-lg: clamp(12px, 1.9cqw, 13px);
}

.chat__dots {
  position: absolute;
  inset: 0;
  opacity: 0.6;
}

/* 对话面板：居中一块，上下留 12px 给 CRT 屏幕边 */
.chat__panel {
  position: absolute;
  top: 12px;
  bottom: 12px;
  left: 50%;
  display: flex;
  width: min(92%, 640px);
  flex-direction: column;
  overflow: hidden;
  border: 2px solid var(--pr-line);
  border-radius: var(--pr-radius);
  background: var(--pr-surface);
  box-shadow: var(--pr-shadow-pixel);
  transform: translateX(-50%);
}

.chat__head {
  display: flex;
  flex: none;
  align-items: center;
  gap: 8px;
  padding: 8px 12px;
  border-bottom: 2px solid var(--pr-line);
  background: var(--pr-surface-2);
}

/* 头像 = /pet/whale.png 精灵表第一帧（27 帧 × 3 行），只裁左上角 64×64 */
.chat__face {
  --face: clamp(26px, 4.3cqw, 32px);
  flex: none;
  width: var(--face);
  height: var(--face);
  border-radius: var(--pr-radius);
  background-color: var(--pr-bg-deep);
  background-image: url('/pet/whale.png');
  background-repeat: no-repeat;
  background-size: calc(var(--face) * 27) calc(var(--face) * 3);
  background-position: 0 0;
  image-rendering: pixelated;
}

.chat__who {
  display: flex;
  min-width: 0;
  flex-direction: column;
  gap: 1px;
}

.chat__name {
  font-family: var(--pr-font-display);
  font-size: var(--screen-fs-lg);
}

.chat__sub {
  color: var(--pr-muted);
  font-size: var(--screen-fs-sm);
}

.chat__status {
  display: inline-flex;
  flex: none;
  align-items: center;
  gap: 5px;
  margin-left: auto;
  padding: 3px 8px;
  border: 2px solid var(--pr-line-strong);
  border-radius: var(--pr-radius);
  background: var(--pr-bg-deep);
  color: var(--pr-mint);
  font-family: var(--pr-font-display);
  font-size: var(--screen-fs-sm);
  white-space: nowrap;
}

.chat__status i {
  width: 6px;
  height: 6px;
  background: var(--pr-mint);
  animation: chat-online 1.6s steps(2, end) infinite;
}

.chat__thread {
  display: flex;
  flex: 1;
  min-height: 0;
  flex-direction: column;
  justify-content: center;
  gap: 8px;
  padding: 8px 12px;
}

.chat__row {
  display: flex;
  align-items: flex-start;
  gap: 6px;
}

.chat__date {
  align-self: center;
  color: var(--pr-muted-2);
  font-size: var(--screen-fs-sm);
}

.chat__row--user {
  justify-content: flex-end;
  animation: chat-user var(--cycle) steps(2, end) infinite;
}

.chat__row--pet {
  animation: chat-pet var(--cycle) steps(2, end) infinite;
}

.chat__avatar {
  --face: clamp(20px, 3.2cqw, 24px);
  flex: none;
  width: var(--face);
  height: var(--face);
  border-radius: var(--pr-radius);
  background-color: var(--pr-bg-deep);
  background-image: url('/pet/whale.png');
  background-repeat: no-repeat;
  background-size: calc(var(--face) * 27) calc(var(--face) * 3);
  background-position: 0 0;
  image-rendering: pixelated;
}

/* 打字气泡和回复气泡叠在同一格：不占两行、出现时不会把下面的记忆条顶下去 */
.chat__stack {
  display: grid;
  max-width: 78%;
}

.chat__bubble {
  display: inline-flex;
  align-items: center;
  padding: 5px 9px;
  border: 2px solid var(--pr-line);
  border-radius: var(--pr-radius);
  font-size: var(--screen-fs);
  line-height: 1.4;
}

.chat__bubble--user {
  border-color: var(--pr-line-strong);
  background: color-mix(in srgb, var(--pr-lamp) 16%, var(--pr-surface-2));
  color: var(--pr-text);
}

.chat__bubble--pet {
  background: var(--pr-surface-2);
  color: var(--pr-text);
}

.chat__typing {
  grid-area: 1 / 1;
  gap: 4px;
  align-self: start;
  justify-self: start;
  padding: 8px 10px;
  opacity: 0;
  animation: chat-typing var(--cycle) steps(1, end) infinite;
}

.chat__typing i {
  width: 5px;
  height: 5px;
  background: var(--pr-muted);
  animation: chat-dot 1.2s steps(2, end) infinite;
}

.chat__typing i:nth-child(2) {
  animation-delay: 0.15s;
}

.chat__typing i:nth-child(3) {
  animation-delay: 0.3s;
}

.chat__reply {
  grid-area: 1 / 1;
  white-space: nowrap;
  animation: chat-reply var(--cycle) steps(1, end) infinite;
}

/* 逐字出现：clip-path 从右往左一格一格让出文字，18 步 ≈ 每个字 64ms */
.chat__reply-text {
  display: inline-block;
  animation: chat-type var(--cycle) steps(18, end) infinite;
}

.chat__memory {
  display: inline-flex;
  align-self: flex-start;
  align-items: center;
  gap: 6px;
  padding: 4px 8px;
  border-left: 2px solid var(--pr-mint);
  background: color-mix(in srgb, var(--pr-mint) 12%, transparent);
  color: var(--pr-mint);
  font-size: var(--screen-fs-sm);
  animation: chat-memory var(--cycle) steps(2, end) infinite;
}

.chat__memory-icon {
  width: 6px;
  height: 6px;
  background: var(--pr-mint);
}

.chat__composer {
  display: flex;
  flex: none;
  align-items: center;
  gap: 8px;
  padding: 7px 10px;
  border-top: 2px solid var(--pr-line);
  background: var(--pr-surface-2);
}

.chat__input {
  flex: 1;
  min-width: 0;
  padding: 5px 8px;
  border: 2px solid var(--pr-line);
  border-radius: var(--pr-radius);
  background: var(--pr-bg-deep);
  color: var(--pr-muted);
  font-size: var(--screen-fs-sm);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.chat__send {
  flex: none;
  padding: 5px 12px;
  border: 2px solid color-mix(in srgb, var(--pr-mint) 60%, var(--pr-line));
  border-radius: var(--pr-radius);
  background: color-mix(in srgb, var(--pr-mint) 14%, transparent);
  color: var(--pr-mint);
  font-family: var(--pr-font-display);
  font-size: var(--screen-fs-sm);
}

/* ---------- 关键帧：共用 4.8s 主循环 ---------- */
@keyframes chat-user {
  0%,
  3% {
    opacity: 0;
    transform: translateX(10px);
  }
  7%,
  100% {
    opacity: 1;
    transform: none;
  }
}

@keyframes chat-pet {
  0%,
  11% {
    opacity: 0;
    transform: translateY(4px);
  }
  13%,
  100% {
    opacity: 1;
    transform: none;
  }
}

@keyframes chat-typing {
  0%,
  13% {
    opacity: 0;
  }
  15%,
  32% {
    opacity: 1;
  }
  34%,
  100% {
    opacity: 0;
  }
}

@keyframes chat-reply {
  0%,
  34% {
    opacity: 0;
  }
  36%,
  100% {
    opacity: 1;
  }
}

@keyframes chat-type {
  0%,
  36% {
    clip-path: inset(0 100% 0 0);
  }
  60%,
  100% {
    clip-path: inset(0 0 0 0);
  }
}

@keyframes chat-memory {
  0%,
  60% {
    opacity: 0;
    transform: translateY(8px);
  }
  64%,
  100% {
    opacity: 1;
    transform: none;
  }
}

@keyframes chat-dot {
  from {
    opacity: 0.25;
    transform: translateY(0);
  }
  to {
    opacity: 1;
    transform: translateY(-2px);
  }
}

@keyframes chat-online {
  from {
    opacity: 1;
  }
  to {
    opacity: 0.2;
  }
}

/* 减少动效：停掉动画后就是「话已经说完、记忆已写入」的终态 */
@media (prefers-reduced-motion: reduce) {
  .chat__row--user,
  .chat__row--pet,
  .chat__typing,
  .chat__reply,
  .chat__reply-text,
  .chat__memory,
  .chat__status i,
  .chat__typing i {
    animation: none !important;
  }

  .chat__typing {
    opacity: 0;
  }

  .chat__reply-text {
    clip-path: none;
  }
}
</style>
