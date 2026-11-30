# 04 · 前端骨架

日期：2026-11-03  
状态：设计稿  
目标：一套可扩展、可复用、不会被“页面越写越乱”拖垮的 Vue 3 前端骨架。

## 1. 原则

1. **一个 SPA**，不是多 HTML 入口。
2. **服务端状态和客户端状态分开**：TanStack Query 管接口数据，Pinia 只管 auth、编辑器、UI。
3. **页面只组合，feature 才有业务**；UI 组件不知道 API。
4. **像素是结构**：网格、锚点、占地、图层、碰撞都在类型和渲染层体现。
5. **一套 token**：颜色、间距、字号、z-index、动效都从 tokens.css 取。
6. **移动端不是缩小版桌面**：房间全宽、库存/聊天变抽屉、相机可全屏。
7. **没有 3D 依赖**：第一版不引入 Three.js/TresJS。

## 2. 技术栈

| 项 | 选型 |
|---|---|
| 框架 | Vue 3 + TypeScript strict |
| 构建 | Vite |
| 路由 | Vue Router 4 |
| 服务端状态 | TanStack Query Vue |
| 客户端状态 | Pinia |
| 无头 UI | Reka UI |
| 样式 | 原生 CSS + design tokens + CSS layers |
| 像素画布 | 原生 Canvas 2D |
| 相机 | html-to-image |
| 工具 | VueUse |
| 字体 | Fusion Pixel（MIT）+ Noto Sans SC / 系统字体 |
| 测试 | Vitest + Vue Test Utils + Playwright |

不引入：Element Plus、Naive UI、Tailwind（第一版）、Three.js、TresJS、Fabric.js/Konva（16×16 画布不需要）、大型表单库。

## 3. 目录结构

