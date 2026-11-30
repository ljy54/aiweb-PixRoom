# 20 · 小鲸自主生活 L1 实现记录（含 L2 交互子集）

日期：2026-11-05。对应方案：19-living-companion-implementation.md。本文记录**已实现并验证**的部分、真实模型证据、失败与取舍，以及仍需观察/未交付的边界。2026-11-05 接续批次补上聊天动作信封、SSE 生活事件流、L3 模型创作、L4 回顾/记忆纠正、预算与调度拆分；真实模型复查受供应商 429 限制的情况单独记录在 §6.7。

## 1. 交付范围

| 方案条目 | 状态 | 说明 |
|---|---|---|
| L1 PersonaProvider + 版本化人设 | ✅ | `ai/persona/xiaojing-v1.md`，聊天与规划共用 |
| L1 生活上下文六层组装 | ✅ | 位置/状态、关系、世界目标、事件、记忆、念头/计划/上一结果、用户请求 |
| L1 运行状态/念头/计划/步骤/模型运行/证据表 | ✅ | Flyway V12，共 6 张新表；不改旧表结构 |
| L1 模型规划器 + 严格校验 | ✅ | 一次调用产出念头+目标+≤3 步；schema/引用/场景/目标/证据校验 |
| L1 服务端调度（关页面仍推进） | ✅ | `LifeScheduler` 每 15s 批量领取到期用户，DB 租约、单实例/多实例安全 |
| L1 执行器 WAIT/TRAVEL/ACTIVITY | ✅ | 复用私人世界真实路径/活动热点与事件；HOME 可指定真实家具 |
| L1 结果事件/记忆接通 | ✅ | 旅行与活动只由 `WorldService` 真实完成写事件；记忆桥沿用 V9/V10 |
| L2 用户明确请求进入同一规划通道 | ✅ | `POST /api/pet/life/request` + 宠物页“现在的她”输入框；取消旧计划、在安全点停下、优先规划 |
| L2 取消/暂停/统一 UI | ✅ | `POST /plans/{id}/cancel`、`PUT /autonomy-settings`、生活状态 API |
| L2 活跃度档位（安静/正常/活泼） | ✅ | 只改思考节奏：在线间隔/离线间隔/每日上限；设置即时生效，见 §10 |
| L2 来源删除传播 | ✅（基础） | 删除记忆时按 `pet_life_evidence` 取消依赖念头/计划；已发生动作不改写 |
| L2 完整 `speech + proposedPlan` 聊天信封 | ✅（接续批次） | 普通聊天仍逐字流式；行动请求由服务端先校验/接收再展示承诺；暂停自主生活时退回普通聊天 |
| L2 SSE 生活事件流 | ✅ | `GET /api/pet/life-stream` 首帧权威快照，之后发 `plan.accepted / action.started / action.completed / plan.completed` |
| L3 模型选择装饰/建造提案 | ✅ | 只从花园真实候选选择；装饰立即真实出现；建筑只生成待用户同意的提案；V16 修正步骤类型 CHECK |
| L4 每日回顾 / 兴趣成长 / 主动分享 | ✅（有界） | 每天最多 1 次、18:00 后、当日有 WORLD 事件才调用；兴趣用试探语气；`shareText` 在回顾卡展示，不做推送 |
| L4 记忆纠正 / AI 读取权限 | ✅ | 可纠正内容、切换 AI 可见性；撤销依赖该记忆的念头/未完成计划，不重写已经发生的动作 |
| 预算可见 / token 用量 / 失败退避 | ✅ | `pet_model_usage` + `GET /api/pet/life-budget`；失败指数退避封顶 1h，连续 5 次失败熔断 1h |
| 调度拆分 / 租约 fencing | ✅ | 世界推进同步执行、模型规划进独立 2 线程池；计划写入与唤醒带租约 owner fencing |

## 2. 代码落点

后端新增 `com.pixroom.life`：

- `PersonaProvider`、`LifeProperties`、`LifeConfiguration`
- `LifeActivityLevel`：安静/正常/活泼三档节奏参数（最小间隔、离线间隔、每日上限）的唯一来源
- `LifeContextBuilder`：六层上下文 + 候选目标/活动目录；聊天只取精简版
- `LifePlanner`、`PlanValidator`、`StepPayloads`
- `LifeRepository`、`LifePlanStore`、`ActionExecutor`
- `LifeRuntimeService`（实现 `world.LifeBridge`）、`LifeCoordinator`、`LifeScheduler`
- `LifeStateService`、`LifeController`、`ModelAvailability`/`ConfiguredModelAvailability`

接续批次（2026-11-05 16:00–17:00）新增：

- `ChatPlanService`：聊天 `speech + proposedPlan` 信封；普通聊天或暂停自主生活时走原流式回复；行动计划先校验/接收再向用户展示承诺。
- `LifeStreamController`：`GET /api/pet/life-stream`，首帧权威快照，之后按前后快照差异生成 `plan.accepted / action.started / action.completed / plan.completed`。
- `DailyReflectionService/Store/Controller`：每日回顾、真实事件来源校验、兴趣上下文注入规划、`GET /api/pet/reflections`。
- `LifeBudgetController`：规划/回顾次数与 token 用量只读视图；`pet_model_usage` 记录每次调用的 usage，未知用量单独计数。
- `MemoryPermissionController` + `PetMemoryService`：记忆内容纠正与 AI 读取权限，均复用来源撤销通道。
- `LifeScheduler`：同步 `advance` 只推进真实世界，模型规划进入独立 `life-planning` 线程池；`LifeRepository.setNextWakeOwned/ownsLease` + `LifePlanStore` owner fencing；失败次数驱动的指数退避与 5 连败熔断。
- `WorldService.creationOptions/planCreation`、`LifeContextBuilder` 创作候选、`ActionExecutor` 的 `DECORATE/PROPOSE_BUILDING`：模型只能从服务端给出的真实候选里选择装饰或建造提案。
- `HomeLayoutProvider`：`WALL` 组件在正下方最近可走地板生成 `LOOK_UP` 热点；`WorldController.ActivityRequest` 支持可选 `componentId`，私人世界点击墙上物品即精确触发“抬头看看”，不会误触地板移动。
- `WorldService`：步行单格 100ms、跨场景 1.5s、`LOOK_UP` 2.5s；`LifeProperties` 世界调度默认 1s，前端世界轮询 1s，缩短点击/切换的等待感。

