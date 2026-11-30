# 21 · 场景引擎实施记录（M0–M6）

日期：2026-11-05（M0），M1–M6 于 2026-11-06 完成  
状态：**M0–M6 全部完成并关闭**；本机自动化验收通过，用户视觉确认记录在历史验收文档中（已清理）；仓库版本标识 `m4-m6-review-20261106`  
设计：场景引擎重构设计 v0.4  
计划：场景内核 M0 计划（M1–M6 计划与验收见下方总览）

## 0. M0–M6 总览（已完成）

| 里程碑 | 内容 | 结果 | 归档证据 |
|---|---|---|---|
| M0 | PixiJS 8 内核、feature flag、相机/拖拽/缓存 | 完成 | M0 计划、正文 §1–§4 |
| M1a | HOME 24×16 迁移 + Pixi 默认渲染 | 完成 | M1a 计划、网格迁移设计 |
| M1b | 小屋 A+C 视觉素材与图层契约 | 完成（用户选 A+C） | 视觉方向、素材契约 |
| M2 | 花园 / 海边 24×16 + 环境系统 v2 | 完成（用户确认视觉） | 户外方向、图层契约、M2 计划 |
| M3 | 部件动画 / 交互点 / Studio 部件 / 多部件家具 | 完成（用户视觉确认） | M3 手册、验收清单、验收复核 |
| M4 | 双形态宠物（人形方向 A + 鲸形）、64×96 图集、人设 | 完成（人形采用 A 方向） | 人形方向稿、M4 计划、M4 验收 |
| M5 | 工坊模板、私有复制、色槽上色 | 完成 | M5 计划 |
| M6 | 打磨收口、a11y、移动端、性能与测试基建 | 完成 | M6 计划、M4–M6 验收报告、独立复审 |
| 天气/时段 | 服务端保存覆盖 + 人形正面待机 | 完成 | 方案 A 计划、补充验收 |

> 正文保留 M0 起的逐里程碑实施细节与验收数据；M1–M6 的计划、验收链与视觉方向稿已清理，需要时从 git 历史提交 `b67c7c7` 恢复，本表是入口。  
> 用户确认「人形使用 C 版」指 M4-2 的 64×96 帧图集规格；视觉方向稿选定的是 A · 经典女仆（见归档方向稿与 `frontend/public/pet/humanoid-portrait.png`）。

## 1. M0 交付

M0 只做“场景内核 + Pixi 渲染接入”，不改变现有小屋视觉、不改后端、不做 24×16 迁移、不做新素材。

| 能力 | 落点 |
|---|---|
| PixiJS 8.22 依赖 | `frontend/package.json` |
| Feature flag（默认 legacy） | `frontend/src/scene/pixiFlag.ts`、`RoomPage.vue` |
| 场景快照模型（HOME） | `frontend/src/scene/core/types.ts`、`scene/manifests/home.ts` |
| 相机数学（整数缩放/clamp/锚点） | `frontend/src/scene/core/camera.ts` |
| 拖拽/格子/百分比几何 | `frontend/src/scene/core/roomDrag.ts` |
| 纹理签名与 LRU 缓存 | `frontend/src/scene/core/assetCache.ts` |
| Pixi 渲染器（墙地/家具/宠物/昼夜 tint/extract 截图） | `frontend/src/scene/renderer-pixi/` |
| Vue 舞台封装与 DOM 热点层 | `frontend/src/scene/SceneSurface.vue`、`scene/integrations/RoomStagePixi.vue` |
| 冒烟与回归 | `frontend/tests/scene-smoke.mjs`、`test:scene` 脚本 |

### 1.1 开关

- 默认：legacy DOM 渲染（行为不变）。
- 预览 Pixi：URL 加 `?renderer=pixi`（如 `http://localhost:5173/room?renderer=pixi`）。
- 构建级默认：设置环境变量 `VITE_SCENE_RENDERER=pixi`。
- `?renderer=legacy` 可强制回退。

### 1.2 提交

```
724ec83 feat(scene): 引入 pixi.js 与场景渲染 feature flag
7ff7a67 feat(scene): 场景快照类型与 HOME manifest
5cc7876 feat(scene): 相机缩放与坐标换算
e46b5c1 feat(scene): 拖拽位移与格子映射
50b0192 feat(scene): 纹理签名与 LRU 缓存
de3daaa feat(scene): Pixi 渲染器、像素纹理与昼夜 tint
1bab44e fix(scene): pixi 渲染支持旋转组件像素内容
f0f7cca feat(scene): SceneSurface 与小屋 pixi 渲染接入
a2ff8f6 test(scene): pixi 场景冒烟与 extract 截图校验
e45a641 fix(scene): 舞台宽高比跟随房间网格
```

## 2. 验证结果（2026-11-05 19:2x，真实后端 + 真实数据库）

| 检查 | 结果 |
|---|---|
| `npm --prefix frontend run check`（vue-tsc） | 0 error |
| `npm --prefix frontend run test:unit -- --run` | 17 files / 83 tests passed（新增 scene 5 文件 / 17 tests） |
| `npm --prefix frontend run build` | 成功（Pixi 进入 RoomPage chunk，gzip 约 116KB / 372KB raw） |
| `node frontend/tests/scene-smoke.mjs` | 6 项 PASS（canvas、点地移动、extract PNG、legacy 回退、无 pageerror、demo 登录） |
| `node frontend/tests/world-ui-check.mjs`（legacy 回归） | 10 项 PASS |
| 旋转家具 | `rotatePixel` 后建纹理，缓存 key 含旋转后数据，4 方向不复用错误纹理 |
| 性能（附加） | Pixi 模式 1440×1000 下 rAF 采样：平均 16.67ms / p95 16.8ms / **60fps**；canvas 320×224 虚拟分辨率放大到 840×588 |
| 移动端（附加） | 390×844 视口 pixi 模式 `scrollWidth-clientWidth = 0`，无横向溢出、无 pageerror |
| extract 截图（附加） | `renderer.extract` 输出 320×224 PNG（约 5KB），内容为纯 canvas 场景（不含 DOM 名称/气泡，M1 相机接管时需统一） |

