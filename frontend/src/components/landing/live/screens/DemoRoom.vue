<script setup lang="ts">
/**
 * 演示卷 · ① 房间屏（纯展示，无 props、无可聚焦元素）
 *
 * 对应真实「房间页」：主舞台是 home 夜景的房间合成图（384×256），
 * 上面浮着左侧宠物状态卡、右侧库存条、右上角小工具条。
 * 一个 4.8s（= DemoReel 的 STEP_MS）循环只讲一件事：
 * 三条状态依次涨满 → 库存「吊灯」高亮 → 飞进房间 → 房间亮起暖光 → 弹出「已保存」。
 *
 * 动效规则：位移/尺寸用 steps()，透明度用 --pr-ease-out；
 * 根节点尺寸由父级 CRT 屏幕决定（100% × 100%），内部用容器查询单位等比缩放；
 * reduced-motion 时全局关掉动画，所有元素停在终态（灯已摆好、已保存）。
 */
const stats = [
  { key: 'hunger', label: '饥饿', value: 76 },
  { key: 'energy', label: '精力', value: 58 },
  { key: 'mood', label: '心情', value: 90 },
]

const inventory = [
  { id: 'lamp', name: '吊灯', src: '/workshop/吊灯.png' },
  { id: 'fire', name: '壁炉', src: '/workshop/壁炉.png' },
  { id: 'bed', name: '宠物床', src: '/workshop/宠物床.png' },
]

const tools = ['相机', '唱片机', '书架']
</script>

<template>
  <div class="demo-screen room">
    <img class="room__scene pixelated" src="/scene/home/static-night.png" alt="" />

    <span class="room__glow" aria-hidden="true" />

    <div class="room__bar">
      <div class="room__bar-left">
        <span class="room__title">我的小屋</span>
        <span class="room__meta">夜景 · 24×16</span>
      </div>
      <div class="room__tools">
        <span v-for="tool in tools" :key="tool" class="room__chip">{{ tool }}</span>
      </div>
    </div>

    <aside class="room__pet">
      <div class="room__pet-head">
        <span class="room__face" aria-hidden="true" />
        <div class="room__pet-id">
          <span class="room__pet-name">小鲸</span>
          <span class="room__pet-lv"><i aria-hidden="true" />Lv.3 · 在线</span>
        </div>
      </div>

      <ul class="room__stats">
        <li v-for="stat in stats" :key="stat.key" class="room__stat">
          <span class="room__stat-label">{{ stat.label }}</span>
          <span class="room__stat-track">
            <i
              class="room__stat-fill"
              :class="'room__stat-fill--' + stat.key"
              :style="{ width: stat.value + '%' }"
            />
          </span>
          <span class="room__stat-value">{{ stat.value }}</span>
        </li>
      </ul>
    </aside>

    <div class="room__inventory">
      <span class="room__inv-label">库存</span>
      <div class="room__inv-list">
        <div
          v-for="item in inventory"
          :key="item.id"
          class="room__inv-item"
          :class="'room__inv-item--' + item.id"
        >
          <img class="room__inv-img pixelated" :src="item.src" alt="" />
          <span class="room__inv-name">{{ item.name }}</span>
        </div>
      </div>
    </div>

    <img class="room__flyer pixelated" src="/workshop/吊灯.png" alt="" aria-hidden="true" />

    <div class="room__placed" aria-hidden="true">
      <span class="room__placed-glow" />
      <img class="room__placed-img pixelated" src="/workshop/吊灯.png" alt="" />
      <span class="room__placed-ring" />
    </div>

    <div class="room__toast">
      <span class="room__toast-dot" aria-hidden="true" />
      已保存
    </div>
  </div>
</template>

<style scoped>
/*
 * 字号用容器查询单位（cqw）等比缩放：700px 宽的 CRT 屏幕里正文约 12.3px、辅助文字 11px，
 * 屏幕变窄时被 clamp 下限 11px 兜住，不会小到看不清。
 */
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

