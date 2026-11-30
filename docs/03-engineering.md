# 03 · 工程框架

日期：2026-11-03  
状态：设计稿  
目标：一个可本地开发、可打包、可由 Spring Boot 单进程部署的 Web 应用。

## 1. 总体原则

1. **单仓库、双源码根、单部署产物**：frontend 是 Vue SPA，backend 是 Spring Boot；生产只运行一个 JAR。
2. **前后端通过 JSON API 解耦**：前端不读后端模板，后端不拼 HTML。
3. **按功能分包**：前后端都按 room / pet / studio / community 划分，不按纯技术层堆一个大目录。
4. **服务端是权威**：宠物状态、房间、组件、社区、权限都由后端校验。
5. **第一版只做像素 2.5D**：不引入 Three.js、3D 引擎、WebGL 房间。
6. **构建可复现**：前端锁 package-lock，后端锁 Maven 版本；生产不依赖 Node。

## 2. 仓库结构

~~~text
ai-web/
├─ README.md
├─ docs/
│  ├─ 01-product.md
│  ├─ 02-mvp.md
│  ├─ 03-engineering.md
│  ├─ 04-frontend.md
│  ├─ 05-backend.md
│  ├─ 06-data-model.md
│  ├─ 07-api.md
│  ├─ 08-assignment-roadmap.md
│  ├─ 09-github-references.md
│  └─ 10-assignment-compliance.md
├─ backend/
│  ├─ pom.xml
│  └─ src/
│     ├─ main/
│     │  ├─ java/com/pixroom/
│     │  │  ├─ PixRoomApplication.java
│     │  │  ├─ common/
│     │  │  ├─ auth/
│     │  │  ├─ user/
│     │  │  ├─ pet/
│     │  │  ├─ room/
│     │  │  ├─ component/
│     │  │  ├─ media/
│     │  │  ├─ community/
│     │  │  ├─ ai/
│     │  │  └─ admin/
│     │  └─ resources/
│     │     ├─ application.yml
│     │     ├─ application-local.yml.example
│     │     ├─ db/migration/
│     │     └─ static/                构建时生成，Git 忽略
│     └─ test/java/com/pixroom/
├─ frontend/
│  ├─ package.json
│  ├─ package-lock.json
│  ├─ index.html
│  ├─ vite.config.ts
│  ├─ tsconfig.json
│  ├─ src/
│  └─ tests/
├─ database/
│  ├─ schema.sql                       MySQL 结构快照，供报告/提交
│  └─ seed.sql                        可选演示数据说明
├─ scripts/
│  ├─ dev.ps1                         同时启动后端与 Vite
│  ├─ verify_artifacts.py             检查 SPA 与静态素材是否进包
│  └─ smoke.ps1                       启动后健康检查
├─ build.ps1
├─ start.ps1
├─ .gitignore
└─ .editorconfig
~~~

### 2.1 为什么不继续用旧项目的 src/main/resources/static 混合结构

旧项目同时存在旧 HTML/JS 和 Vue 多入口，导航、请求、样式各两套，导致后续无法统一。  
新项目从第一天就是：

- 一个 Vue SPA；
- 一个 Spring Boot API；
- 一个构建产物；
- 一套设计 token；
- 一套请求层。

旧项目只作为参考，不迁移旧页面。

### 2.2 双板块布局评估

结论：**frontend/ + backend/ 是常见的 SPA + API 分层，不是问题。**  
它适合单人/小团队、前后端同仓库、单 JAR 部署的项目。

常见形态：