世界引擎改动（不复制位置/事实表）：

- `WorldService.tick()` 返回 `WorldTick`（快照 + 完成/受阻塞 `WorldOutcome`），`reconcile` 保持兼容
- 计划专用入口 `planTravel/planActivity/stop`：不触发用户 revision，不在行锁内调模型
- `LifeBridge.aiManaged()` 为真时不再运行旧规则随机活动选择器
- `HomeLayoutProvider.exploreTarget()` 按真实家具 ID 解析互动点；房间版本变化时拒绝盲用旧 ID

接线：`RoomService.saveLayout`、`PetService.act`、`PetChatService.chat`、`PetMemoryService` 通过 `LifeRuntimeService` 递增 `context_revision` 并唤醒规划；聊天 `PromptBuilder` 使用同一份人设与生活上下文。

## 3. 数据模型（V12–V16）

`pet_life_runtime`、`pet_thought`、`pet_plan`、`pet_plan_step`、`pet_ai_run`、`pet_life_evidence`。要点：

- 每用户一行 runtime：`context_revision`、`next_wake_at`、`lease_owner/lease_until`、`active_plan_id`、`last_plan_at`、`last_seen_at`、后台窗口、用户待处理请求。
- V13 给 `pet_life_runtime` 增加 `activity_level`（`QUIET/NORMAL/LIVELY`，默认 `NORMAL`，带 CHECK 约束）；已有用户升级后为 `NORMAL`，行为与改动前一致。
- V14 `pet_daily_reflection`：`(user_id, reflection_day)` 主键，每天最多一条；存摘要、试探兴趣、分享文本与来源事件 JSON，状态区分 `RUNNING/SUCCEEDED/FAILED/STALE`。
- V15 `pet_model_usage`：每次模型调用一行，只存 `purpose`、输入/输出 token 与时间；不存 Key、不存提示词。没有 usage 的调用保留 NULL，预算接口单独报告“未上报”次数。
- V16 放宽 `pet_plan_step.type` 的 CHECK，允许 `DECORATE/PROPOSE_BUILDING`；没有该迁移时 L3 步骤会在 MySQL 写入阶段被拒绝。
- 计划步骤唯一键 `(user_id, plan_id, step_index)`；开始与完成分开记录，重复调度返回既有状态。
- 计划接收与唤醒写入带租约 owner 条件（`setNextWakeOwned`/`accept(..., leaseOwner)`），失去租约的旧 worker 不能覆盖新计划或唤醒时间。
- `pet_ai_run` 不存 Key、不存完整提示词，只存模型、状态、失败类别、延迟与 200 字摘要。
- 所有时间 DB 用 DATETIME(3)，对外 epoch 毫秒；`pet_life_event` 仍是唯一事实源。

## 4. API

- `GET /api/pet/life-state`：真实位置/状态、有效念头、当前/最近计划、最近真实结果、连接状态、版本、暂停设置、待处理请求；`settings` 含 `activityLevel` 与三个生效数字（`planningMinIntervalSeconds`、`offlinePlanningIntervalMinutes`、`dailyPlanningLimit`）。
- `PUT /api/pet/autonomy-settings {enabled?, backgroundWindowHours?, activityLevel?}`：字段全部可选，只传要改的。暂停会取消未开始步骤并在安全点停下；恢复立即唤醒。档位缺省保持原值（旧客户端兼容）；切档立即重算 `next_wake_at`，但不取消、不打断正在执行的计划；非法档位被 Jackson 枚举绑定拒绝为 400。只切档的请求不携带 `enabled`，服务端也只在 `enabled` 实际变化时才执行暂停/恢复副作用（最终审阅修复：避免暂停中切档停掉收尾动作、或隐藏标签页的过期状态反向恢复/取消）。
- `POST /api/pet/plans/{id}/cancel`：幂等，仅本人；取消未完成步骤与依赖念头。
- `POST /api/pet/life/request {request}`：用户明确请求，排队进入同一规划通道；HTTP 不等待模型。宠物页“现在的她”卡片提供输入框与“让她去做”按钮。
- `GET /api/pet/life-stream`（SSE）：连接首帧发 `snapshot`（与 `life-state` 同结构；连接时记录一次最近出现），随后每 3 秒按权威状态差异补发 `plan.accepted`、`action.started`、`action.completed`、`plan.completed`；周期快照读取不刷新 `last_seen_at`，断线重连只依赖快照，不要求 `Last-Event-ID` 补齐。
- 聊天 `POST /api/ai/chat`：普通聊天照旧流式；需要行动时 SSE 帧新增 `plan.accepted`（`{planId}`）与 `plan.rejected`（`{message}`）；服务端先校验并接收计划、再输出 `delta` 中的 `speech`，不会先把未校验承诺发给用户。
- `GET /api/pet/life-budget`：今日规划尝试/上限、回顾次数、输入/输出 token、未上报用量的调用数、连续失败数。
- `GET /api/pet/reflections`：最近最多 7 天成功回顾（摘要、试探兴趣、想对主人说的话）。
- `PATCH /api/pet/memories/{id}/content {content}`：纠正记忆内容；重置来源为 `USER`，删除旧世界记忆并撤销依赖旧内容的念头/未完成计划。
- `PATCH /api/pet/memories/{id}/permission {aiReadable}`：切换 `AI/PRIVATE`；设为私密时撤销依赖该记忆的念头/未完成计划，允许时重新唤醒上下文。
- 前端 `useLifeStateQuery` 订阅 SSE 并用 60 秒轮询兜底；世界页仍只读 `GET /api/world`，不再用 reconcile 推进。