~~~text
frontend/
├─ index.html
├─ package.json
├─ package-lock.json
├─ vite.config.ts
├─ tsconfig.json
├─ src/
│  ├─ main.ts
│  ├─ App.vue
│  ├─ app/
│  │  ├─ router.ts
│  │  ├─ providers.ts
│  │  ├─ guards.ts
│  │  └─ queryClient.ts
│  ├─ layouts/
│  │  ├─ AppLayout.vue
│  │  ├─ AuthLayout.vue
│  │  └─ AdminLayout.vue
│  ├─ pages/
│  │  ├─ LandingPage.vue
│  │  ├─ LoginPage.vue
│  │  ├─ RegisterPage.vue
│  │  ├─ RoomPage.vue
│  │  ├─ StudioPage.vue
│  │  ├─ ExplorePage.vue
│  │  ├─ PostPage.vue
│  │  ├─ PetPage.vue
│  │  ├─ ProfilePage.vue
│  │  ├─ AdminPage.vue
│  │  └─ NotFoundPage.vue
│  ├─ features/
│  │  ├─ auth/
│  │  │  ├─ components/
│  │  │  └─ index.ts
│  │  ├─ pet/
│  │  │  ├─ components/
│  │  │  ├─ composables/
│  │  │  └─ index.ts
│  │  ├─ room/
│  │  │  ├─ components/
│  │  │  ├─ composables/
│  │  │  └─ index.ts
│  │  ├─ studio/
│  │  │  ├─ components/
│  │  │  ├─ composables/
│  │  │  └─ index.ts
│  │  ├─ community/
│  │  │  ├─ components/
│  │  │  ├─ composables/
│  │  │  └─ index.ts
│  │  ├─ media/
│  │  │  └─ index.ts
│  │  └─ admin/
│  │     ├─ components/
│  │     └─ index.ts
│  ├─ components/
│  │  ├─ ui/
│  │  │  ├─ AppButton.vue
│  │  │  ├─ AppIconButton.vue
│  │  │  ├─ AppDialog.vue
│  │  │  ├─ AppDrawer.vue
│  │  │  ├─ AppTooltip.vue
│  │  │  ├─ AppTabs.vue
│  │  │  ├─ AppInput.vue
│  │  │  ├─ AppTextarea.vue
│  │  │  ├─ AppSelect.vue
│  │  │  ├─ AppTag.vue
│  │  │  ├─ AppToast.vue
│  │  │  ├─ AppEmpty.vue
│  │  │  ├─ AppSpinner.vue
│  │  │  └─ AppConfirm.vue
│  │  ├─ pixel/
│  │  │  ├─ PixelCanvas.vue
│  │  │  ├─ PixelSprite.vue
│  │  │  ├─ PalettePicker.vue
│  │  │  ├─ PixelToolbar.vue
│  │  │  └─ PixelPreview.vue
│  │  ├─ landing/
│  │  │  ├─ LandingNav.vue
│  │  │  ├─ LandingHero.vue
│  │  │  ├─ LandingIntro.vue
│  │  │  ├─ LandingFeatures.vue
│  │  │  ├─ LandingShowcase.vue
│  │  │  ├─ LandingLoop.vue
│  │  │  ├─ LandingCta.vue
│  │  │  └─ live/
│  │  │     ├─ LiveRoom.vue        # 时段淡入 + 天气覆盖 + 时段按钮
│  │  │     ├─ LivePet.vue         # 精灵表 steps 逐帧
│  │  │     ├─ LiveBubble.vue      # 打字机气泡
│  │  │     ├─ DemoReel.vue        # CRT 外框 + 四屏自动轮播
│  │  │     ├─ ShootCard.vue       # 取景 → 闪光 → 拍立得
│  │  │     ├─ PetGreeting.vue     # 登录页小鲸问候
│  │  │     ├─ liveData.ts         # 时段 / 精灵剪辑 / 演示文案
│  │  │     └─ screens/
│  │  │        ├─ DemoRoom.vue
│  │  │        ├─ DemoChat.vue
│  │  │        ├─ DemoStudio.vue
│  │  │        └─ DemoCommunity.vue
│  │  └─ room/
│  │     ├─ RoomStage.vue
│  │     ├─ RoomGrid.vue
│  │     ├─ RoomLayer.vue
│  │     ├─ PlacementItem.vue
│  │     ├─ PetActor.vue
│  │     └─ CameraFrame.vue
│  ├─ api/
│  │  ├─ http.ts
│  │  ├─ auth.ts
│  │  ├─ pet.ts
│  │  ├─ room.ts
│  │  ├─ components.ts
│  │  ├─ community.ts
│  │  ├─ media.ts
│  │  └─ admin.ts
│  ├─ stores/
│  │  ├─ auth.ts
│  │  ├─ editor.ts
│  │  └─ ui.ts
│  ├─ queries/
│  │  ├─ keys.ts
│  │  ├─ usePet.ts
│  │  ├─ useRoom.ts
│  │  ├─ useFeed.ts
│  │  ├─ useComponent.ts
│  │  └─ usePost.ts
│  ├─ composables/
│  │  ├─ usePixelCanvas.ts
│  │  ├─ useRoomDrag.ts
│  │  ├─ useCamera.ts
│  │  ├─ useHotkeys.ts
│  │  ├─ usePagination.ts
│  │  └─ useUpload.ts
│  ├─ lib/
│  │  ├─ pixel.ts
│  │  ├─ pathfinding.ts
│  │  ├─ roomValidation.ts
│  │  ├─ image.ts
│  │  ├─ format.ts
│  │  ├─ storage.ts
│  │  └─ errors.ts
│  ├─ styles/
│  │  ├─ tokens.css
│  │  ├─ reset.css
│  │  ├─ base.css
│  │  ├─ pixel.css
│  │  └─ utilities.css
│  ├─ types/
│  │  ├─ api.ts
│  │  ├─ auth.ts
│  │  ├─ pet.ts
│  │  ├─ room.ts
│  │  ├─ component.ts
│  │  └─ community.ts
│  └─ assets/
│     ├─ fonts/
│     ├─ sprites/
│     └─ ui/
└─ tests/
   ├─ unit/
   └─ e2e/