- 小中型：frontend + backend + database + scripts + docs（本项目）。
- 大型：apps/web + apps/api + packages/* + infra（本项目不需要，属于过度设计）。

判断标准不是目录数量，而是：

1. **边界**：frontend 不 import backend 源码；backend 不拼 HTML。
2. **契约**：API 有单一契约（07-api.md；时间允许再加 contracts/openapi.yaml）。
3. **构建**：根 build.ps1 负责前端构建 + 后端打包，不靠手工复制。
4. **部署**：单 JAR + MySQL + uploads，部署文档可复现。
5. **测试**：前后端单测 + E2E + 空库启动验证。

当前唯一建议补的结构：contracts/openapi.yaml（P1，不阻塞 MVP）。  
如果时间不够，以 07-api.md 为人工契约，前端 types 与后端 DTO 必须同步评审。

不适合的做法：

- 两个大目录没有模块边界，什么都往里塞。
- 前端直接读 backend/src/main/resources 的静态文件。
- 两套请求层、两套导航、两套 token 存储。
- 没有根构建脚本和部署文档。

## 3. 技术栈

### 3.1 前端

| 类别 | 选型 | 理由 |
|---|---|---|
| 框架 | Vue 3 + TypeScript strict | 与现有经验一致，生态成熟，适合 SPA |
| 构建 | Vite | 快速开发、按路由拆包、静态产物简单 |
| 路由 | Vue Router 4 | SPA 深链接、守卫、懒加载 |
| 客户端状态 | Pinia | 只放 auth、编辑器、UI 状态 |
| 服务端状态 | TanStack Query Vue | 缓存、失效、分页、请求去重 |
| UI 行为层 | Reka UI | 无头、可访问、可完全自定义视觉 |
| 样式 | 原生 CSS + design tokens | 像素风需要精确控制，不用组件库默认皮肤 |
| 像素画布 | 原生 Canvas 2D | 16×16/32×32 不需要重型图形库 |
| 相机 | html-to-image | 把房间 DOM 截成图片；本地资源，无 CORS |
| 工具 | VueUse | 指针、尺寸、快捷键、存储等小工具 |
| 字体 | Fusion Pixel（MIT）+ Noto Sans SC | 像素标题/数字，正文可读 |

不选：

- Element Plus / Naive UI：默认视觉太像后台，和像素房冲突。
- Tailwind：项目需要大量精确的像素/图层样式，原生 CSS + tokens 更可控；后续可局部引入，不作为第一版前提。
- Three.js / TresJS：第一版明确不做 3D。
- 大型状态框架：TanStack Query 管服务端，Pinia 管客户端，不把所有东西塞一个 store。

### 3.2 后端

| 类别 | 选型 | 理由 |
|---|---|---|
| 语言 | Java 17 | 作业要求 Java；本机已验证 |
| 框架 | Spring Boot 3.4.x | MVC、拦截器、静态资源、SSE 都成熟 |
| 数据层 | MyBatis-Plus 3.5.x | 现有经验；分页、CRUD 简单 |
| 数据库 | MySQL 8 | 作业要求数据库设计；事务、索引、JSON 都支持 |
| 迁移 | Flyway | 版本化 schema，避免手工改库 |
| 鉴权 | JWT + HttpOnly Cookie | 不把 token 暴露给 JS；同源部署 |
| 密码 | BCrypt | 不存明文 |
| AI | Spring AI 1.0.x（OpenAI 兼容） | 已有经验；SSE 流式；可换模型 |
| 文件 | 本地文件系统 + DB 元数据 | 作业环境无需对象存储 |
| 测试 | JUnit 5 + MockMvc + H2 | 快速；MySQL 集成测试可选 |
| 构建 | Maven | 作业要求 Java Web；单 JAR 部署 |

版本在初始化时锁定，不在本文虚构未验证的精确小版本。  
后端不使用 Spring Security 全量过滤器链；用轻量 AuthInterceptor + BCrypt + Origin 校验，减少部署复杂度。

## 4. 构建与运行

### 4.1 开发

~~~powershell
# 终端 1：后端
mvn -f backend/pom.xml spring-boot:run

# 终端 2：前端
npm --prefix frontend ci
npm --prefix frontend run dev
~~~

- 后端：http://127.0.0.1:8080
- 前端：http://127.0.0.1:5173
- Vite 代理：/api、/media → 8080
- 前端路由由 Vite 的 SPA fallback 处理。

### 4.2 生产构建

~~~powershell
./build.ps1
~~~

build.ps1 顺序：

1. npm --prefix frontend ci
2. npm --prefix frontend run check
3. npm --prefix frontend run test:unit -- --run
4. npm --prefix frontend run build
5. mvn -f backend/pom.xml clean verify
6. python scripts/verify_artifacts.py
7. 输出 backend/target/pixroom.jar

任何一步失败立即停止，不生成半成品 JAR。

### 4.3 运行

~~~powershell
java -jar backend/target/pixroom.jar --spring.profiles.active=prod
~~~

或：

~~~powershell
./start.ps1
~~~

运行只需要 Java 17、MySQL 8 和上传目录写权限；不需要 Node。

### 4.4 前端产物如何进入 JAR

backend/pom.xml 增加一个资源目录：

- 目录：../frontend/dist
- 目标：static

因此 Maven 打包时会把 SPA 的 index.html、assets、字体、sprites 与 public 静态素材（场景/宠物/工坊/音频）一起复制到 JAR 的 static 下；首页已无介绍视频与媒体目录。  
frontend/dist 不入 Git；构建脚本负责先生成。

## 5. 部署拓扑

~~~text
Browser
  │  HTTPS
  ▼
Spring Boot (8080)
  ├─ /api/**         JSON API + SSE
  ├─ /media/**       受控图片读取
  ├─ /assets/**      Vite 哈希静态资源
  ├─ /uploads/**     不直接暴露；仅本地存储
  └─ 其他路径         SPA fallback → index.html

MySQL 8
  └─ 业务数据

本地磁盘
  └─ uploads/        社区图片、头像等
~~~

生产可选 Nginx 反代，但不是必需。静态资源和 API 同源，避免 CORS 和 Cookie 问题。

### 5.1 SPA fallback

后端需要把非 API、非静态文件的路径转发到 index.html：

- 排除：/api/**、/media/**、/assets/**、/favicon.ico、带扩展名的文件。
- 其余：/room、/explore、/post/123 等返回 index.html。
- 不能把未知 /api 路径错误转发成 HTML，否则前端拿到 200 HTML 而不是 404 JSON。

### 5.2 静态缓存

- /assets/**：带 hash，Cache-Control: public, max-age=31536000, immutable。
- index.html：no-cache。
- /api/**：no-store 或 private。
- /media/**：public, max-age 短缓存；删除后通过版本/文件名失效。

## 6. 配置

~~~yaml
server:
  port: 8080

spring:
  datasource:
    url: ${DB_URL:jdbc:mysql://localhost:3306/pixroom?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai}
    username: ${DB_USERNAME:root}
    password: ${DB_PASSWORD:}
  flyway:
    enabled: true

app:
  origin: ${APP_ORIGIN:http://127.0.0.1:5173}
  jwt-secret: ${JWT_SECRET:}
  jwt-days: 7
  storage-root: ${STORAGE_ROOT:./data/uploads}
  max-upload-bytes: 5242880

ai:
  enabled: ${AI_ENABLED:true}
  base-url: ${AI_BASE_URL:https://open.bigmodel.cn/api/paas}
  completions-path: ${AI_COMPLETIONS_PATH:/v4/chat/completions}
  api-key: ${AI_API_KEY:}
  model: ${AI_MODEL:glm-4.7-flash}
  daily-limit: 40
  timeout-seconds: 60
~~~

- application-local.yml 进 .gitignore；只提交 application-local.yml.example。
- JWT_SECRET 生产必须显式设置，至少 32 字节；为空时启动失败（prod）。
- 不把任何密钥、数据库密码写进前端、README 或提交包。

## 7. 工程边界

### 7.1 后端

- 按功能分包：auth、user、pet、room、component、media、community、ai、admin。
- 每个功能内部允许 controller / service / mapper / entity / dto。
- common 只放跨功能基础设施：Result、异常、JWT、拦截器、WebConfig、存储配置。
- 功能之间通过 service 的公开方法或领域事件交互，不直接访问别人的 mapper。
- 不允许出现 40 个 service 全部堆在一个 service 包里的旧结构。

### 7.2 前端

- app 负责启动、路由、Provider。
- layouts 负责页面框架。
- pages 只做组合和路由级数据加载。
- features 拥有自己的业务 UI 和状态；api 负责域级 HTTP，queries 负责域级服务端状态。
- components/ui 无业务；components/pixel 无 API；components/room 只渲染。
- api 只做 HTTP；stores 只放客户端状态；queries 管服务端状态。
- 禁止页面直接 fetch；禁止 feature 之间 import 私有文件。

## 8. 关键数据流

### 8.1 普通请求

~~~text
Page/Feature
  → TanStack Query
  → api/http.ts (credentials: include)
  → Spring Controller
  → Service（事务/权限/校验）
  → Mapper
  → MySQL
  → JSON {code,message,data}
  → Query cache
~~~

### 8.2 AI 对话

~~~text
RoomPage
  → POST /api/ai/chat
  → PetChatService
  → 组装宠物人设 + 房间上下文 + 记忆 + 最近消息
  → Spring AI stream
  → SSE: meta → delta* → done/error
  → 前端逐字渲染
~~~

### 8.3 图片上传

~~~text
RoomPage
  → html-to-image 生成 PNG Blob
  → POST /api/media (multipart)
  → MediaService 校验/重编码/落盘
  → media_asset 元数据
  → 返回 mediaId + /media/{id}
  → 发布帖子时引用 mediaId
~~~

### 8.4 房间保存

~~~text
RoomPage
  → PUT /api/room/placements
  → RoomService 校验归属/版本/组件/边界/数量
  → 事务：更新 room.version + 替换 room_placement
  → 返回新版本/布局
~~~

## 9. 质量门禁

每次提交/构建至少通过：

- 前端：npm run check（vue-tsc strict，0 error）
- 前端：npm run test:unit -- --run
- 前端：npm run build
- 后端：mvn -f backend/pom.xml test
- 后端：mvn -f backend/pom.xml verify
- 构建产物：scripts/verify_artifacts.py 检查 index.html、assets、字体、sprites、workshop/scene 素材，并拒绝遗留 `videos/` 与本机配置
- E2E：Playwright 关键路径（登录、布置、保存、工坊发布、相机发布、点赞/使用）
- 视觉：1440×1000、1024×768、390×844 三档截图
- 安全：无密钥/本地配置进包；上传类型/大小校验；普通用户不能调管理接口

## 10. 依赖与许可

| 依赖 | 许可 | 用途 |
|---|---|---|
| Vue / Vue Router / Pinia | MIT | 前端框架 |
| TanStack Query | MIT | 服务端状态 |
| Reka UI | MIT | 无头组件 |
| VueUse | MIT | 组合式工具 |
| html-to-image | MIT | 相机截图 |
| Fusion Pixel | MIT | 像素字体 |
| Spring Boot / Spring AI | Apache-2.0 | 后端与 AI |
| MyBatis-Plus | Apache-2.0 | 数据访问 |
| Flyway | Apache-2.0 | 数据库迁移 |
| JJWT | Apache-2.0 | JWT |
| MySQL Connector/J | GPLv2 + FOSS Exception | MySQL 驱动 |
| Lombok | MIT | 减少样板代码 |
| H2 | MPL-2.0 / EPL-1.0 | 测试数据库 |

不直接复制 AGPL 项目（SillyTavern、AstrBot 等）的代码；只参考交互。  
所有第三方素材保留许可证；用户生成内容需要用户确认拥有权利。

## 11. 版本与 Git 约定

- 分支：main + feat/* + fix/*；不直接在 main 上堆大改。
- 提交信息：feat/fix/docs/refactor/test/chore + 简短中文/英文描述。
- 不提交：frontend/node_modules、frontend/dist、backend/target、uploads、application-local.yml、日志、测试产物。
- 每个里程碑一个可运行提交；重构与功能分开。
- 打包前检查 git status，避免把 dist、密钥、临时文件带进提交包。

## 12. 风险与工程应对

| 风险 | 应对 |
|---|---|
| 17 天做不完 | P0 先跑通；评论/收藏/人设卡后置；不做 3D |
| 像素编辑器复杂 | 只做 16×16/32×32、单图层、有限工具；不做动画帧 |
| 相机截图错位 | 用 html-to-image 对固定尺寸 DOM 截图；本地资源；先做 4:3 一种画幅 |
| 上传安全 | 只允许 PNG/JPEG，服务端重编码，限制大小/尺寸，随机文件名 |
| UGC 违规 | 举报、管理员下架、敏感词、限流；不开放匿名 |
| AI 限流/超时 | Noop/降级文案；超时提示；不阻塞房间/社区 |
| 房间保存冲突 | 轻量版本号；409 时提示刷新或覆盖自己的旧版本 |
| 移动端性能 | 限制 60 个放置物；图片懒加载；不做实时物理 |
