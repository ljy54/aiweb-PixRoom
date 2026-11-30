# PixRoom 文档地图

## 怎么用

- **想看系统现在是什么样**：先读 §1 的 01–07，再看 §2 对应功能的实现记录。
- **想知道某个功能怎么验收**：22（共同活动）与 23（网页升级）把设计、差异、验收放在一篇里；21 是场景引擎 M0–M6 的总入口。
- 文档里的「方案 A/B/C」「草案」「待确认」等，若与实现不一致，以 §3 的核对表和代码为准。

## 1. 项目与架构基线（01–07）

| 文档 | 内容 | 状态 |
|---|---|---|
| [01-product.md](01-product.md) | 产品形态、目标用户、核心循环 | 设计基线（已落地） |
| [02-mvp.md](02-mvp.md) | MVP 范围与验收目标 | 设计基线（已落地） |
| [03-engineering.md](03-engineering.md) | 工程框架、单进程部署、构建 | 设计基线（已落地） |
| [04-frontend.md](04-frontend.md) | Vue 3 前端骨架、路由/状态/样式 | 设计基线（已落地） |
| [05-backend.md](05-backend.md) | Spring Boot 后端骨架、鉴权、SSE | 设计基线（已落地） |
| [06-data-model.md](06-data-model.md) | 数据模型：V1–V11 基线 + **V12–V27 增补清单** | 现行 |
| [07-api.md](07-api.md) | API 契约：V1–V11 基线 + **2026-11 接口增量** | 现行 |

> 01–05 写于 2026-11-03，保留当时的设计意图；字段/接口/行为以 06、07 与代码为准。

## 2. 功能实现记录

| 文档 | 功能 | 状态 |
|---|---|---|
| [12-user-ai-and-pet-diary.md](12-user-ai-and-pet-diary.md) | 用户自带模型 Key、养宠日记 | 已实现 |
| [13-time-and-pet-behavior.md](13-time-and-pet-behavior.md) | 昼夜时段、宠物自主探索 | 已实现 |
| [15-memory-and-relationship.md](15-memory-and-relationship.md) | 记忆分层与关系状态 | 已实现 |
| [18-private-world.md](18-private-world.md) | 私人世界 W1–W4（花园/海边/旅行/建造） | 已实现 |
| [20-living-companion-L1.md](20-living-companion-L1.md) | 自主生活 L1–L4（人设/念头/计划/执行/回顾） | 已实现 |
| [21-scene-engine.md](21-scene-engine.md) | 场景引擎 M0–M6（Pixi、24×16、双形态、工坊、天气） | 已实现，含里程碑总览 |
| [22-shared-activities.md](22-shared-activities.md) | 共同活动 M1–M4（听歌/读书/观星/视觉） | 已实现，含设计+差异+验收 |
| [23-web-upgrade.md](23-web-upgrade.md) | 网页视觉升级 + P1/S 社区交互复用 | 已实现，含设计+验收 |
| [24-pet-memory-lifecycle.md](24-pet-memory-lifecycle.md) | 小鲸记忆分层、收藏、过期归档与自主整理 | 首批已落地（分层/收藏/归档/来源过滤）；AI 自主整理为第二批 |
| [25-deployment.md](25-deployment.md) | 单 JAR 构建、配置、启动、备份与验收 | 部署指南 |

## 3. 实际实现核对（文档里的「多方案」最终选了什么）

| 文档中的选择 | 实际实现 | 证据 |
|---|---|---|
| 小屋视觉方向 A/B/C | 选 **A**（暖木花园窗）为主视觉，C 的夜景灯光/串灯并入时间-灯光系统 | `21-scene-engine`、历史方向稿（已清理） |
| 户外网格与构图 | **24×16**，构图按 M2 方向稿，户外启用相机 | `backend/src/main/java/com/pixroom/world/WorldLayouts.java`（`OUTDOOR_WIDTH/HEIGHT`） |
| 人形宠物方向 A/B/C | 选 **A · 经典女仆**；M4-2 落地为 64×96 三向帧图集（1 个动作表 + 立绘） | `frontend/public/pet/humanoid.json`、`humanoid-portrait.png` |
| 场景引擎 M0–M6 | **全部完成并关闭**；M4–M6 通过本机自动化验收 | `21-scene-engine` §0 |
| 宠物活跃度三档 | 已实现（安静/正常/活泼 → 规划间隔、离线间隔、每日上限） | `pet_life_runtime.activity_level`、`/api/pet/autonomy-settings` |
| 天气/时段「方案 A」 | 已实现（服务端保存覆盖，AUTO/NIGHT 等） | `GET/PUT /api/world/environment` |
| 私有世界 W1–W4 | 已实现（花园/海边、旅行、建造提案、阅读亭/观星平台） | `18-private-world.md` |
| 自主生活 L1–L4 | 已实现（人设、模型念头/计划、服务端执行、每日回顾/记忆纠正） | `20-living-companion-L1.md` |
| 网页视觉升级 + P1/S | 已实现；`test:motion` 63、`test:p1` 192 全绿 | `23-web-upgrade.md` |
| 共同活动 M1–M4 | 已实现；后端 221 测试、前端 261、API 62、UI 37 全绿 | `22-shared-activities.md` |
| 本机 MeloTTS（原设计列为非目标，现改为默认） | 本机模型安装后在 `data/tts/melo` 即可用，前端默认 `engine='auto'`；不可用时回退浏览器 TTS。远程智谱 TTS 仍默认关闭 | `docs/22`、`README` |
| 刷新续读 | 沿用「取消 + 重开」，活动 ID 会变，前端有提示 | `22-shared-activities` §17.2 |

## 4. 文档约定

- 现行文档写在 `docs/` 根（编号保留历史，不重排）；新功能优先写成「一篇实现记录」：状态、与设计的差异、验收结果、复跑命令，参考 22/23。
- 移动/清理文档时必须同步修正相对链接与代码/脚本里的引用；本目录当前所有相对链接均可解析。
- 素材统一放 `docs/assets/<主题>/`，只保留仍被现行文档、验收脚本或资产生成器引用的素材。

## 5. 已知文档与事实的出入

- `docs/21-scene-engine.md` 正文按里程碑写于不同时间，早期章节里的「待确认/未提交」描述是当时状态；总览 §0 与 §3 核对表才是最终状态。
- 真实模型验收只做过人工冒烟；自动化验收使用本地假模型（`scripts/acceptance/mock_model.py`），详见 22 §17。