截图（本地 gitignore，未入库）：`frontend/screenshots/m0-pixi-room.png`、`frontend/screenshots/m0-legacy-room.png`。

### 2.1 M0.1 流畅度修复（2026-11-05）

用户反馈 Pixi 预览“没有原来流畅”后定位到的具体原因与修复：

- **原因 1**：宠物姿态每 150ms 更新一次快照，`SceneSurface` 的 deep watch 触发 `apply()` 全量重建所有精灵；legacy 用 200ms CSS 过渡，因此 Pixi 版宠物/家具移动是“跳帧”的。
- **原因 2**：昼夜 tint 直接切换，没有 legacy 的 600ms 过渡。
- **修复**：`PixiSceneRenderer` 增加布局签名 `layoutKey`（code/样式/网格/placements/像素签名），布局不变时只更新目标；宠物位置与 tint 用指数插值（`core/interpolate.ts`，宠物 tau=80ms、tint tau=180ms），在单个 ticker 中收敛；首次出现直接落位，不飞入；tint 淡出/淡入。
- **验证**：前端单测 18 文件 / 89 项通过（新增 interpolate 6 项）；`check` 0 error；`build` 通过；`scene-smoke` 7 项 PASS（新增“宠物移动期间 `layoutRebuilds` 不变”断言，证明不再重建布局）；legacy `world-ui-check` 10 项 PASS。
- 调试钩子：DEV 下 `window.__pixroomSceneStats()` 返回 `{ layoutRebuilds }`，供 e2e 观察重建次数。
- 补充 M0.2：Pixi 墙/地板从纯色块升级为与 legacy 一致的 CSS 底纹（dots/stripes/leaves/stars、planks/tiles/carpet/grass + 踢脚线），避免预览观感“不如原版”；正式场景仍由 M1（A+C）重绘替换。
- 边界：这是过渡视觉，不是最终素材。

## 3. 已知边界（M0 刻意不做）

- 视觉是**功能对等**：墙/地板为纯色块 + 昼夜单色 tint，没有 CSS 渐变/纹理，不是 M1 的新小屋视觉。
- 相机只有数学与初始 fit，**没有平移/缩放手势**；24×16 网格迁移未开始（`SceneSnapshot.grid` 已按 room 尺寸动态生成，舞台宽高比已跟随网格）。
- 只有 HOME（小屋）走 Pixi；花园/海边、私人世界、相机对话框仍用 legacy 渲染。
- `html-to-image` 相机截图未切换；Pixi `extract` 只通过 dev hook 冒烟验证，正式接入在 M1。
- 宠物仍用现有 4 帧鲸鱼 PNG；双形态、人形、点击反应均未开始。
- 点地/拖拽/选中沿用 DOM 热点层，不在 Pixi 命中层；后续里程碑再迁。

## 4. 运行方式

```bash
# 后端（MySQL 需先运行；已有 jar）
cd backend && java -jar target/pixroom.jar

# 前端
cd frontend && npm run dev

# 预览 Pixi 小屋
# 浏览器打开 http://localhost:5173/room?renderer=pixi
```

冒烟：`node frontend/tests/scene-smoke.mjs`（需 8080/5173 在跑）。

## 5. M1 前置（下一步）

1. 用户确认 M0 效果（本记录 + 截图）。
2. 出 2–3 个新小屋视觉方向稿（程序化像素草图），用户选定：新小屋视觉方向。
3. 24×16 网格迁移设计：HOME 24×16 网格迁移设计（V17、家具下移 2 行、入口/portal、legacy 比例）。
4. M1a（不依赖视觉方向）实施计划：24×16 迁移与 Pixi 默认接入。
5. 程序化素材管线：`frontend/scripts/assets/` 生成脚本、`frontend/public/scene/` 产物、1px=1vpx 规范。
6. 相机平移/缩放接入；抽屉式 UI 覆盖在舞台上方；extract 截图接入相机对话框（并决定气泡/名字是否进 Pixi）。

## 6. M1a 实施记录（2026-11-05）

M1a = HOME 24×16 迁移 + 前端常量/legacy 比例；默认渲染器切换移到 M1b，当前仍默认 legacy，pixi 用 `?renderer=pixi` 预览。

### 6.1 提交

```
fdffd8b feat(world): HOME 房间升级 24×16（V17 迁移）
02c8929 feat(world): HOME 入口与 portal 跟随 24×16 房间尺寸
5b8658d feat(scene): HOME 24×16 常量与 legacy 舞台动态比例
45b92cc test(scene): 冒烟按实际房间网格取样并修正相机取景文案
5d931ec docs: 确认窗外远景与重绘家具方案，M1a 执行范围调整
```

### 6.2 迁移应用（开发库）

- 迁移前全库备份：Windows TEMP `pixroom-backup-20261105-194025.sql`（约 172KB）。
- 停旧后端 → `mvn package -DskipTests` → 重启；Flyway 日志：`Migrating schema pixroom to version "17 - room grid 24x16"`，`Successfully applied 1 migration`。
- 结果：`GET /api/room`（demo）→ 24×16、version 30；11 个 placements 全部 y+2（如 (13,5)→(13,7)、(3,8)→(3,10)）。
- `POST /api/world/reconcile`（demo）→ actor HOME 从旧 (3,8) 落到可走格 (10,10)；二次 GET 坐标稳定。

### 6.3 验证