~~~

## 4. 启动与路由

### 4.1 启动顺序

main.ts：

1. 创建 Vue app。
2. 安装 Pinia。
3. 安装 Vue Router。
4. 安装 TanStack Query 的 VueQueryPlugin。
5. 恢复 auth 状态（GET /api/auth/me）。
6. 挂载 App.vue。

App.vue 只做两件事：

- 根据路由选择 layout。
- 挂全局 toast 容器。

### 4.2 路由表

| 路径 | 页面 | 守卫 |
|---|---|---|
| / | LandingPage（实时演示，无视频） | 已登录跳 /room |
| /login | LoginPage | 已登录跳 /room |
| /register | RegisterPage | 已登录跳 /room |
| /room | RoomPage | 需登录 |
| /studio | StudioPage | 需登录 |
| /studio/:id | StudioPage | 需登录；仅作者可编辑 |
| /explore | ExplorePage | 需登录 |
| /post/:id | PostPage | 需登录 |
| /pet | PetPage | 需登录 |
| /me | ProfilePage | 需登录 |
| /admin | AdminPage | 需 ADMIN |
| /:pathMatch(.*)* | NotFoundPage | 无 |

- 路由懒加载：() => import("../pages/RoomPage.vue")。
- 守卫只做“有没有登录/是否管理员”，不把业务权限塞进前端；后端仍然强制校验。
- 登录后跳转优先 returnTo，其次 /room。
- 不把 token 放 URL、localStorage；见后端 Cookie 方案。

## 5. 数据层

### 5.1 HTTP 客户端

api/http.ts 的职责：

- 统一 baseURL /api。
- 统一 credentials: include（HttpOnly Cookie）。
- 统一解析 {code,message,data}。
- 统一 ApiError：status、code、message、fieldErrors。
- 401 时清理 auth store 并跳登录；不清空页面正在编辑的草稿。
- 不自动重试写请求；GET 可做一次有限重试（可选）。
- 不把 fetch 散落在组件里。

接口签名示意：

~~~ts
export class ApiError extends Error {
  status: number;
  code: number;
  fieldErrors?: Record<string, string>;
}

export async function request<T>(
  path: string,
  options?: RequestInit & { timeoutMs?: number }
): Promise<T>;
~~~

### 5.2 域 API 模块

每个域一个文件，只放请求函数：

- api/auth.ts：login/register/logout/me。
- api/pet.ts：getPet、updatePet、act、memories。
- api/room.ts：getRoom、updateRoom、savePlacements。
- api/components.ts：list/get/create/update/publish/use/inventory。
- api/community.ts：feed/getPost/createPost/like/comment/collect/report。
- api/media.ts：upload。
- api/admin.ts：reports/hide/restore。

函数返回后端 DTO 对应的 TypeScript 类型，不做 UI 状态。

### 5.3 TanStack Query

- 每个域一个 query hook，例如 useRoom、useFeed、usePost。
- query key 集中在 queries/keys.ts，避免字符串散落。
- 写操作后只失效相关 key：
  - 保存房间 → 失效 room、feed（如果发布了房间）。
  - 点赞 → 乐观更新 post detail/feed，失败回滚。
  - 使用组件 → 失效 inventory、component detail。
- 分页用 page/pageSize；Feed 建议 cursor（见 07-api.md）。
- 不要把 Query 数据复制进 Pinia；需要编辑时用本地 draft，保存后 invalidate。

### 5.4 Pinia

| store | 职责 | 不做什么 |
|---|---|---|
| auth | 当前用户、登录状态、登录/登出动作 | 不存服务端列表 |
| editor | 当前房间草稿、选中项、工具、undo/redo 栈、脏状态 | 不直接发请求 |
| ui | 抽屉、对话框、toast、当前画幅 | 不存业务实体 |

编辑器状态：