## 5. 自动化验证

后端（`mvn -f backend/pom.xml test`）：

```text
Tests run: 130, Failures: 0, Errors: 0, Skipped: 0
```

覆盖重点：

- `LifeContextBuilderTest`：上下文含真实位置、事件 ID、记忆 ID、家具 targetId；聊天上下文不暴露规划 schema。
- `LifePlannerTest`：捕获实际发送的 system/user prompt，确认人设、BEACH、事件、记忆、目标、动作目录真的传出；非 JSON/夹带解释/空输出被拒绝；无模型与日额度不调用模型，失败记录 `pet_ai_run`；日额度来自调用方传入的档位值（12 次后安静档 LIMIT，80 上限的活泼档仍可调用）。
- `PlanValidatorTest`：未知动作/场景/目标/证据、超步骤、REFLECTION 带动作、WAIT 越界均拒绝；允许“TRAVEL→ACTIVITY→WAIT”；兼容模型把 `thought` 写成字符串的格式变体后再做完整校验。
- `LifeCoordinatorTest`：H2 + 真实 `WorldService` 跑通 BEACH→GARDEN→HOME→活动；步骤与事件 ID 一致；非法目标/阻塞不伪造事件；WAIT 计划按时完成；租约互斥与过期恢复；`context_revision` 变化时拒绝过时计划；安静档把下次规划推迟到 600s、活泼档 61s 后允许规划、计划完成按当前档位设置唤醒、切档持久化并立即唤醒且不打断执行中计划、缺省档位不重置。
- `LifeRuntimeServiceTest`：删除记忆只撤销依赖证据的念头/计划，保留其他来源；页面读取不唤醒模型，用户操作会唤醒；首次唤醒仍为正常档 120 秒。
- `LifeActivityLevelTest`：三档参数、未知值回退正常档、`SettingsRequest` JSON 绑定与非法档位 400。
- `LifePlanStoreTest`：安静档 reflection 无计划分支按 `max(5min, 2×600s)=20min` 设置下次唤醒。
- `LifeRepositoryActivityLevelTest`：新 runtime 默认 `NORMAL`，档位按用户持久化。
- `ChatPlanServiceTest`：普通聊天不建计划；非法/多余字段信封被拒绝；被拒计划不泄露“已经做了”的承诺；成功接收才返回 planId；暂停自主生活时返回 null 走普通聊天。
- `DailyReflectionServiceTest`：同一天只尝试一次；来源必须是当日真实事件；带 steps/缺失来源的回顾被拒绝；回顾上下文能注入后续规划。
- `LifeBudgetControllerTest`：只统计 PLAN 尝试、回顾次数、已知 token 与未上报调用；按用户隔离。
- `LifeSchedulerTest`：慢模型不阻塞世界 tick；同一用户不会并发重复规划。
- `WorldServiceTest` 新增：模型创作必须有真实证据、装饰幂等、未同意建筑不落地；`PlanValidatorTest` 新增：创作只能在花园、只能选真实候选、不能接在活动后。
- `LifePlanStoreTest` 新增：失去租约的旧 worker 不能接收计划。
- 前端 `npm run test:unit -- --run` → **11 files / 62 tests**；`npm run check`、`npm run build` 通过。

## 6. 真实模型验收（2026-11-05，demo 账号用户级 deepseek-flash）

验收全部通过 API 完成，世界推进来自服务端调度，不是页面 `reconcile`。

### 6.1 自主闭环（无用户请求）

- 12:06:29 规划成功（ai_run#2）。念头：“在海边坐了半天，风都吹得有点钝了。想回小屋，躺到小圆床上歇一会儿，等力气慢慢回来。”
- 计划#1：goal=“回小屋，在小圆床上躺一会儿，把精力缓过来”；步骤 TRAVEL HOME → ACTIVITY REST。
- 12:07:04 到达小屋，事件 44「小鲸来到了我的小屋」；12:08:04 在「小圆床」完成休息，事件 45「小鲸歇一会儿」；计划#1 SUCCEEDED，两步 `result_event_id` 分别指向 44/45，runtime `active_plan_id` 清空。
- 位置推进：BEACH → GARDEN（中转）→ HOME，均在服务端 tick 中完成。

### 6.2 用户明确请求

- 12:15 保存房间布局（真实 `ROOM_EDIT` 事件）后调用 `/api/pet/life/request`：“回家看看新摆的灯，然后在灯旁边待一会儿”。
- ai_run#6 成功；计划#2 origin=USER，goal=“在屋里找到新摆的灯，在灯旁边安静待一会儿”，步骤 ACTIVITY EXPLORE（真实家具「草莓蛋糕」旁）→ WAIT。
- 12:16:17 事件 46「小鲸在房间里探索」；WAIT 步骤 RUNNING（420s）。
- 12:17 调用取消接口：计划#2 CANCELLED、WAIT 步骤 CANCELLED、actor 在安全点 IDLE；旧念头取消；随后暂停/恢复自主生活，`mode` 正确在 AI→PAUSED→AI 变化。

