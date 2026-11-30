# 23 · 网页视觉升级：像素动效层 + 首页叙事（实现与验收）

日期：设计 2026-11-06；实现 2026-11-06；P1/S 增补 2026-11-07；无视频改版 2026-11-08  
状态：**已实现并通过验收**；零新增运行时依赖，`test:motion` 63 项、`test:p1` 192 项全绿  
范围：首页叙事升级 + 全站像素动效地基 + P1/S 社区交互复用  
关联：场景引擎（[21](21-scene-engine.md)）、共同活动（[22](22-shared-activities.md)）、第三方来源与许可（[third-party-notices](third-party-notices.md)）

> 本文前半（§1–§15）是设计稿与 builder check 修订原文；§16 是实现后的验收结果与归档索引。
> 实施计划、验收记录、组件调研已清理；需要时从 git 历史提交 `b67c7c7` 恢复。

## 1. 意图与为什么

PixRoom 的宠物与场景视觉效果刚完成 M4–M6 升级（Pixi 场景、人形小鲸、天气/时段、场景性能档），但**网页外壳没有跟上**：

- 首页 `LandingPage.vue` 是一张静态 `hero-room.png` + 普通段落，没有滚动编排，也看不出里面已经能实时渲染场景和宠物；
- `App.vue` 的 `RouterView` 没有任何路由转场，页面切换是硬切；
- 全站动效不成体系：按钮有按压、弹窗/抽屉有像素进场、Toast/Spinner 有点阵，但**没有统一 token、没有退场动画、没有骨架屏、没有滚动入场、没有导航指示器**；
- 面向课程验收和外部访客，首页是第一印象；面向日常使用，动效缺失让整套产品显得"功能页"而不是"产品"。

这次升级只做**皮与动效**，不动业务与信息架构：让首页能讲完一个故事，让全站的手感统一、克制、快。

## 2. 目标 / 非目标 / 反目标

### 目标

1. **首页叙事升级**：首屏有编排感；滚动时有节奏地揭示内容；新增一个「社区精选」展示区，用 LeiBox `collection-layout-morph` 的交互模式（列表 / 卡片 / 叠放三视图连续形变）重做成像素版，作为"复用别人的东西"这一产品主张的视觉证据。
2. **全站动效地基**：动效 token 化；路由进入动画；顶栏与移动端导航的滑动指示器；对话框/抽屉补退场动画；骨架屏；点阵加载器（小鲸思考中/AI 生成）；滚动入场指令 `v-reveal`。
3. 所有新动效遵循**像素语言**：阶跃缓动（`steps()`）、硬边、无模糊/玻璃/彩色渐变；只动 `transform` / `opacity`。
4. 现有质量门禁不回归：`vue-tsc strict`、Vitest、`vite build`、Playwright 视觉/验收脚本；390px 无横向溢出；`prefers-reduced-motion` 下内容直接可见。

### 非目标

- 不换框架（保持 Vue 3 + TS strict + Vite），不引入 Tailwind / 第二套 UI 库 / 大型动效库（零新运行时依赖）。
- 不改应用页信息架构、不改后端接口、不改宠物/场景渲染逻辑（Pixi 不动）。
- 首页不挂实时 Pixi 场景（方案 B 暂缓，见 §4）；不自动播放音视频。
- 不复制 LeiBox 的代码或素材；Uiverse 片段仅作参考改写。
- 不做玻璃拟态、大圆角、彩色渐变、模糊阴影、shader 背景。

### 反目标（即使"技术上做成了"也算失败）

- 首页变成炫技作品集，抢走"宠物与房间"的主角地位。
- 动效拖慢首屏或操作响应（>400ms 的入场、拦截点击的动画、每次路由 300ms 空等）。
- 为动效牺牲可读性、键盘操作或 reduced-motion 用户。
- Playwright 截图/验收因动画变得不稳定。

## 3. 约束

- **技术**：Vue 3 `<script setup>` + TS strict；原生 CSS + `docs/04-frontend.md` 的 token 规则（组件内不写十六进制颜色，新增颜色用现有 token 或 `color-mix()`）；Reka UI 弹层；`components/ui` 不依赖 api/stores/router/queries。
- **许可**：LeiBox 仓库 license=NOASSERTION，站点《来源与使用说明》写明"仅供学习使用、不授权复制/分发/商用"→ **只学交互模式，代码与素材全部自写**；Uiverse 站点免费、GitHub `uiverse-io/galaxy` 为 MIT → 可改写 CSS 片段，需标注原元素链接与作者（写入 README 或 `docs/third-party-notices.md`）。
- **性能**：首屏 JS <250KB gzip（docs/04 §13）；当前主包 32.6KB gzip、Landing chunk 6.3KB JS + 7KB CSS、RoomPage 139KB gzip。本次：Landing 新增 JS ≤ +12KB gzip、CSS ≤ +10KB gzip；新增图片全部 `loading="lazy"` 且在首屏外，单张 ≤60KB；不新增运行时依赖。
- **无障碍**：`prefers-reduced-motion` 全站可关；不闪烁（≤3Hz，扫描线只做极低透明度静态/慢速）；所有交互控件可键盘到达；动画不隐藏内容（reveal 有 no-JS/降级直显）。
- **环境**：Windows，本地 5173(Vite) + 8080(后端) 可用于截图；现有隔离验收环境（5176/8086）脚本保持可用。

## 4. 方案与取舍（用户已选 A）

| 方案 | 做法 | 取舍 |
|---|---|---|
| **A（选中）零依赖像素动效层** | CSS 变量/关键帧 + WAAPI + IntersectionObserver；自己写 `v-reveal`、FLIP morph、导航指示器、loader；首页 hero 用静态美术 + CSS 氛围层 | 包体最小、不动现有像素节奏、可控可测；代价是要自己保证一致性与降级 |
| B A + 实时 Pixi 小鲸窗口 | 首页 hero 区懒加载 Pixi 场景窗口 | 最有冲击力，但 +≈450KB 懒加载 chunk、GPU/移动端/截图稳定性风险，工期多一阶段；**暂缓为后续彩蛋**（A 预留挂载点，不实现） |
| C 引入 motion-v / GSAP | 用库做弹簧、FLIP、ScrollTrigger | 开发省力，但增加依赖/包体，且要把库的"顺滑"重新改造成像素阶跃，反而多一层适配；**不选** |

