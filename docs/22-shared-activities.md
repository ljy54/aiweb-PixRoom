# 22 · 共同活动：一起听歌 / 一起读书 / 一起看星星（实现与验收）

日期：设计 2026-11-07；实现与验收 2026-11-07  
状态：**M1–M4 已完成并提交**；后端单测 221 项、前端单测 261 项、API 验收 62 项、UI 验收 37 项全绿  
范围：共同活动域（LISTEN / READ / STARGAZE）+ 浏览器 TTS + 视觉理解 + 私有内容库  
关联：宠物生活/自主生活（[20](20-living-companion-L1.md)）、私人世界（[18](18-private-world.md)）、场景引擎（[21](21-scene-engine.md)）、网页升级（[23](23-web-upgrade.md)）

> 本文前半（§1–§16）是设计稿原文，保留当时确认的完整流程；§17 是实现后的差异、落点与验收结果。
> 原始设计、M1–M3 审查、M1–M4 验收记录已清理；需要时从 git 历史提交 `b67c7c7` 恢复。

## 1. 背景与目标

现有 AI 交互全部是「文本请求-响应」：聊天、聊天内下计划、首次看物品台词、自主生活规划、每日回顾、模型测试。缺少"一起做一件事"的同步状态。

本轮把「共同活动」做成一等公民：**有开始/进行中/结束、宠物到场共处、过程中有真实的大模型参与、结束后进入记忆/日记，并在后续自主生活中被引用**。三个活动都按完整流程设计（上传→进行→结束→事后），实施时按 M1/M2/M3 顺序落地，每个里程碑都是端到端闭环。

## 2. 用户已确认的决策（2026-11-07）

| # | 决策 | 说明 |
|---|---|---|
| 1 | **模型为主，少用离线** | 不做离线假台词；模型失败显示"重试"，媒体播放不阻塞 |
| 2 | **内容私有** | 上传音频/书籍/照片默认仅自己可见，不进社区、不可分享 |
| 3 | **浏览器 TTS 先做** | `speechSynthesis`；**朗读内容与语气参数由模型输出决定**，后续可换服务端 TTS |
| 4 | **视觉只做两件事** | ① 房间截图（手动「让她看看」+ 听歌开场自动截一张）；② 用户上传照片 |
| 5 | **每个活动一个核心闭环** | 听歌=实时反应+听后感；读书=共读+段落问答+章末读后感；观星=一个她编的星座故事 |
| 6 | **Cue 固定** | 听歌反应点固定为 0% / 45% / 结束前 10s，不做副歌识别 |
| 7 | **先不做书签** | 读书只做自动进度 + 段落问答 + 章末读后感 |

## 3. 全局生命周期（从上传到次日回忆）

```
① 准备（用户主动、可提前做）
   上传音频 / 书籍 / 照片 → 私有存储 → 列表可见
        │
② 进入活动（房间/私人世界内点击家具/热点）
   创建 SharedActivity(RUNNING) → 宠物走位 → 播放/阅读/观星
        │
③ 进行中（模型节点 + TTS + 宠物表演 + 媒体同步）
   cue/qa/see 模型调用 → 气泡 + TTS → 进度自动保存
        │
④ 结束（正常结束 / 切歌 / 用户退出 / 页面关闭 / 超时）
   正常结束 → 模型生成听后感/读后感/故事 → 写日记草稿 + 记忆 + 生活事件 + 关系加成
   异常结束 → CANCELLED（不写 AI 记忆，保留播放/阅读进度）
        │
⑤ 事后（下一次打开）
   日记页看到草稿；宠物页生活时间线出现活动事件
   自主生活规划/聊天 prompt 携带「最近共同活动」→ 她主动提起「上次你放的那首」
```

活动期间统一暂停自主生活（与聊天/相机弹窗一致）；**同一用户同一时间只允许一个 RUNNING 活动**。

## 4. 统一活动运行时

### 4.1 状态机

```
             POST /activities
                  │
                  ▼
              RUNNING ──── 用户暂停 ──► RUNNING(paused=true)
                  │  │
                  │  └── 切歌/换书/退出/页面关闭/2h 无心跳 ──► CANCELLED
                  ▼
   正常播完/读完/故事结束 + POST /end
                  │
                  ▼
               ENDED（写记忆/日记/生活事件）
                  │ 可选：听后感/读后感生成失败
                  ▼
        ENDED(pending_reflection) → 用户点重试 → 补写记忆
```

- 一个用户并发约束：创建活动时若已有 RUNNING → 返回 `409` 并把旧的 `CANCELLED`（或前端提示"先结束上一个活动"；实现取"自动取消旧的 + 提示"）。
- 心跳：前端每 30s `POST /activities/{id}/heartbeat`；超过 2h 无心跳的服务端任务把活动置 `CANCELLED` 并保存进度（避免僵尸状态阻塞自主生活）。
- 页面关闭：`beforeunload` 用 `navigator.sendBeacon('/activities/{id}/cancel')`；音频立即停止。
- 刷新恢复：`GET /activities/active`；LISTEN 恢复"继续上次听歌？"（从上次位置播放，M1 做提示即可）；READ 恢复章节与段落（M2 必须）。