### 6.3 服务重启恢复（不伪造关机期间经历）

- 12:44 用户请求“去海边看一会儿海，然后在海边歇一会儿”；计划#11 执行到 BEACH、ACTIVITY WATCH_WAVES 进行中（崩溃前 actor.state=ACTING，尚未完成）。
- 12:44:30 左右停掉后端进程，模拟服务器关闭约 25 秒，再重启。
- 重启后调度器恢复该计划，把已经到期的真实活动结算为事件 57「小鲸听海看浪」，两步 result_event_id 完整，计划#11 SUCCEEDED；没有重复步骤或重复事件，也没有补造关机期间的新经历。

### 6.4 最终构建回归（2026-11-05 12:58–13:07）

- 后端以最终构建重启后，服务端自主规划出计划#12：TRAVEL → ACTIVITY → WAIT 三步，全部 SUCCEEDED；说明“真实动作优先、等待后再规划”的修复没有打断自主闭环，WAIT 在活动后也能正常完成。
- 期间观察到的旧问题“计划因她正在路上而受阻”已由 `LifeCoordinator.handleIdle` 的新规则修复：TRAVELING/ACTING 时不开始新规划，等真实动作结束后再规划（用户明确请求仍会先在安全点停下再规划）。

### 6.5 聊天连续性

- 聊天提问“你现在在哪儿呀？在做什么？”；回答：“我在小屋里歇着呢，刚在草莓蛋糕旁边转了一圈，现在靠着小圆床坐下了……”——位置与最近真实事件来自服务端上下文，不是固定文案。

### 6.6 真实模型失败与处理

模型并非每次都能一次输出规范 JSON。实施期间记录了：

- ai_run#1 `VALIDATION_STEP`：模型给出多步顺序不合规；
- ai_run#3 `NON_JSON`：返回内容不是单一 JSON 对象；
- ai_run#4/#5 `VALIDATION_STEP/UNKNOWN_FIELD`：模型把 `thought` 写成字符串并把 `kind` 提到顶层；
- 处理：提示词收紧“步骤形式只能是…”，校验器允许 ACTIVITY 后的 WAIT；对 `thought` 字符串这一已知格式变体先归一化再做完整校验。没有把不可解析文本当动作，没有在失败时生成随机活动或模板心声。
- 最终 ai_run#6 成功；失败均保留在 `pet_ai_run`，预算按实际尝试计数。

### 6.7 接续批次真实模型复查（2026-11-05 16:25–16:45）

- 目标：复查聊天 `speech + proposedPlan` 信封、V16 后的创作步骤和每日回顾。
- 结果：**未完成真实模型复查**。配置的 `glm-4.7-flash`（`open.bigmodel.cn`）持续返回 `429 Too Many Requests`：16:30、16:32 的聊天请求在 `event:meta` 之后直接失败；服务端日志为 `WebClientResponseException$TooManyRequests`，同日 `pet_ai_run` 中 demo 与测试账号的大批 `TOOMANYREQUESTS` 是同一原因。
- 修复后的实际帧序列（`doc20-model-check` 在 16:47 运行）：`meta,fallback,delta,delta,...,done`——模型不可用时聊天正确降级到离线陪伴，不再只剩一条技术错误；因没有计划被接收，脚本按预期断言失败。
- 处理：
  1. 把 `roomsync_*` 测试账号的 runtime 全部暂停并把 `next_wake_at` 推到 2099；`room-world-sync-check`、`scripts/smoke_api.py`、`doc20-check`、`doc20-model-check` 在注册/登录后立即暂停自主生活，最后保持暂停。测试账号不再长期占用共享模型 Key。
  2. 模型限流/超时且尚未输出任何内容时，聊天恢复离线陪伴降级（`fallback` + 本地规则回复）；“模型回复了但不合信封”仍按输出一致性失败返回错误，不伪造动作承诺。
- 复查命令：`npm --prefix frontend run test:doc20:model`（会真实调用一次模型并把测试账号重新暂停；需要供应商额度恢复）。
- 待补：额度恢复后录制“普通聊天不建计划 / 明确请求生成计划 / 计划被接收后执行完成”三条真实闭环。

## 7. 取舍与边界（Rulings）