| 检查 | 结果 |
|---|---|
| `mvn -f backend/pom.xml test` | **136 tests, 0 failures**（新增 AuthServiceTest / HomeLayoutProvider 6 / RoomValidator 边界 / WorldService actor snap） |
| `npm --prefix frontend run check / test:unit -- --run / build` | 0 error / 18 files 89 tests / 成功 |
| `node frontend/tests/scene-smoke.mjs`（24×16） | **7 项 PASS**（含宠物移动不重建布局；grid 从舞台 data-grid-* 动态读取） |
| `node frontend/tests/world-ui-check.mjs` | **10 项 PASS** |
| 舞台比例实测 | pixi 与 legacy 均 844×563，ratio 1.5（24/16）；相机取景文案改为「房间取景」 |

截图（gitignore）：`frontend/screenshots/m1a-pixi-24x16.png`、`frontend/screenshots/m1a-legacy-24x16.png`。

### 6.4 已知边界

- 默认渲染器仍是 legacy；pixi 默认切换与 UI 抽屉/新视觉一起在 M1b 做。
- 房间视觉仍是 M0 过渡版（纯色 + 底纹 + 单色 tint）；A+C 新视觉在 M1b。
- 事件流 SSE 断连日志（浏览器刷新时）是既有噪音，不影响接口；后端启动正常。
- `room-world-sync-check` 本次未跑（会创建临时账号），M1b 验收时统一跑。

## 7. M1b 实施记录（A+C 场景接入 + 重绘种子家具）

### 7.1 提交

```
3f52810 feat(scene): A+C 小屋场景素材、重绘种子家具与渲染契约
681fbf2 docs(scene): M1b 素材渲染契约
b150b6b feat(world): V18 重绘种子家具入库
1efb905 feat(scene): A+C 分层小屋背景与灯光接入（M1b）
<natural-size-fix> fix(scene): Pixi 组件按 1:1 原始像素绘制
```

### 7.2 已落地

- 素材：`frontend/public/scene/home/`（layers.json + 7 张场景层 + 4 张天空 + 串灯 + components.json 10 件重绘家具）；生成脚本可重跑。
- 渲染器：`homeBackdrop.ts` 按 layers.json 建层；HOME 接管背景/灯光/窗帘摆动/串灯；`homeLayers.ts` 纯函数（sky 选择、ambient/vignette、灯光强度、flicker、窗帘位移）有单测；加载失败回退旧 backdrop。
- V18 已应用开发库（Flyway v18）：10 件组件 id 101–110；demo 房间按 seedLayout 重排 15 个 placements（version 31）。
- 组件绘制改为 1:1 原始像素、底部中心对齐 footprint 底边（契约“footprint 与 sprite 解耦”）。

### 7.3 验证

- `npm --prefix frontend run check` → 0 error；单测 19 文件 / 110 项；`scene-smoke` 7 项 PASS（`homeBackdrop:true`、`layoutRebuilds:1`）。
- 24×16 实拍 `frontend/screenshots/m1b-final2.png`（dusk）：新墙/地板/窗景/窗帘/串灯/门/前景垂枝 + 重绘家具 + 小鲸。
- V18 干跑：克隆库执行两次仍 10 行、字段与 components.json 逐字段一致、其它表哈希不变。

### 7.4 剩余（M1c）

- 默认渲染器切换 Pixi + UI 抽屉/相机对话框 extract 接入 + e2e 更新。
- 相机平移缩放（layers.json camera 参数）。
- 时间/天气 v1：environment 接口 + weather 驱动 sky（现在固定 CLEAR）+ 环境罩色连续插值。
- 过渡期偏差：legacy 仍按 footprint 拉伸（切 pixi 后消失）；旧组件在 pixi 下也按原始尺寸绘制，视觉可能与 legacy 略有差异。

## 8. M1c-1 实施记录（默认 Pixi + 环境天气接口）

### 8.1 提交

```
265bbab feat(scene): 默认启用 Pixi 渲染器并更新 e2e
1c40329 test(scene): 其余 e2e 固定 legacy 渲染器
d891042 feat(world): 环境时间与确定性天气接口
```

### 8.2 已落地

- 默认渲染器改为 Pixi：无参数 `/room` 走 pixi；`?renderer=legacy` 或 `VITE_SCENE_RENDERER=legacy` 回退；`scene-flag.spec` 与 `scene-smoke` 双路径覆盖。
- e2e：legacy 行为脚本统一 pin `?renderer=legacy`（含 living-companion-check、world-read-check 等）；e2e-core/final-check/new-features/visual-check 改渲染器无关断言；所有可运行脚本（17 个）实测通过；world-check/world-decor-check/prod-check 需隔离环境，静态修改 + `node --check` 通过、未实测。
- 后端环境接口：世界快照新增 `environment { serverTime, phase, weather, weatherUntil, seed }`，另有 `GET /api/world/environment`；`WeatherProvider` 确定性生成（phase DAWN/DAY/DUSK/NIGHT、weather CLEAR/CLOUDY/RAIN/WIND/FOG/SNOW，2–4h 块）；后端测试 142 全绿。
- 运行数据修正：e2e 副作用把 demo actor 带离小屋，已恢复 HOME (10,10) 后默认 pixi 冒烟全绿。

### 8.3 验证

- check 0 error；单测 19 文件 / 110 项；build 成功；scene-smoke **7 项 PASS**（默认 `/room` 为 pixi + legacy 回退 + extract + 布局零重建）。
- 默认 `/room` 实拍：`frontend/screenshots/m1c-default-pixi.png`（A+C 场景 + 重绘家具 + 小鲸）。

### 8.4 剩余（M1c-3）

- 前端接入 `environment`：按 weather 选天空图（RAIN/SNOW→sky-rain）、连续昼夜插值、环境罩色；后端 jar 还没重启加载 d891042（当前运行旧 jar，environment 端点暂不可用，接入时先重建重启）。
- 相机平移/缩放（layers.json camera）；CameraDialog 截图切 extract；UI 抽屉收纳（RoomPage/PrivateWorld）。