### 4.2 事件与数据写入

| 时机 | 写入 |
|---|---|
| 创建活动 | `shared_activity`(RUNNING) |
| 每次模型节点 | `activity_event` + `ai_run`（kind、tokens、latency、model） |
| 进度（听歌 5s/阅读每 5 段/观星无需） | `shared_activity.progress_json` |
| 正常结束 | `activity_reflection` + `pet_life_event`(LISTEN/READ/STARGAZE) + `pet_memory` + `pet_diary` 草稿 + 关系/心情加成 + `shared_activity`(ENDED) |
| 异常结束 | `shared_activity`(CANCELLED)，不写 AI 记忆 |

## 5. 完整流程 A：一起听歌（LISTEN）

### 5.0 准备：上传音频

| 步骤 | 用户 | 前端 | 后端 | 数据 |
|---|---|---|---|---|
| A0-1 | 打开「我的音频」上传 | 选择 mp3/m4a/ogg/wav，先本地读 `duration` | — | — |
| A0-2 | — | `POST /api/library/audio`（multipart: file, title?） | 校验 mime/白名单、≤30MB、≤15min；生成存储路径 | `user_media`(AUDIO, PRIVATE) |
| A0-3 | 看到列表项 | 展示标题/时长/大小 | 返回 `{id,title,durationMs}` | — |
| A0-4 | 可删除 | `DELETE /api/library/{id}` | 软删；若有关联 RUNNING 活动 → 取消该活动 | 级联 |

异常：格式不支持/超限 → 422 + 明确文案；磁盘写失败 → 500 + 提示重试；重复上传同名 → 允许（各自独立 id）。

### 5.1 进入与开始

```
用户            前端(房间)                    后端                        模型              宠物
 │ 点唱片机 ──────►│                          │                           │                 │
 │                │ GET /library/audio ──────►│ 返回私有音频列表          │                 │
 │ 选一首 ─────────►│ POST /activities ────────►│ 校验归属/无 RUNNING       │                 │
 │                │  {kind:LISTEN, refId}     │ 建 activity(RUNNING)      │                 │
 │                │◄──────────────────────────│ {activityId, petCue, song}│                 │
 │                │ 宠物走位（寻路到唱片机）───│                           │                 │
 │                │ 坐下/摇摆表演开始 ─────────│                           │                 │
 │                │ audio.play()（用户手势已满足）                          │                 │
 │                │ 截房间图(≤800px JPEG)      │                           │                 │
 │                │ POST /activities/{id}/cue {cue:OPEN, snapshot} ──►│ 视觉+文本调用     │
 │                │◄────────── {speech, tts, emotion} ────────────────│ 写 event+ai_run   │
 │ 气泡+语音 ◄─────│ TTS 入队；音乐 duck 到 30%  │                           │                 │
```

开始阶段规则：
1. 点击唱片机 = 用户手势，满足音频/TTS 自动播放要求；
2. 宠物走位失败/超时（>3s）不阻塞：原地播放，气泡照常显示；
3. 房间截图失败（Pixi 不可用/降级渲染）→ OPEN 请求不带图，仅文本反应（不报错）；
4. 模型不支持视觉 → 后端忽略图片，仅文本（`ai_run` 标记 vision=false）；
5. 若模型/额度不可用：创建活动前预检 → 提示"模型暂不可用，可先只播放音乐"或直接开始纯播放（不生成 AI 反应）。

### 5.2 播放中：三个固定 cue

| cue | 触发 | 请求 | 输出 | TTS |
|---|---|---|---|---|
| OPEN | 活动开始后 0.3s（音频 started） | `POST /cue {cue:OPEN, elapsedMs:0, snapshotBase64?}` | `speech≤40字` | 立即朗读 |
| MID | `currentTime >= duration*0.45` 首次达到 | `POST /cue {cue:MID, elapsedMs, durationMs, lastSpeech}` | `speech≤30字` | 立即朗读 |
| END | `currentTime >= duration-10s` 或 `ended` | `POST /cue {cue:END, elapsedMs:duration, completed:true, cuesSeen}` | `speech≤40 + reflection≤80 + memory` | 朗读 speech，结束语后可继续朗读 reflection |

**前端 cue 调度器规则**：
- 每个 cue 只触发一次；拖动进度条**跳过** cue 不补触发（记 `skipped`）；后退重听不重复触发；
- cue 请求期间显示点阵 loader 气泡；响应后替换为文字并 TTS；同一 cue 失败自动重试 1 次，仍失败显示「她愣了一下，再试一次」按钮（每 cue 手动最多 2 次）；
- 模型响应慢（>12s）→ 前端超时提示 + 重试；音乐继续播放；
- 三个 cue 串行调用（同一活动内不并发），后端做幂等（`activity_event` 唯一键 activity_id+type+cue→重复请求返回缓存结果）。