1. **AI 模式接管后旧规则自主选择器停用**：runtime 一旦存在，`WorldService` 不再用序号轮换随机活动；模型不可用时只保留真实状态、睡眠/衰减、用户直接操作与已接受计划，界面显示 OFFLINE/DEGRADED，不用模板心声冒充 AI。代价：无模型用户的旧“随机活动”行为不复存在。
2. **`thought` 字符串 + 顶层 `kind` 归一化**：这是对模型常见格式变体的兼容，不是放松动作约束；归一化后仍执行字段/引用/场景/目标/证据全套校验。
3. **允许 `ACTIVITY → WAIT`**：用户明确说“待一会儿”时，活动后短暂停留是合理计划；WAIT 仍最多一个且必须最后。
4. **不做结果感受的独立模型调用**：L1 先保证“计划-执行-事件-记忆”闭环；下一次规划可读取上一真实结果并据此形成念头。L4 再做独立回顾/反思。
5. **后台窗口**：默认最后活跃 24 小时内，到期规划受当前档位的最小间隔与日额度约束；超出窗口暂停新规划，但已接受计划仍执行完。服务器关闭期间不补造经历。
6. **真实动作优先于新规划**：小鲸正在旅行或活动中时，调度器不会开始新的规划，只等当前动作结束；避免“刚接收计划就因正在路上而受阻”。用户明确请求会先让她在安全点停下再规划。
7. **世界推进与模型可用性解耦**：`LifeScheduler` 始终注册并 tick 世界；模型不可用只影响新规划，不影响用户触发的旅行/活动完成与事件落库（独立审阅指出的原 15 分钟冻结已修复）。
8. **全局开关回退规则生活，用户暂停不回落**：`app.life.enabled=false` 时调度器仍按旧规则推进世界、取消未完成 AI 计划，状态 `mode=LEGACY`；用户单独暂停时仍保持 AI 管理，只是不规划、不产生新自主动作。
9. **用户直接移动/旅行优先**：用户 world API 操作会取消正在等待/执行的自主计划，防止旧计划在错误场景继续（ACTIVITY payload 现在同时保存 scene 与 target，服务端执行前校验当前场景、房间版本与真实家具活动点）。
10. **过期与终态守卫**：计划过期会取消未完成步骤；终态写入带 `status IN (PENDING,RUNNING)` 守卫，避免取消后的旧 worker 把计划改成 FAILED/SUCCEEDED。
11. **生活状态推送**：SSE 连接每 3 秒推送权威快照（快照读取不刷新 `last_seen_at`）；页面仍保留 60 秒轮询兜底；隐藏标签页关闭 SSE、停止轮询，避免“最近活跃窗口”被无限续期；规划间隔仍按当前档位与后台窗口。
12. **活跃度只改节奏**：三档只影响在线最小间隔、离线间隔、每日规划上限；不进入规划提示词、不改行为风格、WAIT、步骤数与执行逻辑。正常档三值等于改动前默认（120s/45min/40 次），老用户升级后行为不变。
13. **设置请求字段级更新**：`PUT /autonomy-settings` 的 `enabled`、`backgroundWindowHours`、`activityLevel` 都可缺失；只切档时不携带 `enabled`，服务端也只在开关实际变化时才执行暂停/恢复副作用（避免暂停中的收尾动作被停掉，或过期页面反向恢复/取消）。旧客户端继续发送完整 `{enabled, ...}` 完全兼容。
14. **reflection 唤醒只有一个写入者**：无计划反思的 `next_wake_at` 由 `LifePlanStore` 在行锁内按最新档位写入；协调器不再用 tick 开始时的旧 runtime 快照二次覆盖，否则模型调用途中切档会被延迟一轮才生效。
15. **聊天信封严格、降级分开**：普通聊天逐字流式；有 runtime 且自主生活开启时，行动请求必须返回 `speech + proposedPlan` 信封，服务端先校验/接收再展示 `speech`。模型回复了但不合信封 → 输出一致性错误，不伪造回复；模型限流/超时/空输出 → 恢复离线陪伴降级（`fallback` + 本地规则文本）。暂停自主生活时聊天走普通流式，不尝试建计划（避免“暂停后连普通回复都收不到”）。
16. **SSE 以快照为唯一恢复依据**：连接首帧是权威 `snapshot`；`plan.accepted/action.started/action.completed/plan.completed` 由前后两次权威状态差异生成，不是模型事件。断线重连不要求 `Last-Event-ID` 补齐。
17. **创作只从服务端真实候选选**：`WorldService.creationOptions` 按真实收藏、阅读、星夜、冷却和已放置状态给出候选；模型只能选候选里的 targetId。装饰立即真实落成并写 `AUTO_DECORATE` 事件；建筑只写 `BUILD_PROPOSED` PENDING 提案，仍需用户在既有提案界面同意。V16 才允许 `DECORATE/PROPOSE_BUILDING` 写入 `pet_plan_step`。
18. **每日回顾有界**：18:00 后、当日有 WORLD 事件、最后活跃在窗口内、当天未尝试过才调用一次；来源事件 ID 必须是当日真实事件；兴趣/分享只作为可修正候选，输出不含行动或建造承诺。失败也占当天唯一一次尝试。
19. **记忆纠正与权限语义**：纠正内容后 `source=USER`、换新 `dedupeKey`，标记旧世界记忆删除并撤销依赖旧内容的念头/未完成计划；切换 AI 读取权限时只改 `visibility`，设为私密撤销依赖，恢复可见则重新唤醒上下文。已发生的动作不改写。
20. **token 用量与预算**：规划和每日回顾调用记录 `pet_model_usage`（未知 usage 也保留 NULL 行）；预算接口只统计 PLAN 次数、回顾次数与已知 token，聊天调用暂未计量。失败尝试计入日额度，不通过重试绕过。
21. **调度拆分与租约 fencing**：`advance` 同步推进真实世界与已接受步骤；模型规划进入固定 2 线程、队列 20 的线程池，队列满时留待下轮，绝不在调度线程调用模型。计划接收、唤醒写入均校验租约 owner；失去租约的旧 worker 不写计划。新增 `setNextWakeOwned` 避免旧 worker 覆盖新唤醒。
22. **失败指数退避 + 熔断**：按连续 PLAN 失败次数指数放大基础退避，封顶 1 小时；最近 8 次里连续失败 ≥5 且距上一次尝试不足 1 小时时直接推迟，不在格式不稳定的模型上连续烧额度。
23. **暂停/取消先检查世界是否初始化**：未初始化世界的用户也可以暂停自主生活或提交请求；`WorldService.initialized` 为假时跳过 `stop/poke`，避免事务内抛异常后 `UnexpectedRollbackException` 把 500 抛给用户。
24. **测试账号生命周期**：`roomsync_*`、`smoke_api` 的 `ua*/ub*`、doc20 测试账号都是一次性账号；注册后立即 `enabled=0`，脚本结束时保持暂停；历史账号已从数据库删除，不再抢用共享模型 Key。
25. **移动与墙面互动节奏**：单格步行 100ms、跨场景穿越 1.5s、世界调度 1s；点击地板只产生一次短 `MOVE`，不再“点一下走几秒”。墙上物品仅通过 `LOOK_UP` 精确互动（2.5 秒），点击不会落到地板移动；没有墙面候选时活动目录不出现“抬头看”。