用户另外确认：前端语言不限，但本方案沿用 Vue 3；首页允许新增 1 个「社区精选」区块并调整段落顺序；登录后各页只加动效/加载态，不改布局与业务。

## 5. 设计语言：像素动效规格

### 5.1 原则

1. **阶跃优先**：位移/尺寸变化用 `steps()`，让动画"一格一格"走；只有透明度可以用平滑 ease。
2. **短**：hover/press ≤140ms，弹层 ≤220ms，路由进入 180ms，滚动入场 ≤480ms，持续动画只用于 loading / idle 氛围。
3. **只动 transform / opacity**；不动 `width/height/top/left`（骨架屏背景位移除外）。
4. **一次一个主角**：同屏独立持续动画 ≤2 组（首页 hero 的环境氛围按「一组」计，组内可含灯串/窗光/浮尘等同步循环；loading 单独算一组）；入场错峰间隔 60–80ms，一组 ≤6 个元素。
5. **不抢戏**：首页动效服务叙事顺序；应用内动效服务状态反馈（点击、加载、切换）。
6. **可关**：`prefers-reduced-motion: reduce` 时所有位移/持续动画停止，内容立即可见（保留极短透明度变化）。

### 5.2 新增 token（`frontend/src/styles/tokens.css`）

```css
/* motion: duration */
--pr-dur-fast: 90ms;      /* hover / focus */
--pr-dur-base: 140ms;     /* 常规过渡（兼容现有 --pr-transition） */
--pr-dur-slow: 220ms;     /* 弹层、导航指示器、morph */
--pr-dur-route: 180ms;    /* 路由进入 */
--pr-dur-reveal: 480ms;   /* 滚动入场上限 */
/* motion: pixel easing */
--pr-ease-step-2: steps(2, end);
--pr-ease-step-4: steps(4, end);
--pr-ease-step-6: steps(6, end);
--pr-ease-out: cubic-bezier(0.2, 0.7, 0.3, 1); /* only opacity */
/* motion: distance */
--pr-motion-lift: 2px;
--pr-motion-reveal-y: 12px;
--pr-motion-stagger: 60ms;
```

`--pr-transition` 保留为 `var(--pr-dur-base) var(--pr-ease-out)` 兼容现有组件；新代码直接用上面 token。以上 token 由 `prefers-reduced-motion: reduce` 覆盖：时长置 1ms、距离置 0（CSS 兜底仍保留 `base.css` 现有总开关）。

### 5.3 工程接口（`frontend/src/motion/`，纯 TS 无框架依赖）

| 文件 | 职责 |
|---|---|
| `reduced.ts` | `prefersReducedMotion()`、`onReducedMotionChange()`；统一判断，含 SSR/测试兜底 |
| `reveal.ts` | `v-reveal` 指令：IntersectionObserver（threshold 0.15，rootMargin `0px 0px -10% 0px`），加 `.motion-reveal` → `.is-revealed`；参数 `{ delay?: number; y?: number; once?: boolean }`（默认 once=true）；reduced-motion / 无 IO 时立即显示 |
| `flip.ts` | `useFlipMorph(containerRef, viewRef)`：切换前记录子元素 rect，nextTick 后 WAAPI 从旧位置/尺寸过渡到新位置/尺寸（320ms `steps(5)`），返回 promise；reduced-motion 时直接切换 |
| `settle.ts` | `markMotionSettled()` / `resetMotionSettled()`：路由进入、首屏编排结束后在 `<html data-motion-settled="true">` 打标，供 Playwright 等待（测试专用，不影响 UI） |
| `index.ts` | 汇总导出 |

`main.ts` 注册 `v-reveal`；`App.vue` 在路由进入动画结束与首屏完成后调用 `markMotionSettled()`。

CSS 类（`styles/pixel.css` 或新 `motion.css`，推荐后者，在 `index.css` 引入）：

```css
.motion-reveal { opacity: 0; transform: translateY(var(--pr-motion-reveal-y)); }
.motion-reveal.is-revealed {
  opacity: 1; transform: none;
  transition: opacity var(--pr-dur-reveal) var(--pr-ease-out),
              transform var(--pr-dur-reveal) var(--pr-ease-step-6);
}
@media (prefers-reduced-motion: reduce) {
  .motion-reveal { opacity: 1 !important; transform: none !important; }
}
```

## 6. 全站动效地基（逐项规格）

### 6.1 路由进入动画（`App.vue`）

- 在布局 slot 内包 `RouterView` 输出的页面组件：`<component :is="Component" :key="route.path" class="page-view" />`。
- `.page-view { animation: page-in var(--pr-dur-route) var(--pr-ease-step-4) both; }`，`page-in`：opacity 0→1、translateY(6px)→0。
- **只做进入、不做退场**（避免 `out-in` 的 300ms 空等）；`landing` 路由（`meta.layout === 'blank'`）不加 `.page-view`，由首页自己的编排负责；布局组件（顶栏/底栏）不参与动画。
- 动画结束后 `markMotionSettled()`；`prefers-reduced-motion` 时由 base.css 总开关跳过，内容默认可见。

### 6.2 导航滑动指示器（`layouts/AppLayout.vue`）

- 桌面 `.topnav`：底部 2px 指示条，位置/宽度由当前 active 链接的 `offsetLeft/offsetWidth` 计算，写入 CSS 变量；切换路由时 `transform` 滑动 180ms `--pr-ease-step-4`。窗口 resize / 字体加载后用 `ResizeObserver` 重算。
- 移动端 `.mobile-nav`（≤640px）：当前项上方 2px 短条或底部方块高亮，同样用 CSS 变量滑动 160ms。
- `aria-current="page"` 维持现有 `active-class` 行为；纯装饰指示器 `aria-hidden`。

### 6.3 对话框 / 抽屉退场（`AppDialog.vue`、`AppDrawer.vue`）

- 用 `reka-ui` 的 `Presence`（或 `forceMount` + `data-state`）保持关闭期间挂载，配合 CSS：
  - `[data-state='open']`：现有 `steps()` 进场动画；
  - `[data-state='closed']`：反向动画（dialog 缩小 0.96 + 淡出 120ms steps(3)；抽屉滑出 140ms steps(4)），再卸载。
- 外部用法不变（`v-model:open`）；焦点管理仍由 Reka 负责；不引入新依赖。
- 降级：若 Reka 版本 Presence 行为不可靠，允许改为 CSS `@starting-style`/`transition-behavior: allow-discrete` 方案，但**必须**有退场动画与卸载时序（由构建者验证后选择）。