**同步感（不耗模型）**：`AnalyserNode` 能量驱动摇摆幅度/像素音符粒子；`prefers-reduced-motion` 下只保留轻微呼吸。

**TTS 与音乐**：TTS 开始 → 音乐 `<audio>` 音量 0.3；TTS 队列结束/被打断 → 恢复 1.0；用户暂停音乐 → 不停止正在朗读的 TTS（一句读完）。

### 5.3 播放中的人机交互（完整分支）

| 用户动作 | 前端 | 后端 | 结果 |
|---|---|---|---|
| 暂停 | `audio.pause()`；TTS 当前句读完停止 | — | 活动保持 RUNNING；宠物暂停摇摆 |
| 继续 | `audio.play()` | — | 继续；不重复已触发 cue |
| 切歌 | 结束当前活动 → 拉列表 → 新建活动 | 旧活动 `CANCELLED`（不写听后感） | 新歌重走开场；提示"换一首，她凑过来了" |
| 拖动进度 | 更新 cue 调度器；跳过未到 cue 不补 | `POST /position` | — |
| 退出按钮 | 停止音频/TTS → `POST /cancel` | 活动 CANCELLED；保存进度 | 返回房间；宠物回到日常 |
| 关闭页面 | `sendBeacon /cancel` | 同上（2h 兜底） | 下次可续听（提示） |
| 网络断 | 音频继续（已缓存段）；cue 请求失败重试 | — | 恢复后重试当前 cue |

### 5.4 正常结束与事后

```
音频 ended / 用户点"结束听歌"
   │
   ▼
前端 POST /end {elapsedMs, completed, cuesSeen, durationMs}
   │
   ▼
后端：模型 LISTEN_END → {speech, reflection, memoryTitle, memoryText}
   │
   ├─ activity_reflection 写入
   ├─ pet_life_event(LISTEN, 标题=歌名, 摘要=reflection)
   ├─ pet_memory(memoryTitle/memoryText, 重要度按听歌时长)
   ├─ pet_diary 草稿一条（可编辑）
   ├─ 关系/心情加成（信任+、心情+）
   ├─ shared_activity → ENDED；恢复自主生活
   ▼
返回 {reflection, tts, memoryId} → 气泡显示 + TTS 朗读 → 提示「已放进今天的日记」
```

异常与边界：
- **END 模型失败**：活动仍置 ENDED（播放已结束）；前端显示「没记下来，要再试一次吗」+ 重试按钮（`POST /end` 幂等，成功才写记忆）；用户放弃则不写 AI 记忆；
- **结束后切歌/继续播**：END 后活动已结束，再点播放=新建活动；
- **听不到 30 秒就退出**：直接 CANCELLED，不生成记忆；
- **次日引用**：`LifeContextBuilder` 加入最近 48h 的 `LISTEN` 活动标题/听后感；自主规划或聊天时自然引用；聊天 prompt 上下文也带最近活动（最多 3 条）。

## 6. 完整流程 B：一起读书（READ）

### 6.0 准备：上传与解析书籍

| 步骤 | 用户 | 前端 | 后端 | 数据 |
|---|---|---|---|---|
| B0-1 | 上传 TXT/MD（≤2MB） | 选择文件 | `POST /api/library/books` | `user_media`(BOOK)+`book` |
| B0-2 | — | — | 编码检测（UTF-8→GBK 回退）；章节切分（`第X章/回/节` 或 `#` 标题；无则每 2000 字一块）；写章节 | `book_chapter` |
| B0-3 | 看到书名/章节数/字数 | 展示列表 | 返回 `{bookId,title,chapters:[{index,title,charCount}]}` | — |
| B0-4 | 删除 | `DELETE /library/{id}` | 软删书与章节；取消关联活动 | 级联 |

异常：空文件/切分后 0 章 → 422；编码无法识别 → 提示"请另存为 UTF-8"；超限 → 422。

### 6.1 进入与开始

```
用户            前端(房间/世界)                后端                        模型              宠物
 │ 点书架/阅读亭 ─►│ GET /library/books ──────►│ 私有书列表                │                 │
 │ 选书 → 选章 ───►│ GET /books/{id}/chapters/{i} ──►│ 章节正文             │                 │
 │                │ POST /activities {kind:READ, refId:bookId, chapterIndex} ─►│            │
 │                │◄────────── {activityId, chapter, progress, petCue} ──│                 │
 │                │ 宠物走位到阅读位；坐下/抬头表演                              │                 │
 │                │ 渲染阅读器（章节分段数组）                                  │                 │
 │                │ 滚动 → 当前段落高亮（视口中线）                              │                 │
 │                │ POST /position（节流 10s/每 5 段） ──►│ progress 保存       │                 │
```

规则：
- 章节正文一次性返回（M2 不做虚拟滚动；>8000 字章节提示但仍可读）；
- 当前段落 = 段落顶部最接近视口 35% 位置的一段；滚动用 rAF 节流；
- 进度保存节流：段落变化且距上次 ≥5s，或每 30s 一次；页面关闭时额外 `sendBeacon /position`；
- 无模型/额度不足：可以进入纯阅读模式（不显示提问入口），明确提示"今天她有点困，先安静看书"。