接续批次后仍保留的限制（详见 §11）：租约只有 owner fencing、没有 generation 递增；SSE 每个客户端每 3 秒拉一份完整状态；聊天调用未记录 token；“主动分享”只展示在回顾卡，没有推送；真实模型信封复查被供应商 429 阻塞；浏览器断开 SSE 时 Tomcat 仍会记录 IO 错误日志（功能无影响）。

## 8. 复验结果（2026-11-05 12:33–12:35，最终构建）

- 后端：`mvn -f backend/pom.xml test` → **93 tests, 0 failures, 0 errors**。
- 前端：`npm run check` exit 0；`npm run test:unit -- --run` → **10 files / 59 tests 通过**；`npm run build` exit 0。
- 浏览器（Vite 5173 + 后端 8080）：
  - `node tests/life-check.mjs` → 17 PASS；
  - `node tests/living-companion-check.mjs` → 6 PASS；
  - `npm run test:world` → 10 PASS；
  - `npm run test:room:sync` → 5 PASS（独立新账号）。
  - 宠物页“现在的她”输入框 + “让她去做”按钮手工浏览器验证：请求成功入队（requestQueued=true）、无 console/page error。
- 独立审阅后新增的回归：无模型/暂停时世界仍按 tick 推进、用户直接移动取消自主计划、暂停用户动作收尾、活动目标场景校验；后端测试由 88 增至 93。
- 后端重启后 `Flyway` 显示 schema 已是最新 V12；`scripts/life_api_smoke.py` 只读检查通过。

### 8.1 活跃度档位复验（2026-11-05 13:31–13:40）

- 后端：`mvn -f backend/pom.xml test` → **110 tests, 0 failures, 0 errors**（原 93 + 活跃度 11 + 审阅修复 6）。
- 前端：`npm run check` exit 0；`npm run test:unit -- --run` → **11 files / 62 tests 通过**；`npm run build` exit 0。
- 浏览器（Vite 5173 + 后端 8080）：
  - `node tests/living-companion-check.mjs` → **17 PASS**：三档可见、正常档说明“2 分钟 / 40 次”、切安静时 PUT 只携带 `activityLevel`（不再重放 `enabled`）、切安静后说明“10 分钟 / 12 次 / 2 小时”、API 返回 `QUIET` 与 600/120/12、切回正常、宠物页 390px 无横向溢出、长列表内部滚动、无 console/page error；截图 `screenshots/94-pet-activity-level.png`、`95-pet-activity-level-390.png`。
  - `node tests/life-check.mjs` → 17 PASS；`npm run test:world` → 10 PASS；`npm run test:room:sync` → 5 PASS。
- 迁移：重启后 Flyway `V13 pet activity level` success；旧用户 `activity_level=NORMAL`。
- 手工边界（demo 账号，真实 API 与数据库核对）：
  - 计划#17 RUNNING 时切 `LIVELY`：`settings` 返回 60/20/80，计划与步骤状态不变（ACTIVITY SUCCEEDED、WAIT RUNNING），runtime 档位变为 LIVELY 且 `next_wake_at` 置为当前时间；
  - 暂停 + 切 `QUIET`：`enabled=0`、`activity_level=QUIET`、`mode=PAUSED`；恢复 + 切回 `NORMAL`：`enabled=1`、`NORMAL`、`mode=AI`。
  - 审阅修复后的字段级接口：暂停后只发 `{activityLevel:"QUIET"}` → `enabled` 仍为 0、`mode=PAUSED`；恢复只发 `{enabled:true}`、再只发 `{activityLevel:"NORMAL"}` → `enabled=1`、档位 NORMAL。
- 最终独立审阅（两位审阅者，均无 Critical）后修复：①只切档不再携带/重放 `enabled`（服务端仅在实际变更时执行暂停/恢复副作用）；②reflection 无计划分支不再用 tick 开始时的旧档位快照覆盖 `LifePlanStore` 在行锁内写好的 `next_wake_at`。修复测试：字段级设置 3 例、档位额度接线 2 例、reflection 唤醒不被覆盖 1 例。

### 8.2 长列表滚动容器（2026-11-05 13:42–13:45 追加）

- 问题：宠物页的记忆（39 条）、“小鲸的一天”（58 条）、日记（最多 50 篇）以及「我的」页的组件/库存网格都是无限纵向堆叠，宠物页文档高度达到 **11,484px**（约 11 屏），页面被越撑越长。
- 修复：`.memory-list`、`.life-timeline__days`、`.diary__list`、`.component-grid`（我的组件/我的库存）、`.inventory__grid`（房间库存）加 `max-height` + `overflow-y: auto` + `overscroll-behavior: contain`，列表内部滚动；滚动条沿用 `base.css` 的全局像素主题样式，不新增第二套滚动条外观。
- 结果：宠物页 **11,484 → 2,904px**；「我的」页 **2,081 → 1,451px**；记忆列表（scrollHeight 4,894 / client 480）、时间线（4,786 / 620）、组件网格（683 / 520）均可内部滚动。`/room`、`/explore`、`/studio` 等页面原本未超长，未改动布局。
- 验证：`living-companion-check.mjs` 增至 17 PASS（新增宠物页/我的页高度上限、列表内部滚动 4 条与字段级 PUT 1 条断言）；`life-check` 17 PASS、`world` 10 PASS；前端 check/build 通过。截图 `screenshots/96-pet-scroll-containers.png`、`97-profile-scroll-containers.png`。

### 8.3 接续批次复验（2026-11-05 16:20–16:45，新构建重启后）