### 6.4 骨架屏（新增 `components/ui/AppSkeleton.vue`）

- Props：`variant: 'line' | 'block' | 'card'`、`lines?: number`、`width/height?: string`；像素矩形（2px 圆角 0），底色 `surface-2`，用 `repeating-linear-gradient(90deg, surface-2 0 6px, surface-3 6px 12px)` + `background-position` 1200ms `steps(6)` 无限移动。
- `aria-hidden="true"`；页面容器用 `role="status"` + `sr-only` 文案（沿用 AppSpinner 的 label 语义）。
- 接入页面（保持布局不跳动）：`ExplorePage`（Feed 网格 6 卡）、`PostPage`（详情块）、`PetPage`（头像/状态/名单块）、`ProfilePage`（网格）、`RoomPage`（舞台加载占位）。其余页面继续用 AppSpinner。

### 6.5 点阵加载器（新增 `components/ui/PixelMatrixLoader.vue`）

- 12×12 像素格（DOM ≤144 个 `<i>`），两个移动焦点驱动亮灭呼吸（LeiBox `ai-generating` 的交互概念，独立实现）；周期 2.4s `steps(12)`；props：`size?: number`（默认 72）、`label?: string`。
- 用途：`ChatDrawer` 小鲸思考中（替换现有文字/省略号）、上传/生成等待；`aria-label` 或邻接文字提供可读状态；reduced-motion 时显示静态点阵图案。

### 6.6 按钮 / Toast / Spinner 打磨

- `AppButton`：保留现有按压位移与硬阴影；loading 指示由圆形旋转改为 3 个像素方块 `steps(2)` 依次亮灭；`:active` 再深 1px；focus-visible 沿用全局。
- `AppToast`：进入 `translateX(16px)` 改为 `translateX(12px)` + 硬阴影，`steps(4)` 保持；不加新行为。
- `AppSpinner`：保留现有 4 点 blink；作为兜底加载态。

### 6.7 应用页轻量 reveal

- 仅在页面 section 标题/卡片组使用 `v-reveal`（不逐元素铺满）：`ExplorePage`（模板区标题、Feed 组头）、`PetPage`（各 section 头）、`ProfilePage`（列表头）、`PostPage`（内容块）、`RoomPage`（下方日记区）。滚动到即入场，只播一次。
- 应用内不使用 hover 视差、不引入持续背景动画。

## 7. 首页叙事升级

### 7.1 结构（`LandingPage.vue` 拆分到 `components/landing/`）

```
LandingPage.vue（组合 + 数据）
├─ LandingNav.vue        吸顶导航：锚点滚动监听 + 顶部像素进度条 + 移动端 CTA
├─ LandingHero.vue       首屏：分步入场 + 实时房间（四时段可点）+ 指针视差
├─ LandingIntro.vue      实时演示卷（CRT 框 + 4 屏自动轮播）+ 数据计数
├─ LandingFeatures.vue   三张能力卡（错峰入场 + hover 抬起）
├─ LandingShowcase.vue   【新增】社区精选：列表/卡片/叠放三视图 morph（三张实时卡）
├─ LandingLoop.vue       创作循环：滚动进度线 + 4 个步骤节点
└─ LandingCta.vue        结尾 CTA + 小鲸挥手精灵
```

实时演示件（`components/landing/live/`，2026-11-08 新增，替代介绍视频与静态图）：

```
LiveRoom.vue      时段交叉淡入 + 天气覆盖层 + 时段按钮（首页 hero / 登录页 / 精选卡复用）
LivePet.vue       精灵表逐帧（steps），尺寸跟随容器 --px
LiveBubble.vue    打字机气泡（首屏 / 登录问候）
DemoReel.vue      CRT 外框 + 四屏（房间/对话/工坊/社区）自动轮播
ShootCard.vue     取景 → 闪光 → 拍立得
PetGreeting.vue   登录页小鲸问候
screens/Demo{Room,Chat,Studio,Community}.vue   四块演示屏
liveData.ts       时段 / 精灵表剪辑 / 演示文案数据
```

内容顺序：Hero → 实时演示 → 能力 → **社区精选** → 创作循环 → CTA → Footer（保留现有 footer 文案与 meta）。锚点为 `#features` `#demo` `#loop` `#showcase` `#cta`；原 `#video` 在 2026-11-08 改版中随介绍视频一起改名为 `#demo`（导航文案「介绍视频」→「实时演示」），`motion-check` 的锚点断言同步。

### 7.2 逐区动效

**LandingNav**
- 吸顶，滚动超过 24px 加 `is-scrolled`（底边阴影/背景加深，120ms）。
- 顶部 2px 滚动进度条：按页面滚动百分比填充 `--scroll-progress`，`steps(20)` 量化，`pointer-events:none`。
- 锚点点击平滑滚动（`scroll-behavior` 由 `useReducedMotion` 决定）；滚动监听到当前 section 时给对应链接 `is-active`（像素下划线）。
- 移动端（≤900px）保留"开始布置"CTA，隐藏文字链接（现状延续）。

**LandingHero（2026-11-08：静态房间图 → 实时房间）**
- 入场编排（总 ≤700ms）：eyebrow → h1 三行（每行间隔 80ms，`translateY(12px)` `steps(6)`）→ 描述 → 双按钮 → badges（3 个，间隔 60ms）。h1 中「像素房间」的下划线用 `clip-path` 从 0→100% 走 `steps(6)`，延迟 420ms。
- 右侧不再是 `hero-room.png`，而是 `LiveRoom`（`eager` 加载，承担 LCP）：房间页同一套 384×256 合成图 `public/scene/home/static-{day,dusk,night,rain}.png` 叠放，切换时段只改 `opacity` 交叉淡入；默认夜晚，非 reduced-motion 时 7s 自动轮换。
- 时段按钮：左下角「白天 / 黄昏 / 夜晚 / 雨天」四个按钮（`aria-pressed`）可点击换光线，并向上抛 `phase-change`；右侧「TODAY'S ROOM」便签随世界/时段换一句（`liveData.ts` 的 `PHASE_NOTES`）。
- 宠物与文案：`LivePet` 播 `public/pet/humanoid.png` 精灵表「朝下」行（idle → walk → talk → wave 定时切换，逐帧 `steps()`）；`LiveBubble` 打字机显示 4 句 `HERO_LINES`，说话时换下一句。
- 氛围层（只动 `transform`/`opacity`，算 1 组持续动画，仅可见时运行）：灯串 7 个 2×2 亮点 2.6s `steps(2)` 错峰 twinkle、窗光/台灯暖光 4.4s `steps(2)` 呼吸、5 个 2px 浮尘上浮、静态扫描线（透明度 0.07）；雨天另叠 14 条斜向雨丝并压暗。
- 省 CPU：`IntersectionObserver` 离屏或 `document.hidden` 时暂停时段与动作轮换；reduced-motion 停在首帧、不轮换。
- 指针视差：桌面 + fine pointer + 非 reduced-motion 时，整组最多 ±5px 位移（`--parallax-x/y`），`--pr-ease-out` 跟随。
- 素材：零新增位图；首屏请求 4 张场景图（共 ≈52KB）与宠物精灵表，见 §7.3。