## 9. M1c-3 实施记录（时间/天气接入）

### 9.1 提交

```
d891042 feat(world): 环境时间与确定性天气接口
ccbd361 feat(scene): 接入时间天气到 Pixi 小屋背景
```

### 9.2 已落地

- 后端：世界快照 + `GET /api/world/environment` 返回 `{serverTime,phase,weather,weatherUntil,seed}`；`WeatherProvider` 确定性（phase 四档、weather 六类、2–4h 连续块）。
- 前端链路：RoomPage（复用已有 worldSnapshot.environment）→ RoomStagePixi → SceneSnapshot → PixiSceneRenderer → HomeBackdrop；`modeForPhase(phase,weather)`、`skyAssetForPhase` 按 layers.json priority（RAIN/SNOW→rain，NIGHT/DUSK 优先，DAY/DAWN→day）。
- 天气变化只换天空纹理 + 重绘 ambient/vignette/lights 并调 alpha，不重建图层；缺 environment 回退 dayPhase+CLEAR；legacy 零改动。
- dev stats 暴露 `{sky, mode, phase, weather}` 供 e2e 断言。

### 9.3 验证

- 单测 19 文件 / **113 tests**（新增 3 项天气/phase 纯函数）；check 0 error；build 成功。
- `scene-smoke` **10 项 PASS**：新增「rain environment switches sky + rain mode」「weather change keeps single layout build」「missing environment falls back」。
- 真实后端（当前 NIGHT/RAIN）默认 `/room`：`sky=sky-rain.png, mode=rain, layoutRebuilds=1`；截图 `frontend/screenshots/m1c-default-real.png`。
- page.route 模拟 RAIN 截图 `frontend/screenshots/m1c-rain.png`。

### 9.4 剩余

- 连续环境色温插值（当前 4 个离散基线档）。
- 相机平移/缩放（layers.json camera）与 CameraDialog 走 extract。
- UI 抽屉收纳（RoomPage 左右栏 / PrivateWorld 侧栏）。
- 私有世界 HOME 仍 legacy；SNOW 粒子、METEOR 属 M2。

## 10. M1c-5 实施记录（场景优先 UI 收纳）

- commit `26b6073 feat(ui): 小屋与世界面板可收起，场景优先布局（M1c）`：RoomPage 左右栏悬浮收起/展开按钮（aria-expanded、键盘可用、状态 localStorage、右栏收起后顶部库存抽屉仍可用）；PrivateWorld 侧栏收起；默认展开，现有操作与 e2e 不变。
- 修复 `e2e-core` 对 SSE `/api/pet/life-stream` 页面关闭时正常 abort 的误报（Lead commit）。
- 验证：check 0 error；单测 20 文件 / 119 项；build 成功；e2e-core 10 项 PASS、world-ui-check ALL PASS、life-check ALL PASS；390px 无横向溢出。
- 截图（gitignore）：`frontend/screenshots/m1c-ui-collapsed.png`（双栏收起舞台占满）、`m1c-ui-expanded.png`、`m1c-world-collapsed.png`。

## 11. M1 状态

M1 已完成主体：新小屋 A+C 视觉、24×16 迁移、默认 Pixi、时间/天气、相机与相机截图、面板收纳。
已知遗留：连续色温插值、私有世界 HOME 仍 legacy、照片不含 DOM 气泡/名字与相框、相机对话框未接天气、编辑模式悬浮按钮可能遮挡极小区域；M2 做花园/海边 Pixi 化与粒子。
- 收尾 `3c8b3a7 fix(scene): 相机对话框跟随房间天气`：RoomPage 把 environment 传给 CameraDialog → RoomStagePixi；真实 NIGHT/RAIN 下房间与对话框 stats 一致（sky-rain / rain）；scene-smoke 15 项 PASS；截图 `frontend/screenshots/m1c-camera-weather.png`。
M1 需用户做最终视觉确认后进入 M2。

## 12. M2 进行中（花园 / 海边 Pixi 化 + 环境系统 v2）

### 12.1 设计稿

- 户外方向稿（已清理）+ 7 张概念图（`docs/assets/2026-11-06-m2-outdoor/`，程序化脚本 `frontend/scripts/assets/mockups/outdoor_scenes.py`）。延续 A+C 像素语言；花园含秋千/池塘/花圃/长椅/双侧门户，海边含浪线/栈桥/贝壳/礁石/海鸥/归途木门；演示晴/黄昏/夜（月光+萤火/磷光）/雨。
- 实施计划（已清理）：任务拆分、layers.json 扩展、多场景渲染器、天气表现清单、验证清单。
- 待用户确认：①户外是否同步 24×16 网格；②构图/必备元素；③户外是否启用平移+整数缩放相机；④M2 动态范围。

### 12.2 已落地（M2 基础设施，2026-11-06）

- **环境粒子核心**（commit `feat(scene): M2 环境粒子核心与 Pixi 天气特效层`）：
  - `frontend/src/scene/core/particles.ts`：纯函数 + mulberry32 确定性；`weatherFxFor`（RAIN/SNOW/WIND/FOG/CLEAR+NIGHT 萤火/METEOR+NIGHT 流星）；出界回卷；dt 钳制；reduced-motion 数量减半。
  - `frontend/src/scene/renderer-pixi/sceneFx.ts`：单 Graphics 特效层，插在 pet 之后、homeBackdrop.over 之前（EFFECTS z=85）；HOME 雨/雪/流星用 layers.json `windowOpening` 裁剪 mask（窗外降水），其它/户外全屏；weather 变化只重建粒子，不重建布局；易销毁。
  - 渲染器 `stats.fx` 暴露 `{kind,count,reducedMotion}`；`PixiSceneRenderer` 每帧 tick 粒子，分层背景就绪后补同步。
