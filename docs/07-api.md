# 07 · API 契约

日期：2026-11-03  
状态：基线契约（V1–V11 时期）；2026-11 增量见 §10  
风格：REST + JSON；AI 对话用 SSE；鉴权用 HttpOnly Cookie。

## 1. 通用约定

- Base URL：/api
- 请求/响应：application/json；上传为 multipart/form-data。
- 响应包装：

~~~json
{ "code": 0, "message": "ok", "data": {} }
~~~

- code=0 成功；非 0 失败；HTTP 状态码同时表达语义。
- 分页：page 从 1 开始；pageSize 默认 20，最大 50；Feed 用游标。
- 时间：ISO-8601 字符串，Asia/Shanghai 输出。
- ID：JSON number（BIGINT 在 JS 安全范围内；本项目自增 ID 足够小）。
- 所有需要登录的接口默认要求 Cookie；公开接口在路由表中标注。
- 写操作（POST/PUT/PATCH/DELETE）校验 Origin/Referer。
- 不返回 password_hash、storage_path、内部异常堆栈。
- 请求/响应字段使用 camelCase；数据库使用 snake_case。

## 2. 鉴权

### 2.1 Cookie

登录成功：

~~~http
Set-Cookie: pixroom_token=<jwt>; HttpOnly; Path=/; SameSite=Lax; Max-Age=604800
~~~

生产追加 Secure。  
前端 fetch 使用 credentials: include；JS 不读 token。

### 2.2 当前用户

- GET /api/auth/me：返回当前用户；未登录返回 401。
- 登录/注册成功都会设置 Cookie。
- 退出：POST /api/auth/logout，清除 Cookie。

## 3. 错误码

| code | HTTP | 含义 | 前端动作 |
|---|---:|---|---|
| 0 | 200 | 成功 | — |
| 40001 | 400 | 参数校验失败 | 展示字段错误 |
| 40101 | 401 | 未登录/登录过期 | 跳登录，保留草稿 |
| 40301 | 403 | 无权限 | 提示无权限 |
| 40401 | 404 | 资源不存在 | 空状态/返回 |
| 40901 | 409 | 版本冲突 | 提示刷新/覆盖 |
| 40902 | 409 | 重复操作 | 幂等提示 |
| 41301 | 413 | 文件过大 | 提示压缩/重试 |
| 41501 | 415 | 文件类型不支持 | 提示 PNG/JPEG |
| 42901 | 429 | 触发限流 | 提示稍后再试 |
| 50001 | 500 | 服务异常 | 显示 requestId |
| 1001 | 200/503 | AI 未配置 | 显示配置引导 |
| 1002 | 429 | 服务器免费模型 AI 额度用完 | 显示剩余/明日重置；配置自己的 Key 后不受此限制 |
| 1003 | 409 | AI 上一条仍在生成 | 禁用发送 |
| 1004 | 502 | 模型服务异常 | 可重试 |
| 1005 | 400 | AI 输入为空/超长 | 字数提示 |

## 4. 接口总表

### 4.1 Auth / 用户

| 方法 | 路径 | 登录 | 说明 |
|---|---|---|---|
| POST | /api/auth/register | 否 | 用户名/昵称/密码 |
| POST | /api/auth/login | 否 | 登录，设置 Cookie |
| POST | /api/auth/logout | 是 | 清除 Cookie |
| GET | /api/auth/me | 是 | 当前用户 |
| PATCH | /api/me | 是 | 昵称/简介 |
| POST | /api/me/avatar | 是 | 上传头像并更新 |

注册请求：

~~~json
{ "username": "pixelcat", "nickname": "小像素", "password": "至少8位" }
~~~

用户响应：

~~~json
{
  "id": 1,
  "username": "pixelcat",
  "nickname": "小像素",
  "avatarUrl": "/media/12",
  "role": "USER",
  "bio": "喜欢夜灯和像素"
}
~~~

### 4.2 宠物