~~~ts
interface EditorState {
  roomId: number | null;
  version: number;
  placements: PlacementDraft[];
  selectedId: string | null;
  mode: "move" | "place" | "erase";
  dirty: boolean;
  undoStack: PlacementDraft[][];
  redoStack: PlacementDraft[][];
}
~~~

- undo/redo 最多 50 步；每次批量操作生成一个快照。
- 离开页面前若 dirty，提示“保存/放弃/继续编辑”。
- 自动保存不做静默覆盖；可每 30 秒存 localStorage 草稿，服务端只手动保存。

## 6. 组件分层与复用规则

### 6.1 层级

~~~text
pages/          路由级组合，允许使用 queries/features
features/       业务组件 + 业务 composable
components/     room/pixel/ui 纯展示/渲染
api/            HTTP
queries/        服务端状态
stores/         客户端状态
lib/            纯函数
~~~

### 6.2 硬规则

1. components/ui 不能 import api、stores、router、queries。
2. components/pixel 不能 import api、stores、router；只接收 props，发事件。
3. components/room 不能发请求；只渲染 placements、pet、selection，发事件。
4. pages 不直接 fetch；只调用 query hooks/feature 组件。
5. features 之间不能 import 对方私有文件；需要跨域能力时放到 api/queries/lib 或提升为公共组件。
6. 所有颜色/间距/字号必须用 tokens.css 变量；组件内不写十六进制颜色。
7. 所有日期格式化走 lib/format.ts；所有错误映射走 lib/errors.ts。
8. 所有图片 URL 走 media 访问器；不在模板里拼接服务器文件路径。
9. 不引入第二套 UI 库；需要新基础组件先放 components/ui。
10. 新增页面必须同步路由、菜单入口、空状态和 390px 检查。

### 6.3 命名

- 组件：PascalCase.vue。
- composable：useXxx.ts。
- store：useXxxStore。
- API 函数：动词 + 名词，如 fetchRoom、savePlacements、createPost。
- 类型：XxxDTO / XxxVO / XxxDraft 区分服务端与本地。
- CSS class：block__element--modifier 或语义 class；不用行内样式。

## 7. 像素渲染架构

### 7.1 数据类型

~~~ts
export interface PixelPalette {
  colors: string[];       // 最多 16 个；index 0 为透明
}

export interface PixelGrid {
  width: number;          // 8..32
  height: number;         // 8..32
  palette: string[];
  data: number[];         // width*height，值为 palette 下标
}
~~~

### 7.2 PixelCanvas

职责：

- 接收 PixelGrid，绘制到 canvas。
- 指针坐标 → 网格坐标；缩放取整，避免半像素。
- 工具：铅笔、橡皮、填充、取色、镜像。
- undo/redo 由 usePixelCanvas 管理，最多 50 步。
- 不直接保存到服务器；由 StudioPage 调 API。

关键 props/events：

~~~ts
defineProps<{
  modelValue: PixelGrid;
  tool: PixelTool;
  colorIndex: number;
  zoom: number;
  readonly?: boolean;
}>();

defineEmits<{
  "update:modelValue": [value: PixelGrid];
  "pick-color": [index: number];
  "history-change": [canUndo: boolean, canRedo: boolean];
}>();
~~~

### 7.3 PixelSprite

- 把 PixelGrid 渲染成 1x 的 data URL/canvas。
- 用 CSS image-rendering: pixelated 以 2x/3x/4x 显示。
- 不使用 SVG 渲染组件像素，避免缩放模糊和脚本注入。
- 社区卡片/房间放置都用同一渲染源。

### 7.4 房间渲染

- 房间固定逻辑尺寸：20 列 × 14 行；每格逻辑 16px，展示按整数缩放。
- 层：wall(0) / floor(1) / back(2) / object(3) / pet(4) / foreground(5) / UI 不参与截图。
- PlacementItem 绝对定位；z-index 由 layer + y 计算。
- 房间舞台使用固定宽高比，外层容器只负责缩放；不靠百分比导致半像素。
- 宠物 PetActor 用 CSS sprite 帧或 4 帧 canvas；移动用 CSS transform，路径由 lib/pathfinding.ts 计算。
- 碰撞/可达性按 footprint 网格计算；家具可标记 walkable/blocked。
- 地面层/墙面层分开，墙饰只能贴墙，地板只能铺地。