- **后端 METEOR 天气**（commit `feat(world): M2 夜间 METEOR 流星天气`）：`WeatherProvider` 以「夜晚 20:00–次日 05:00」为单位确定性生成 1 个 18–25 分钟流星窗口；窗口内 `weather=METEOR`、`weatherUntil=窗口结束`（可跨 24:00）；可见性由窗口开始时基础天气 CLEAR/CLOUDY 决定；其余时刻仍走基础 2–4h 天气块。`WEATHERS` 增加 METEOR（基础权重 0）。
- **私有世界 HOME 接入 Pixi**（commit `feat(world): M2 私有世界 HOME 接入 Pixi`）：默认渲染器下 `PrivateWorld.vue` HOME 用 `RoomStagePixi`（environment/相机/dayPhase/pet），拍照走 `SceneSurface.capture()` extract（960×672）；legacy 分支保留；舞台比例 pixi 下用相机视口 320/224。
- e2e 更新：`world-ui-check` 默认 pixi 实测（私有世界 HOME pixi / 天气跟随 / 相机拖拽 / extract 拍照 / legacy 回退），`world-read-check` 默认 pixi；`scene-smoke` 新增粒子 3 项断言（含窗洞裁剪与不重建布局）。

### 12.3 验证（Lead 复核）

- 后端 `mvn test`：**150 tests, 0 failures/errors**（基线 142 + METEOR 8）。
- 前端 `npm run check` 0 error；`test:unit -- --run` **21 files / 129 tests passed**；`build` 成功。
- `scene-smoke` **18 项 PASS**（原 15 + 粒子 3）；`world-ui-check` ALL PASS；`world-read-check` ALL PASS。
- 私有世界 HOME 实拍：真实环境 NIGHT/RAIN 下 stats `{homeBackdrop:true, sky:"sky-rain.png", mode:"rain", fx:{kind:"rain",count:90}}`；截图（gitignore）`frontend/screenshots/m2-private-world-home.png`、`m2-private-world-photo.png`。

### 12.4 M2 剩余

- 用户确认 §12.1 四项 → 冻结设计。
- 后端：GARDEN/BEACH 24×16 布局/热点/门户（若确认扩网格）。
- 素材：花园/海边正式素材生成器 + `layers.json`（视差/水波/树摇/海鸥/灯笼动画）。
- 渲染：多场景 `SceneBackdrop`、户外相机、场景切换过渡；`OutdoorStagePixi` 接入 PrivateWorld。
- 视觉验证：雪/风/雾/萤火/流星截图基线、性能采样；E2E 全量回归；M2 文档收尾。

### 12.5 M1 遗留状态

- 已解决：私有世界 HOME 仍 legacy → 已接 Pixi（默认路径）。相机对话框天气一致已修。
- 未做：连续环境色温插值；照片不含 DOM 气泡/名字与相框；相机状态不持久化；编辑模式悬浮按钮可能遮挡极小区域。

## 13. M2 进展（2026-11-06 第二轮）

用户已确认：**M1 通过**；M2 户外扩到 **24×16**、构图按方向稿、户外启用相机、M2 动态范围按建议。设计已冻结（M2 计划 决策表）。

### 13.1 已落地（本地提交）

- **后端 24×16 户外布局**（`feat(world): GARDEN/BEACH 扩到 24×16 布局`）：`WorldLayouts` 16×24；GARDEN 池塘/花圃/大树/右下花畦障碍 + 4 热点 + 双门户；BEACH 海面 rows0–5 / 栈桥 / 左礁石 + 3 热点；BFS 连通性测试。后端 **162 tests** 全绿。
- **户外动画纯函数核心**（`feat(scene): M2 户外动画/视差纯函数核心`）：`core/animations.ts`（视差/水体帧/waveAlpha/漂移/海鸥路径/摆动/闪烁/reduced-motion），27 单测。
- **HOME 天气粒子收敛**（`feat(scene): HOME 天气粒子收敛到窗外层`）：雨/雪/风叶/雾/萤火/流星全部裁到窗洞矩形（窗外天气），萤火加光晕；天气切换不重建布局。
- **多场景分层背景**（`feat(scene): M2 多场景分层背景`）：`homeBackdrop` 泛化为 `SceneBackdrop`，按场景加载 `/<code>/layers.json`（v1/v2），实现 PARALLAX（视差）、WATER（帧循环+高光）、WAVE、DRIFT（云影）、BIRD（海鸥）、FLOAT、SWAY/TWINKLE；户外相机跟随 layers.json.camera；`stats` 暴露 `backdrop/effectsMask/waterFrame/parallaxFactor/reducedMotion`；HOME 行为零回退。
- **花园正式素材**（`feat(scene): M2 花园正式素材与图层契约 v2`）：`outdoor_common.py` + `garden_scene/generate.py`（1524 行，固定种子可重跑）→ `public/scene/garden/`（34 PNG + layers.json v2：相机/视差/水体 3 帧/灯串/萤火/逻辑坐标）；四时预览 `docs/assets/2026-11-06-m2-final/garden-{day,dusk,night,rain}.png`。
- **户外 Pixi 舞台**（`feat(world): M2 户外 Pixi 舞台与场景切换过渡`）：`manifests/garden.ts|beach.ts`、`integrations/OutdoorStagePixi.vue`（场景图 + DOM overlay 摆件/热点/门户、相机拖拽/整数缩放、点地换算、extract 拍照）；PrivateWorld 三场景默认 Pixi（legacy 回退）；接入 `SceneTransition` 像素抖动过渡；单测环境回退 legacy（jsdom 无 WebGL）。
- **验证**：前端 check 0 error；单测 **24 文件 / 170 tests**；build 成功；`scene-smoke` 18 PASS；`world-ui-check` 23 PASS（含 GARDEN/ BEACH pixi、户外相机、extract 拍照、legacy 回退）；`world-interact-check` ALL PASS（GARDEN 热点 activity + legacy 回退）。