| 方法 | 路径 | 登录 | 说明 |
|---|---|---|---|
| GET | /api/pet | 是 | 我的宠物 + 状态 |
| PATCH | /api/pet | 是 | 改名/换配色 |
| POST | /api/pet/actions | 是 | FEED/PET/PLAY |
| GET | /api/pet/memories | 是 | 我的宠物记忆 |
| POST | /api/pet/memories | 是 | 新增记忆 |
| DELETE | /api/pet/memories/{id} | 是 | 删除自己的记忆 |
| GET | /api/pet/life?date=YYYY-MM-DD | 是 | 某天的真实生活事件，缺省今天 |
| GET | /api/pet/life/recent?limit=20 | 是 | 最近生活事件，最多 100 条 |
| POST | /api/pet/life/explore | 是 | 上报“走到物件旁看了看”；服务端校验归属、按天去重、不发奖励 |
| POST | /api/pet/greeting | 是 | 每日首次进入房间的问候；重复调用 shown=false |

动作请求：

~~~json
{ "action": "FEED" }
~~~

动作响应：

~~~json
{
  "pet": {
    "id": 1,
    "name": "小鲸",
    "level": 3,
    "exp": 240,
    "mood": 76,
    "energy": 62,
    "hunger": 12,
    "lastTickAt": "2026-11-03T23:30:00+08:00"
  },
  "message": "小鲸开心地吃完了",
  "cooldownUntil": "2026-11-03T23:30:30+08:00"
}
~~~

生活事件响应（数组元素）：

~~~json
{
  "id": 1,
  "scene": "HOME",
  "eventType": "EXPLORE",
  "origin": "CLIENT",
  "title": "在「草莓蛋糕」旁边待了一会儿",
  "detail": "小鲸走到草莓蛋糕旁边，认真看了看。",
  "componentId": 25,
  "occurredAt": "2026-11-04T21:49:52.73"
}
~~~

探索请求：

~~~json
{ "componentId": 25 }
~~~

问候响应：

~~~json
{ "line": "昨天你喂我的时候，我到现在还记得。", "shown": true }
~~~

同一天重复调用返回 `{"line": null, "shown": false}`；服务端用 `pet_relationship.last_greeted_at` 条件更新，两个标签页也只会有一个拿到 shown=true。

### 4.3 房间

| 方法 | 路径 | 登录 | 说明 |
|---|---|---|---|
| GET | /api/room | 是 | 我的房间 + placements |
| PUT | /api/room | 是 | 改名称/墙纸/地板 |
| PUT | /api/room/placements | 是 | 保存布局（版本号） |
| GET | /api/rooms/{id} | 可选 | 公开房间只读（用于复刻） |
| POST | /api/rooms/{id}/remix | 是 | 复刻公开房间到我的房间 |

保存布局请求：

~~~json
{
  "version": 7,
  "placements": [
    { "componentId": 12, "x": 3, "y": 8, "layer": 3, "rotation": 0, "zIndex": 0 },
    { "componentId": 18, "x": 8, "y": 4, "layer": 2, "rotation": 90, "zIndex": 1 }
  ]
}
~~~

成功响应：

~~~json
{ "version": 8, "savedAt": "2026-11-03T23:31:00+08:00" }
~~~

版本冲突 409：

~~~json
{
  "code": 40901,
  "message": "房间已在其他页面更新",
  "data": { "currentVersion": 9 }
}
~~~

### 4.3.1 私人世界（V10/V11）

所有变更返回最新 `WorldSnapshot`；时间使用 epoch 毫秒，摆设/提案 ID 为字符串。未初始化时 `GET /api/world` 返回 404，前端先调用 `reconcile`。

| 方法 | 路径 | 登录 | 说明 |
|---|---|---|---|
| GET | /api/world | 是 | 读取已初始化世界，不推进时间 |
| POST | /api/world/reconcile | 是 | 初始化/推进；页面可见时低频轮询 |
| POST | /api/world/travel | 是 | 去 HOME/GARDEN/BEACH；服务端校验出口与路径 |
| POST | /api/world/move | 是 | 在当前场景走到指定格 |
| POST | /api/world/poke | 是 | 逗她一下；睡眠中明确唤醒 |
| POST | /api/world/activity | 是 | 请求当前场景的活动，服务端校验活动点/时段 |
| POST | /api/world/settings | 是 | 开关自主小装饰 |
| POST | /api/world/placements | 是 | 用户添加白名单小装饰（带 garden version） |
| POST | /api/world/placements/{id}/move | 是 | 用户接管并移动摆设 |
| POST | /api/world/placements/{id}/remove | 是 | 移除摆设；建筑进入 7 天冷却 |
| POST | /api/world/decorations/{id}/undo | 是 | 撤销小鲸自主装饰（只操作 PET 来源） |
| POST | /api/world/decorations/{id}/restore | 是 | 恢复已撤销的自主装饰 |
| POST | /api/world/proposals | 是 | 请求建筑提案（需满足阅读/观星条件） |
| POST | /api/world/proposals/{id}/relocate | 是 | 带 revision 换位置 |
| POST | /api/world/proposals/{id}/respond | 是 | ACCEPT/DEFER/REJECT/CANCEL，带 revision |