### 7.5 相机

- RoomStage 外层有 capture-root，相机模式加 hide-ui 类。
- 用 html-to-image 对 capture-root 截图，pixelRatio=2。
- 画幅：4:3 / 1:1 / 9:16；先做 4:3，其他为增强。
- 相框/贴纸用 DOM 叠加在 capture-root 内，保证截图包含。
- 截图生成 Blob → useUpload → POST /api/media → 发布帖子。
- 失败提示“图片生成失败，请重试”；下载图片和发布分开。

### 7.5 站内图片与实时演示

作业要求的是网站页面里实际出现图片/视频，不是报告里的截图。前端必须承担：

- Landing：`LiveRoom`（真实房间 `scene/home/static-*.png` + 宠物精灵表）与 `DemoReel`（房间/对话/工坊/社区四屏实时演示）；2026-11-08 起首页**没有视频文件**，也不接外部视频站。
- 登录页：`PetGreeting` 小鲸精灵 + 打字气泡；登录/注册页左侧共用 `AuthLayout` 的 `LiveRoom`（花园场景）。
- 房间：宠物 sprite、官方组件、墙纸/地板、房间背景。
- 工坊：组件预览、工具图标、示例作品。
- 社区：种子帖封面、组件缩略图、用户上传图。
- 宠物/我的/管理端：头像、缩略图、空状态插画。

实现约束：

- 页面至少出现真实 img 标签；纯 CSS background 不能作为唯一图片证据（`LiveRoom` 的时段图用 `<img>`，宠物精灵与粒子只是装饰层）。
- 首页已移除 `<video>`；如后续恢复视频，沿用 controls、muted、loop、playsinline、poster + 本地 MP4/WebM，且不自动播放。
- 实时演示不自动播放有声内容；页签/时段按钮可键盘操作，reduced-motion 下停在静态画面。
- 图片有 alt；装饰图 aria-hidden；演示区提供 `aria-label` 与文字说明。
- 所有素材本地存放，离线可显示；不使用 CDN。
- 验收时用浏览器 DOM 检查 img 数量与实时演示钩子（`.live-room` / `.demo-reel`），不能只看报告截图。

## 8. 组件工坊

### 8.1 页面结构

- 左侧：工具、颜色、撤销/重做、缩放。
- 中间：PixelCanvas + 1x/2x/4x 预览。
- 右侧/底部：名称、类别、标签、占地、锚点、图层、房间内预览、保存草稿/发布。

### 8.2 工具

第一版只做：

- 铅笔、橡皮、填充、取色、镜像、撤销/重做。
- 12 色默认调色板 + 透明。
- 16×16 默认；32×32 可选。
- 不做图层、动画帧、导入图片、AI 生成。

### 8.3 保存

- 草稿可存 localStorage（按用户隔离，最多 5 个）。
- 发布前必须登录、名称 1–20 字、类别合法、像素数据完整。
- 发布后进入“我的组件”，可再次编辑；已被使用的组件编辑产生新版本/新组件，避免破坏别人的房间（见 06-data-model.md）。

## 9. 社区

- Feed 使用 PostGrid + PostCard；图片懒加载，卡片固定比例避免 CLS。
- 点赞乐观更新；失败回滚并 toast。
- 详情页展示作者、组件列表、来源 lineage、举报入口。
- “使用组件”调用 useComponent，成功后 invalidate inventory。
- “复刻房间”创建自己的 room + placements，保留 sourceRoomId/sourceAuthorId 展示。
- 不显示精确邮箱/隐私信息；只显示昵称/头像。
- 空状态、加载骨架、错误状态、无权限状态必须齐全。

## 10. 样式系统

### 10.1 Tokens