### 13.2 实拍与视觉

- App 内实拍（gitignore）：`frontend/screenshots/m2-garden-pixi.png`（雨夜）、`m2-garden-day-app.png`、`m2-garden-night-app.png`；概念/正式预览见 `docs/assets/2026-11-06-m2-final/`。
- 花园 stats 实测：`backdrop=GARDEN, waterFrame=2, parallax=0.35, camera(32,16,zoom3)`；夜间 `fx=fireflies/24`；布局重建 1 次。

### 13.3 剩余

- ~~BEACH 正式素材 + layers.json v2~~ → 已完成（`feat(scene): M2 海边正式素材与图层契约 v2`）：`beach_scene/generate.py`（1672 行、固定种子、两次运行 hash 一致）、`public/scene/beach/`（26 文件 + layers.json v2：远海/帆船视差、3 帧水体、浪线 WAVE、云影 DRIFT、海鸥 BIRD、栈桥灯 FLOAT、干沙/湿沙、栈桥/礁石/贝壳/蟹/漂木/归途门）、四时预览 `docs/assets/2026-11-06-m2-final/beach-{day,dusk,night,rain}.png`。
- 花园/海边实拍（gitignore）：`frontend/screenshots/m2-garden-day-app.png`、`m2-garden-night-app.png`、`m2-garden-pixi.png`（雨夜）、`m2-beach-day-app.png`、`m2-beach-night-app.png`、`m2-beach-dusk-app.png`。
- 待用户视觉确认 M2（花园/海边实拍 + 四时预览）→ M2 完成，进入 M3。
- 已知小项：`OutdoorStagePixi`/`RoomStagePixi` 相机/DOM 换算约百行同构（可后续抽 composable）；连续色温插值留 M6；桥面/栈桥透视可再迭代。

### 13.4 M2 最终验证（2026-11-06 晚）

- 后端 `mvn -q test`：**169 tests, 0 failures/errors**（M2 基线 162 + M3 WIP 7；工作区含 M3 进行中改动）。
- 前端：`npm run check` 0 error；单测 **181 tests passed**（含 M3 WIP 新增）；`npm run build` 成功。
- `scene-smoke` **18 PASS**；`world-ui-check` **ALL PASS（23 项，含 GARDEN/BEACH pixi 舞台、户外相机拖拽、双场景 extract 拍照、legacy 回退）**；`world-interact-check` **ALL PASS（含 GARDEN 热点 activity）**。
- 三场景 stats 实测：GARDEN/BEACH 均 `backdrop=…, camera(32,16,zoom3), waterFrame≥0, parallax≈0.35`；夜间 `fx=fireflies/24`；布局各重建 1 次；天气切换不重建。
- M1 遗留：私有世界 HOME 已 Pixi；相机天气一致已修；连续色温插值/照片边框等仍留 M6。

### 13.5 M3 并行备注

工作区已出现 M3 进行中的改动（V19 迁移、组件部件/交互点、活动字典、Studio 等，由用户侧 GPT 实施）；Lead 未提交、未改动这些文件，等待用户安排评审/接手。

## 14. M2 关闭（2026-11-06）

- **用户已确认 M1 + M2 视觉**，M2 关闭；下一个里程碑为 M3（见 M3 实施手册、M3 验收清单）。
- 关闭前修复用户反馈：户外拖动时「只有一部分移动、栅栏/树木被遮住」——原因是远景视差（树冠 0.35 / 栅栏 0.7）与主层相对滑动并被前景遮挡；已把所有户外层视差系数改为 1.0（整幅背景随相机同步移动），同步改生成脚本并重新生成 `layers.json`。commit `fc8101c`。
- 关闭时证据：后端 169 tests 0 fail；前端 check 0 / 181 tests / build 成功；`scene-smoke` 18 PASS；`world-ui-check` 23 项 ALL PASS；`world-interact-check` ALL PASS；花园/海边四时预览 + App 内实拍见 §13.2/§13.3。
- 里程碑 tag：`m2`（本地）。
- 遗留（不阻塞 M3）：连续环境色温插值、照片不含 DOM 气泡/相框、相机状态不持久化、编辑模式悬浮按钮可能遮挡极小区域、`OutdoorStagePixi`/`RoomStagePixi` 相机换算重复（可抽 composable）；栈桥透视可再迭代。

## 15. M3 实施与验收（2026-11-06）

用户侧 GPT 按 M3 实施手册 完成了大部分实现并留下 验收报告；Lead 在报告基础上完成迁移、修复与验收，审查结论见 M3 验收复核。

### 15.1 交付

- **数据层（V19）**：`pixel_component.kind/is_template/color_slots_json`、`pixel_component_part`、`interaction_point`、`room_placement.palette_override_json`；部件/交互点实体、Mapper、DTO、校验（部件≤8、总像素≤4096、动画≤4、尺寸≤32、透明首色）；种子按官方组件名/标签匹配、幂等。开发库已备份并应用（`.backup/m3-before-v19.sql`），Flyway v19 success。
- **交互层**：`ActivityType` 字典（前后端同源 + 一致性测试）、`InteractionSpec`/`InteractionService`（组件>模板>场景>默认优先级、enabled/时长校验）、世界快照热点/actor 携带 interaction；GARDEN 新增 `SIT_SWING`、`SEAT`、`WATCH`，BEACH 新增 `TOUCH_WATER`；HOME 按名称识别 `SEAT/SLEEP/TOGGLE_LAMP` 并合并组件交互点。
- **渲染/表演层**：多部件 placement（STATIC/MOVABLE/SLOT + z 排序 + 旋转 partBounds）、OSCILLATE/ROTATE/FRAME/SWAY/PARTICLE 动画、`playPartAnim`；`InteractionBus`（命中优先级/冷却/去抖/DOM+Canvas 同路径/键盘）、`PetPerformanceController` 状态机（IDLE→APPROACH→ALIGN→PERFORM→EXIT）；客户端即时表演（秋千摆动、水花、台灯开关、宠物气泡/朝向）+ 正式服务端交互。
- **Studio**：部件工作台（预览、添加画布为部件、角色/偏移/层级/动画编辑、交互点只读、校验提示），保存/回读/Remix 部件链路。
- **e2e**：新增 `world-perform-check.mjs`、`studio-parts-check.mjs`；`scene-smoke` 适配 M3 DOM 覆盖层与 IDLE 前置。

