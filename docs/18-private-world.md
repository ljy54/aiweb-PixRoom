# 18 · 私人世界 W1–W4 实现记录

日期：2026-11-04  
状态：`codex/private-world` 分支已实现 W1–W4 核心能力并提交为 `8101d0f`；V10/V11 迁移已在开发库应用。
基线：`5b3648b`（小鲸的一天与每日问候）。  
设计来源：私人世界设计草案、W1–W4 计划、17 后续能力盘点。

## 1. 本轮完成的能力

| 阶段 | 能力 | 状态 |
|---|---|---|
| W1 | 小屋 / 花园 / 海边三场景；服务端保存宠物当前场景与位置；浏览场景不移动宠物；旅行两阶段（走向出口 / 穿越 1.5 秒） | 已实现 |
| W1 | 花园看植物/读书/看星星/休息，海边看浪/捡贝壳/休息；活动点来自真实家具/场景模板 | 已实现 |
| W2 | 花园白名单小装饰自主摆放；每日最多 2 件、同时最多 6 件；稳定 ID；撤销/恢复；用户接管后不再自动修改 | 已实现 |
| W3 | 阅读亭（3×3）、观星平台（3×2）提案；阅读 3 次 / 三个真实夜晚资格；预览、换位、接受/暂缓/拒绝/取消；重复同意只建一座；拒绝/拆除 7 天冷却 | 已实现 |
| W4 | 海边捡贝壳进收藏与私有组件库存；海边活动、旅行恢复、三夜资格、场景拍照 | 已实现 |
| 记忆/聊天 | WORLD 事件严格幂等写 `pet_memory`；用户删除记忆后事件墓碑 DELETED；聊天带实际场景/活动/已建成建筑；撤销/拆除后旧事实失效 | 已实现 |
| 数据 | V10 `private_world`、V11 `world_souvenir`、`pet_life_event.memory_state/memory_id`、`pet_memory.source` 扩展 | 已应用 |

### 1.1 2026-11-05 交互与节奏优化

- 步行单格耗时 240ms → 100ms，跨场景穿越 10 秒 → 1.5 秒，世界调度 tick 15 秒 → 1 秒；前端世界轮询 5 秒 → 1 秒。实测点击地板走动约 1 秒内结束，HOME → GARDEN 服务端确认约 4 秒。
- 墙面互动：`HomeLayoutProvider` 为 `WALL` 组件在正下方最近的可走地板生成 `LOOK_UP` 热点；`POST /api/world/activity` 支持可选 `componentId` 精确指定墙上物品；`LOOK_UP` 是 2.5 秒短互动。私人世界里点击墙上物品会触发“抬头看看”，不再被当作地板点击而触发移动。
- `LOOK_UP` 同时进入活动目录与生活规划器：模型也可以主动走到墙下看新挂的画/钟；没有墙上物品时不会出现该活动。

## 2. 后端结构

| 文件 | 职责 |
|---|---|
| `world/WorldController.java` | `/api/world` 全部路由；薄控制层 |
| `world/WorldService.java` | 世界推进、旅行、活动、装饰、提案、同意的领域规则 |
| `world/WorldRepository.java` | 单行 `private_world` 聚合的 JSON 读写；写路径 `SELECT ... FOR UPDATE` |
| `world/WorldState.java` | 持久化聚合：actor、placements、proposals、每日计数、冷却、阅读/观星证据、收藏 |
| `world/WorldLayouts.java` | 户外 20×14 地形、BFS、入口/出口、活动点；不套用室内地面比例 |
| `world/HomeLayoutProvider.java` | 只读已保存 HOME 布局；家具 tag 生成真实活动点；编辑草稿不参与 |
| `pet/PetLifeService.java` | 新增 `recordWorldEvent` / `invalidateWorldObjectMemory`，世界事件复用 V9 事实表 |
| `pet/PetWorldMemoryService.java` | 世界事件与记忆的严格同步、墓碑、对象失效 |
| `pet/WorldSouvenirService.java` | 贝壳 → 用户私有像素组件 + 库存；同一模板不重复生成 |
| `ai/WorldPromptContext.java` | 聊天只读上下文：真实场景/活动/已建成建筑，不含未同意提案 |