### 6.2 段落问答（读书核心）

```
用户输入问题
   │ POST /activities/{id}/ask {question, chapterIndex, paragraphIndex}  (SSE)
   ▼
后端：读取 当前段 + 前后各一段 + 章标题 + 人设/记忆 → 组装 prompt
   │ 模型流式返回 answer 文本
   ▼
SSE 事件：delta(增量文本) → done({tts:{rate,pitch,voiceStyle}, usage}) → error(code,message)
   │
   ▼
前端：点阵 loader → 气泡流式文字 → 完成后 TTS 朗读（可 Esc 打断）
```

规则：
- 服务端按 `paragraphIndex` 自己取上下文，不信任客户端正文（防注入）；
- answer ≤150 字；模型回答必须基于给定段落，允许"我不确定"，禁止编造书外情节；
- 一次只允许一个进行中的提问；用户可点「停止朗读」或 Esc 打断 TTS，不打断模型流；
- 问答历史只用于 UI 展示（本次活动内存/`activity_event` 记录），不自动写长期记忆；
- 失败：SSE error → 气泡显示重试；超时 12s；额度不足 42901 提示；
- 无模型：提问入口禁用并说明原因（不做假回答）。

### 6.3 章末读后感与续读

1. 用户读到本章末段（滚动到最后一段）→ 显示「读完这章」按钮（不强制）；
2. 点击 → `POST /end {chapterIndex, elapsedMs, qaCount}` → 模型 `READ_END` 生成 `reflection≤100字 + memoryTitle/memoryText + tts`；
3. 写入：`activity_reflection`、`pet_life_event(READ)`、`pet_memory`、日记草稿；活动 ENDED；
4. 前端气泡 + TTS + 提示「读后感已放进日记」；可继续下一章（新建活动，从下一章开始）；
5. 中途退出：`CANCELLED`，保存进度；下次打开同一本书 → `GET /activities/active` 或 `progress_json` → 恢复章节与段落；
6. 跳过章节/换书：取消当前活动（进度已存），新建活动。

异常：
- 读后感失败 → 活动 ENDED 但 `pending_reflection`，前端重试按钮；放弃则不写记忆；
- 读完忘记点结束直接退出 → CANCELLED（进度在，但无读后感）；可在下次打开时提示"上次读到第 X 章，要补一条读后感吗"（M2 可选）。

## 7. 完整流程 C：一起看星星（STARGAZE）

```
用户
 │ 进入私人世界 → 点观星平台热点
 ▼
前端 POST /activities {kind:STARGAZE} → 后端建 RUNNING，返回 petCue
   │
前端：宠物走到平台/抬头（look_up），夜空 overlay 淡入（程序化星座数据）
   │
前端按 seed 选一个星座（服务端记录 seed）→ POST /cue? 不：直接 POST /story
   │  {constellation, dayPhase, weather}
   ▼
后端：模型 STAR → {constellation, story≤120, tts} + ai_run
   │
前端：星座像素连线高亮 + 故事气泡 + TTS 朗读
   │
用户关闭 overlay / 故事播完
   ▼
前端 POST /end → 写 pet_life_event(STARGAZE) + pet_memory（story 摘要）+ 日记草稿
   │ 关系/心情加成 → ENDED
```

规则与异常：
- 一次活动只讲一个星座故事；用户可点「再讲一个」→ 新建活动（新 seed，可再调 1 次模型）；
- 模型失败 → 气泡「她抬头看了看，说不太出来…要再试一次吗」+ 重试；可换星座重试；
- 用户中途关闭 → CANCELLED，不写记忆（故事没听完）；
- 时段/天气来自现有世界状态；夜晚才显示观星入口（白天禁用）。

## 8. 完整流程 D：让她看看（视觉）

### 8.1 房间快照（手动按钮）

```
房间页「让她看看」按钮（用户手势）
   │
前端：复用相机截图管线（Pixi extract / html-to-image），隐藏 UI，JPEG ≤800px
   │  压缩后 base64（≤300KB）
   ▼
POST /api/ai/see {source:ROOM, snapshotBase64}
   │
后端：校验登录/额度 → 若模型支持视觉，拼 prompt（人设+宠物状态+最近记忆+图）
   │  模型 → {comment≤80, tts}；写 ai_run（不落盘图片）
   ▼
前端：气泡 + TTS；失败（视觉不支持/超时）→ 提示"她现在看不清" + 可重试
```

### 8.2 上传照片

1. `POST /api/library/photos`（jpg/png/webp ≤5MB，PRIVATE）→ 照片列表（"我的照片"）；
2. 在「让她看看」面板选择照片 → `POST /api/ai/see {source:PHOTO, photoMediaId}`；
3. 服务端读取私有文件 → 视觉模型 → 气泡 + TTS；照片仅本人可见，可删除；
4. 异常：非本人/已删除 → 40901；视觉不支持 → 42401 提示；图片过大 → 上传时拒绝。