快照主要字段：

~~~json
{
  "serverTime": 1793806221124,
  "version": 8,
  "actor": {
    "scene": "GARDEN", "x": 1, "y": 10, "state": "IDLE",
    "activity": "REST", "activityLabel": "歇一会儿",
    "bubble": null, "path": [], "travelPhase": null,
    "targetScene": null, "startedAt": 1793806221000,
    "nextDecisionAt": 1793806251000
  },
  "scenes": ["WorldScene 数组，含 walkable/placements/hotspots/portals"],
  "proposals": [],
  "decorationsEnabled": true,
  "events": ["最近生活事件"],
  "offlineNote": null,
  "collection": ["shell"]
}
~~~

规则：服务端是唯一事实源；客户端动画不结算永久事件；每日最多 2 件自主装饰、花园同时最多 6 件；建筑必须先展示提案并取得该 revision 的同意；未同意不能落地。

### 4.4 组件

| 方法 | 路径 | 登录 | 说明 |
|---|---|---|---|
| GET | /api/components | 可选 | 广场列表：category/q/sort/page/pageSize |
| GET | /api/components/{id} | 可选 | 组件详情 |
| POST | /api/components | 是 | 新建草稿 |
| PUT | /api/components/{id} | 是 | 修改草稿（ACTIVE 不可改） |
| POST | /api/components/{id}/publish | 是 | 发布 |
| POST | /api/components/{id}/remix | 是 | 基于公开组件创建自己的副本 |
| POST | /api/components/{id}/use | 是 | 加入我的库存 |
| DELETE | /api/components/{id} | 是 | 删除自己的草稿/隐藏已发布 |
| GET | /api/me/components | 是 | 我创建的组件 |
| GET | /api/me/components/inventory | 是 | 我的库存 |

组件请求：

~~~json
{
  "name": "夜灯",
  "category": "FURNITURE",
  "width": 16,
  "height": 16,
  "palette": ["#00000000", "#171a21", "#f2c14e", "#f4f1e8"],
  "data": [0, 0, 1, 2, 2, 3],
  "anchorX": 8,
  "anchorY": 15,
  "footprintW": 2,
  "footprintH": 2,
  "layer": 3,
  "tags": ["夜灯", "暖色"],
  "visibility": "PUBLIC"
}
~~~

说明：data 示例省略，实际长度为 width×height。

组件响应：

~~~json
{
  "id": 101,
  "name": "夜灯",
  "category": "FURNITURE",
  "width": 16,
  "height": 16,
  "pixel": {
    "width": 16,
    "height": 16,
    "palette": ["#00000000", "#171a21", "#f2c14e", "#f4f1e8"],
    "data": [0, 0, 1, 2]
  },
  "author": { "id": 2, "nickname": "小像素" },
  "status": "ACTIVE",
  "visibility": "PUBLIC",
  "usageCount": 7,
  "remixOf": null,
  "createdAt": "2026-11-03T23:32:00+08:00"
}
~~~

说明：data 示例省略，实际长度为 width×height；前端用 PixelSprite 从 palette/data 渲染。列表接口可只返回卡片所需的完整像素数据，不另做服务端预览图。

### 4.5 媒体

| 方法 | 路径 | 登录 | 说明 |
|---|---|---|---|
| POST | /api/media | 是 | multipart 上传，字段 file、kind |
| GET | /media/{id} | 可选 | 读取图片（公开图/本人图） |
| DELETE | /api/media/{id} | 是 | 软删自己的媒体 |

上传响应：

~~~json
{ "id": 55, "url": "/media/55", "width": 1200, "height": 900, "mime": "image/png" }
~~~

限制：