### 2.1 关键规则

- 一个用户一行 `private_world`，更新时行锁 + JSON；场景、摆设、提案 ID 稳定。
- 客户端只演出发送；活动完成、旅行到达、装饰/建造结果由服务端时间推进。
- 全部变更接口返回最新 `WorldSnapshot`；GET 不推进，`POST /reconcile` 初始化/推进。
- 装饰模板仅 `shell/flowers/pebbles/flag`；用户布置与自主装饰分开计数。
- 建筑同意绑定 `proposal.id + revision`；换位会递增 revision，旧同意失效。
- 世界事件 `origin=WORLD`，记忆 `source=WORLD`，不伪装成 AI；普通聊天事实仍走 USER/AI。
- 模型不参与事务；规则活动、装饰、提案在没有模型时仍可工作。

### 2.2 数据迁移

- `V10__private_world.sql`：`private_world`；`pet_life_event.memory_state/memory_id`；`pet_memory.source` 允许 WORLD/SYSTEM。
- `V11__world_souvenir.sql`：`world_souvenir(user_id, template, component_id)`。
- 开发库已从 V9 迁移到 V11；`database/schema.sql` 已更新为 23 张应用表的快照。

## 3. 前端结构

| 文件 | 职责 |
|---|---|
| `features/world/PrivateWorld.vue` | 世界主界面：三场景、侧栏、活动、装饰、提案、拍照、记录 |
| `features/world/useWorld.ts` | reconcile 轮询、变更请求、错误/冲突处理、HOME 家具台词补全 |
| `features/world/OutdoorStage.vue` | 花园/海边像素场景、活动点、出口、宠物/气泡/预览 |
| `features/world/DecorationPanel.vue` | 自主装饰开关、白名单摆放、接管/移动/移除/撤销/恢复 |
| `features/world/ProposalDialog.vue` | 提案预览、换位、revision 同意/暂缓/拒绝/取消 |
| `features/world/lib/actor.ts` | 服务端 actor + 时间插值 → PetPose；跨场景隐藏分身 |
| `features/world/lib/photo.ts` | 场景截图上传 + 发布为 MOMENT |
| `pages/RoomPage.vue` | “我的世界”入口；世界存在时停用旧本地随机调度；HOME 位置/相机跟随真实 actor |
| `lib/worldHome.ts` | 判断宠物是否可在 HOME 显示，避免在别处显示分身 |

### 3.1 交互边界

- 浏览场景不改变宠物位置；只有“去找她”切换浏览，只有“邀请/陪她去”发起旅行。
- 小屋和世界共用同一份已保存房间；世界 HOME 不复制布局。进入小屋会先读服务端世界位置（没有世界时初始化一次），小屋不再保留自己的随机宠物状态。
- “自动/白天/黄昏/夜晚”的演示开关在小屋和世界视觉上共用；服务器真实时间仍决定看星星等活动资格。
- 睡眠中点击地面不移动；明确“逗她一下”才唤醒。
- 编辑草稿不参与真实世界活动；保存后按新布局继续。
- 进入「我的世界」前自动保存房间草稿，保存失败或版本冲突时留在编辑器；修改设置不会清掉家具布局的未保存状态。直接刷新/关闭页面时，存在未保存修改会触发浏览器提醒。
- 拍照只发布用户选中的截图和文字，不暴露聊天、记忆或整个私人世界。
- 户外照片只发 MOMENT；私密世界状态不进入公开接口。

## 4. 验证结果