### 8.3 听歌开场自动截图

- OPEN cue 请求携带 `snapshotBase64`（每首歌只截一次，在活动开始前完成）；
- 若视觉调用失败：OPEN 仅文本（标记 `vision=false`），不重试视觉（避免拖慢开场）；
- 隐私提示：第一次使用视觉能力时，房间页气泡明示"截图会发送给你配置的模型服务，不会保存"。

## 9. 横切流程

### 9.1 鉴权 / 归属 / 额度

- 所有 library/activity/see 接口要求登录；每次操作校验资源归属（`user_id` 匹配）；
- AI 调用前检查额度（服务器 Key）或用户 Key 可用性；额度不足 → `42901` + 前端提示"今天的模型额度用完了，可以在宠物页配置自己的 Key"；
- 所有模型调用写 `ai_run`（userId、kind、model、latency、tokens、trigger_key），供宠物页用量展示与排查。

### 9.2 私有内容删除

`DELETE /api/library/{id}`：
1. 软删 `user_media`/`book`；
2. 若存在引用该内容的 RUNNING 活动 → 置 CANCELLED；
3. 历史记忆/日记中引用该内容的文字保留（不可逆删）但 `source_ref` 置空；
4. 物理文件在延迟任务中清理。

### 9.3 自主生活集成

- `LifeScheduler` 处理用户前查询是否存在 RUNNING 活动 → 有则跳过规划；
- 活动结束写 `pet_life_event`（type=LISTEN/READ/STARGAZE），进入"今天的小事"和宠物页时间线；
- `LifeContextBuilder` 增加 `recentActivities`（最近 48h，最多 3 条，含标题/摘要），供规划与聊天引用；
- 日记页展示活动草稿（可编辑/删除）。

### 9.4 断线 / 刷新 / 多标签页

- 多标签：同一用户已有 RUNNING 活动时，第二个标签打开活动入口 → 提示"她正在另一间房间和你听歌，要带她过来吗"（接管：旧标签收到 heartbeat 冲突提示并停止；M1 简化：后端 409 + 前端提示）；
- 刷新：`GET /activities/active` → 恢复提示；LISTEN 从 `progress_json.positionMs` 继续；READ 恢复章节/段落；
- SSE 断线（问答）：前端重连一次；失败提示重试。

## 10. 技术架构

### 10.1 数据模型（迁移 V24 + M2 追加书籍表）

| 表 | 关键字段 | 说明 |
|---|---|---|
| `user_media` | id, user_id, kind(AUDIO/PHOTO), title, mime, storage_path, bytes, duration_ms, visibility='PRIVATE', deleted_at | 私有媒体，与社区 `media` 隔离 |
| `book` / `book_chapter` | id, user_id, media_id/标题/格式；chapter_index/title/content/char_count | 书籍与章节（M2） |
| `shared_activity` | id, user_id, pet_id, kind, ref_id, chapter_index, state(RUNNING/ENDED/CANCELLED), paused, started_at, ended_at, last_heartbeat_at, progress_json | 一次活动 |
| `activity_event` | id, activity_id, type, payload_json, model_name, latency_ms, ai_run_id, created_at | 模型节点记录（幂等键 activity_id+type+cue） |
| `activity_reflection` | id, activity_id, kind, summary, memory_id, life_event_id, created_at | 结束产出 |
| 复用 | `pet_life_event`、`pet_memory`、`pet_diary`、`ai_run`、`AiQuotaService`/用户 Key | — |

### 10.2 API 清单（完整）

```
# 私有库
POST   /api/library/audio            multipart(file,title?) → UserMediaVO
POST   /api/library/books            multipart(file)        → BookVO + chapters meta
GET    /api/library                  → {audio,books,photos}
GET    /api/library/books/{id}/chapters/{index} → ChapterVO
POST   /api/library/photos           multipart(file)        → UserMediaVO
DELETE /api/library/{id}             → 204
GET    /api/library/audio/{id}/stream  Range 流式播放

# 活动
POST   /api/activities               {kind,refId,chapterIndex?} → ActivityVO{activityId,petCue,payload}
GET    /api/activities/active        → ActivityVO | null
GET    /api/activities/{id}          → ActivityVO（恢复）
POST   /api/activities/{id}/heartbeat
POST   /api/activities/{id}/cue      {cue:OPEN|MID|END, elapsedMs, durationMs, snapshotBase64?} → {speech,tts,emotion,reflection?,memory?}
POST   /api/activities/{id}/ask      {question,chapterIndex,paragraphIndex} → SSE(delta/done/error)   # READ
POST   /api/activities/{id}/position {chapterIndex,paragraphIndex,positionMs}
POST   /api/activities/{id}/end      {completed,elapsedMs,elapsedReadingMs,cuesSeen?} → {reflection,tts,memoryId,lifeEventId}
POST   /api/activities/{id}/cancel
POST   /api/ai/see                   {source:ROOM|PHOTO, snapshotBase64?|photoMediaId?} → {comment,tts}
```