- 只允许 PNG/JPEG。
- ≤5MB；≤4096×4096。
- 服务端重编码、去 EXIF、随机文件名。
- 头像/帖子图默认公开；私密图仅本人可读。

### 4.6 社区

| 方法 | 路径 | 登录 | 说明 |
|---|---|---|---|
| GET | /api/feed | 是 | 游标 Feed：type/cursor/limit |
| GET | /api/posts/{id} | 是 | 帖子详情 |
| POST | /api/posts | 是 | 发布 ROOM/COMPONENT/MOMENT |
| DELETE | /api/posts/{id} | 是 | 作者删除（软删） |
| POST | /api/posts/{id}/like | 是 | 点赞（幂等） |
| DELETE | /api/posts/{id}/like | 是 | 取消点赞 |
| GET | /api/posts/{id}/comments | 是 | 评论列表 |
| POST | /api/posts/{id}/comments | 是 | 发评论 |
| POST | /api/posts/{id}/collect | 是 | 收藏 |
| DELETE | /api/posts/{id}/collect | 是 | 取消收藏 |
| POST | /api/reports | 是 | 举报 |

Feed 请求：/api/feed?type=ALL&cursor=123&limit=20  
Feed 响应：

~~~json
{
  "items": [
    {
      "id": 501,
      "type": "MOMENT",
      "title": "小鲸的夜灯角落",
      "coverUrl": "/media/55",
      "author": { "id": 2, "nickname": "小像素" },
      "likeCount": 12,
      "commentCount": 3,
      "liked": true,
      "createdAt": "2026-11-03T23:33:00+08:00"
    }
  ],
  "nextCursor": 480,
  "hasMore": true
}
~~~

发布帖子请求：

~~~json
{
  "type": "MOMENT",
  "title": "小鲸的夜灯角落",
  "caption": "今天终于把角落布置好了",
  "roomId": 1,
  "componentId": null,
  "mediaId": 55,
  "petId": 1
}
~~~

举报请求：

~~~json
{ "targetType": "POST", "targetId": 501, "reason": "SPAM", "detail": "广告" }
~~~

### 4.7 AI

| 方法 | 路径 | 登录 | 说明 |
|---|---|---|---|
| GET | /api/ai/status | 是 | enabled/configured/model/剩余额度；source=USER 时不限应用次数 |
| POST | /api/ai/chat | 是 | SSE 宠物聊天 |

请求：

~~~json
{ "message": "今天有点累，陪我待一会儿", "conversationId": 9 }
~~~

SSE 事件：

~~~text
event: meta
data: {"conversationId":9,"model":"glm-4.7-flash"}

event: delta
data: {"text":"那我们把灯调暗一点"}

event: done
data: {"messageId":88,"latencyMs":1200}
~~~

错误：

~~~text
event: error
data: {"code":1004,"message":"模型暂时不可用，请稍后再试"}
~~~

约束：

- 输入 ≤800 字。
- 每用户每日 40 次；单用户并发 1。
- 未配置时返回 1001；不阻塞其他页面。
- 客户端断开时服务端停止模型流。

### 4.8 管理端

| 方法 | 路径 | 登录 | 说明 |
|---|---|---|---|
| GET | /api/admin/reports | ADMIN | 举报列表，status 筛选 |
| POST | /api/admin/reports/{id}/resolve | ADMIN | 处理举报 |
| GET | /api/admin/posts | ADMIN | 帖子列表，status 筛选 |
| POST | /api/admin/posts/{id}/hide | ADMIN | 下架 |
| POST | /api/admin/posts/{id}/restore | ADMIN | 恢复 |
| GET | /api/admin/components | ADMIN | 组件列表 |
| POST | /api/admin/components/{id}/hide | ADMIN | 下架组件 |
| POST | /api/admin/components/{id}/restore | ADMIN | 恢复组件 |
| POST | /api/admin/users/{id}/ban | ADMIN | 封禁（可选） |

管理端响应不返回密码、内部路径；隐藏操作写审计日志。

### 4.9 健康检查

GET /api/health：返回 {status:"UP", time}；不需要登录；不返回数据库密码/内部版本。

## 5. 分页与排序

### 5.1 Feed 游标

