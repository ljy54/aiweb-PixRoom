# 06 · 数据模型

日期：2026-11-03  
状态：基线 V1–V11 已实现；**现状迁移到 V27**（V12–V27 见 §12）

数据库：MySQL 8，utf8mb4，InnoDB

迁移：Flyway 管理；database/schema.sql 为提交/报告用的结构快照。

## 1. 设计原则

1. 用户、宠物、房间、组件、帖子、媒体是独立聚合，靠外键和状态关联。
2. 公共内容用 status/visibility 控制，不靠物理删除。
3. 房间放置物规范化存储，不用一整块 layout JSON，便于校验、统计和报告。
4. 组件像素用 JSON 存调色板 + 索引数组，不存 SVG，不存可执行内容。
5. 计数字段冗余在帖子表，事务内更新；唯一键保证点赞/收藏幂等。
6. 所有时间用 DATETIME(3)，默认 CURRENT_TIMESTAMP(3)。
7. 字符集 utf8mb4；排序规则 utf8mb4_0900_ai_ci。
8. 不上来就分库分表；单库 + 合理索引足够。

## 2. ERD

~~~mermaid
erDiagram
  app_user ||--|| pet : owns
  app_user ||--|| room : owns
  pet ||--o{ pet_memory : remembers
  pet ||--o{ pet_action_log : acts
  pet ||--o{ pet_life_event : lives
  app_user ||--|| pet_relationship : relates
  pet ||--o{ pet_diary : diary
  app_user ||--o{ pet_interaction_line : lines
  app_user ||--|| user_ai_setting : configures
  app_user ||--|| private_world : owns
  app_user ||--o{ world_souvenir : keeps
  room ||--o{ room_placement : contains
  app_user ||--o{ pixel_component : authors
  pixel_component ||--o{ room_placement : placed_as
  app_user ||--o{ user_component : owns
  pixel_component ||--o{ user_component : in_inventory
  app_user ||--o{ media_asset : uploads
  app_user ||--o{ community_post : publishes
  community_post }o--o| room : references
  community_post }o--o| pixel_component : references
  community_post }o--o| media_asset : has_cover
  community_post ||--o{ post_like : liked_by
  community_post ||--o{ post_comment : has
  community_post ||--o{ post_collect : collected_by
  app_user ||--o{ content_report : reports
  app_user ||--o{ ai_conversation : chats
  ai_conversation ||--o{ ai_message : contains
~~~

## 3. 表清单

| 表 | 作用 | MVP |
|---|---|---|
| app_user | 账号与资料 | 是 |
| pet | 宠物主体与状态 | 是 |
| pet_memory | 长期记忆 | 是 |
| pet_action_log | 喂食/摸头/玩耍日志 | 是 |
| pet_life_event | 宠物真实生活事件（V9） | P1 |
| private_world | 私人世界聚合状态（V10，版本化 JSON） | P2 |
| world_souvenir | 海边纪念品到组件的映射（V11） | P2 |
| pet_relationship | 宠物与主人关系状态（V8） | P1 |
| pet_diary | 用户手写养宠日记（V4） | P1 |
| user_ai_setting | 用户自带模型配置（V4，加密） | P1 |
| pet_interaction_line | 首次互动台词缓存（V7） | P1 |
| room | 房间主体 | 是 |
| room_placement | 房间放置物 | 是 |
| pixel_component | 用户像素组件 | 是 |
| user_component | 用户组件库存 | 是 |
| media_asset | 上传图片元数据 | 是 |
| community_post | 社区帖子 | 是 |
| post_like | 点赞 | 是 |
| post_comment | 评论 | P1 |
| post_collect | 收藏 | P1 |
| content_report | 举报 | 是 |
| ai_conversation | AI 会话 | 是 |
| ai_message | AI 消息 | 是 |

V1..V11 共 23 张应用表（不含 `flyway_schema_history`）。

## 4. 表结构

### 4.1 app_user

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | BIGINT | PK, AUTO_INCREMENT | 用户 ID |
| username | VARCHAR(40) | NOT NULL, UNIQUE | 登录名，3–40 |
| password_hash | VARCHAR(100) | NOT NULL | BCrypt |
| nickname | VARCHAR(40) | NOT NULL | 展示名 |
| avatar_media_id | BIGINT | NULL | 头像媒体 |
| bio | VARCHAR(160) | NULL | 简介 |
| role | VARCHAR(16) | NOT NULL DEFAULT 'USER' | USER/ADMIN |
| status | VARCHAR(16) | NOT NULL DEFAULT 'ACTIVE' | ACTIVE/BANNED |
| created_at | DATETIME(3) | NOT NULL | 创建 |
| updated_at | DATETIME(3) | NOT NULL | 更新 |

索引：uk_user_username(username)，idx_user_status(status)。

### 4.2 pet

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | BIGINT | PK | 宠物 ID |
| user_id | BIGINT | NOT NULL, UNIQUE, FK app_user | 主人 |
| name | VARCHAR(20) | NOT NULL | 宠物名 |
| species | VARCHAR(20) | NOT NULL DEFAULT 'WHALE' | 第一版原创鲸 |
| palette_json | JSON | NOT NULL | 配色 |
| level | INT | NOT NULL DEFAULT 1 | 1–20 |
| exp | INT | NOT NULL DEFAULT 0 | 经验 |
| mood | INT | NOT NULL DEFAULT 70 | 0–100 |
| energy | INT | NOT NULL DEFAULT 80 | 0–100 |
| hunger | INT | NOT NULL DEFAULT 20 | 0–100 |
| last_tick_at | DATETIME(3) | NOT NULL | 上次结算 |
| last_feed_at | DATETIME(3) | NULL | 喂食冷却 |
| last_pet_at | DATETIME(3) | NULL | 摸头冷却 |
| last_play_at | DATETIME(3) | NULL | 玩耍冷却 |
| created_at | DATETIME(3) | NOT NULL | 创建 |
| updated_at | DATETIME(3) | NOT NULL | 更新 |

索引：uk_pet_user(user_id)。

### 4.3 pet_memory

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | BIGINT | PK | 记忆 ID |
| pet_id | BIGINT | NOT NULL, FK pet | 宠物 |
| user_id | BIGINT | NOT NULL, FK app_user | 冗余，便于权限 |
| type | VARCHAR(16) | NOT NULL | GOAL/PREFERENCE/EVENT/FACT |
| content | VARCHAR(500) | NOT NULL | 记忆内容 |
| source | VARCHAR(16) | NOT NULL DEFAULT 'USER' | USER/AI |
| visibility | VARCHAR(16) | NOT NULL DEFAULT 'AI' | AI/PRIVATE |
| created_at | DATETIME(3) | NOT NULL | 创建 |

索引：idx_memory_pet(pet_id, created_at)，idx_memory_user(user_id)。

### 4.4 pet_action_log

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | BIGINT | PK | 日志 ID |
| pet_id | BIGINT | NOT NULL, FK pet | 宠物 |
| user_id | BIGINT | NOT NULL, FK app_user | 用户 |
| action | VARCHAR(16) | NOT NULL | FEED/PET/PLAY |
| delta_exp | INT | NOT NULL DEFAULT 0 | 本次经验 |
| created_at | DATETIME(3) | NOT NULL | 时间 |

索引：idx_action_pet(pet_id, created_at)，idx_action_user(user_id, created_at)。

### 4.5 room

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | BIGINT | PK | 房间 ID |
| user_id | BIGINT | NOT NULL, UNIQUE, FK app_user | 主人 |
| name | VARCHAR(40) | NOT NULL | 房间名 |
| width | INT | NOT NULL DEFAULT 20 | 固定 20 |
| height | INT | NOT NULL DEFAULT 14 | 固定 14 |
| wall_style | VARCHAR(32) | NOT NULL DEFAULT 'night' | 墙纸 |
| floor_style | VARCHAR(32) | NOT NULL DEFAULT 'wood' | 地板 |
| version | INT | NOT NULL DEFAULT 1 | 乐观锁 |
| visibility | VARCHAR(16) | NOT NULL DEFAULT 'PRIVATE' | PRIVATE/PUBLIC |
| source_room_id | BIGINT | NULL | 复刻来源 |
| source_user_id | BIGINT | NULL | 原作者 |
| created_at | DATETIME(3) | NOT NULL | 创建 |
| updated_at | DATETIME(3) | NOT NULL | 更新 |

索引：uk_room_user(user_id)，idx_room_public(visibility, updated_at)。

### 4.6 room_placement

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | BIGINT | PK | 放置 ID |
| room_id | BIGINT | NOT NULL, FK room | 房间 |
| component_id | BIGINT | NOT NULL, FK pixel_component | 组件 |
| x | INT | NOT NULL | 0..width-1 |
| y | INT | NOT NULL | 0..height-1 |
| layer | TINYINT | NOT NULL DEFAULT 3 | 0–3 |
| rotation | SMALLINT | NOT NULL DEFAULT 0 | 0/90/180/270 |
| z_index | INT | NOT NULL DEFAULT 0 | 同层排序 |
| created_at | DATETIME(3) | NOT NULL | 创建 |

索引：idx_placement_room(room_id, layer, z_index)，idx_placement_component(component_id)。
约束：同一房间最多 60 行由应用层校验；x/y/rotation/layer 由应用层校验。

### 4.7 pixel_component

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | BIGINT | PK | 组件 ID |
| author_id | BIGINT | NOT NULL, FK app_user | 作者 |
| name | VARCHAR(20) | NOT NULL | 名称 |
| category | VARCHAR(16) | NOT NULL | FURNITURE/WALL/FLOOR/TOY |
| width | INT | NOT NULL | 8–32 |
| height | INT | NOT NULL | 8–32 |
| palette_json | JSON | NOT NULL | 2–16 色 |
| pixels_json | JSON | NOT NULL | 索引数组 |
| anchor_x | INT | NOT NULL DEFAULT 0 | 锚点 |
| anchor_y | INT | NOT NULL DEFAULT 0 | 锚点 |
| footprint_w | INT | NOT NULL DEFAULT 1 | 1–4 |
| footprint_h | INT | NOT NULL DEFAULT 1 | 1–4 |
| layer | TINYINT | NOT NULL DEFAULT 3 | 0–3 |
| tags_json | JSON | NULL | 最多 5 个 |
| visibility | VARCHAR(16) | NOT NULL DEFAULT 'PRIVATE' | PRIVATE/PUBLIC |
| status | VARCHAR(16) | NOT NULL DEFAULT 'DRAFT' | DRAFT/ACTIVE/HIDDEN |
| remix_of | BIGINT | NULL, FK pixel_component | 来源组件 |
| usage_count | INT | NOT NULL DEFAULT 0 | 被使用次数 |
| created_at | DATETIME(3) | NOT NULL | 创建 |
| updated_at | DATETIME(3) | NOT NULL | 更新 |

索引：idx_component_public(status, visibility, category, created_at)，idx_component_author(author_id, status)，idx_component_remix(remix_of)。

### 4.8 user_component

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | BIGINT | PK | 记录 ID |
| user_id | BIGINT | NOT NULL, FK app_user | 用户 |
| component_id | BIGINT | NOT NULL, FK pixel_component | 组件 |
| source | VARCHAR(16) | NOT NULL | CREATED/IMPORTED/REMIX |
| created_at | DATETIME(3) | NOT NULL | 加入时间 |

索引：uk_user_component(user_id, component_id)，idx_uc_component(component_id)。

### 4.9 media_asset

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | BIGINT | PK | 媒体 ID |
| owner_id | BIGINT | NOT NULL, FK app_user | 上传者 |
| kind | VARCHAR(20) | NOT NULL | AVATAR/POST/ROOM_SNAPSHOT |
| storage_path | VARCHAR(255) | NOT NULL | 相对路径，不暴露 |
| mime | VARCHAR(40) | NOT NULL | image/png, image/jpeg |
| width | INT | NOT NULL | 像素宽 |
| height | INT | NOT NULL | 像素高 |
| bytes | INT | NOT NULL | 文件大小 |
| sha256 | CHAR(64) | NOT NULL | 去重/校验 |
| visibility | VARCHAR(16) | NOT NULL DEFAULT 'PUBLIC' | PUBLIC/PRIVATE |
| status | VARCHAR(16) | NOT NULL DEFAULT 'ACTIVE' | ACTIVE/DELETED |
| created_at | DATETIME(3) | NOT NULL | 创建 |

索引：idx_media_owner(owner_id, created_at)，idx_media_sha(sha256)。

### 4.10 community_post

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | BIGINT | PK | 帖子 ID |
| user_id | BIGINT | NOT NULL, FK app_user | 作者 |
| type | VARCHAR(16) | NOT NULL | ROOM/COMPONENT/MOMENT |
| title | VARCHAR(60) | NOT NULL | 标题 |
| caption | VARCHAR(500) | NULL | 文案 |
| room_id | BIGINT | NULL, FK room | 关联房间 |
| component_id | BIGINT | NULL, FK pixel_component | 关联组件 |
| media_id | BIGINT | NULL, FK media_asset | 封面/瞬间图 |
| pet_id | BIGINT | NULL, FK pet | 出镜宠物 |
| source_post_id | BIGINT | NULL | 复刻/引用来源 |
| status | VARCHAR(16) | NOT NULL DEFAULT 'ACTIVE' | ACTIVE/HIDDEN/REMOVED |
| like_count | INT | NOT NULL DEFAULT 0 | 冗余 |
| comment_count | INT | NOT NULL DEFAULT 0 | 冗余 |
| collect_count | INT | NOT NULL DEFAULT 0 | 冗余 |
| created_at | DATETIME(3) | NOT NULL | 发布 |
| updated_at | DATETIME(3) | NOT NULL | 更新 |

索引：idx_post_feed(status, created_at, id)，idx_post_user(user_id, created_at)，idx_post_component(component_id)，idx_post_room(room_id)。

### 4.11 post_like

| 字段 | 类型 | 约束 |
|---|---|---|
| post_id | BIGINT | PK, FK community_post |
| user_id | BIGINT | PK, FK app_user |
| created_at | DATETIME(3) | NOT NULL |

主键：(post_id, user_id)。索引：idx_like_user(user_id, created_at)。

### 4.12 post_comment

| 字段 | 类型 | 约束 |
|---|---|---|
| id | BIGINT | PK |
| post_id | BIGINT | NOT NULL, FK community_post |
| user_id | BIGINT | NOT NULL, FK app_user |
| content | VARCHAR(500) | NOT NULL |
| status | VARCHAR(16) | NOT NULL DEFAULT 'ACTIVE' |
| created_at | DATETIME(3) | NOT NULL |

索引：idx_comment_post(post_id, status, created_at)，idx_comment_user(user_id, created_at)。

### 4.13 post_collect

| 字段 | 类型 | 约束 |
|---|---|---|
| post_id | BIGINT | PK, FK community_post |
| user_id | BIGINT | PK, FK app_user |
| created_at | DATETIME(3) | NOT NULL |

主键：(post_id, user_id)。索引：idx_collect_user(user_id, created_at)。

### 4.14 content_report

| 字段 | 类型 | 约束 |
|---|---|---|
| id | BIGINT | PK |
| reporter_id | BIGINT | NOT NULL, FK app_user |
| target_type | VARCHAR(16) | NOT NULL |
| target_id | BIGINT | NOT NULL |
| reason | VARCHAR(32) | NOT NULL |
| detail | VARCHAR(500) | NULL |
| status | VARCHAR(16) | NOT NULL DEFAULT 'OPEN' |
| handled_by | BIGINT | NULL |
| handled_at | DATETIME(3) | NULL |
| created_at | DATETIME(3) | NOT NULL |

索引：idx_report_status(status, created_at)，idx_report_target(target_type, target_id)，idx_report_reporter(reporter_id, created_at)。

### 4.15 ai_conversation

| 字段 | 类型 | 约束 |
|---|---|---|
| id | BIGINT | PK |
| user_id | BIGINT | NOT NULL, FK app_user |
| pet_id | BIGINT | NULL, FK pet |
| scene | VARCHAR(16) | NOT NULL DEFAULT 'PET_CHAT' |
| title | VARCHAR(80) | NULL |
| created_at | DATETIME(3) | NOT NULL |
| updated_at | DATETIME(3) | NOT NULL |

索引：idx_ai_conv_user(user_id, updated_at)。

### 4.16 ai_message

| 字段 | 类型 | 约束 |
|---|---|---|
| id | BIGINT | PK |
| conversation_id | BIGINT | NOT NULL, FK ai_conversation |
| role | VARCHAR(10) | NOT NULL |
| content | TEXT | NOT NULL |
| model | VARCHAR(60) | NULL |
| prompt_tokens | INT | NULL |
| completion_tokens | INT | NULL |
| latency_ms | INT | NULL |
| status | VARCHAR(16) | NOT NULL DEFAULT 'OK' |
| created_at | DATETIME(3) | NOT NULL |

索引：idx_ai_msg_conv(conversation_id, id)。

> V4/V7/V8 新增的 `pet_diary`、`user_ai_setting`、`pet_interaction_line`、`pet_relationship` 分别在
> [12-user-ai-and-pet-diary.md](12-user-ai-and-pet-diary.md) 与 [15-memory-and-relationship.md](15-memory-and-relationship.md) 说明；
> 下面只展开 V9 新增的生活事件表。

### 4.17 pet_life_event（V9；V10 扩展记忆同步）

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| id | BIGINT | PK, AUTO_INCREMENT | 事件 ID |
| user_id | BIGINT | NOT NULL, FK app_user | 归属用户 |
| pet_id | BIGINT | NOT NULL, FK pet | 归属宠物 |
| scene | VARCHAR(16) | NOT NULL DEFAULT 'HOME' | HOME/GARDEN 等 |
| event_type | VARCHAR(24) | NOT NULL | FEED/PET/PLAY/EXPLORE/CHAT/ROOM_EDIT/MILESTONE |
| origin | VARCHAR(16) | NOT NULL | ACTION/CLIENT/SYSTEM |
| title | VARCHAR(80) | NOT NULL | 时间线标题 |
| detail | VARCHAR(300) | NULL | 短说明，不存长文 |
| component_id | BIGINT | NULL, FK pixel_component ON DELETE SET NULL | 关联物件 |
| dedupe_key | CHAR(64) | NOT NULL | 幂等键，如 ACTION:FEED:2026-11-04 |
| memory_state | VARCHAR(16) | NOT NULL DEFAULT 'SKIPPED' | PENDING/WRITTEN/SKIPPED/DELETED |
| memory_id | BIGINT | NULL | 对应 pet_memory，删除后保留墓碑 |
| occurred_at | DATETIME(3) | NOT NULL | 真实发生时间 |
| created_at | DATETIME(3) | NOT NULL | 入库时间 |

约束与索引：

- 唯一键 `uk_life_dedupe(user_id, dedupe_key)`：同一用户同一天同一种动作只留一条；探索按组件+日期去重。
- `idx_life_user_time(user_id, occurred_at)`：按天/最近查询。
- `idx_life_pet_time(pet_id, occurred_at)`：宠物维度回看。
- `event_type` 不在数据库写 CHECK：生活事件类型会随玩法扩展，校验放在服务层，避免每次加类型都改表。
- 事件是事实源；`pet_memory` 是由事件/聊天派生的记忆，`pet_diary` 是用户手写内容，三者不互相覆盖。
- V10 起 `memory_state/memory_id` 让世界事件严格幂等写记忆；用户删除记忆后 `memory_state=DELETED`，重试不会复活。
- V10 扩展 `pet_memory.source` 合法值为 USER/AI/WORLD/SYSTEM；世界事件使用 WORLD，不再冒充 AI。

### 4.18 private_world / world_souvenir（V10/V11）

私人世界用“每用户一行、版本化 JSON”保存聚合状态，而不是把场景、摆设、提案拆成六张表。首版每个世界只有 3 个 20×14 场景、少量对象，单行锁即可保证同意、装饰和计数在一次事务中一致。

| 表 | 关键字段 | 说明 |
|---|---|---|
| private_world | user_id PK, version, state_json | state_json 保存 actor、placements、proposals、每日计数、冷却、readEvidence、starNights 等；version 每次变更 +1 |
| world_souvenir | user_id, template, component_id | 海边发现物到私有像素组件的唯一映射；同一模板不重复发组件 |

`private_world` 的 JSON 只存世界内部状态；生活事件仍写 `pet_life_event` 并按用户/时间索引，便于聊天、时间线和记忆派生。JSON 中的稳定对象 ID（场景、摆设、提案）不因保存而改变。

## 5. 枚举

| 枚举 | 值 |
|---|---|
| user.role | USER / ADMIN |
| user.status | ACTIVE / BANNED |
| pet_memory.type | GOAL / PREFERENCE / EVENT / FACT |
| pet_memory.source | USER / AI / WORLD / SYSTEM |
| pet_life_event.event_type | FEED / PET / PLAY / EXPLORE / CHAT / ROOM_EDIT / MILESTONE / TRAVEL / READ / LOOK_PLANTS / STARGAZE / WATCH_WAVES / COLLECT_SHELL / AUTO_DECORATE / BUILD_COMPLETE / OFFLINE_NOTE |
| pet_life_event.origin | ACTION / CLIENT / SYSTEM / WORLD |
| pet_action.action | FEED / PET / PLAY |
| room.visibility | PRIVATE / PUBLIC |
| component.category | FURNITURE / WALL / FLOOR / TOY |
| component.visibility | PRIVATE / PUBLIC |
| component.status | DRAFT / ACTIVE / HIDDEN |
| media.kind | AVATAR / POST / ROOM_SNAPSHOT |
| post.type | ROOM / COMPONENT / MOMENT |
| post.status | ACTIVE / HIDDEN / REMOVED |
| report.status | OPEN / RESOLVED / REJECTED |
| ai_message.role | user / assistant |
| ai_message.status | OK / FAILED / ABORTED |

## 6. 像素 JSON

### 6.1 组件

~~~json
{
  "width": 16,
  "height": 16,
  "palette": ["#00000000", "#171a21", "#f2c14e", "#f2836b", "#8fd3c7"],
  "data": [0, 0, 1, 1, 2, 2]
}
~~~

- palette[0] 为透明；最多 16 色。
- data 长度必须为 width × height；值在 0..palette.length-1。
- 颜色统一 #RRGGBB 或 #RRGGBBAA；服务端校验。
- 不使用 SVG/HTML/远程 URL。

### 6.2 宠物配色

~~~json
{
  "body": "#8fd3c7",
  "belly": "#f4f1e8",
  "accent": "#7aa7ff",
  "eye": "#171a21"
}
~~~

## 7. 索引与查询

| 查询 | 索引 |
|---|---|
| Feed 最新 | idx_post_feed(status, created_at, id) |
| 用户帖子 | idx_post_user(user_id, created_at) |
| 组件广场 | idx_component_public(status, visibility, category, created_at) |
| 我的组件 | idx_component_author(author_id, status) |
| 房间放置 | idx_placement_room(room_id, layer, z_index) |
| 评论 | idx_comment_post(post_id, status, created_at) |
| 举报工作台 | idx_report_status(status, created_at) |
| 用户库存 | uk_user_component(user_id, component_id) |
| AI 会话 | idx_ai_conv_user(user_id, updated_at) |

## 8. 删除与状态

- 不物理删除用户；BANNED 后隐藏其公开内容。
- 帖子删除 = status REMOVED；作者“我的”里可见状态。
- 组件删除 = status HIDDEN/REMOVED；房间引用保留，社区不再展示。
- 房间删除第一版不做；用户只有一间。
- media_asset 软删；文件延迟清理；不在请求线程里删大文件。
- 点赞/收藏取消是物理删除对应行；计数同事务减 1。
- 管理员操作写审计日志；审计日志表可在 P1 增加 admin_audit_log。

## 9. 种子数据

- V2__seed_catalog.sql：24 个官方像素组件，覆盖家具/墙饰/地板/玩具；作者为官方账号。
- V6__seed_cake.sql：新增 1 个「草莓蛋糕」（组件 id=25）与 demo 房间放置，官方组件共 25 个；演示用，不影响 V2 的 24 个目录。
- V3__seed_demo_content.sql：3 个官方房间模板、3 条官方示例帖子；不伪造点赞/评论。
- 演示账号只在开发环境 seed；生产通过环境变量创建管理员。
- 官方组件标注 OFFICIAL 标签；用户可引用，但不可编辑官方原件。

## 10. 迁移与提交

- Flyway V1__init.sql 是唯一建表源；V2/V3/V5/V6 是种子，V4/V7/V8/V9/V10/V11 是新增表结构/字段。
- database/schema.sql 用 mysqldump --no-data 导出，供报告和答辩展示，不作为运行源。
- 每次变更加新 migration，不修改已执行的历史文件。
- 提交前在空库跑一次 Flyway + 启动；确保 schema 与代码一致。

## 11. 容量与限制

- 单用户：1 宠物、1 房间、≤60 放置、≤200 自建组件、≤20 媒体/天。
- Feed：每页 20，游标分页。
- 组件像素 JSON：≤32×32，文本 ≤8KB。
- 帖子文案 ≤500 字；评论 ≤500 字；记忆 ≤500 字。
- 图片：≤5MB，≤4096×4096，服务端缩放到 ≤1600px。
- 这些限制同时在前端提示、后端校验、数据库字段长度三层落地。

## 12. V12–V27 增补（2026-11 现状）

V1–V11 之后新增 16 个迁移，均已在开发库应用；权威结构以 Flyway 与 `database/schema.sql` 为准：

| 迁移 | 内容 |
|---|---|
| V12 | `pet_life_runtime`：自主生活运行时（唤醒时间、租约、修订号） |
| V13 | 宠物活跃度三档（`activity_level`） |
| V14 | `pet_daily_reflection`：每日回顾 |
| V15 | `pet_model_usage`：模型用量 |
| V16 | 计划步骤类型补充 |
| V17 | 小屋 24×16 网格迁移 |
| V18 | 小屋种子家具 |
| V19 | 场景部件、交互点、调色板覆盖（`pixel_component_part` 等） |
| V20 | 宠物双形态与人设字段（`pet.form/appearance/persona`） |
| V21 | 工坊模板 |
| V22 | 模板部件色槽 |
| V23 | 多部件家具模板 |
| V24 | 共同活动：`user_media`、`shared_activity`、`activity_event`、`activity_reflection`、`pet_ai_run` 视觉/Token、`pet_diary.draft` |
| V25 | 读书：`book`、`book_chapter` |
| V26 | 观星：`shared_activity.ref_id` 允许空 |
| V27 | `photo_interpretation`：照片解读历史 |

共同活动的接口与行为见 [22 · 共同活动](22-shared-activities.md)。