统一错误码（2026-11-07 审查后收敛，代码与前端文案以此表为准）：

| 码 | 含义 | 典型场景 |
|---|---|---|
| 40901 | 资源不存在 / 不属于你 / 活动已结束 | 跨用户 id、活动被取消或过期后继续操作 |
| 40902 | 已有进行中活动 | 同用户第二个活动入口 |
| 40903 | 并发处理中 | 同一活动的模型调用或提问尚未返回 |
| 40904 | 当前条件不允许 | 白天观星、章节/段落不匹配、未到固定 cue 点、段落不存在 |
| 42200 | 上传或媒体文件不合法 | mime/大小/损坏、房间截图超限 |
| 42201 | 模型输出不合法 | JSON 严格校验失败（重试一次后） |
| 42202 | 书籍解析失败 | 编码/分章失败 |
| 42401 | 模型 / 视觉 / 语音不可用 | 未配置、能力不支持、上游失败 |
| 42402 | 智谱语音额度不可用 | 服务端 TTS 实验开关打开时的上游 429/1113 |
| 42403 | 本机 MeloTTS 不可用 | 未安装模型或本地合成失败 |
| 40801 | 模型响应超时 | 9s 超时 |
| 42901 | 今日额度不足 | `AiQuotaService` 当日次数用完 |
| 42902 | 本活动反应次数用完 | 单活动成功模型调用达到上限 |
| 41301 | 文件超过大小限制 | multipart 超限 |

> 收敛原则：`40901` 只表示「资源/状态已不可用」，不再表示「条件不满足」；`42201` 只表示「模型输出不合法」，上传错误统一 `42200`；`42902`、`40903` 为活动域新增码，前端一律用 `activityErrorMessage()` 映射。

### 10.3 模型调用编排（模型为主）

| 活动 | 调用 | 上下文 | 输出 JSON |
|---|---|---|---|
| LISTEN OPEN | 1 次（+可选视觉） | 人设、宠物状态、关系、最近记忆/活动、歌名/时长/时段/天气、房间图 | `{speech≤40, tts:{rate,pitch,voiceStyle}, emotion}` |
| LISTEN MID | 1 次 | 同上 + cue=45% + 上一句 | `{speech≤30, tts, emotion}` |
| LISTEN END | 1 次 | 同上 + 实际时长/是否切歌 | `{speech≤40, reflection≤80, memoryTitle, memoryText≤60, tts}` |
| READ QA | 每次提问 1 次（SSE） | 人设、当前段+前后段、章标题、记忆 | `{answer≤150}`（流式） |
| READ END | 1 次 | 章标题/关键段/问答数/用时 | `{reflection≤100, memoryTitle, memoryText≤60, tts}` |
| STAR | 1 次 | 星座/时段/天气/心情/最近活动 | `{constellation, story≤120, tts}` |
| SEE | 1 次 | 图片+人设+宠物状态+记忆 | `{comment≤80, tts}` |

- system prompt = 版本化人设（`PersonaProvider`）+ 宠物状态 + 关系 + 记忆 + "只说你看到/经历的，不编造用户隐私"；
- JSON 严格校验（字段/长度/枚举），失败一次重试；仍失败 `42201`；
- 单次超时 8–12s；活动内串行；每活动调用上限：听歌 ≤4 文本 + 1 视觉，读书 = 1+提问数+1，观星 1，SEE 1；
- 失败不产生离线假台词：前端显示重试；媒体继续。

### 10.4 TTS

- `useTtsQueue`：`{text, rate(0.85–1.15), pitch(0.9–1.2), voiceStyle(soft|normal|bright)}` → 按标点切句（≤80 字）→ 服务端本机 MeloTTS 合成播放；失败自动回退 `speechSynthesis`；
- **文本与语气由模型决定**；MeloTTS 使用模型决定的 rate/volume，浏览器回退时映射到系统可用的中文音色（无可用音色 → 默认语音）；
- `data-tts-state = idle|loading|speaking`；`cancel()` 支持切歌/退出/暂停；TTS 期间音乐音量 0.3，结束后恢复；
- 宠物页「让她说话」总开关（默认开）；MeloTTS 不可用 → 一次提示「已切换到浏览器音色」，只显示文字的最坏情况仍保留；
- **2026-11-08 更新**：默认 `engine='auto'`（MeloTTS）；本机模型放在 `data/tts/melo` 即可用，不再受 `AI_TTS_ENABLED` 限制；`AI_TTS_ENABLED=true` 只控制远程智谱 GLM 语音（需 `AI_TTS_API_KEY`），不回落服务器共享 AI Key。

### 10.5 视觉

- 房间截图：复用相机截图管线，隐藏 UI，JPEG ≤800px / ≤300KB；仅内存，不落盘；
- 照片：`user_media`(PHOTO, PRIVATE) → 按 id 读取；
- 模型能力检测：`supports_vision` 用户覆盖 → 模型列表能力字段 → 名称启发式；不支持视觉 → `42401`，前端提示并退回文本；房间快照失败 → 忽略图片继续文本；
- 首次使用视觉时提示"截图/照片会发送给你配置的模型服务"。