- 请求：cursor（上页最后一条 id，首次为空）、limit（默认 20，最大 50）、type。
- 排序：created_at DESC, id DESC。
- 响应：nextCursor（最后一条 id）、hasMore。
- 优点：新内容插入不会导致重复/漏项。

### 5.2 列表分页

- 组件广场、我的组件、评论、管理端用 page/pageSize。
- 响应统一：

~~~json
{ "records": [], "total": 0, "page": 1, "pageSize": 20 }
~~~

## 6. 幂等与并发

| 操作 | 幂等策略 |
|---|---|
| 点赞 | (post_id,user_id) 唯一键；重复点赞返回成功 |
| 收藏 | 同上 |
| 使用组件 | (user_id,component_id) 唯一键；重复使用返回成功 |
| 保存房间 | version 乐观锁；409 返回当前版本 |
| 发布帖子 | 前端按钮禁用 + 服务端可加 requestId（可选） |
| 上传媒体 | 不要求幂等；重复上传会产生新 ID（可接受） |
| 注册 | username 唯一键；冲突 40001 |

## 7. 限流

| 动作 | 限制 |
|---|---|
| 登录 | 5 次/分钟/IP+username |
| 注册 | 3 次/小时/IP |
| 发帖 | 10 次/天/用户 |
| 评论 | 50 次/天/用户 |
| 上传 | 20 次/天/用户 |
| 使用组件 | 100 次/天/用户 |
| AI 聊天 | 40 次/天/用户；并发 1 |

实现：单机内存计数器；返回 42901 + Retry-After。  
作业环境不引入 Redis；重启清零在文档中说明。

## 8. 请求示例

### 8.1 登录

~~~http
POST /api/auth/login
Content-Type: application/json

{ "username": "pixelcat", "password": "********" }
~~~

### 8.2 保存房间

~~~http
PUT /api/room/placements
Content-Type: application/json
Cookie: pixroom_token=...

{ "version": 7, "placements": [] }
~~~

### 8.3 上传图片

~~~http
POST /api/media
Content-Type: multipart/form-data; boundary=...

file=<png bytes>&kind=POST
~~~

## 9. 版本与兼容

- API 第一版不加 /v1；路由稳定后如需破坏性变更再加版本。
- 字段只增不删；新增字段前端可忽略。
- 错误码稳定；新增错误码在文档登记。
- OpenAPI 文件可在 M2/M3 由 springdoc 生成；第一版以本文为准。
- 前端类型与本文同步；接口改动必须同时改 07-api.md 和前端 types。

## 10. 2026-11 接口增量

基线之外新增的接口（鉴权、错误码与行为见 [22 · 共同活动](22-shared-activities.md) 与归档验收记录）：

**私有库（全部仅本人可见）**
- `POST/GET /api/library/audio`、`GET /api/library/audio/{id}/stream`（Range 206/416）、`DELETE /api/library/{id}`
- `POST/GET /api/library/books`、`GET /api/library/books/{id}/chapters/{index}`、`GET /api/library/books/{id}/progress`
- `POST/GET /api/library/photos`、`GET /api/library/photos/{id}/content`
- `GET/POST /api/library/photos/{id}/interpretations`、`DELETE /api/library/photos/{id}/interpretations/{interpretationId}`

**共同活动**
- `POST /api/activities`、`GET /api/activities/active|resume|{id}`
- `POST /api/activities/{id}/heartbeat|position|cancel|cue|end|story`
- `POST /api/activities/{id}/ask`（SSE，`text/event-stream`）

**模型接入**
- `POST /api/ai/models`（读取 Key 下的模型列表；不保存配置）
- `GET/PUT/DELETE /api/ai/setting`、`POST /api/ai/test`、`GET /api/ai/status`

**视觉与服务端朗读**
- `POST /api/ai/see`（ROOM 截图 / PHOTO 私有照片；模型是否支持图片由模型列表能力或用户覆盖决定）
- `POST /api/ai/speech`（默认本机 MeloTTS；远程智谱语音需 `AI_TTS_ENABLED=true`，浏览器 TTS 兜底）

**世界环境**
- `GET/PUT /api/world/environment`（天气/时段覆盖，服务端保存）

**统一错误码**：40901/40902/40903/40904/40801/42200/42201/42202/42401/42402/42403/42901/42902/41301，明细见 [22 · 共同活动](22-shared-activities.md)。