### 15.2 Lead 修复（报告未覆盖/未解决）

1. Studio 页 `structuredClone(响应式 parts)` 崩溃 → `core/parts.ts#cloneParts` 深拷贝 + 单测。
2. GARDEN `SEAT`/`REST` 同格重名热点 → SEAT 移到 (15,8)「花园长椅·坐下」。
3. 宠物站落地灯下被 additive 光洗白 → 两盏落地灯夜间 intensity 0.95/1.0→0.5/0.58、radius 80→66；单测同步。
4. 清理数据库测试残留组件（id=127）与 `.m3-*` 临时脚本。
5. 清理 Codex 遗留的卡死 Java 进程（2× 空转 `java -version` + 卡住 mvn test），恢复验证环境。

### 15.3 验收证据

- 后端 `mvn -q test`：**172 tests / 0 failure / 0 error**。
- 前端：check 0 error；单测 **31 文件 / 182 tests**；build 成功。
- e2e（M3 后端 + V19，干净环境）：**PASS 18 / FAIL 7 / SKIP 3**；7 个 FAIL 均为已知非回归（注册限流 429、历史数据漂移、重复评论数据、缺 roomsync fixture、无模型 Key）。关键脚本 `scene-smoke`、`world-ui-check`、`world-read-check`、`world-interact-check`、`world-perform-check`、`studio-parts-check` 全 PASS。
- 服务端交互闭环 API 实测：`SIT_SWING`、`TOUCH_WATER`、`TOGGLE_LAMP`、`SEAT`、`SLEEP` 均 ACTING 并按服务端时长结算。
- 截图（gitignore）：`m3-garden-swing-perform.png`、`m3-beach-water-perform.png`、`m3-world-home-lamp.png`、`m3-pet-lamp-light.png`、`m3-studio-parts.png`。

### 15.4 残留（不阻塞）

`palette_override` 端到端、placement 实例级交互配置、approach/anchor 驱动坐/荡姿态、FRAME/PARTICLE 占位、legacy 多部件动画、50ms/60fps 性能量化 → M4/M5/M6；宠物仍为鲸形态，人形加入后坐秋千/坐椅/触水姿态才完整。

### 15.5 状态

**M3 已关闭（2026-11-06 用户视觉确认）。** 技术验收通过（172 后端单测 / 182 前端单测 / e2e 无回归），里程碑 tag `m3`；下一个里程碑为 M4（双形态宠物，见设计稿 §11、M3 手册 §7）。

## 16. 后续计划（M4–M6，2026-11-06 已写出详细文档）

| 里程碑 | 计划文档 | 内容摘要 |
|---|---|---|
| **M4** 双形态宠物 | M4 计划 | 人形方向稿（已选定 A 经典女仆；验收见 M4 验收清单）→ V20 迁移（pet.form/appearance/persona）→ 64×96 三视图帧图集（idle/walk/sit/swing/swim/look_up/talk/sleep/wave）+ 立绘 → 形态切换/点击反应 → 交互联动（anchors 坐秋千/坐椅/摸水/看海）→ 人设编辑（PersonaProvider 升级，默认人格不变） |
| **M5** 工坊模板与上色 | M5 计划 | 复用 V19 `is_template/color_slots_json/palette_override_json`；模板库/使用/色槽上色/发布/remix/统计；V21 按需；上色模型在 M5-0 确认 |
| **M6** 打磨与收口 | M6 计划 | M1–M3 遗留全清单（连续色温插值、相机照片/持久化、overlay composable、FRAME/PARTICLE 升级、50ms 测量）+ a11y + 移动端 + 性能/降级 + 测试基建（fixture/限流/隔离环境/真实模型 key）+ 全量回归与文档 |
| 天气/时段选择 | 方案 A 计划 | 已按后续要求补齐：WorldState JSON 持久化、共用 HUD、API 与隔离验收，详见本文 §18 |

迁移号约定：V20 = M4，V21 = M5（按需）；天气覆盖不新增迁移。实施顺序建议：天气覆盖（可选小任务）→ M4 → M5 → M6；每阶段仍走用户视觉确认闸门。

## 17. M4–M6 实施交付（2026-11-06，未提交）

本轮按用户“完成 M4–M6，先不提交，写验收报告”的要求实施。基线 `65e8a8c`，全部变更保留在工作区；未 commit、未 push、未打 tag。详细逐项结果与证据以 M4–M6 验收报告 为准。

### 17.1 M4 双形态与补充人设

- V20 为旧宠物设置 `WHALE`，新增 form/appearance/persona；切换接口幂等，只更新外观列，数值更新不覆盖外观和人设。世界快照携带 form。
- 用户确认 C 版 64×96 三方向图集及逐帧动作，共 81 帧、9 类 clip，10fps，锚点 (32,90)。场景绘制为 32×48。立绘和方形头像取自 C 版正面。鲸形保留原图兼容；Pixi 和 DOM 支持人形，左侧镜像、缺 clip 回 idle、加载失败回鲸形表现。
- 宠物页/房间/世界入口切换形态，粒子演出、刷新保持；场景只用 sprite，立绘用于宠物页与聊天头像。点击问候含本地冷却，不写世界坐标。
- PERFORM 使用热点/家具部件 anchor 与 sit/swing/swim/sleep 等 clip；中断/EXIT 恢复服务端位姿，相机演出结束恢复原状态。
- 补充人设采用方向稿默认字段（称呼、≤5 关键词、风格、口头禅、小设定，总≤500字），可恢复默认。默认人格保留在前，补充内容以纯文本 JSON 风格数据追加；版本附 hash，聊天/规划/日记读取用户人设。

