# PixRoom · 像素小屋

> 给 AI 宠物一间你亲手布置的像素房间，并把房间、组件和瞬间分享出去。

PixRoom 是一个 Vue 3 + Spring Boot 3 + MySQL 8 的像素房间创作社区：布置 24×16 侧视像素房间、和原创像素鲸「小鲸」互动、在工坊画 16×16 组件、用相机拍下房间瞬间，并发布到社区被使用 / 复刻。

[打开 GitHub Pages 展示页](https://ljy54.github.io/aiweb-PixRoom/) · 可切换小屋、花园、海边，以及小鲸的两种形态。

![当前 PixRoom 首页，人形小鲸在夜晚的小屋里](docs/assets/showcase/pixroom-home.png)

<details>
<summary>查看当前鲸形小鲸与对话演示</summary>

![当前 PixRoom 首页的鲸形小鲸与对话演示](docs/assets/showcase/pixroom-demo.png)

</details>

## 已实现功能

- 像素房间：24×16 网格、拖拽/旋转/删除、墙纸地板、保存与版本冲突提示。
- 像素工坊：16×16/32×32、铅笔/橡皮/填充/取色/镜像、撤销重做、发布与 remix。
- 相机与社区：房间截图上传、瞬间/房间帖、Feed、点赞/收藏/评论、举报与使用组件/复刻房间。
- 宠物与 AI：喂食/摸头/玩耍、离线衰减、记忆、SSE 聊天；支持用户自带模型 Key（加密保存，不占每日免费额度），模型不可用时自动离线陪伴。
- 养宠日记：房间主页面与宠物档案内可记录日常，支持放入自己的「瞬间」或上传照片。
- 记忆与关系：记忆按相关度/重要度/新近度检索，自动抽取偏好与事件并去重；亲密度、信任、想念等关系状态随互动变化并进入聊天提示词。
- 小鲸的一天：喂食/摸头/玩耍/探索/布置/第一次写入生活事件；房间侧栏显示「她今天说 / 她在想 / 今天的小事」，宠物页按天回看时间线；每日第一次进房间会基于昨天的小事问候，聊天会带上今天真实发生的事。
- 私人世界：小屋/花园/海边三场景、服务端旅行与活动、花园自主小装饰与撤销、阅读亭/观星平台提案同意、海边纪念品；世界按用户隔离，无模型也能运行。
- 小鲸自主生活：版本化人设与生活上下文、模型形成念头/计划、服务端调度真实旅行与活动、结果事件可追溯、生活状态 API；支持取消计划、暂停自主生活、在宠物页给她明确请求，关闭页面仍推进；宠物页可选安静/正常/活泼三档思考节奏（L1 + L2 交互子集，见 docs/20）。
- 昼夜与宠物行为：白天/黄昏/夜晚三档环境色；「逗她一下」立即唤醒，点击空地会跟随走过去（睡着时不吵醒），夜晚偶尔会偷偷醒来（金色彩蛋气泡）；气泡可连同房间拍进「瞬间」。
- AI 首次互动台词：宠物第一次探索某个组件时由模型生成专属台词并缓存；未配置模型/失败时自动回退标签模板。
- 管理端：举报处理、帖子/组件隐藏与恢复、用户封禁。

## 技术栈

| 层 | 选型 |
|---|---|
| 前端 | Vue 3 + TypeScript + Vite + Vue Router + Pinia + TanStack Query + Reka UI + VueUse + html-to-image |
| 后端 | Spring Boot 3.4 + Java 17 + MyBatis-Plus + Flyway + JWT(HttpOnly Cookie) + Spring AI（可选） |
| 数据库 | MySQL 8（utf8mb4，Flyway V1–V31 版本化迁移） |
| 测试 | JUnit 5（后端单测）+ Playwright（浏览器视觉/E2E） |
| 字体 | Fusion Pixel（OFL，随包本地字体） |

## 目录

~~~text
backend/        Spring Boot API + 构建后内嵌 SPA
  config/       application-local.yml（本机配置，不提交）
frontend/       Vue 3 SPA
database/       schema.sql 结构快照
docs/           产品、设计、实现与验收记录（入口 docs/README.md）
scripts/        素材生成、API 冒烟、构建辅助
build.ps1       构建前端 + 后端 JAR
start.ps1       启动 JAR
~~~

## 本地启动

前置：Java 17+、Maven 3.9+、Node 22.18+ 或 24.12+、MySQL 8。

1. 创建数据库：

~~~sql
CREATE DATABASE pixroom DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
~~~

2. 配置本机参数（不提交）：

~~~powershell
copy backend\config\application-local.yml.example backend\config\application-local.yml
# 填 spring.datasource.password；AI Key 可选（不填则使用离线陪伴模式）
~~~

3. 启动后端（Flyway 自动建表 + 种子数据）：

~~~powershell
mvn -f backend/pom.xml spring-boot:run
~~~

4. 启动前端：

~~~powershell
npm --prefix frontend install
npm --prefix frontend run dev
~~~

访问 http://localhost:5173 。空库会生成演示账号 `demo / pixroom123` 和管理员 `admin / admin123`，供本地开发和受控内网演示使用。

### 邮箱找回密码

在 `backend/config/application-local.yml` 的 `spring.mail` 下填写 QQ 邮箱地址和 SMTP 授权码，或设置 `MAIL_USERNAME`、`MAIL_PASSWORD`。部署时用 `ACCOUNT_RECOVERY_BASE_URL` 指定收件设备可访问的 PixRoom 地址。登录后从「我的 → 找回密码邮箱」发送验证邮件，确认绑定后即可从登录页申请重置密码。邮件链接 30 分钟内有效，仅可使用一次。

### 本机 MeloTTS

宠物页「朗读设置」默认选择「MeloTTS（默认）」；本机模型未安装或合成失败时自动回退浏览器朗读。默认从项目根目录的 `data/tts/melo` 读取运行时和模型。

1. 安装 Windows CPU 运行时：`python -m pip install --target data/tts/melo/site sherpa-onnx==2.0.1`。
2. 下载 [MeloTTS 中英模型](https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-melo-tts-zh_en.tar.bz2)，解压到 `data/tts/melo`。解压后应有 `vits-melo-tts-zh_en/model.onnx`。

可用 `AI_TTS_MELO_DIR` 指定其他模型目录，用 `AI_TTS_MELO_PYTHON` 指定 Python 可执行文件。运行时和模型文件存放在本机数据目录。

## 构建单 JAR

~~~powershell
./build.ps1
~~~

构建产物为 `backend/target/pixroom.jar`。部署时从独立运行目录启动，配置与验收步骤见[部署说明](docs/25-deployment.md)。

## API 冒烟测试

在隔离验收库启动后端后运行。脚本会注册用户、上传文件并写入社区数据。

~~~powershell
python scripts/smoke_api.py
# 单 JAR 同源验收时指定实际访问地址
python scripts/smoke_api.py --base-url http://127.0.0.1:18080
~~~

覆盖注册/登录、宠物动作与冷却、房间保存与版本冲突、组件发布、媒体上传、社区点赞/评论/收藏/举报、管理员下架与权限校验。

小鲸自主生活 API 冒烟（只读，可选触发真实请求/取消/暂停）：

```powershell
python scripts/life_api_smoke.py
```


## 前端质量门禁与浏览器测试

~~~powershell
npm --prefix frontend run check                 # vue-tsc strict
npm --prefix frontend run test:unit -- --run    # Vitest 单元测试
npm --prefix frontend run build                 # Vite 生产构建
# 浏览器测试默认连接隔离前端5176/后端8086，按下节启动隔离环境后运行：
npm --prefix frontend run test:e2e              # Playwright 核心闭环：工坊→发布→房间→相机→社区
npm --prefix frontend run test:visual           # Playwright 多页面截图与 390px 溢出检查
npm --prefix frontend run test:motion           # 动效验收：首页编排/三视图/路由/弹层/骨架/reduced-motion/390px
npm --prefix frontend run test:p1               # P1 验收：探索/个人三视图、流体导航、bevel、tooltip、CRT 404
npm --prefix frontend run test:life             # P0/P1：房间生活卡片、宠物页时间线、390px
npm --prefix frontend run test:life:living      # 自主生活状态：位置/念头/计划、390px、无控制台错误
npm --prefix frontend run test:world            # 私人世界：三场景、花园、记录、390px
npm --prefix frontend run test:room:sync        # 独立新账号：删除家具→进入世界→刷新、保存失败、版本冲突
~~~

截图输出到 frontend/screenshots/（已 gitignore）。

## M4–M6 隔离验收

使用本机已忽略的数据库配置，在独立数据库 `pixroom_m46_acceptance_20261106_final` 中验收；不写开发库。需要 Python/PyYAML、MySQL 客户端及 Playwright Chromium。`e2e` profile 关闭后台调度和模型请求，注册限流默认仍为 3/IP/h；harness 同时启用该 profile 并显式传入 --app.e2e.registration-limit=10000 才放宽测试限流。

```powershell
npm --prefix frontend run build
mvn -f backend/pom.xml -Dpixroom.final-name=pixroom-m46 package
mvn -f backend/pom.xml -Dpixroom.final-name=pixroom-m46-prod -DskipTests package
python scripts/verify_artifacts.py backend/target/pixroom-m46-prod.jar
python scripts/m46_acceptance_env.py run
# 也可只运行指定专项；同样管理服务生命周期
python scripts/m46_acceptance_env.py run humanoid-perform-check scene-quality-check scene-benchmark-check prod-check
```

`run` 管理后端 8086、Vite 5176、生产 JAR 8087，依次执行常规回归、M4/M5、移动端/降级、性能、建造/装饰 fixture 和生产页面测试，结束时清理本次子进程。端口占用会直接退出，不接管其他服务。日志在 `backend/m46-*.log`、`frontend/m46-frontend.log` 与 `frontend/screenshots/m46/`；测试数据保留以便复查，脚本不自动删库。

也可以分别在终端运行 `prepare`、`backend`、`frontend`、`prod`，再定向复验：

```powershell
$env:PIXROOM_BASE='http://localhost:5176'
cd frontend
node tests/run-milestone-regression.mjs
npm run test:milestones
node tests/isolated-world-check.mjs
node tests/scene-benchmark-check.mjs
$env:PIXROOM_BASE='http://localhost:8087'
node tests/prod-check.mjs
```

真实模型检查默认 SKIP；只有显式设置 `PIXROOM_REAL_MODEL=1` 才会调用 `doc20-model-check.mjs`（需单独配置模型）。Windows 沙箱下若 Vitest 临时目录出现 EPERM，可将当前终端的 TEMP/TMP 指到项目内 `frontend/.test-tmp/` 后运行，不改变系统环境变量。

场景支持 `?quality=low`（30fps、天气粒子减半）、`?quality=normal`、`?renderer=static`（烘焙背景与 DOM 热点）和 `?renderer=legacy`。默认按设备 CPU/内存提示选择质量档，并遵循系统 reduced-motion 设置。方向键选择地面、Enter 前往、Tab 选择热点、Alt+方向键平移；相机按场景保存在本机，可用“重置相机”恢复。

人形、家具模板、静态兜底图均可用 `frontend/scripts/assets/pet/humanoid_c.py`、`frontend/scripts/assets/workshop_templates.py`、`frontend/scripts/assets/bake_static.py` 重新生成。开发环境的 `/qa/scene-benchmark.html` 可独立采样；正式验收结论见 M4–M6 验收报告。

小屋和“我的世界”现可手动选择天气/时段，设置保存到服务端；流星联动夜晚，点击“恢复自动”回到原自动天气。人形普通待机使用正面。补充验收见 天气与正面待机报告。天气专项需先运行 `python scripts/m46_acceptance_env.py run weather-picker-check`，再单独运行 `python scripts/m46_acceptance_env.py run weather-picker-persistence-check`，以验证服务重启后仍持久化；可用 `PIXROOM_ACCEPTANCE_JAR` 指定 `backend/target` 内已构建的 JAR 文件名。

## 网页视觉升级（2026-11）

在宠物互动视觉（M4–M6）之后升级网页外壳，零新增运行时依赖，保持像素硬边语言与本地离线可运行：

- **首页叙事**：hero 分步编排 + **实时房间**（四时段可点切换、便签随时段换文案）、**实时演示卷**（CRT 四屏：房间 / 对话 / 工坊 / 社区）、能力卡、**社区精选三视图**（列表 / 卡片 / 叠放连续形变，WAAPI FLIP + DOM 身份复用；三张实时卡）、创作循环滚动进度线、挥手小鲸 CTA；首页无视频，锚点为 `#features` / `#demo` / `#showcase` / `#loop` / `#cta`（原 `#video` 改名 `#demo`），数据文案按实现更正为 3 场景 / 24×16 / 7 天气。
- **全站动效地基**：motion tokens（`frontend/src/styles/tokens.css`）、`v-reveal` 滚动入场、180ms 路由进入动画、顶栏 / 移动端导航滑动指示器、对话框 / 抽屉退场动画、骨架屏、12×12 点阵加载器、按钮像素按压；`prefers-reduced-motion: reduce` 下全部静态降级、内容立即可见。
- **性能**：LandingPage chunk 35.1KB（gzip 12.1KB，已含 `LiveRoom`、`DemoReel` 与四块演示屏），主 chunk 100.4KB（gzip 36.7KB），`dist/assets` ≈1.51MB（gzip ≈489KB）；首屏不再请求视频与 `hero-room.png`：实时房间复用房间页的 `scene/home/static-*.png`（4 张 ≈52KB）与整张宠物精灵表（`pet/humanoid.png` ≈608KB，与房间页共用同一资源），首屏总量 ≈660KB，低于改版前 ≈891KB。`public/` 静态资源共 ≈11MB，其中音频 ≈7.6MB 是当前最大体积项（项目原有素材，本轮未动）。
- **无视频改版（2026-11-08）**：介绍视频（`videos/intro.mp4` 631KB + poster 65KB）与 4 张静态首屏/精选图（89KB + 106KB）换成纯 CSS/DOM 实时演示（`LiveRoom` / `DemoReel` / 三张实时卡），仓库与产物减 ≈891KB；`motion-check` 锚点改 `#demo`，`prod-check` 改断言实时演示钩子，删除 `video-check.mjs`。
- **验收（2026-11-08 复测）**：`vue-tsc --build` 0 error、`build-only` 1.1s、Vitest 38 files / 265 tests 全通过、`test:motion` 63 项 PASS、`verify_artifacts.py` PASS（JAR 51.2 MiB）；生产 8080 冒烟首页 `<video>`=0，DemoReel 四页签与 hero 四时段可切换。截图证据在 `docs/assets/web-motion/`，完整记录见[23 · 网页视觉升级](docs/23-web-upgrade.md)。
- 设计、实现差异与验收见[23 · 网页视觉升级](docs/23-web-upgrade.md)。第三方交互参考与许可见[第三方来源说明](docs/third-party-notices.md)。
- **P1 增补（2026-11-07）**：探索页「卡片 / 列表 / 叠放」与个人页「卡片 / 紧凑」形变切换（复用 `useFlipMorph`）；顶栏 hover/focus 流体像素滑块；直接复用 Uiverse（MIT）的 XP 立体按钮机制（`AppButton variant="bevel"`）与复古 CRT 404 结构、像素 tooltip 技法（图标原创）；新增 `test:p1`。第三方许可与 MIT 声明见[第三方来源说明](docs/third-party-notices.md)。
- **S 项收尾（2026-11-07）**：标签叠放展开 `AppTagStack`（探索/个人/宠物页，hover/focus 展开且卡片高度不变）；原创像素场景加载器 `PixelSceneLoader`（`AppSpinner variant="scene"`，房间/探索两处）；Studio 调色板接入像素 tooltip；Admin 次要操作 bevel 化。`test:p1` 现共 192 项（P1 127 + S 65）。

## 共同活动（2026-11）

M1 一起听歌 / M2 一起读书 / M3 一起看星星 + 让她看看 / M4 打磨已完成，全部私有、可离线运行：

- **私有库**：音频（≤30MB、≤15 分钟）、书籍（TXT/Markdown ≤2MB，自动分章）、照片（≤5MB）；仅自己可见，音频走鉴权 Range 流式播放，不进静态目录。
- **活动运行时**：同一时间只允许一次共同活动（40902）；心跳 + 2 小时过期回收；活动期间暂停自主生活规划，结束/取消/过期后自动恢复。
- **固定 cue**：开场、45%、收尾前 10.5 秒各一次模型反应，幂等且预算只统计成功调用；模型失败不产生离线假台词，可重试。
- **TTS**：默认本机 MeloTTS；文本与语气由模型决定（rate/pitch/voiceStyle），句间 ducking 到 0.3、可随时停止、宠物页有总开关，`data-tts-state` 便于验收；不可用时回退浏览器朗读。
- **结果落库**：结束写生活事件、记忆、日记草稿（听歌/读书/观星分开标题）与关系加成；日记草稿可在宠物页「确认成日记」。
- **次日引用**：最近 48 小时共同活动（最多 3 条）进入自主生活规划、聊天上下文与每日回顾，不编造未发生的事。
- **视觉**：房间截图只在内存中、压缩 JPEG ≤800px/≤300KB；照片解读可保存回私有相册；模型不支持视觉时提示并退回文字。
- **本机 MeloTTS**：默认朗读方式；模型安装在 `data/tts/melo` 后即可用，不可用时自动回退浏览器 TTS。远程智谱 GLM 朗读仍需显式配置 `AI_TTS_ENABLED=true` 与 `AI_TTS_API_KEY`，不占用服务器共享 Key。
- **模型自动识别**：AI 接入设置可读取 Key 下的模型列表，自动填入模型名并按模型列表能力字段/名称判断是否支持图片；识别失败仍可手填。

一键验收（隔离 MySQL 库 + 本地假模型 + 真实前后端，不消耗真实模型额度）：

```powershell
mvn -f backend/pom.xml -DskipTests package
python scripts/activities_acceptance_env.py run
# 产物：frontend/screenshots/activity/*.log；截图 docs/assets/shared-activities/
```

也可在已启动的验收栈上单独重跑：`npm --prefix frontend run test:activity`（UI）、`npm --prefix frontend run test:activity:api`（API）。
设计、实现差异与验收见[22 · 共同活动](docs/22-shared-activities.md)。

## 说明

- 所有像素素材由 scripts/generate_pixel_assets.py 程序化生成，原创；字体为 Fusion Pixel（OFL）。
- 未配置 AI Key、模型限流或超时时，宠物聊天自动降级为本地规则回复，并在 UI 标注离线陪伴模式；核心功能不依赖模型。
- 小鲸自主生活实施记录与真实模型验收见[自主生活](docs/20-living-companion-L1.md)。
- [项目文档](docs/README.md)包含详细设计、接口契约和实现记录。[第三方来源与许可](docs/third-party-notices.md)列出了使用的字体、素材与界面组件。

M4–M6 最新技术复验、视觉候选及待确认事项见复审后验收记录。