~~~css
:root {
  --pr-bg: #171a21;
  --pr-surface: #212734;
  --pr-surface-2: #2c3444;
  --pr-line: #3a4152;
  --pr-text: #f4f1e8;
  --pr-muted: #a7afbf;
  --pr-lamp: #f2c14e;
  --pr-coral: #f2836b;
  --pr-mint: #8fd3c7;
  --pr-blue: #7aa7ff;
  --pr-danger: #ef6b6b;
  --pr-success: #8fd3a7;
  --pr-px: 4px;
  --pr-radius: 2px;
  --pr-font-display: "Fusion Pixel", monospace;
  --pr-font-body: "Noto Sans SC", "Microsoft YaHei", sans-serif;
  /* 字号：12px 是 Fusion Pixel 的清晰基准；正文 15px 保证中文可读 */
  --pr-fs-2xs: 12px;
  --pr-fs-xs: 13px;
  --pr-fs-sm: 14px;
  --pr-fs-base: 15px;
  --pr-fs-md: 16px;
  --pr-fs-lg: 18px;
  --pr-fs-xl: 24px;
  --pr-fs-2xl: 32px;
  --pr-z-room: 10;
  --pr-z-pet: 20;
  --pr-z-toolbar: 100;
  --pr-z-drawer: 200;
  --pr-z-dialog: 300;
  --pr-z-toast: 400;
}
~~~

- 所有颜色只从 tokens 取；组件内不写十六进制。
- 硬边：border 2px solid；不使用 blur/大阴影/玻璃拟态。
- 间距：4/8/12/16/24/32/48。
- 圆角：0/2/4px；房间 UI 不使用 12px+ 大圆角。
- 字体：Fusion Pixel 只用于标题/数字/标签/按钮；正文用 Noto Sans SC。
- 字号：正文 15px；可读文案 ≥13px；标签/元信息 ≥12px。上线版不出现 12px 以下文字，放大字号导致的挤压优先用换行/间距/列宽解决。
- 像素图：image-rendering: pixelated；整数倍缩放。
- 背景：深色 + 极轻的 4px 网格/噪点；不做彩色渐变。

### 10.2 CSS 组织

~~~css
@layer reset, tokens, base, components, pages, utilities;
~~~

- reset.css：最小重置。
- base.css：body、链接、焦点、滚动条、selection。
- components：ui 组件的结构性样式。
- pages：页面布局。
- utilities：少量工具类（sr-only、truncate、stack）。
- 不产生全局 .card/.btn 这种无作用域大杂烩；ui 组件用自身 class。

### 10.3 布局

- AppLayout：顶栏 56px + 主内容 + 可选右栏 320px。
- RoomPage：房间舞台居中，左/右栏在 1280px 以上显示；以下变抽屉。
- 390px：房间全宽，库存底部抽屉，聊天全屏抽屉，工具条横向滚动但页面不横向溢出。
- 相机：全屏遮罩 + 固定画幅舞台 + 底部操作。

## 11. 无障碍与交互

- 所有按钮有可读文本或 aria-label。
- 对话框/抽屉使用 Reka UI 的焦点陷阱；Esc 关闭；关闭后焦点回到触发按钮。
- Canvas 不是唯一信息载体：组件有名称/类别/尺寸文本；房间有“放置物列表”备选视图。
- 键盘：Tab 顺序合理；房间编辑支持方向键移动选中项（可选）；工坊支持 B/E/G/I 工具快捷键（可选）。
- 对比度：正文 ≥4.5:1；大字/图标 ≥3:1；状态不能只靠颜色。
- 动效：120–160ms；prefers-reduced-motion 下取消位移动画和宠物随机走动。
- 错误提示用 role=status/alert；不自动抢焦点。

## 12. 测试

### 12.1 单元

- lib/pixel.ts：索引、镜像、填充、裁剪、序列化。
- lib/pathfinding.ts：可达、阻挡、边界。
- lib/roomValidation.ts：越界、重叠、层、数量上限。
- components/ui：对话框焦点、按钮禁用、表单错误。
- stores/editor：undo/redo、dirty、保存失败回滚。