### 17.2 M5 模板与色槽

- 采用“复制私有组件 + 保存色槽 values + placement 独立 override”；原始像素保留，API 提供 `basePixel` 与已上色 `pixel`，发布/社区/旧客户端均可看到成品。
- 模板库支持分类/搜索/最新或热门/分页、作者与使用统计；使用模板、保存、发布和第二账号 remix 已接通。复用现有发布与举报链路。
- V21 改造六类已有官方家具；缺失时补入原创秋千、吊灯、窗帘、壁炉、唱片机、宠物床，另加空白布艺模板。生成脚本输出固定，无运行时图片生成。
- 色槽限定 ≤6、每槽索引 ≤4、色板 ≤16、透明首色不可替换。预设色/高级自选、实时预览、恢复原稿、低对比提示、离开提示；房间实例配色读写、Pixi 纹理缓存与 legacy 单部件套色同步。

### 17.3 M6 打磨与兼容边界

- 按上海时间连续插值天空/环境色/灯光/暗角，显式时段预览仍固定；照片导出加入所选相框与可选名字，UI 说明临时气泡不入成片；相机按场景持久化并支持重置。
- 两舞台共用 overlay 坐标换算，支持键盘地面光标与热点；移动端房间/世界概览全屏抽屉与下滑关闭，390/768 布局检查；全局 reduced-motion。
- FRAME 改为像素位移帧，PARTICLE 使用真实小粒子；低档 30fps/天气粒子减半；WebGL 初始化失败自动切静态烘焙图+DOM 热点；页面隐藏停止 app ticker，宠物动画统一由该 ticker 更新。
- placement 纹理按有效 palette/旋转复用，重建时释放不再使用的纹理。性能采样台、浏览器脚本、独立数据库/日志/fixture/生产 JAR 验收入口均已补充。
- 保持用户已要求的户外全层同步移动；不重新开启视差。可选桥面/海鸥美术重绘延后。placement 实例级交互沿用组件配置；legacy 多部件动画暂不承诺，与 Pixi 的单部件配色一致性已覆盖。

### 17.4 完整自动化验收（2026-11-06）

- 天气补充后的复审基线：后端188 tests / 0 failure/error/skipped；前端33文件/210 tests、check、build通过；最终JAR约43.1MB，资源校验通过。
- 常规24项首轮22通过，两项历史测试问题（时间线620px上限误用480px、重复举报409）修正后定向复验2/2通过，汇总24/24；保留原始首轮结果及复验记录。
- 7个专项组全部通过：形态/人设/问候冷却、模板上色、人形五动作及forms回退、场景质量、性能、隔离建造装饰、生产JAR。
- 本轮实际修复：场景切换后过期Pixi批次引用→按场景隔离SceneSurface生命周期/销毁前停ticker；WebGL preference只允许WebGL，避免自动切其他后端绕过静态兜底；禁用WebGL场景已验证自动fallback。形态/天气切换仍不整场重建。
- 质量：390/768四页面无横向溢出，两抽屉打开/关闭、键盘地面选择/Enter、三场景reduced-motion/static、隐藏暂停/恢复通过；点击到绘制反馈约8.6ms，浏览器无异常。
- 性能：完整Chromium、RTX4060 Laptop/ANGLE D3D11、1920×1080视口；正常57.8–58.4fps、低档29.5–29.9fps，12组稳定期长任务0；纹理解码估算最大4.27MiB、背景就绪最慢127.7ms、缓存后16.9ms。本机CI门槛通过，不冒充集显60fps或驱动VRAM实测。
- 隔离库21条Flyway记录成功，服务端口8086/5176/8087全部清理。完整证据与方法边界见验收报告。
- 保留未提交工作区；最终用户视觉、目标集显/触控/真实读屏体验待人工确认，真实模型仍为显式opt-in。本轮不自动关闭里程碑、不提交、不打tag。

## 18. 后续补充：正面待机与天气方案 A（2026-11-06）

按用户后续要求补齐此前暂缓的天气计划，并将人形普通待机切为正面。小屋/私人世界共用天气和时段选择器，服务端保存 `weatherOverride/phaseOverride`，旧数据默认 AUTO；流星联动 NIGHT，一键恢复自动，保存失败保留原选择。覆盖不推进宠物活动或记忆结算，不新增迁移。

环境 API：`GET/PUT /api/world/environment`；已公开房间的访客可经 `GET /api/rooms/{id}/environment` 获取房主环境，访问权限沿用房间规则。Pixi 三场景和相机同步环境；legacy 仅保留时段控制。普通人形 IDLE 使用正面，行走与表演仍保留方向。

补充测试、重启持久化、截图和兼容边界见 补充验收报告。本次继续保留未提交工作区。

复审返工、用户决策与最新验证见主验收报告。M4 人形使用 C 版；B 版保留为过程稿。

C 版复验基线为后端 188 项、前端 34 文件 / 216 项；本机常规档实测 58.3–58.5 fps，纹理估算峰值 5.68 MiB。

2026-11-06 提交复验为后端 189 项、前端 34 文件 / 217 项。多部件色槽使用显式局部索引映射，V22/V23 包含旧数据迁移。证据联系表及哈希当时存入 `docs/assets/m46-review-final`（已随历史文档清理），版本标识 m4-m6-review-20261106。