### 10.6 上传与解析

- 音频：mp3/m4a/ogg/wav；≤15min、≤30MB；鉴权 Range 播放；
- 书籍：TXT/MD ≤2MB；UTF-8→GBK 检测；章节规则：`第[一二三…0-9]+[章节回]` 或 `#` 标题，否则 2000 字/块；正文纯文本渲染；
- 照片：jpg/png/webp ≤5MB；
- 用户限额（音频 20 / 书籍 20 / 照片 50）；全部私有、无外链、无 CDN。

### 10.7 与现有系统集成

- 宠物走位复用现有寻路/目标系统；表演复用 `sit/sway/look_up/talk`；活动期间暂停自主行为；
- 活动结束写 `pet_life_event`/`pet_memory`/日记草稿；关系/心情加成；
- `LifeContextBuilder` 增加最近活动；聊天 prompt 带最近活动（最多 3 条）。

## 11. 非功能要求

- 性能：cue 反应 ≤3s（模型 p90）、TTS 开播 ≤500ms、房间图压缩 ≤300KB、接口不阻塞播放；
- 隐私：私有媒体不进静态公开目录；全部鉴权；房间快照不落盘；照片可删除；
- 无障碍：TTS 可关、语音均有文字气泡、键盘可操作、reduced-motion 关闭粒子/摇摆；
- 测试：模型客户端可注入假实现、cue 调度器可注入时钟、Playwright 断言 `data-tts-state`/气泡/宠物状态/调用次数（不断言音频）；390 无横向溢出；
- 安全：上传 mime 白名单/大小限制；书籍按纯文本渲染；模型输出仅文本/参数。

## 12. 里程碑（每个里程碑都是端到端闭环，不是单点功能）

| 阶段 | 端到端范围（含完整流程验收） |
|---|---|
| **M1 一起听歌** | 上传音频 → 列表 → 唱片机 → 创建活动 → 宠物走位/摇摆 → OPEN（含房间截图）/MID/END 三次模型反应 → TTS → 正常结束写听后感/记忆/日记/关系 → 切歌/暂停/退出/关页/失败重试/额度不足/并发活动 全分支 → 390/reduced-motion |
| **M2 一起读书** | 上传 TXT/MD → 分章 → 选章开始 → 宠物到位 → 阅读高亮 + 进度保存 → 段落问答 SSE+TTS → 章末读后感/记忆/日记 → 退出/续读/解析失败/模型失败/换书 全分支 |
| **M3 看星星 + 让她看看** | 观星台 → 星座故事 1 次调用 + TTS → 结束入记忆；房间「让她看看」+ 照片视觉；视觉失败降级；隐私提示 |
| **M4 打磨** | 次日自主生活引用、日记联动、错误态/限额/验收报告与截图 |

## 13. 完整流程验收清单（按活动）

**LISTEN**：上传/删除音频；创建活动；宠物走位；三次 cue 各一次模型调用且幂等；OPEN 带图/不带图两态；TTS 起播与 ducking；暂停/继续/拖动/切歌；正常结束写 4 条数据（reflection/life/memory/diary）；END 失败重试；关闭页面取消；额度不足提示；并发活动 409；390；reduced-motion。

**READ**：书籍解析（多章节/无章节回退）；章节打开；高亮随滚动；提问带上下文（校验 prompt 内容）；SSE 流式与打断；章末读后感写入；刷新续读；中途退出保存进度；解析失败/超限/模型失败/换书；390。

**STARGAZE**：夜晚才可进；星座故事 1 次调用；TTS；结束入记忆；关 overlay 取消；重试/换星座；白天禁用；390。

**SEE**：房间截图（大小/无 UI/不落盘）；照片上传/私有/删除；视觉不支持提示；首次隐私提示；失败不影响房间操作；390。

## 14. 风险与限制

| 风险 | 缓解 |
|---|---|
| 上传内容版权 | 全部私有、不进社区；上传页明示"仅自己可见"，不提供分享 |
| 浏览器 TTS 音色不统一/部分浏览器缺失 | 默认开但可关；不可用时文字兜底；后续可换服务端 TTS |
| 视觉模型不支持/看错 | 能力检测 + 明确错误；prompt 限制"只说图里看得到的"；失败退回文本 |
| cue 固定不等于副歌 | 本期接受；后续可加用户手动标点/能量分析 |
| 模型延迟/限流 | 8–12s 超时 + 重试按钮；不阻塞播放；额度提示 |
| 大文件播放卡顿 | Range 流式播放 + 30MB/15min 限制 |
| 书籍解析质量 | 只支持 TXT/MD + 固定切分规则；失败提示重传 |
| 测试不确定性 | 假时钟/假模型/数据状态钩子，不做音频断言 |

## 15. 非目标（本期明确不做）

服务端 TTS、语音输入（STT）、实时语音通话、副歌/节拍识别、划线书签、EPUB/PDF、社区分享/内容公开、视频理解、多用户一起听/读、离线 AI 台词、听歌/读书的历史统计报表。