**LandingIntro（2026-11-08：介绍视频 → 实时演示卷 + 数据）**
- 外层保留 CRT 显示器边框（`surface-2` 边框 + 像素铭牌）；内容由 `<video>` 换成 `DemoReel`：CRT 外框里 4 块 CSS 屏（房间 / 对话 / 工坊 / 社区，`screens/Demo*.vue`），默认 4.8s 自动轮播，页签 `role="tablist"` 可点、可键盘切换，hover/聚焦暂停、离开恢复。
- 通电与节奏：进入视口才「通电」并启动计时，离屏停止推进；reduced-motion 不自动轮播、停在第一屏；不自动播放任何有声内容，也没有视频文件。
- 锚点由 `#video` 改为 `#demo`（导航文案「介绍视频」→「实时演示」），`motion-check` 的锚点断言同步。
- 右侧 3 个数据按当前实现核实为：`3`（可切换的世界场景）、`24×16`（可编辑房间网格）、`7`（天气与时段），入视口时数字滚动 600ms `steps(12)`（复合值直接揭示），reduced-motion 直显终值。原「24 官方组件 / 3 相机相框」与更早的「20×14 / 4 画幅」均为过期文案，本轮一并修正。

**LandingFeatures**
- 3 卡错峰 reveal（0/80/160ms）；hover 抬起 `translate(-2px,-2px)` + 硬阴影加深（已有基线，统一到 token）。
- 桌面卡间加一条虚线像素连接线（`aria-hidden`，静态）。

**LandingShowcase（2026-11-08：三张截图 → 三张实时卡）**
- 数据：3 个精选条目沿用真实公开内容（房间「窗边的小屋」/ 组件「暖光夜灯」/ 瞬间「今晚的月光」，作者与标签照旧；`data-showcase-id` 仍为 `window-room` / `night-lamp` / `moonlight`）。**不再抓取截图**：房间卡内嵌 `LiveRoom`（复用同一批场景图），组件卡内嵌 `DemoStudio`（16×16 像素画布当场画），瞬间卡内嵌 `ShootCard`（取景 → 闪光 → 拍立得）。
- 三视图与切换不变：`list` 横向长条 / `card` 三列 / `pack` 叠放（偏移 + 旋转 1.5°/3°，hover 展开、点击置顶）；像素分段控件 `aria-pressed`；`useFlipMorph` 保持 3 个 `<article>` DOM 身份，320ms `steps(5)` 形变；reduced-motion 或 <640px 直接切换；切换期间锁 350ms。
- 卡片交互：hover 硬阴影加深 + 标题下划线（实时卡不再有图片缩放）；整卡点击 → pack 视图先置顶，否则未登录跳 `/register`，卡内链接文案「登录后浏览 →」。
- 区块头文案：「一件小物，长成一间房」/ 说明「别人布置的房间、画的组件、拍下的瞬间，都可以一键复用 —— 下面每一张卡都在动。」；底部注明「示例内容来自社区公开帖子」。

**LandingLoop**
- 桌面横向 4 步（01–04），移动端纵向；一条 2px 像素进度线连接节点，滚动进入该区后按滚动进度填充（rAF 监听 + `steps(20)` 量化，离屏停止）；经过的节点点亮（lamp 色 + 实心方块），当前节点轻微跳动 1 次（`steps(3)`）。
- 保留现有文案「布置 → 互动 → 拍照 → 分享 → 复用」。

**LandingCta**
- 左侧或上方放像素小鲸挥手：新增裁切素材 `public/images/pet/humanoid-wave.png`（从 `humanoid.png` 的 `wave` clip 裁出 3 帧，192×96，预计 <8KB；由 `frontend/scripts/assets/build_landing_assets.py` 生成，可复跑），CSS spritesheet `steps(3)` 300ms 循环、整数倍放大（2x）；reduced-motion 时停在第一帧。**CTA 区不用整张 `humanoid.png`**（background-image 不受 lazy 控制）；hero 的 `LiveRoom` 按 2026-11-08 决定允许复用整张精灵表（与房间页共用同一资源，见 §7.3）。
- 主按钮 hover 加 4 个像素星点闪一下（一次性 200ms，非循环）；点击跳 `/register`。
- 保留现有 footer。

### 7.3 素材与许可

- 不新增外部字体、不引 CDN；小鲸 spritesheet、房间场景图、16×16 组件图全部复用 `public/` 现有本地资产。
- **无视频替代方案（2026-11-08）**：首页原来的三处「媒体证据」——介绍视频 `videos/intro.mp4`（≈631KB）+ poster（≈65KB）、首屏 `images/hero-room.png`（≈89KB）、社区精选三张截图（≈106KB）——改成纯 CSS/DOM 实时演示：`LiveRoom` 用 `scene/home/static-{day,dusk,night,rain}.png`（各 ≈13KB）交叉淡入，`LivePet` 用 `pet/humanoid.png` 精灵表逐帧，`DemoReel` 四块屏、`ShootCard` 与 CTA 小鲸全部由 DOM + CSS 绘制。没有视频解码、没有自动播放，浏览器不再下载 `intro.mp4`/poster。
- **体积收益**：仓库与构建产物减少 ≈891KB 二进制（631KB 视频 + 65KB poster + 89KB 首屏图 + 106KB 三张精选截图）；首页画面改为复用房间页同源图（4 张 ≈52KB），且演示随素材更新，不会再出现「截图过期」。
- **首屏精灵表口径（2026-11-08 决定）**：hero 的 `LiveRoom` 直接用整张 `pet/humanoid.png`（≈608KB）——理由是与房间页共用同一资源、浏览器缓存可复用，整体比旧版更轻：改版前首页要下载视频 631KB + poster 65KB + `hero-room.png` 89KB + 精选截图 106KB ≈ 891KB，现在首屏只要精灵表 + 4 张场景图 ≈ 660KB。逐帧动画、雨天与灯光效果本身零下载。
- 许可：Uiverse 参考的 CSS 片段（若采用）在 `docs/third-party-notices.md` 标注原元素链接与作者；LeiBox 只记录"交互模式参考"，不复制代码/素材。