| 检查 | 结果 |
|---|---|
| 后端 `mvn test` | 67 项通过（含 WorldService 17、HomeLayoutProvider 3、WorldMemory 4、Souvenir 1、WorldPrompt 1） |
| 前端 `vue-tsc` | 0 error |
| 前端 Vitest | 10 文件 / 59 项通过（world-actor 4、world-state 10、world-interface 6、world-photo 1、home-world 3） |
| 世界浏览器冒烟 | `world-ui-check.mjs` 11 项通过；有提案时 12 项（真实后端、三场景、花园、记录、刷新后小屋/世界一致、390px） |
| W3 真实浏览器 | `world-check.mjs` 8 项通过：提案预览 → 一起建吧 → 快照 COMPLETED → 唯一 active 建筑 |
| W2 真实浏览器 | `world-decor-check.mjs` 4 项通过：撤销只影响一个稳定 id → 恢复同一 id |
| 读书停止 | `world-read-check.mjs` 4 项通过：显示剩余时间 → “让她停下” → actor 回到 IDLE |
| 房间与世界布局同步（2026-11-05） | `room-world-sync-check.mjs`：删除后进入世界先保存、刷新不复原；失败保留草稿；设置不误标已保存；保存中继续编辑保留新草稿；版本冲突不覆盖远端 |
| V10/V11 迁移 | 在克隆库和开发库均成功应用 |
| 真实世界 API | reconcile / 旅行两阶段 / 花园活动 / 自主装饰 / 世界记忆同步已在开发库验证 |

## 5. 已知边界与剩余工作

1. **已提交，验收未满**：核心代码已提交 `8101d0f`；完整 W1–W4 E2E 仍待补。
2. **E2E 尚未覆盖全部边界**：已补提案同意（W3）与撤销/恢复（W2）的真实浏览器用例；多标签并发同意、离线补记、跨午夜和真实 MySQL 下的随机冲突仍主要依赖后端测试。
3. **世界照片**：已实现 html-to-image 截图与 MOMENT 发布，但尚未与主房间相机/日记做统一入口。
4. **无模型 fallback**：聊天与离线回复已带世界位置；世界规则活动本身不调用模型。
5. **JSON 聚合权衡**：首版用单行 JSON 换取事务简单；世界对象数量增长后需要评估拆表/索引。
6. **不包含**：公共小镇、多人同步、商店/货币、3D、QQ、恋爱阶段、AI 图片生成。
7. **活动时长**：读书等活动约 45 秒，界面已显示剩余时间并提供“让她停下”；如果只等 2–3 秒，仍会觉得“不动”，这是活动时长而非状态卡死。
8. **文档**：17 号清单的“私人世界尚未开始”已过期，以本文为准；设计稿/计划/README/schema 已同步到 V11。

## 6. 本地运行与验收

~~~powershell
# 后端（Flyway 自动应用 V10/V11）
mvn -f backend/pom.xml spring-boot:run

# 前端
npm --prefix frontend run dev

# 质量门禁
mvn -f backend/pom.xml test
npm --prefix frontend run check
npm --prefix frontend run test:unit -- --run
npm --prefix frontend run build
npm --prefix frontend run test:world
# 隔离环境（8082/5175）下另跑 W3 同意与 W2 撤销/恢复
npm --prefix frontend run test:world:accept
npm --prefix frontend run test:world:decor
npm --prefix frontend run test:world:read
npm --prefix frontend run test:room:sync
~~~

演示：demo / pixroom123。进入房间 → 右上角「我的世界」→ 切换小屋/花园/海边；花园可看植物、读书、看星星、休息；完成 3 次阅读后可请求阅读亭提案。

隔离 W2/W3 浏览器验收需要单独的数据库、后端和 Vite：

~~~powershell
python scripts/world_test_db.py prepare
# 8082 后端指向 pixroom_world_check_20261104，5175 Vite 指向 8082
python scripts/world_test_db.py ready worldcheck_e2e_20261104
npm --prefix frontend run test:world:accept
# 再用 world_test_db.py finish 完成一次花园活动后：
npm --prefix frontend run test:world:decor
~~~


## 7. 相关文件

- 后端：`backend/src/main/java/com/pixroom/world/`、`PetLifeService`、`PetWorldMemoryService`、`WorldSouvenirService`、`WorldPromptContext`
- 迁移：`V10__private_world.sql`、`V11__world_souvenir.sql`
- 前端：`frontend/src/features/world/`、`frontend/src/api/world.ts`、`types/world.ts`
- 测试：`WorldServiceTest`、`HomeLayoutProviderTest`、`world-*.spec.ts`、`frontend/tests/world-ui-check.mjs`