## 16. 明日（M1）开工顺序

1. 迁移 V24：`user_media`、`shared_activity`、`activity_event`、`activity_reflection`（books M2 迁）；
2. 私有音频上传/列表/删除/Range 播放 API + 前端上传入口；
3. 活动服务：创建/active/恢复/心跳/cancel/end、并发约束、暂停自主生活；
4. 宠物走位/摇摆指令接入（复用现有寻路与表演状态机）；
5. 听歌 ActivityShell + ListeningPanel（音频、cue 调度器、暂停/切歌/退出、进度）；
6. 模型：LISTEN OPEN/MID/END prompt + JSON 校验 + ai_run + 额度 + 幂等；
7. 视觉：房间截图管线 + OPEN 附带截图 + `/api/ai/see` 手动按钮；
8. 浏览器 TTS 队列 + ducking + `data-tts-state`；
9. 结束写 life event/memory/日记草稿 + 关系加成 + 次日上下文；
10. 测试与验收：单元（cue/JSON/额度/并发）、Playwright（活动/宠物/三 cue/TTS 状态/失败重试/390/reduced-motion）、验收记录与截图。

## 17. 实现与验收（2026-11-07）

### 17.1 交付范围

| 层 | 落点 |
|---|---|
| 数据 | Flyway V24–V27：`user_media`、`shared_activity`、`activity_event`、`activity_reflection`、`book`/`book_chapter`、`photo_interpretation`；`pet_ai_run` 视觉/Token、`pet_diary.draft` |
| 后端 | `backend/src/main/java/com/pixroom/activity/`（私有库、活动运行时、模型编排、SSE 问答、视觉）、`PetSpeechController`/`MeloSpeech`（本机默认 TTS）、生活/日记/记忆/每日回顾接入 |
| 前端 | `ListeningPanel`、`ReadingPanel`、`StargazingPanel`、`VisionPanel`、`PhotoAlbumSection`、`useTtsQueue`、`cueSchedule`、`activityError`、`useActivityWalk` |
| 测试 | `backend/src/test/java/com/pixroom/activity/`（32 项）、前端单测 31 项、`frontend/tests/activity-api-check.mjs`（62）、`frontend/tests/activity-check.mjs`（37）、假模型与一键环境 `scripts/activities_acceptance_env.py` |

### 17.2 与设计稿的差异（以实际实现为准）

1. **TTS 默认值已更新**：本机 MeloTTS 为默认朗读方式（模型安装后即可用）；远程智谱 TTS 仍默认关闭（`AI_TTS_ENABLED=false`），不回落服务器 AI Key；浏览器 TTS 作为兜底保留。
2. **刷新续读**沿用「cancel + restart」（设计 §9.4 的 M1 简化口径），活动 ID 会变化，前端给出提示；服务端真 resume 未实现。
3. **错误码**从设计稿 6 个扩展为 14 个（新增 40903/40904/42902/42402/42403/41301 等）：`40901` 只表示资源/状态不可用，`42201` 只表示模型输出不合法，上传错误统一 `42200`，白天观星等条件不满足用 `40904`。
4. **视觉能力**按用户覆盖 → 模型列表能力字段 → 模型名判断；不支持时返回 42401 并退回文字；看图回复允许纯文本或 JSON comment。
5. **房间截图**仅内存、不落盘；前端压缩后服务端二次校验，非法截图降级为纯文本，不打断 OPEN。

### 17.3 验收结果

| 项 | 结果 |
|---|---|
| 后端 | `mvn -f backend/pom.xml test` → 221 passed / 0 failed（原 189 + 32） |
| 前端 | `npm run check` 通过；`npm test` 261 passed；`npm run build` 通过（RoomPage 473.5KB raw / 146.7KB gzip） |
| API 验收 | 62/62：上传与 Range、三 cue 幂等、45%/收尾门槛、结束写 4 条、失败不挤占预算、401→42401、读书 SSE 幂等、观星、视觉、跨用户隔离、草稿转正、限额 |
| UI 验收 | 37/37：听歌全流程 + TTS 状态 + 日记提示、互斥提示、读书 SSE、视觉/相册、390 无横向溢出、reduced-motion |
| 截图 | `docs/assets/shared-activities/` 17 张 |
| 迁移 | 空库 Flyway 0→27 全绿；开发库 V23→V27 已应用 |

### 17.4 一键复跑

```powershell
mvn -f backend/pom.xml -DskipTests package
python scripts/activities_acceptance_env.py run
# 产物：frontend/screenshots/activity/*.log；截图 docs/assets/shared-activities/
# 单独重跑：npm --prefix frontend run test:activity:api / test:activity
```

隔离库 + 本地假模型（`scripts/acceptance/mock_model.py`）保证零真实模型成本与确定性；真实模型只做人工冒烟。

### 17.5 归档

- 原始设计稿（本文 §1–§16）：已清理
- M1–M3 审查与修复：已清理
- M1–M4 验收记录：已清理