## 8. 实现架构与文件清单

### 8.1 新增

```
frontend/src/motion/{index,reduced,reveal,flip,settle}.ts
frontend/src/styles/motion.css
frontend/src/components/ui/AppSkeleton.vue
frontend/src/components/ui/PixelMatrixLoader.vue
frontend/src/components/landing/LandingNav.vue
frontend/src/components/landing/LandingHero.vue
frontend/src/components/landing/LandingIntro.vue
frontend/src/components/landing/LandingFeatures.vue
frontend/src/components/landing/LandingShowcase.vue
frontend/src/components/landing/LandingLoop.vue
frontend/src/components/landing/LandingCta.vue
frontend/src/components/pixel/SpriteSheetPlayer.vue   # humanoid 精灵片播放（纯展示）
frontend/public/images/showcase/{window-room,night-lamp,moonlight}.png
frontend/public/images/pet/humanoid-wave.png        # 挥手 3 帧裁切，<8KB
frontend/scripts/assets/build_landing_assets.py    # 裁切/压缩（Pillow，可复跑；showcase 产物 2026-11-08 起不再使用，humanoid-wave 仍由此脚本生成）
frontend/tests/capture-landing-shots.mjs           # Playwright 抓 showcase 元素截图（2026-11-08 已删除，showcase 改为实时卡）
frontend/tests/motion-check.mjs
frontend/tests/helpers/motion.mjs                  # settlePage 等测试辅助
docs/third-party-notices.md（若采用 Uiverse 片段）
```

### 8.2 修改

```
frontend/src/styles/tokens.css        # motion tokens
frontend/src/styles/index.css         # 引入 motion.css
frontend/src/styles/base.css          # reduced-motion 细化（保留总开关）
frontend/src/main.ts                  # 注册 v-reveal
frontend/src/App.vue                  # 路由进入动画 + settle
frontend/src/layouts/AppLayout.vue    # 导航指示器
frontend/src/components/ui/AppDialog.vue
frontend/src/components/ui/AppDrawer.vue
frontend/src/components/ui/AppButton.vue
frontend/src/components/ui/AppToast.vue
frontend/src/components/media/IntroVideo.vue   # CRT 外观（保留语义与 controls）
frontend/src/pages/LandingPage.vue             # 重组为 components/landing
frontend/src/pages/{Explore,Post,Pet,Profile,Room}Page.vue  # 骨架屏 + 轻量 reveal
frontend/package.json                 # 新增 test:motion
frontend/tests/visual-check.mjs       # settlePage：滚完整页再截图
frontend/tests/prod-check.mjs         # 滚动后校验 img 加载（保持断言意图，不降低标准）
frontend/README.md / 根 README.md     # 动效说明、降级与验收命令
```

### 8.3 并行写作用域（供团队任务拆分）

| 工作流 | 写作用域 | 依赖 |
|---|---|---|
| F 动效地基 | `frontend/src/styles/`、`frontend/src/motion/`、`main.ts`、`App.vue`、`layouts/AppLayout.vue`、`components/ui/` | 无（先做 token 与 motion 库） |
| P 页面加载与 reveal 接入 | `frontend/src/pages/{Explore,Post,Pet,Profile,Room}Page.vue` | 依赖 F 的 token/指令 |
| L 首页升级 | `frontend/src/pages/LandingPage.vue`、`components/landing/`、`components/media/IntroVideo.vue`、`components/pixel/SpriteSheetPlayer.vue`、`public/images/showcase/`、`scripts/assets/` | 依赖 F 的 token 命名（契约固定，可并行） |
| V 验证 | `frontend/tests/`、`frontend/package.json`、`screenshots/motion/` | 依赖 F/P/L 完成 |
| 文档 | `docs/`、README | Lead 负责 |

## 9. 性能预算与降级

- 零新运行时依赖；Landing 新增 JS ≤ +12KB gzip、CSS ≤ +10KB gzip。
- 2026-11-08 起首屏不再请求视频、poster 与 `hero-room.png`：实时房间改用 `public/scene/home/static-*.png`（4 张 ≈52KB，与房间页同源）与宠物精灵表；showcase 实时卡复用同一批场景/精灵图（缓存命中），不再有独立截图请求。
- 持续动画只允许：灯串 twinkle、窗光呼吸、浮尘、loop 进度（进入视口才启动）、loader、挥手精灵；页面隐藏时（`visibilitychange`）暂停 rAF 类动画；loop 监听在离屏时移除。
- 降级顺序：`prefers-reduced-motion` → 全部静态 + 内容直显；`<640px` → showcase 直接切换、hero 视差关闭、错峰减半；低端设备/`?quality=low` 与首页无耦合（首页不读场景质量参数）。
- `prefers-reduced-motion` 判定统一走 `motion/reduced.ts`，不散落 `matchMedia`。

## 10. 可访问性

- reveal 不影响屏幕阅读器：元素始终在 DOM，只是视觉位移；`.motion-reveal` 在 reduced-motion 下强制可见。
- 首页锚点导航：`<a href="#...">` + `aria-current`；锚点滚动在 reduced-motion 下瞬时跳转。
- Showcase 三视图：按钮组 `aria-pressed`（或 `role="tablist"`，构建者定，但必须键盘可切换、焦点不丢）；三视图内容对 AT 只读一份（DOM 复用，不复制）。
- 实时演示卷不自动播放有声内容；页签与时段切换按钮均可 Tab 聚焦、Enter/Space 操作，`aria-pressed` 反映当前项，切换不丢焦点。
- 对比度沿用现有 token；新装饰层全部 `aria-hidden`。
- 闪烁 ≤1Hz（扫描线为静态低透明度，不闪）。

## 11. 验收标准

功能与视觉：