.room__scene {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  object-fit: cover;
  object-position: 50% 44%;
}

/* 夜景房间的环境暖光：硬边径向渐变 + 2.4s steps 呼吸 */
.room__glow {
  position: absolute;
  inset: 0;
  z-index: 1;
  background: radial-gradient(
    closest-side at 46% 48%,
    color-mix(in srgb, var(--pr-lamp) 20%, transparent),
    transparent 70%
  );
  mix-blend-mode: screen;
  opacity: 0.55;
  pointer-events: none;
  animation: room-breathe 2.4s steps(2, end) infinite;
}

/* ---------- 顶部：房间名 + 小工具条 ---------- */
.room__bar {
  position: absolute;
  z-index: 3;
  top: clamp(8px, 1.9cqw, 14px);
  left: clamp(8px, 1.9cqw, 14px);
  right: clamp(8px, 1.9cqw, 14px);
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.room__bar-left {
  display: flex;
  align-items: baseline;
  gap: 8px;
  padding: 3px 8px;
  border: 2px solid var(--pr-line);
  border-radius: var(--pr-radius);
  background: color-mix(in srgb, var(--pr-bg-deep) 76%, transparent);
}

.room__title {
  font-family: var(--pr-font-display);
  font-size: var(--screen-fs-lg);
}

.room__meta {
  color: var(--pr-muted);
  font-size: var(--screen-fs-sm);
}

.room__tools {
  display: flex;
  gap: 4px;
}

.room__chip {
  padding: 2px 7px;
  border: 2px solid var(--pr-line-strong);
  border-radius: var(--pr-radius);
  background: color-mix(in srgb, var(--pr-bg-deep) 82%, transparent);
  color: var(--pr-muted);
  font-family: var(--pr-font-display);
  font-size: var(--screen-fs-sm);
  white-space: nowrap;
}

/* ---------- 左侧：宠物状态卡（浮在房间上） ---------- */
.room__pet {
  position: absolute;
  z-index: 4;
  top: clamp(38px, 7cqw, 50px);
  left: clamp(8px, 1.9cqw, 14px);
  width: clamp(132px, 22.5cqw, 168px);
  padding: 8px;
  border: 2px solid var(--pr-line);
  border-radius: var(--pr-radius);
  background: color-mix(in srgb, var(--pr-surface) 92%, transparent);
  box-shadow: var(--pr-shadow-pixel);
}

.room__pet-head {
  display: flex;
  align-items: center;
  gap: 7px;
}

/*
 * 头像取自 /pet/whale.png 精灵表的第一帧（27 帧 × 3 行，每帧 64×64），
 * 只裁左上角那格，不用额外素材；--face 变了，background-size 跟着等比放大。
 */
.room__face {
  --face: clamp(28px, 5.1cqw, 36px);
  flex: none;
  width: var(--face);
  height: var(--face);
  border-radius: var(--pr-radius);
  background-color: var(--pr-surface-2);
  background-image: url('/pet/whale.png');
  background-repeat: no-repeat;
  background-size: calc(var(--face) * 27) calc(var(--face) * 3);
  background-position: 0 0;
  image-rendering: pixelated;
}

.room__pet-id {
  display: flex;
  min-width: 0;
  flex-direction: column;
  gap: 1px;
}

.room__pet-name {
  font-family: var(--pr-font-display);
  font-size: var(--screen-fs);
}

.room__pet-lv {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  color: var(--pr-muted);
  font-size: var(--screen-fs-sm);
}

.room__pet-lv i {
  width: 5px;
  height: 5px;
  background: var(--pr-mint);
  animation: room-online 1.6s steps(2, end) infinite;
}

.room__stats {
  display: flex;
  flex-direction: column;
  gap: 5px;
  margin-top: 7px;
}

.room__stat {
  display: flex;
  align-items: center;
  gap: 6px;
}

.room__stat-label {
  flex: none;
  width: 2.1em;
  color: var(--pr-muted);
  font-size: var(--screen-fs-sm);
}

.room__stat-track {
  flex: 1;
  min-width: 0;
  height: 6px;
  border: 1px solid var(--pr-line);
  background: var(--pr-bg-deep);
}

.room__stat-fill {
  display: block;
  height: 100%;
  transform-origin: left center;
}

.room__stat-value {
  flex: none;
  width: 2em;
  color: var(--pr-muted-2);
  font-size: var(--screen-fs-sm);
  font-variant-numeric: tabular-nums;
  text-align: right;
}

/* 三条依次涨满：起点错开 5%，终态都停在 100% */
.room__stat-fill--hunger {
  background: var(--pr-lamp);
  animation: room-grow-1 var(--cycle) steps(4, end) infinite;
}

.room__stat-fill--energy {
  background: var(--pr-mint);
  animation: room-grow-2 var(--cycle) steps(4, end) infinite;
}

.room__stat-fill--mood {
  background: var(--pr-coral);
  animation: room-grow-3 var(--cycle) steps(4, end) infinite;
}

/* ---------- 右侧：库存条 ---------- */
.room__inventory {
  position: absolute;
  z-index: 4;
  top: clamp(38px, 7cqw, 50px);
  right: clamp(8px, 1.9cqw, 14px);
  width: clamp(98px, 16.5cqw, 120px);
  padding: 7px;
  border: 2px solid var(--pr-line);
  border-radius: var(--pr-radius);
  background: color-mix(in srgb, var(--pr-surface) 92%, transparent);
  box-shadow: var(--pr-shadow-pixel);
}

.room__inv-label {
  display: block;
  margin-bottom: 5px;
  color: var(--pr-muted);
  font-family: var(--pr-font-display);
  font-size: var(--screen-fs-sm);
  letter-spacing: 0.08em;
}

.room__inv-list {
  display: flex;
  flex-direction: column;
  gap: 5px;
}

.room__inv-item {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 3px 4px;
  border: 2px solid transparent;
  background: var(--pr-surface-2);
  color: var(--pr-muted);
}

.room__inv-img {
  flex: none;
  width: clamp(24px, 4.1cqw, 28px);
  height: clamp(24px, 4.1cqw, 28px);
  object-fit: contain;
}

.room__inv-name {
  font-size: var(--screen-fs-sm);
  white-space: nowrap;
}

/* 被拿起的吊灯：22% 高亮 → 36% 复原（随后由 .room__flyer 接棒飞进房间） */
.room__inv-item--lamp {
  animation: room-pick var(--cycle) steps(1, end) infinite;
}

/* ---------- 飞行中的吊灯：从右侧库存条飞向房间中部 ---------- */
.room__flyer {
  position: absolute;
  z-index: 5;
  left: 84%;
  top: 24%;
  width: clamp(26px, 4.5cqw, 32px);
  height: clamp(26px, 4.5cqw, 32px);
  opacity: 0;
  pointer-events: none;
  filter: drop-shadow(0 2px 4px rgba(0, 0, 0, 0.5));
  animation: room-fly var(--cycle) steps(4, end) infinite;
}

/* ---------- 落在房间里的吊灯 + 暖光 ---------- */
.room__placed {
  position: absolute;
  z-index: 4;
  left: 42%;
  top: 63%;
  width: clamp(34px, 6cqw, 44px);
  height: clamp(34px, 6cqw, 44px);
  transform: translate(-50%, -50%);
  animation: room-place var(--cycle) steps(2, end) infinite;
}

.room__placed-img {
  position: relative;
  z-index: 1;
  width: 100%;
  height: 100%;
}

.room__placed-glow {
  position: absolute;
  left: 50%;
  top: 58%;
  width: 300%;
  height: 300%;
  translate: -50% -50%;
  background: radial-gradient(
    closest-side,
    color-mix(in srgb, var(--pr-lamp) 34%, transparent),
    transparent 72%
  );
  opacity: 0.9;
  pointer-events: none;
  animation: room-breathe 2.4s steps(2, end) infinite;
}

/* 摆放瞬间向外扩一圈像素描边 */
.room__placed-ring {
  position: absolute;
  inset: -2px;
  border: 2px solid var(--pr-lamp);
  opacity: 0;
  pointer-events: none;
  animation: room-ring var(--cycle) steps(4, end) infinite;
}

/* ---------- 底部「已保存」 ---------- */
.room__toast {
  position: absolute;
  z-index: 6;
  left: 50%;
  bottom: clamp(10px, 2.2cqw, 16px);
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 5px 12px;
  border: 2px solid var(--pr-line-strong);
  border-radius: var(--pr-radius);
  background: var(--pr-surface);
  box-shadow: var(--pr-shadow-pixel);
  color: var(--pr-text);
  font-family: var(--pr-font-display);
  font-size: var(--screen-fs);
  transform: translateX(-50%);
  animation: room-toast var(--cycle) steps(2, end) infinite;
}

.room__toast-dot {
  width: 6px;
  height: 6px;
  background: var(--pr-mint);
}

/* ---------- 关键帧：全部共用 4.8s 主循环，起止互相对齐 ---------- */
@keyframes room-grow-1 {
  0%,
  5% {
    transform: scaleX(0);
  }
  16%,
  100% {
    transform: scaleX(1);
  }
}

@keyframes room-grow-2 {
  0%,
  10% {
    transform: scaleX(0);
  }
  21%,
  100% {
    transform: scaleX(1);
  }
}

@keyframes room-grow-3 {
  0%,
  15% {
    transform: scaleX(0);
  }
  26%,
  100% {
    transform: scaleX(1);
  }
}

@keyframes room-pick {
  0%,
  22% {
    border-color: transparent;
    background: var(--pr-surface-2);
    color: var(--pr-muted);
    transform: none;
  }
  24%,
  36% {
    border-color: var(--pr-lamp);
    background: color-mix(in srgb, var(--pr-lamp) 18%, var(--pr-surface-2));
    color: var(--pr-text);
    transform: translateX(-3px);
  }
  38%,
  100% {
    border-color: transparent;
    background: var(--pr-surface-2);
    color: var(--pr-muted);
    transform: none;
  }
}

@keyframes room-fly {
  0%,
  30% {
    opacity: 0;
    left: 84%;
    top: 24%;
  }
  31%,
  46% {
    opacity: 1;
  }
  44% {
    left: 42%;
    top: 63%;
  }
  47%,
  100% {
    opacity: 0;
    left: 42%;
    top: 63%;
  }
}

@keyframes room-place {
  0%,
  44% {
    opacity: 0;
    transform: translate(-50%, -50%) scale(0.72);
  }
  47%,
  100% {
    opacity: 1;
    transform: translate(-50%, -50%) scale(1);
  }
}

@keyframes room-ring {
  0%,
  45% {
    opacity: 0;
    transform: scale(0.7);
  }
  47% {
    opacity: 0.9;
  }
  58%,
  100% {
    opacity: 0;
    transform: scale(2.4);
  }
}

@keyframes room-toast {
  0%,
  62% {
    opacity: 0;
    transform: translate(-50%, 10px);
  }
  65%,
  100% {
    opacity: 1;
    transform: translate(-50%, 0);
  }
}

@keyframes room-breathe {
  from {
    opacity: 0.5;
  }
  to {
    opacity: 1;
  }
}

@keyframes room-online {
  from {
    opacity: 1;
  }
  to {
    opacity: 0.2;
  }
}

/* 减少动效：动效全部停掉后，各元素回到「终态」（灯已摆好、条已涨满、已保存） */
@media (prefers-reduced-motion: reduce) {
  .room__glow,
  .room__stat-fill,
  .room__inv-item--lamp,
  .room__flyer,
  .room__placed,
  .room__placed-glow,
  .room__placed-ring,
  .room__toast,
  .room__pet-lv i {
    animation: none !important;
  }

  .room__flyer,
  .room__placed-ring {
    opacity: 0;
  }
}
</style>
