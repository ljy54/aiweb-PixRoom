# 05 · 后端骨架

日期：2026-11-03  
状态：设计稿  
目标：Spring Boot 单进程提供 JSON API、SSE、媒体文件、SPA 静态资源和数据库访问。

## 1. 原则

1. **按功能分包**，不把 40 个 service 堆在一个目录。
2. **Controller 薄、Service 厚、Mapper 只做 SQL**。
3. **所有写操作有权限、有校验、有事务**。
4. **服务端是权威**：宠物状态、房间、组件、点赞、审核都由后端计算。
5. **不引入微服务/Redis/对象存储**；MySQL + 本地磁盘足够。
6. **AI 可降级**：未配置 Key 或模型失败时，房间/社区/登录不受影响。
7. **媒体安全优先**：只接受白名单图片，服务端重编码，不直接信任扩展名。

## 2. 技术栈

| 项 | 选型 |
|---|---|
| Java | 17 |
| 框架 | Spring Boot 3.4.x |
| Web | Spring MVC |
| 数据 | MyBatis-Plus 3.5.x |
| 数据库 | MySQL 8 |
| 迁移 | Flyway |
| 鉴权 | JWT + HttpOnly Cookie |
| 密码 | BCrypt |
| AI | Spring AI 1.0.x，OpenAI 兼容 |
| 文件 | 本地文件系统 + media_asset 元数据 |
| 测试 | JUnit 5、MockMvc、H2；MySQL 集成可选 |
| 构建 | Maven，单 JAR |

## 3. 目录结构

~~~text
backend/
├─ pom.xml
└─ src/
   ├─ main/
   │  ├─ java/com/pixroom/
   │  │  ├─ PixRoomApplication.java
   │  │  ├─ common/
   │  │  │  ├─ api/
   │  │  │  │  ├─ Result.java
   │  │  │  │  ├─ PageResult.java
   │  │  │  │  └─ ErrorCode.java
   │  │  │  ├─ auth/
   │  │  │  │  ├─ AuthInterceptor.java
   │  │  │  │  ├─ JwtService.java
   │  │  │  │  ├─ CurrentUser.java
   │  │  │  │  └─ AdminOnly.java
   │  │  │  ├─ config/
   │  │  │  │  ├─ WebConfig.java
   │  │  │  │  ├─ SpaForwardController.java
   │  │  │  │  ├─ StorageProperties.java
   │  │  │  │  └─ AiProperties.java
   │  │  │  ├─ exception/
   │  │  │  │  ├─ BusinessException.java
   │  │  │  │  └─ GlobalExceptionHandler.java
   │  │  │  ├─ storage/
   │  │  │  │  └─ LocalFileStorage.java
   │  │  │  └─ util/
   │  │  │     ├─ Ids.java
   │  │  │     ├─ Time.java
   │  │  │     └─ Text.java
   │  │  ├─ auth/
   │  │  ├─ user/
   │  │  ├─ pet/
   │  │  ├─ room/
   │  │  ├─ component/
   │  │  ├─ media/
   │  │  ├─ community/
   │  │  ├─ ai/
   │  │  └─ admin/
   │  └─ resources/
   │     ├─ application.yml
   │     ├─ application-local.yml.example
   │     ├─ db/migration/
   │     │  ├─ V1__init.sql
   │     │  ├─ V2__seed_catalog.sql
   │     │  └─ V3__seed_demo_content.sql
   │     └─ static/                构建时生成
   └─ test/
      ├─ java/com/pixroom/
      └─ resources/
         ├─ application-test.yml
         └─ schema-h2.sql
~~~

## 4. 功能模块

每个功能内部统一：

~~~text
feature/
├─ XxxController.java
├─ XxxService.java
├─ XxxMapper.java
├─ entity/
├─ dto/
└─ vo/
~~~

### 4.1 auth

- 注册、登录、退出、当前用户。
- BCrypt 密码。
- 登录成功写 HttpOnly Cookie；不在响应体返回 token。
- 退出清除 Cookie。
- 登录失败统一文案，不区分用户名不存在/密码错误。