### 12.2 组件

- PixelCanvas：画点、擦除、填充、取色、撤销。
- RoomStage：放置、移动、旋转、选中、删除。
- PostCard：点赞乐观更新/失败回滚。

### 12.3 E2E

Playwright 关键路径：

1. 注册/登录 → 进入房间。
2. 放家具 → 保存 → 刷新恢复。
3. 工坊画组件 → 发布 → 房间使用。
4. 相机截图 → 发布帖子。
5. 第二账号点赞/评论/使用/复刻。
6. 管理员隐藏内容。
7. 390px 无横向溢出。

### 12.4 视觉

- 1440×1000、1024×768、390×844 三档截图。
- 对比：房间空/满、工坊空/有内容、Feed 空/有内容、错误/加载。
- 不把“截图能看”当成功能验收；E2E 必须覆盖保存和复用。

## 13. 性能

- 路由级懒加载；房间/工坊代码不进入 Landing。
- 房间放置物上限 60；精灵图总大小目标 <1.5MB。
- Feed 图片懒加载 + 固定宽高比；每页 20 条。
- 避免在 RoomStage 内做全量响应式深拷贝；placements 用 shallowRef/局部更新。
- 相机截图 pixelRatio=2，限制最大输出 2048px。
- Landing 无视频：首屏不请求 `intro.mp4`/poster；实时演示复用房间页同源场景图（4 张 ≈52KB）与宠物精灵表，靠浏览器缓存复用。
- 房间/组件图片使用整数倍缩放，避免浏览器模糊插值。
- Query 缓存 staleTime：房间 30s、Feed 30s、组件详情 5min；写后精确失效。
- 不引入 3D/大型图表库；首屏 JS 目标 <250KB gzip（不含字体/图片）。

## 14. 代码骨架

### 14.1 类型

~~~ts
export interface Placement {
  id: string;
  componentId: number;
  x: number;
  y: number;
  layer: 0 | 1 | 2 | 3;
  rotation: 0 | 90 | 180 | 270;
  zIndex: number;
}

// Placement 是前端草稿；服务端保存请求不传 id，由后端重建 placement 行。
export interface RoomDetail {
  id: number;
  name: string;
  width: number;
  height: number;
  wallStyle: string;
  floorStyle: string;
  version: number;
  placements: Placement[];
}

export interface PetState {
  id: number;
  name: string;
  species: string;
  level: number;
  exp: number;
  mood: number;
  energy: number;
  hunger: number;
  lastTickAt: string;
}
~~~

### 14.2 页面结构

RoomPage：

- useRoomQuery / usePetQuery
- RoomStage
- InventoryDrawer
- PetStatusBar
- ChatDrawer
- CameraDialog
- SaveBar

StudioPage：

- useComponentQuery（编辑时）
- PixelCanvas / PixelToolbar / PalettePicker
- ComponentMetaForm
- RoomPreview
- PublishDialog

ExplorePage：

- useFeedQuery
- FeedTabs / FilterBar / PostGrid
- EmptyState / ErrorState / LoadingState

### 14.3 目录依赖图

~~~text
pages → features → components/ui, pixel, room
pages → queries → api/http
features → stores, lib, types
components/ui → styles/tokens only
components/pixel → lib/pixel only
components/room → types + components/pixel
lib → no Vue, no API
~~~

## 15. 前端不做的事

- 不在前端做权限最终判断；后端必须校验。
- 不把 JWT 写 localStorage/sessionStorage。
- 不在模板里拼 HTML 字符串渲染用户内容；Vue 插值 + 文本。
- 不用 CSS filter 模拟像素化；用原始像素数据 + image-rendering。
- 不做 3D 房间、实时协作、语音通话、用户视频上传/直播；Landing 不含视频，实时演示由 DOM/CSS + 现有本地素材构成。
- 不引入第二套设计系统。
