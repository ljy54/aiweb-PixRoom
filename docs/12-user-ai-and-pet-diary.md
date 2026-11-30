# 12 · 用户自带模型接入与养宠日记

日期：2026-11-04  
状态：已实现并通过 API 冒烟 / 浏览器 E2E。

## 1. 用户自带模型 Key

### 1.1 目标

用户可以在「宠物档案 → 模型设置」或「房间 → 聊天 → 模型设置」里填写自己的模型服务，不再依赖修改后端配置文件。未配置时回退服务器默认模型；两者都不可用时进入离线陪伴模式。

### 1.2 数据表：user_ai_setting

| 字段 | 类型 | 说明 |
|---|---|---|
| user_id | BIGINT PK | 用户，一人一条 |
| provider | VARCHAR(20) | ZHIPU / DEEPSEEK / OPENAI / OLLAMA / CUSTOM |
| base_url | VARCHAR(255) | OpenAI 兼容 API 根地址 |
| completions_path | VARCHAR(120) | 补全路径，如 /v4/chat/completions |
| model | VARCHAR(60) | 模型名 |
| supports_vision | TINYINT(1) NULL | 用户对图片能力的显式覆盖；NULL = 按模型列表/名称自动判断 |
| api_key_cipher | VARCHAR(512) | AES-256-GCM 密文（IV + 密文 Base64） |
| api_key_mask | VARCHAR(16) | 只保留末四位，用于界面展示 |
| created_at / updated_at | DATETIME(3) | 时间 |

主密钥来自环境变量 APP_DATA_SECRET（缺省回退 JWT_SECRET），代码见 AiKeyCipher；接口、日志、前端均不出现明文 Key。

### 1.3 接口

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | /api/ai/setting | 当前用户配置；无配置返回 configured=false + 服务端默认预填值 |
| PUT | /api/ai/setting | 保存配置；apiKey 留空表示保留旧 Key |
| DELETE | /api/ai/setting | 清除用户配置 |
| POST | /api/ai/test | 用当前生效配置做一次最小连通性测试 |
| POST | /api/ai/models | 读取当前 Key（或请求里临时 Key）可用的模型列表；不保存配置 |
| GET | /api/ai/status | 增加 source：USER / SERVER / OFFLINE；supportsVision 表示当前实际图片能力 |

### 1.4 模型自动识别与图片能力

- AI 接入设置打开后会用已保存的 Key 自动读取一次 `/models`（或手填 Key 后点「自动识别模型」）；解析 OpenAI 兼容的 `data[].id` 与 Ollama `/api/tags` 的 `models[].name`。
- 模型列表路径由补全路径推导：`/v4/chat/completions` → `/v4/models`、`/v1/chat/completions` → `/v1/models`；无法推导时用 `/models`。服务商不支持列表接口时提示手填，不影响保存。
- 图片能力优先级：`supports_vision` 显式覆盖 → 模型列表里的能力字段（vision/image）→ 模型名启发式。设置页会把识别到的能力写入保存配置；未显式保存时，后端首次建客户端会用短超时探测一次模型列表，探测失败安静回退名称判断。
- 看图回复放宽为「JSON 的 comment 或纯文本都可用」；视觉模型不按 JSON 输出时仍能说话，tts 缺失用默认语气。

### 1.5 客户端选择与降级

UserAiSettingService.resolve(userId) 的优先级：用户配置 → 服务器默认 → 离线。模型 429、超时、空回复或连接失败时，PetChatService 自动发送 fallback SSE 事件并流式输出本地规则回复，UI 标注「离线陪伴模式」。

每日额度只限制**服务器默认的免费模型**；使用用户自带 Key（source=USER）时不占应用额度，仅受服务商自身的限流/计费约束。AI 首次互动台词遵循同一规则。

保存或清除模型配置会立即唤醒自主生活规划，并写入 `PLAN_RESET` 审计记录来清零旧配置的连续失败；连续失败退避只统计 `PLAN` 调用，看图/聊天/共读的成功调用不会再把下一轮自主思考推后一小时。

## 2. 养宠日记

### 2.1 数据表：pet_diary

| 字段 | 类型 | 说明 |
|---|---|---|
| id | BIGINT PK | 日记 ID |
| user_id / pet_id | BIGINT | 归属用户/宠物 |
| title | VARCHAR(60) NULL | 可选标题 |
| content | VARCHAR(1000) | 日记正文 |
| mood | VARCHAR(16) NULL | HAPPY / CALM / TIRED / EXCITED |
| diary_date | DATE | 日记日期 |
| media_id | BIGINT NULL | 直接上传的照片 |
| post_id | BIGINT NULL | 关联的「瞬间」帖子 |
| created_at / updated_at | DATETIME(3) | 时间 |

索引：(user_id, diary_date, id)、(pet_id, diary_date)；外键关联 app_user / pet / media_asset / community_post，删除用户或宠物级联清理。

### 2.2 接口

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | /api/pet/diary?limit=30 | 我的日记列表（日期倒序） |
| POST | /api/pet/diary | 新建日记；可选 postId（自己的 ACTIVE 帖子）或 mediaId（自己的图片） |
| DELETE | /api/pet/diary/{id} | 删除自己的日记 |
| GET | /api/me/posts?type=MOMENT | 写日记时选择「我的瞬间」 |

### 2.3 前端

- /room 主页面：房间舞台下方固定展示「养宠日记」区块，最近 3 篇；「写日记」弹窗支持：日期、心情、标题、正文、放入我的瞬间（带封面预览）或上传照片（PNG/JPEG ≤5MB）。
- /pet 宠物档案：完整日记列表 + 同一编辑器；AI 状态卡片提供「模型设置」入口。
- 日记卡片可点击封面回到原帖 /post/:id；作者可删除。

## 3. 验证

- python scripts/smoke_api.py：41 项通过，覆盖 Key 掩码、状态来源、清除、日记新建/列表/删除、/api/me/posts。
- frontend/tests/new-features.mjs / ai-setting-ui.mjs：浏览器验证日记（放入瞬间、上传照片）、Key 保存后掩码显示、source=USER、清除、聊天入口。
- 后端单测增加 AiKeyCipherTest（加解密、随机 IV、掩码）。

## 4. 安全边界

- 不返回 Key 明文，不写日志，不存 localStorage。
- 服务端限制 provider 枚举、URL 协议、路径与模型长度；保存配置有用户级限流。
- 用户可随时清除自己的 Key；清除后立即回退服务器配置或离线模式。
- 第一版日记为个人空间（不自动公开）；需要公开时通过「瞬间」发布后关联。