- 后端：`mvn -f backend/pom.xml test` → **130 tests, 0 failures, 0 errors**（§8.1 的 110 + 接续批次新增 18 例 + 私人世界交互 2 例）。
- 前端：`npm run check` exit 0；`npm run test:unit -- --run` → **11 files / 62 tests 通过**；`npm run build` exit 0。
- 浏览器（Vite 5173 + 新后端 8080，按顺序跑，避免 demo 状态互相干扰）：
  - `living-companion-check.mjs` → **17 PASS**；
  - `life-check.mjs` → **14 PASS**（当前无活动计划时跳过 2 条计划断言，脚本输出 `ALL PASS`）；
  - `world-ui-check.mjs` → **10 PASS**；
  - `room-world-sync-check.mjs` → **6 PASS**（新增“注册后立即暂停自主生活”断言）；
  - `doc20-check.mjs` → **7 PASS**：/studio /explore /pet 无 Failed to fetch、预算/回顾 API、记忆纠正与权限刷新后保留、SSE 重连快照一致、390px 无横向溢出、无 page error；截图 `screenshots/98-doc20-pet-390.png`。
- 迁移：新构建重启后 Flyway `V14 pet daily reflection`、`V15 pet model usage`、`V16 plan step creation types` 均为 success；`SHOW CREATE TABLE pet_plan_step` 的 `ck_step_type` 已包含 `DECORATE/PROPOSE_BUILDING`。
- 修复记录：
  - V16 发现并修复：旧 CHECK 只允许 TRAVEL/ACTIVITY/WAIT，否则 L3 步骤在 MySQL 写入时失败（H2 夹具没有该约束，原测试无法暴露）。
  - 修复新用户暂停自主生活 500：未初始化世界时 `worldService.stop` 抛异常导致事务 rollback-only；新增 `WorldService.initialized` 守卫。
  - 修复 SSE 断开重复 `complete` 造成的异步派发错误日志；聊天在模型限流/超时时恢复离线降级。
  - 测试账号止血：`room-world-sync-check`、`smoke_api.py` 注册/登录后立即暂停自主生活；数据库中的 `roomsync_*`、`probe_*`、`ua*` 测试账号已全部删除；doc20 用例改用 demo 并在结束时删除测试记忆。

### 8.4 私人世界点击/切换/墙面互动优化（2026-11-05 17:00–17:10）

- 问题：点击地板后 `MOVE` 走几秒；旅行跨场景 10 秒且世界调度 15 秒才结算，体感场景切换太久；墙上物品在私人世界点击无响应（没有可站的“旁边”）。
- 修复：
  - `WorldService` 单格步行 240ms → 100ms，跨场景穿越 10s → 1.5s；`LOOK_UP` 短互动 2.5s；`app.life.scheduler-delay-ms` 默认 15s → 1s。
  - 前端世界轮询 5s → 1s；点击地板只产生一次短 `MOVE`。
  - `HomeLayoutProvider` 为 `WALL` 组件在正下方最近可走地板生成 `LOOK_UP` 热点；`POST /api/world/activity` 支持可选 `componentId`；私人世界点击墙上物品触发“抬头看看”，不会落到地板移动。
  - `LOOK_UP` 加入活动目录/规划器，模型也能主动看新挂的画或钟。
- 验证：`world-interact-check.mjs` 4 PASS（精确组件、抬头看、场景切换、无异常）；抬头看 6.7 秒内结束，HOME → GARDEN 服务端确认 **4.2 秒**；截图 `screenshots/100-wall-look-up.png`。后端测试 +2（墙面热点、精确 LOOK_UP 目标），130 全绿；`world-ui` 10 PASS、`living` 17 PASS、`life` 14 PASS、`doc20` 7 PASS、`room` 6 PASS。

## 9. 复验命令

```powershell
mvn -f backend/pom.xml test
npm --prefix frontend run check
npm --prefix frontend run test:unit -- --run
npm --prefix frontend run build
# 后端 8080 + Vite 5173：
npm --prefix frontend run test:life
npm --prefix frontend run test:life:living
npm --prefix frontend run test:world
npm --prefix frontend run test:world:interact   # 点击墙面/场景切换时延
npm --prefix frontend run test:doc20          # 记忆权限/预算/回顾/SSE/移动端
npm --prefix frontend run test:doc20:model    # 真实模型聊天信封（会消耗一次模型调用）
```

生活 API 冒烟：

```powershell
python scripts/life_api_smoke.py                         # 只读检查
python scripts/life_api_smoke.py --request "回家看看新摆的灯"  # 触发用户明确请求（会真实调用模型）
python scripts/life_api_smoke.py --cancel                # 取消当前计划
python scripts/life_api_smoke.py --pause                 # 暂停自主生活
python scripts/life_api_smoke.py --resume                # 恢复
```

## 10. 活跃度档位（2026-11-05 追加）

用户可在宠物页“现在的她”卡片底部选择三档活跃度；它只决定“她多久想一次、一天想几次”，不改变行为风格。档位值由 `LifeActivityLevel` 唯一提供，`application.yml` 不再保留同义参数。

| 档位 | code | 在线最小间隔 | 离线间隔 | 每日规划上限 |
|---|---|---|---|---|
| 安静 | `QUIET` | 600 秒 | 120 分钟 | 12 次 |
| 正常（默认） | `NORMAL` | 120 秒 | 45 分钟 | 40 次 |
| 活泼 | `LIVELY` | 60 秒 | 20 分钟 | 80 次 |

语义与边界：