1. 首页在 1440/1024/390 三档可完整浏览，无横向溢出；首屏 700ms 内完成编排；滚动到各 section 有入场；锚点导航与进度条工作正常。
2. 社区精选三视图可切换，切换时三个条目身份不丢（DOM 复用），reduced-motion 下直接切换；键盘可操作。
3. 小鲸挥手精灵在 CTA 区可见且循环自然；reduced-motion 下静止。
4. 应用内页面切换有 180ms 像素进入动画；顶栏/移动端指示器随路由滑动；对话框/抽屉关闭有退场动画且正常卸载、焦点归还。
5. 五个应用页加载时出现骨架屏，加载完成后无布局跳动。
6. 小鲸思考中显示点阵加载器（ChatDrawer）。
7. `prefers-reduced-motion: reduce`：无持续动画，页面内容不依赖动画即可见。

自动化与门禁：

8. `npm --prefix frontend run check` 通过；`npm --prefix frontend run test:unit -- --run` 通过；`npm --prefix frontend run build` 通过。
9. 新增 `npm --prefix frontend run test:motion` 通过（详见 §12）。
10. 现有 `test:visual`（更新为等待 settle）在 1440/390 截图无 console error、无失败请求、无横向溢出。
11. 现有验收脚本不被破坏：`test:e2e`、`test:life`、`test:world`、`test:room:sync` 等不因首页结构变化失败（如引用 `#features/#demo/#loop` 均保留；`#video` 于 2026-11-08 改名为 `#demo`，旧引用需同步）。
12. 包体：Landing chunk 与总首屏在 §9 预算内（构建产物记录在验收报告）。
13. 截图归档：`frontend/screenshots/motion/`（首页三档、三视图、对话框退场、骨架屏、reduced-motion 对照），供用户视觉确认。

## 12. 测试计划

- **test:motion（新增，`tests/motion-check.mjs`）**：默认 `PIXROOM_BASE=http://localhost:5173`（可用 5176）。用 Playwright Chromium：
  1. 首页：等 `html[data-motion-settled]`；断言 section ≥6、hero 标题可见、无 console error/失败请求；截图。
  2. 滚动：依次滚动到 features/showcase/loop/cta，断言 `.is-revealed` 出现；截图。
  3. showcase：点击 3 个视图按钮，断言 `aria-pressed` 切换、3 个条目仍存在（同一 DOM 节点身份可由 `data-showcase-id` 判断），各截 1 张。
  4. 应用：登录 demo；访问 /room→/explore，断言 `.page-view` 存在且动画 400ms 内结束；截图。
  5. 弹层退场：打开相机对话框→关闭，断言关闭后 40–120ms 内元素仍在 DOM 且处于 closed 动画，≤400ms 后卸载。
  6. reduced-motion：新 context `reducedMotion:'reduce'`，断言 `document.getAnimations()` 无 running（或时长≈0）、reveal 元素 opacity=1；截图。
  7. 390px：首页与 /room、/explore 断言 `scrollWidth <= 391`；showcase 切换可用。
- **visual-check**：把 `waitForTimeout(900)` 换成"等 settle 或 2s 超时"后截图；其余断言不变。
- **单元测试**：为 `motion/reveal.ts`（立即显示分支）、`motion/flip.ts`（reduced-motion 直接切换）补最小 Vitest；CSS 动画不做单测。
- **构建检查**：记录 `dist/assets/*.js|css` gzip 大小对比（脚本或验收报告手工记录）。

## 13. 风险与回滚

| 风险 | 缓解 |
|---|---|
| Reka 退场动画与焦点陷阱冲突 | 用官方 `Presence`+`data-state`；实现后跑对话框相关测试；不行则用 `@starting-style` 方案，禁止砍掉退场 |
| 路由进入动画导致 Pixi 画布闪烁 | 只做 180ms opacity+6px；页面组件本身不重挂载 child canvas（key 变化即重挂载，若闪则对含 canvas 的路由禁用位移只淡入）|
| Playwright 截图抖动 | settle 标记 + 现有脚本等待适配；动画 ≤480ms |
| showcase FLIP 在快速连点下错位 | 切换期间锁按钮（≤350ms）；每次切换前重新测 rect；reduced-motion 直切 |
| 390px 下 morph/hover 抖动 | <640px 直接切换、关闭 hover 位移；只保留 reveal |
| 首页新图片拖慢 | 懒加载 + Pillow 压缩 ≤60KB/张；不做首屏图 |
| 全站总开关导致新动画失效/内容不可见 | reveal 的 reduced-motion 强制可见；路由动画 only enter（无 both 依赖） |

回滚：所有改动按工作流独立提交；首页保留旧版截图比对，如视觉验收不通过可单独 revert `LandingPage` 相关提交；动效 token/原语为增量，不影响现有布局。

## 14. 留给构建者的决定

- 具体 easing/时长在 token 范围内微调（以视觉验收截图为准）。
- showcase 三个房间的选取与文案（用真实种子/示例房间名）。
- 键盘交互选 `aria-pressed` 按钮组还是 `tablist`（二选一，须可键盘操作）。
- Reka 退场实现选 `Presence` 或 `@starting-style`（验证后定）。
- 骨架屏覆盖的细粒度（页面内哪些块出骨架由构建者按实际请求结构定，但五个页面必须有）。
- 首页锚点滚动的平滑实现（CSS scroll-behavior vs rAF）。
- 是否给 `PixelMatrixLoader` 接入除 ChatDrawer 外的生成/上传状态。

## 附录 A · 参考组件映射与许可

| 参考（库） | 模式 | PixRoom 落点 | 改造要点 | 成本 | 许可 |
|---|---|---|---|---|---|
| LeiBox collection-layout-morph | 列表/卡片/叠放连续形变，元素身份保留 | 首页「社区精选」三视图 | FLIP + 像素卡片、硬边、steps(5)；不复制代码 | M | 仅模式参考，代码自写 |
| LeiBox ai-generating / dot-matrix | 双焦点点阵呼吸加载 | 小鲸思考中、生成等待 | 12×12 CSS 点阵、两焦点、2.4s steps | S | 仅模式参考 |
| LeiBox tactile-push-button | 悬停下沉/按压内缩 | AppButton 按压 | 已有基线，统一 token、加深 1px | S | 仅模式参考 |
| LeiBox fluid-tooltip / glass-tab-menu | 胶囊/标签栏滑动选中 | 顶栏/移动端导航指示器 | 滑块 + 像素方块，不玻璃化 | S | 仅模式参考 |
| LeiBox sailing-toc | 滚动进度/目录跟随 | 首页创作循环进度线、导航进度条 | 滚动进度 + 像素节点，离屏停止 | M | 仅模式参考 |
| LeiBox stacked-metadata | 标签叠放 hover 展开 | （P2，未纳入本期） | — | — | 仅模式参考 |
| Uiverse pixel buttons / loaders / scanline | 像素按钮、8-bit loader、CRT 扫描线 | AppButton、loader、视频框、hero 扫描线 | 用 tokens 重写，标注来源 | S | MIT，改写后署名 |