### 4.2 user

- 昵称、头像、简介。
- 公开资料只返回昵称、头像、简介；不返回邮箱/密码。
- 用户状态：ACTIVE / BANNED；BANNED 不能登录/发内容。

### 4.3 pet

- 一个用户一只宠物（第一版）。
- 创建：名称、物种、配色。
- 状态：饥饿、精力、心情、经验、等级、last_tick_at。
- 动作：FEED / PET / PLAY；服务端校验冷却、上限、奖励。
- 记忆：用户可见、可新增/删除；AI 只读用户允许的记忆。
- 离线计算：读取时按 last_tick_at 衰减，最多按 24 小时结算；不依赖定时任务。

### 4.4 room

- 一个用户一间主房间（第一版）；room 表 unique(user_id)。
- 房间尺寸固定 20×14；墙纸/地板风格字段。
- 放置：最多 60 个；坐标必须完整落在网格内；旋转 0/90/180/270；层 0–3。
- 保存：版本号乐观锁；事务内替换 placements；版本冲突返回 409。
- 复刻：从公开房间复制 placements，生成自己的 room；保留 source_room_id/source_user_id 展示。

### 4.5 component

- 像素组件：8–32 宽高，最多 16 色（index 0 透明），data 长度必须等于 width×height。
- 类别：FURNITURE / WALL / FLOOR / TOY。
- 元数据：名称、标签、锚点、占地、图层、可见性。
- 发布后不可变；编辑已发布组件 = 创建新的 remix 组件，remix_of 指向原组件，避免破坏别人房间。
- 草稿仅作者可见；发布进入 ACTIVE；管理员可 HIDDEN。
- 使用：公开组件加入 user_component 库存；自己的组件自动拥有。

### 4.6 media

- 只接受 PNG/JPEG（第一版）；最大 5MB；最大 4096×4096。
- 服务端用 ImageIO 解码、校验、重编码；去掉 EXIF；生成随机文件名。
- 存储路径：STORAGE_ROOT/yyyy/MM/uuid.png。
- 数据库只存元数据，不存 BLOB。
- 读取走 /media/{id} 控制器；校验可见性；设置 Content-Type 和缓存头。
- 删除：软删元数据；文件延迟清理；帖子删除不立即物理删文件。

### 4.7 community

- 帖子类型：ROOM / COMPONENT / MOMENT。
- 帖子字段：标题、文案、作者、关联房间/组件/媒体/宠物、状态、计数。
- Feed：按 created_at 倒序，游标分页；只返回 ACTIVE 且作者未封禁。
- 点赞：唯一键 (post_id,user_id)，重复点赞幂等；计数事务更新。
- 评论：长度 1–500；状态过滤；管理员可隐藏。
- 收藏：唯一键；个人收藏列表。
- 举报：目标类型 POST/COMPONENT/USER；原因枚举 + 补充；状态 OPEN/RESOLVED/REJECTED。
- 计数：like_count/comment_count 冗余字段；写操作事务内更新，定期可用 SQL 校对。

### 4.8 ai

- 复用 Spring AI 的 OpenAI 兼容客户端；接口抽象 AiModelClient。
- 真实模型需要服务端配置 AI_API_KEY；Key 只从环境变量/本机忽略文件读取，不返回前端。
- 未配置 Key 时使用 NoopModelClient；聊天接口返回明确降级/未配置状态。
- 无 Key/超时时提供本地规则回复：根据饥饿、精力、心情、房间标签、时间生成 3–5 句；UI 标注“离线陪伴模式”，不冒充模型。
- 场景：宠物聊天；以后可扩展房间评论、日记。
- 上下文：宠物人设、房间组件名称/标签、用户允许的记忆、最近 6 条消息、当前时间。
- 不做 RAG、不做图片生成、不做工具调用。
- SSE：meta → delta* → done/error；客户端断开时释放订阅。
- 限流：每用户每日 N 次；单用户单并发；输入长度 800 字。
- 安全：系统提示固定；用户输入包裹为数据；不执行模型给出的指令；输出由前端按纯文本/Markdown 安全渲染。