- 实际节奏仍受计划执行时间约束（一个计划通常 2–11 分钟）；“活泼”只让空闲时更快开始下一轮、一天允许更多轮，不加速正在执行的动作。
- 每日上限沿用 `pet_ai_run` 当天 `PLAN` 计数：失败、被限流、用户明确请求都算；上限用尽后仍按 1 小时退避。
- 切档立即把 `next_wake_at` 置为当前时间重算，但不取消、不打断正在执行的计划；下次规划按新档最小间隔与额度决定。
- 暂停状态仍可切档，恢复后按新档生效；旧客户端只传 `enabled` 时不会重置档位。只改档位时前端不携带 `enabled`，服务端只有在开关实际变化时才执行暂停/恢复副作用。
- 夜晚睡眠（23:00–06:00）30 分钟检查一次、超过后台窗口 30 分钟检查一次等逻辑与档位无关。
- 成本提醒：活泼档上限约为正常档 2 倍；用户使用自己的模型 Key 时更快消耗其额度。

## 11. 未交付 / 下一步

### 11.1 已知限制（接续批次后）

- **真实模型复查被供应商限流阻塞**：2026-11-05 16:25–16:45 的聊天信封/回顾复查全部命中 `glm-4.7-flash` 的 429；额度恢复后必须重跑 `npm run test:doc20:model`，并录制三条真实闭环（普通聊天不建计划、明确请求生成计划、计划接收后执行完成）。
- **主动分享仍只是回顾卡**：每日回顾的 `shareText` 在宠物页展示，没有推送/聊天开场白；L4 的“主动分享”只完成最小可见版本。
- **聊天 token 未计量**：`pet_model_usage` 只覆盖 PLAN 与 REFLECT；预算接口的 token 不是完整费用统计（聊天部分未计入，`unreportedCalls` 只统计后台任务）。
- **SSE 成本**：每个客户端每 3 秒拉一份完整生活状态并发送完整快照；多标签页/多用户时数据库读放大，生产可改为按用户合并或增量事件。
- **SSE 断开日志**：浏览器直接关闭 EventSource 时 Tomcat 会记录客户端中止连接的 IO 错误（Spring SSE 的已知现象），不影响功能；已避免重复 `complete` 造成的二次异步异常。
- **租约 fencing 仍不完整**：已校验 owner，但没有 generation 递增；多实例极端竞态下仍建议数据库级 fencing。取消/暂停与步骤启动的并发窗口还没有端到端自动化验证。
- **模型格式稳定性**：信封要求更严格，仍可能因模型输出夹带字段/解释而进入一致性失败；需要真实使用观察失败率，必要时收紧提示词或加 JSON mode。
- **生产开关**：默认 `LIFE_ENABLED=true` 适合本地/演示；生产建议按用户白名单或独立测试账号逐步开启，监控 `pet_ai_run` 次数与 `pet_model_usage` 费用。`room-world-sync-check` 仍会为每次运行注册一次性账号（注册后立即暂停）；本地开发跑完可再次清理。
- `GET /api/pet/life-state` 仍是“读取 + 记录最近出现”，可见页面轮询会 touch `last_seen_at`；SSE 快照读取不 touch，隐藏标签页会关闭 SSE 与轮询。
- 后台窗口/活跃度档位/回顾时间（18:00 后）仍是本地方案参数，未按真实使用调优。

### 11.2 接续批次已修复

- L2 聊天 `speech + proposedPlan` 信封：先校验/接收再展示；普通聊天和暂停用户保持流式；模型限流/超时恢复离线降级。
- `GET /api/pet/life-stream` SSE：首帧权威快照 + 计划/步骤事件；前端 SSE + 60 秒轮询兜底。
- L3 模型创作：花园真实候选、装饰真实落成、建筑只生成待同意提案；V16 修正步骤类型 CHECK。
- L4 每日回顾、试探兴趣、回顾卡分享；记忆纠正与“禁止 AI 读取”入口。
- 预算可见：`pet_model_usage` + `/api/pet/life-budget`；token usage 记录、未知用量计数。
- 调度拆分（世界 tick 同步、模型规划线程池）、租约 owner fencing、失败指数退避与 5 连败熔断。
- 完整上下文来源（服务端注入的 event/memory 依赖），删除或私密化记忆可撤销依赖的念头/未完成计划。
- 新用户暂停/取消不再因世界未初始化返回 500；测试账号注册后自动暂停、历史账号已删除，停止空耗共享模型 Key。
- 私人世界点击/切换节奏：单格 100ms、跨场景 1.5s、调度 1s；点击墙上物品精确触发“抬头看看”，不再误触地板移动。

### 11.3 下一步

- 模型额度恢复后：重跑真实模型信封与回顾验收，记录事件序列、计划轨迹和截图到 §6.7。
- 聊天调用补充 token usage；预算接口区分 PLAN/REFLECT/CHAT。
- SSE 生产化：按用户合并快照、可配置推送间隔、断线重连指标。
- 连续 2–3 天低频真实使用，观察重复率、过度黏人、回顾质量、兴趣漂移与失败率；再决定回顾是否升级为主动分享。
- 视需要补“调度世界 tick / 模型规划”两通道的 metrics 与多实例压测。

### 2026-11-05 接续修复：完整上下文来源（保留记录）

- 已修复 `LifePlanStore`：念头及计划的 EVENT/MEMORY 依赖改为由服务端 `BuiltContext.contextEventIds/contextMemoryIds` 写入，不再依赖模型自报 evidence。模型输出引用仍由原校验器验证。
- 保守撤销语义：只要某记忆曾进入本次规划上下文，删除它就可撤销该次派生念头/计划，即使模型没有显式引用；可能撤销实际未使用该记忆的计划，优先保证删除生效。
- 这只解决已接受计划/念头的来源登记；在途响应仍依赖现有 context_revision 失效机制。