调研结论见历史调研文档（已清理，并行调研产出，作为素材附录；若晚于本设计落地，实现以其候选为参考补充）。

## 附录 B · 动效规格速查

| 场景 | 时长 | 缓动 | 位移/变化 |
|---|---|---|---|
| hover / focus | 90–120ms | step-2/4 | translate ≤2px、颜色 |
| 按压 | 90ms | step-2 | translate 2px + 去阴影 |
| 路由进入 | 180ms | step-4 | opacity + 6px |
| 弹层进场 | 140–150ms | step-3/4 | opacity + scale/translate |
| 弹层退场 | 120–140ms | step-3/4 | 反向 |
| 导航指示器 | 160–180ms | step-4 | transform/width |
| 滚动 reveal | 420–480ms | step-6 + opacity ease | 12px |
| 卡片 stagger | 60–80ms 间隔 | — | 一次性 |
| showcase morph | 320ms | step-5 | 位置/尺寸 FLIP |
| 计数 | 600ms | step-12 | 数字跳变 |
| 持续氛围 | 1.2–8s | steps(2/12/20) | 透明度/小位移 |

## 附录 C · 分阶段交付

1. **Phase 0**：tokens + motion 库 + `v-reveal` + `AppSkeleton`/`PixelMatrixLoader` + 路由进入动画 + settle 标记。
2. **Phase 1**：导航指示器 + 对话框/抽屉退场 + 按钮/Toast/Spinner 打磨。
3. **Phase 2**：五个页面骨架屏 + 轻量 reveal 接入。
4. **Phase 3**：首页素材抓取压缩 + `components/landing/*` + 首页重组。
5. **Phase 4**：test:motion + visual-check 适配 + 截图验收 + README/文档 + 包体记录。

## 15. 审阅修订（builder check 处理结果，2026-11-06）

builder check 提出 8 条问题；除第 5 条外均由 Lead 拍板（标「实现决定」），并已回写本稿相关段落。

| # | 问题 | 处理 |
|---|---|---|
| 1 | 社区精选 3 条内容从哪来 | **实现决定**：不改后端/种子。用现有 3 条真实公开内容：官方房间「窗边的小屋」（post 1 / room 2）、官方组件「暖光夜灯」（post 2 / component 4）、官方瞬间「今晚的月光」（post 3 / media 3）；截图用 demo 账号在 dev 5173 抓取并压缩，文案标注「社区精选 · 示例内容」。开发库 demo 房间被测试改过，截图只作示例，不承诺 V3 种子态；如需种子态可用隔离库重跑抓图。抓图/压缩脚本提交、可复跑，产物图片提交。 |
| 2 | 既有脚本允许改到什么程度 | **实现决定**：允许更新 `prod-check.mjs` 与 `visual-check.mjs`，但不降低断言意图。新增 `tests/helpers/motion.mjs` 的 `settlePage()`：滚完整页触发 reveal、等待图片与 settle、回顶再截图。prod-check 改为滚动后校验全部 `<img>`（或首屏严格 + 其余校验 `loading` 到位），保持「首页有图/视频/文案」的原断言。 |
| 3 | 验收环境与交付证据 | **实现决定**：开发期用 dev 5173/8080（当前后端已在跑）+ demo 账号；最终跑 `test:motion`、`test:visual`、`vite build`，隔离环境可用时补 `test:e2e`。证据截图裁剪后复制到 `docs/assets/web-motion/`（8–12 张、总计 ≤1.5MB），另写 1 页验收记录；不重建 M4–M6 量级的全量报告，除非用户要求。骨架屏/点阵 loader 用 Playwright `page.route` 延迟接口后截图，纳入 motion-check；失败则人工证据。 |
| 4 | 挥手精灵 608KB 问题 | **实现决定**：新增 `public/images/pet/humanoid-wave.png`（按 `humanoid.json` 的 wave clip = down 行 frames 24–26 裁切，192×96，<8KB）+ `frontend/scripts/assets/build_landing_assets.py`；CTA 区不直接引用 608KB 原图。**2026-11-08 修订**：首页 hero 的 `LiveRoom` 允许直接引用整张 `humanoid.png` 精灵表——与房间页共用同一资源，首屏总量 ≈660KB 仍低于改版前 ≈891KB；CTA 区继续用裁切图。 |
| 5 | 用户看图时点 | **已确认（2026-11-06 用户批准）**：Phase 1（动效地基 + UI 原语）完成后先给一次截图确认（1440 + 390 关键页），再继续 Phase 2/3；首页完成后终验。 |
| 6 | 预算超标怎么取舍 | **实现决定**：+12KB JS / +10KB CSS 为目标而非硬门禁，超标时按顺序裁剪：指针视差 → 便签打字机 → 浮尘 → CRT 通电 → 计数滚动；**不裁剪** reveal / 骨架屏 / 点阵 loader / 导航指示器 / 首页三视图 morph。 |
| 7 | Hero 持续动画数量矛盾 | **已修正**：§5.1 改为「独立持续动画 ≤2 组」，hero 氛围组（灯串 + 窗光 + 浮尘）按 1 组计且仅可见时运行，REC 红点改为静态。 |
| 8 | 首页过期数据文案 | **实现决定**：按代码核实修正——房间网格 `24×16`（V17 迁移已升级全部房间）、相机相框 `3`（CameraDialog frames：night/lamp/sticker）、官方组件 `24` 不变；LandingPage 三处文案同步改；README 同类过期描述在文档收尾时一并修。 |

**补充实现约定**

- showcase 三视图切换期间锁按钮 350ms，快速连点忽略；每次切换前重新测 rect。
- `settlePage()` 同时供 motion-check 与既有截图脚本使用，避免 reveal 的 `opacity:0` 区被拍进截图。
- 测试辅助 `tests/helpers/motion.mjs` 归入 V 工作流写作用域（`frontend/tests/`），与 P/L 不冲突。
- Uiverse 借用片段统一登记到 `docs/third-party-notices.md`（元素链接 + 作者 + MIT）；LeiBox 只在设计稿/注释写「交互模式参考」。