### 4.9 admin

- 管理员角色校验。
- 举报列表、帖子/组件隐藏/恢复、用户封禁（可选）。
- 所有管理操作记审计日志：操作人、目标、动作、时间。
- 管理接口不返回敏感字段。

## 5. 鉴权与安全

### 5.1 Cookie

- 名称：pixroom_token。
- HttpOnly、Path=/、SameSite=Lax；生产 Secure。
- Max-Age：7 天；JWT 内只放 userId、role、exp。
- 前端 fetch 统一 credentials: include；JS 读不到 token。

### 5.2 CSRF / Origin

- 对 POST/PUT/PATCH/DELETE 校验 Origin/Referer 是否属于 APP_ORIGIN。
- 开发允许 127.0.0.1:5173 和 localhost:5173；生产只允许配置的域名。
- 同源部署 + SameSite=Lax 作为第二层防护。
- 不使用 GET 做写操作。

### 5.3 权限

- AuthInterceptor 解析 Cookie，注入 userId/role。
- 需要登录的接口默认拦截；公开接口显式放行。
- 资源归属在 Service 内校验：房间、宠物、组件、帖子、媒体。
- 管理员接口双重校验：拦截器 + @AdminOnly。
- 不信任前端传的 userId；一律从当前登录用户取。

### 5.4 输入与输出

- DTO 使用 Jakarta Validation：长度、范围、枚举、正则。
- JSON 请求体限制大小；上传限制大小。
- 输出 DTO 不包含 password_hash、内部路径、密钥。
- 用户文本原样存储，前端插值渲染；如需 Markdown，必须走白名单渲染。
- 组件像素 JSON 校验维度/长度/颜色格式；拒绝 SVG/HTML。

### 5.5 限流

- 登录：IP + 用户名，5 次/分钟。
- 发帖：10 次/天；评论 50 次/天；上传 20 次/天。
- AI 聊天：服务器默认免费模型 40 次/天；用户自带 Key 不占每日额度；单用户并发 1。
- AI 首次互动台词与服务器免费模型共用每日额度；用户自带 Key 不计入。
- 限流用内存计数器即可（单机作业），不引入 Redis；重启清零可接受，文档写明。

## 6. 宠物状态计算

~~~text
read(pet, now):
  elapsed = min(now - last_tick_at, 24h)
  hunger = min(100, hunger + elapsed_hours * HUNGER_PER_HOUR)
  energy = clamp(energy + 睡觉时长 * SLEEP_ENERGY_PER_HOUR - 醒着时长 * ENERGY_PER_HOUR, 0, 100)
  mood = clamp(mood - elapsed_hours * MOOD_PER_HOUR, 0, 100)
  last_tick_at = now
~~~

- 参数放配置/常量，便于演示调整。
- 喂食：hunger -25，mood +5，exp +2；冷却 30 秒。
- 摸头：mood +3，exp +1；冷却 10 秒。
- 玩耍：energy -10，mood +8，exp +3；冷却 60 秒。
- 精力按作息结算：睡觉时段 23:00–06:00（与世界的 sleep 窗口一致）每小时 +12，其余时间每小时 -2；白天完成一次「歇一会儿」+20、夜里「安静睡觉」+30，同一活动事件只结算一次。
- 经验满级公式第一版简单：level = floor(exp / 100) + 1，上限 20。
- 动作日志 pet_action_log 记录类型、前后值、时间，用于防刷和报告。
- 「小鲸的一天」与后台运行记录按保留期自动清理（`pixroom.pet.retention-days`，默认 30 天）：到期分批删除终态 pet_plan（步骤级联）、非 ACTIVE 的 pet_thought、pet_ai_run、pet_model_usage、pet_action_log 和 pet_life_event（MILESTONE 保留），并回收失去事件引用的 pet_life_evidence、pet_memory_origin 行；进行中的计划与念头不动，每 6 小时一批。

## 7. 房间保存事务

~~~text
saveLayout(userId, roomId, request):
  room = roomMapper.selectByIdForUpdate(roomId)
  if room.userId != userId -> 403
  if room.version != request.version -> 409
  validate count <= 60
  validate each placement:
    component exists and (owner == userId or public ACTIVE)
    x/y within 0..width-1 / 0..height-1
    footprint within bounds
    layer in 0..3
    rotation in {0,90,180,270}
  delete room_placement where room_id
  batch insert new placements
  room.version++
  update room
  commit
~~~

- 保存使用事务 + 行锁，防止两个标签页互相覆盖。
- 409 返回当前版本和当前布局，前端提示“刷新或覆盖”。
- 不保存空组件/不存在的组件；不信任前端计算。

## 8. 组件校验

- width/height：8–32 的整数。
- palette：2–16 个颜色，格式 #RRGGBB；index 0 为透明。
- data：长度 = width*height；每个值 < palette.length。
- 名称：1–20 字；标签最多 5 个，每个 ≤12 字。
- 类别枚举；layer/rotation 枚举；footprint 1–4。
- 发布时生成 preview 用的 PNG/DataURL（服务端可选；第一版前端渲染）。
- 已发布组件不可直接改；编辑 = 新组件 + remix_of。
- 管理员隐藏后，已有房间里的引用仍保留，但社区不展示；房间渲染可显示占位。

## 9. 媒体上传流水线

1. 校验登录、Content-Length、文件数。
2. 读取前 16 字节判断真实类型；只允许 PNG/JPEG。
3. ImageIO 解码；拒绝损坏/超大像素。
4. 缩放到最大 1600px（保持比例）；转为 PNG/JPEG。
5. 写入 STORAGE_ROOT/yyyy/MM/uuid.ext；权限 0600。
6. 插入 media_asset（owner、kind、path、mime、width、height、bytes、sha256）。
7. 返回 mediaId 和 /media/{id}。
8. 失败清理临时文件；不把异常堆栈/路径返回给前端。

## 10. 社区与审核

- 帖子状态：ACTIVE / HIDDEN / REMOVED。
- 组件状态：DRAFT / ACTIVE / HIDDEN。
- 用户状态：ACTIVE / BANNED。
- Feed 只查 ACTIVE + 作者 ACTIVE + 组件 ACTIVE（组件帖）。
- 管理员隐藏时写审计日志；作者可在“我的”看到状态，但不能自行恢复。
- 举报去重：同一用户对同一目标 24 小时内只允许一次。
- 敏感词第一版用本地词表；命中进入人工审核或直接拒绝，策略可配置。
- 不开放匿名发帖；所有 UGC 有作者。

## 11. AI 集成

~~~text
PetChatService.stream(userId, request):
  pet = petService.getOwned(userId)
  room = roomService.getOwned(userId)
  memories = memoryService.listVisible(userId, limit=8)
  history = messageService.lastMessages(conversationId, 6)
  prompt = PromptBuilder.build(pet, room, memories, history, request.message)
  quota.check(userId)
  flux = modelClient.stream(system, prompt)
  SSE meta -> delta* -> done
  persist user/assistant messages
~~~

- 模型不可用时返回 1001，不抛 500。
- 429/5xx 重试 1 次，仍失败返回可读提示。
- 输出长度限制 800 tokens；输入 800 字。
- 不记录 API Key；AI 调用日志只记 model、耗时、token、状态。

## 12. SPA 与静态资源