## 16. 实现与验收（2026-11-06 / 07 / 08）

### 16.1 交付范围

- **首页**：hero 分步编排、房间窗氛围层、CRT 视频框、能力卡、社区精选三视图（列表 / 卡片 / 叠放连续形变）、创作循环进度线、挥手小鲸 CTA。
- **全站动效地基**：motion tokens、`v-reveal` 滚动入场、180ms 路由进入、顶栏/移动端滑动指示器、对话框/抽屉退场、骨架屏、12×12 点阵加载、按钮像素按压；`prefers-reduced-motion` 全静态降级。
- **P1/S 增补**：探索/个人页视图 morph、顶栏流体滑块、Uiverse（MIT）XP 立体按钮、复古 CRT 404、像素 tooltip、标签叠放 `AppTagStack`、像素场景加载器 `PixelSceneLoader`。

### 16.2 验收结果

| 项 | 结果 |
|---|---|
| 动效 | `npm --prefix frontend run test:motion` → 63/63 |
| P1/S | `npm --prefix frontend run test:p1` → 192/192（P1 127 + S 65） |
| 视觉/生产 | `test:visual` 已知噪音外通过；vite preview 的 `prod-check` ALL PASS |
| 构建与测试（2026-11-08 复测） | `vue-tsc --build` 0 error；`build-only` 通过（1.1s）；Vitest 38 files / 265 tests 全通过；`verify_artifacts.py` PASS（JAR 51.2 MiB） |
| 体积（2026-11-08 复测） | LandingPage chunk 35.1KB / gzip 12.1KB（含 `LiveRoom`、`DemoReel` 与四块演示屏）；主 chunk 100.4KB / gzip 36.7KB；`dist/assets` ≈1.51MB / gzip ≈489KB；零新增运行时依赖 |
| 截图 | `docs/assets/web-motion/` 29 张 |

### 16.3 归档

- 实施计划：已清理
- 验收记录：已清理
- 组件调研与许可结论：已清理
- 原始设计稿（本文 §1–§15）：已清理

### 16.4 无视频改版（2026-11-08）

为压缩提交体积，首页与登录/注册页从「介绍视频 + 静态截图」改成「无视频 · 实时演示」，画面全部由 DOM/CSS + 现有本地素材实时渲染：

- **首页**：hero 静态 `hero-room.png` → `LiveRoom`（四时段实时房间，可点击切换、便签随时段换文案）；`LandingIntro` 的 `IntroVideo` → `DemoReel`（CRT 外框 + 房间/对话/工坊/社区四屏自动轮播），锚点 `#video` → `#demo`、导航文案「介绍视频」→「实时演示」；社区精选三张截图 → 三张实时卡（`LiveRoom` / `DemoStudio` / `ShootCard`），三视图与 `data-showcase-id` 钩子不变。
- **登录/注册页**：`AuthLayout` 左侧静态大图 → `LiveRoom`（花园场景）；登录页另有 `PetGreeting` 小鲸精灵 + 轮播打字问候。
- **新增件**：`components/landing/live/{LiveRoom,LivePet,LiveBubble,DemoReel,ShootCard,PetGreeting}.vue`、`live/screens/Demo{Room,Chat,Studio,Community}.vue`、`live/liveData.ts`。
- **删除**：`components/media/IntroVideo.vue`、`public/videos/intro.mp4`、`public/videos/intro-poster.png`、`public/images/hero-room.png`、`public/images/showcase/{window-room,night-lamp,moonlight}.png`，合计 891,938B（≈891KB）。
- **动效约束**：沿用 §5 / §16.1——只动 `transform`/`opacity`、逐帧用 `steps()`、reduced-motion 全静态、动画只在可见时运行（`IntersectionObserver` + `document.hidden`）。
- **验收脚本**：`motion-check.mjs` 锚点 `#video`→`#demo` 并清掉 `intro.mp4` 噪音注释；`prod-check.mjs` 的「有视频」断言改为「`.demo-reel` / `.live-room` 存在且首页无 `<video>`」；删除 `video-check.mjs`（全仓已无 `test:video` 或文档引用）与仅用于抓 showcase 截图的 `capture-landing-shots.mjs`。构建校验 `scripts/verify_artifacts.py` 同步改为要求 `static/workshop` 与 `static/scene/home` 素材、并拒绝 JAR 内出现遗留 `videos/`（不再校验 `intro.mp4`/poster）。

**验收（2026-11-08，dev 5173 / 生产 8080）**

- 静态检查与构建：`npx vue-tsc --build` 0 error；`npm run build-only` 通过（1.1s）；`npx vitest --run` 38 files / 265 tests 全通过。
- 动效：`PIXROOM_BASE=http://127.0.0.1:8080 node tests/motion-check.mjs` → 63 项 PASS、0 FAIL、7 条已知噪音（auth/me 401、切页时 audio/ogg 与 life-stream 的 ERR_ABORTED）；覆盖 reduced-motion 下 12 个 reveal 元素 opacity=1 且无 running 动画、390 首页/room/explore 无横向溢出、showcase 三视图节点身份不变、骨架屏 6 卡。
- 构建校验：`python scripts/verify_artifacts.py` PASS（JAR 51.2 MiB，含 workshop/scene 素材，无遗留 `videos/`）。
- 生产冒烟（新 JAR 重启，8080）：游客首页 `<video>`=0，锚点 features/demo/showcase/loop/cta 全部存在，`.live-room` ×2，DemoReel 4 页签可切换（点「社区」后 `aria-hidden` 面板正确切换），hero 4 个时段按钮可用（点「雨天」→ `.live-room.is-rain` 生效，气泡与右下便签文案同步变化），`[data-showcase-id]` ×3；/login 有 `.pet-greeting` 与左侧实时房间、页面无「演示账号」；demo 登录后 /room 正常、无 console error。
- 体积：LandingPage chunk 35.1KB / gzip 12.1KB（已含 LiveRoom、DemoReel 与四块演示屏）；主 chunk 100.4KB / gzip 36.7KB；`dist/assets` ≈1.51MB / gzip ≈489KB（不含从 public 复制的静态资源）。`public/` 静态资源 ≈11MB——音频 ≈7.6MB（hot-springs-town 4.19MB、chill-lofi 2.25MB、heavenly-loop 1.17MB）、字体 0.92MB、scene 0.9MB、pet 0.79MB，均为项目原有素材、本轮未动，是当前最大体积项。