- Spring Boot 同时提供 API 和 SPA。
- /assets/** 从 classpath:/static/assets/ 读取。
- /media/** 由 MediaController 提供，不走静态资源。
- 其他非 API 路径 forward:/index.html。
- index.html 不缓存；assets 长缓存。
- 404 API 返回 JSON，不返回 HTML。

## 13. 配置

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

- application-local.yml 不提交；只提交 example。
- 生产环境 JWT_SECRET 必须设置；缺失时启动失败。
- 上传目录必须可写；启动时创建并检查。

## 14. 事务与并发

| 操作 | 事务 | 并发控制 |
|---|---|---|
| 注册 | 是 | username 唯一键 |
| 保存房间 | 是 | room.version 乐观锁 + SELECT FOR UPDATE |
| 发布组件 | 是 | 作者 + 状态 |
| 点赞 | 是 | (post_id,user_id) 唯一键 |
| 评论 | 是 | 帖子存在且 ACTIVE |
| 使用组件 | 是 | (user_id,component_id) 唯一键 |
| 管理下架 | 是 | 管理员权限 + 审计 |

- 计数更新与业务写入同事务；失败回滚。
- 重复请求用唯一键保证幂等，不依赖前端防抖。

## 15. 测试

### 15.1 单元

- PetStateCalculator：离线衰减、上限、冷却、等级。
- ComponentValidator：尺寸、颜色、data 长度、footprint。
- RoomValidator：越界、层、旋转、数量、组件可见性。
- PromptBuilder：预算、记忆截断、注入清洗。
- JwtService：过期、签名、角色。

### 15.2 Web / 集成

- Auth：注册/登录/Cookie/退出/401。
- Room：保存/刷新/版本冲突/越权。
- Component：发布/编辑生成 remix/隐藏。
- Media：类型伪造、超大、损坏、路径穿越。
- Community：点赞幂等、评论、举报、管理员隐藏。
- AI：未配置 Key、超时、空流、SSE 顺序。
- SPA fallback：/room 返回 index，/api/unknown 返回 JSON 404。

### 15.3 数据

- Flyway 从空库迁移成功。
- schema.sql 与 migration 结果一致（报告说明）。
- H2 测试库与 MySQL 关键类型差异记录。

## 16. 日志与观测

- 每个请求生成 requestId，返回头 X-Request-Id。
- 记录方法、路径、状态、耗时；不记录密码、Cookie、AI Key。
- AI 调用记录：userId、model、耗时、token、状态；不记录完整提示词/答案（隐私）。
- 管理操作审计日志：adminId、targetType、targetId、action、time。
- 错误日志带 requestId，前端提示同一 ID 便于排查。

## 17. 服务接口示意

~~~java
public interface PetService {
    PetVO getOwned(long userId);
    PetVO act(long userId, PetAction action);
    List<PetMemoryVO> memories(long userId);
    void addMemory(long userId, MemoryCreateRequest request);
    void deleteMemory(long userId, long memoryId);
}

public interface RoomService {
    RoomVO getOwned(long userId);
    RoomVO saveLayout(long userId, RoomLayoutRequest request);
    RoomVO remix(long userId, long sourceRoomId);
}

public interface ComponentService {
    ComponentVO create(long userId, ComponentCreateRequest request);
    ComponentVO publish(long userId, long componentId);
    ComponentVO get(long componentId, Long viewerId);
    void use(long userId, long componentId);
    PageResult<ComponentVO> list(ComponentQuery query, Long viewerId);
}

public interface MediaService {
    MediaVO store(long userId, MultipartFile file, MediaKind kind);
    Resource load(long mediaId);
}

public interface PostService {
    PageResult<PostVO> feed(FeedQuery query, long viewerId);
    PostVO create(long userId, PostCreateRequest request);
    void like(long userId, long postId);
    void unlike(long userId, long postId);
    void report(long userId, ReportCreateRequest request);
}
~~~

## 18. 后端不做的事

- 不做微服务、消息队列、Redis、Elasticsearch。
- 不做对象存储、CDN；本地磁盘 + 控制器足够。
- 不做 WebSocket；SSE 只用于 AI 流式。
- 不做 3D 资产处理。
- 不做 AI 图像生成/模型训练。
- 不做复杂推荐算法；Feed 按时间/热度简单排序。
- 不把权限只放前端。
- 不在日志/响应中输出密钥或完整 Cookie。
