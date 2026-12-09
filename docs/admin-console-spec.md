# StudyHub 管理端（Admin Console）功能规划与设计文档

> **定位**：面向 `ADMIN`（平台管理员）及部分 `CIRCLE_MODERATOR`（圈主/治理角色）的一体化内容治理、风控审核、AI 热榜调度与运营配置工作台。  
> **技术栈约定**：沿用 `studyhub-web`（Vue 3 + TypeScript + Tailwind CSS v4 + Pinia）与 `studyhub-app`（Java 17 + Spring Boot 3 + RBAC 鉴权 + Redis + Python AI Worker）。

> **当前实现边界**：P1 已补齐仪表盘、用户治理、举报审核、文档安全、圈子管理、首页工具、公告、热榜智能体、审计日志及异步任务接口，`admin-ui` 已全量接入真实 API。P3 已接入 GitHub Trending、Hacker News、V2EX 外部抓取，按来源间隔自动调度，并保留人工置顶/屏蔽。`VITE_ENABLE_ADMIN_FIXTURES=true` 仅用于本地演示，生产默认关闭。

## 管理端 API 契约（P1）

以下接口均位于 `/api/v1` 下，服务端必须校验 `ADMIN`；列表统一返回 `PageResult<T>`，写操作返回更新后的资源或异步任务标识。

| 模块 | Method & Path | 说明 |
| --- | --- | --- |
| 仪表盘 | `GET /admin/dashboard` | 用户/文档/举报/圈子/RAG 汇总及最近工单、Agent 运行、数据源状态 |
| 用户治理 | `GET /admin/users` | 关键词、角色、状态筛选与分页 |
| 用户治理 | `PATCH /admin/users/{id}/status` | 正常、禁言、封禁；敏感操作审计 |
| 角色治理 | `PUT /admin/rbac/users/{id}/roles` | 替换角色；防止自降级和移除最后管理员 |
| 举报审核 | `GET /admin/reports` | 状态、目标类型筛选与分页 |
| 举报审核 | `POST /admin/reports/{id}/resolve` | `TAKEDOWN / WARN / IGNORE`，联动内容处置、通知与审计 |
| 文档治理 | `GET /admin/documents` | 关键词、状态、分类筛选与分页 |
| 文档治理 | `PATCH /admin/documents/{id}/status` | 发布、下架、转草稿；联动 RAG 入队与审计 |
| 文档治理 | `POST /admin/ai/documents/{id}/reindex` | 返回 `202 {jobId,statusUrl}`，通过任务查询获取进度与失败原因 |
| 圈子治理 | `GET/POST /admin/circles` | 管理列表与新建圈子 |
| 圈子治理 | `PATCH /admin/circles/{id}` | 圈主、加入策略、状态、推荐配置 |
| 圈子治理 | `POST /admin/circles/{id}/join-requests/{requestId}/review` | 管理员审批入圈申请 |
| 首页工具 | `GET/POST /admin/portal/tools` | 官方工具列表与新增 |
| 首页工具 | `PATCH /admin/portal/tools/{id}` | 启停、排序及基础信息修改 |
| 公告 | `GET/POST /admin/announcements` | 公告列表与发布，使用数值 ID |
| 公告 | `PUT /admin/announcements/{id}` | 更新/上下线，事务内维护唯一生效公告 |
| 热榜 | `GET /admin/portal/hot-news` | 含屏蔽状态的管理列表 |
| 热榜 | `PATCH /admin/portal/hot-news/{id}/moderation` | 置顶、屏蔽/恢复 |
| 热榜数据源 | `PATCH /admin/portal/hot-news/sources/{key}` | 启停与抓取间隔 |
| 智能体策略 | `GET/PUT /admin/ai/agent-policy` | 模型、批量、翻译、屏蔽词策略 |
| 智能体运行 | `POST /admin/ai/agent-runs` | 返回 `202 {jobId,statusUrl}`，后台执行 |
| 异步任务 | `GET /admin/ai/tasks/{jobId}` | 查询状态、进度、尝试次数、开始/结束时间、错误与结果 |
| 智能体日志 | `GET /admin/ai/agent-logs` | 分页运行日志 |
| 审计 | `GET /admin/audit-logs` | 动作、操作人、时间范围筛选与分页 |

所有敏感写操作必须由服务端生成审计记录；禁止信任前端传入的操作人或审计内容。

---

## 一、管理端总体信息架构

建议独立路由前缀 `/admin`（配置 `meta: { requiresAdmin: true }` 路由守卫），采用 **左侧固定导航 + 顶部面包屑/快捷切换回前台 + 右侧工作区** 的后台布局：

| 一级模块 | 路由路径 | 核心职责 | 优先级 |
| --- | --- | --- | --- |
| 1. 运营概览仪表盘 | `/admin` | 平台核心指标、待办审核告警、热榜同步状态与系统健康度 | **P0** |
| 2. 内容审核与举报中心 | `/admin/moderation` | 处理用户举报工单（文档/话题/评论）、违规下架与审核记录 | **P0** |
| 3. 编程热榜与 AI 智能体台 | `/admin/hot-news-agent` | 抓取源管理、定时/手动触发 Agent、人工置顶/屏蔽与日志追踪 | **P0** |
| 4. 用户、角色与荣誉治理 | `/admin/users` | 账号列表、RBAC 角色变更、禁言/封禁、手动授予传奇荣誉徽章 | **P0** |
| 5. 知识库与附件安全治理 | `/admin/documents` | 全站文档检索、强制下架/取消推荐、大附件压缩包与向量化状态排查 | **P1** |
| 6. 学习圈子与首页工具管理 | `/admin/circles-tools` | 圈子审核/推荐排序、首页官方 AI 工具卡片上下架与排序配置 | **P1** |
| 7. 全站公告与通知推送 | `/admin/announcements` | 顶部 `AnnouncementBar` 公告发布/上下线、全员系统通知群发 | **P1** |
| 8. 安全审计与系统日志 | `/admin/audit-logs` | 管理员敏感操作留痕、登录异常与接口风控日志查询 | **P2** |

---

## 二、各模块详细功能拆解

### 1. 运营概览仪表盘（`/admin`）
- **核心指标卡（KPI）**：
  - 今日新增文档 / 话题 / 评论数
  - 待处理举报工单数（带红点告警，点击直达审核台）
  - 今日签到活跃人数与总注册成员数
  - 热榜智能体最近一次同步时间与命中条数
- **待办快捷处理区**：展示最新 5 条高优先级举报工单与待审核圈子，支持快捷预览与跳转。
- **AI 管道监控摘要**：展示 `rag_document_sync` 待处理、重试与死信任务数量及最近同步状态；Redis Stream 积压监控作为后续演进项。

---

### 2. 内容举报与审核中心（`/admin/moderation`）— 与前台 `ReportModal` 闭环
直接承接用户端文档、话题、评论区提交的 `ContentReport` 工单：
- **工单筛选**：按状态（`PENDING` 待处理 / `RESOLVED` 已处理 / `IGNORED` 已驳回）、内容类型（`DOCUMENT` / `TOPIC` / `COMMENT`）、违规原因筛选。
- **工单详情抽屉**：
  - 展示举报人、被举报内容正文快照、原文直达链接。
  - **一键处置动作**：
    1. **下架 / 删除原内容**：同步删除或隐藏对应文档/话题/评论，并向作者发送一条 `SYSTEM` 违规处理通知。
    2. **警告作者**：保留内容但发送系统警示通知。
    3. **驳回举报**：标记工单为无效并记录原因。
- **敏感词库配置（可扩展）**：维护评论与标题发帖拦截关键词列表。

---

### 3. 编程热榜与 AI 智能体控制台（`/admin/hot-news-agent`）— 与首页热榜闭环
支撑首页 `PortalHomeView` 右侧「编程消息实时热榜」的后台自动化运营：
- **抓取数据源管理**：
  - 列表展示各源（`GitHub Trending`、`Hacker News`、`V2EX / 掘金` 等）的启停开关、抓取间隔（Cron / 分钟）、最近成功时间与状态码。
- **智能体策略配置**：
  - 清洗模型选择、每次批处理最大条数、英文自动译为中文标题开关、自动生成「圈子讨论导语」开关。
  - 关键词加权 / 屏蔽词过滤规则（如过滤纯营销软文）。
- **人工干预榜单（Redis 缓存即时生效）**：
  - 查看当前热榜条目列表，支持 **人工置顶（Pin Top 3）**、**修改摘要标题**、**一键屏蔽下架**、**一键推送到指定学习圈子**。
- **执行控制与日志**：
  - **「立即同步一次」** 按钮：手动触发 Python Agent 抓取并刷新 Redis 缓存。
  - 历史执行日志：记录每次运行耗时、抓取数、去重后入榜数、Token 消耗与异常堆栈。

---

### 4. 用户、角色与荣誉治理（`/admin/users`）
- **成员检索与列表**：按用户名、昵称、邮箱、角色（`MEMBER` / `AUTHOR` / `ADMIN`）、状态（正常 / 禁言 / 封禁）筛选。
- **RBAC 权限变更**：
  - 审核/升级普通成员 `MEMBER` 为创作者 `AUTHOR`（开放 Markdown 创作与附件上传权限）。
  - 管理员授权与回收（需二次确认并写入审计日志）。
- **账号风控处置**：支持按天禁言（禁止发话题与评论）或永久封禁。
- **荣誉徽章人工授予**：
  - 针对官方特殊徽章（如 `COMMUNITY_BUILDER` 社区共建者等 `isManual: true` 徽章），选择目标用户与授予理由后一键颁发，并自动向该用户推送 `HONOR` 通知。

---

### 5. 知识库与附件安全治理（`/admin/documents`）
- **全站文档管理**：
  - 查看所有公开文档（与用户草稿隔离，管理员仅治理公开合规内容），支持置顶推荐、强制下架转草稿。
- **附件与存储巡检**：
  - 查看挂载的大体积压缩包（`.zip` / `.tar.gz` / `.7z`）与 PDF 列表、SHA-256 校验摘要、下载次数及异常文件清理。
- **RAG 向量索引状态**：
  - 查看每篇文档的 `aiIndexed` 状态，支持对索引失败的文档点击 **「重新触发向量化」**。

---

### 6. 学习圈子与首页 AI 工具管理（`/admin/circles-tools`）
- **学习圈子治理**：
  - 圈子列表、设置推荐排序、转移圈主、关闭违规圈子。
  - 若圈子加入策略为 `APPROVAL`（需审批），后台或圈主可统一处理入圈申请。
- **首页官方 AI 工具导航配置**：
  - 管理 `PortalHomeView` 默认展示的官方工具（如 `ChatGPT`、`Gemini`、`Claude`、`cc-switch`、`Magpie` 等）：支持增删改、修改标签/官网地址、分类调整与默认排序。

---

### 7. 全站公告与通知推送（`/admin/announcements`）
- **顶部公告栏管理（对应 `AnnouncementBar.vue`）**：
  - 支持新增/编辑公告文案、跳转链接、徽章标签（如 `v2.0`、`维护通知`）、生效时间范围与上下线开关。
- **全员 / 定向系统通知推送**：
  - 面向全体用户或指定角色（如全体 `AUTHOR`）下发 `SYSTEM` 类型通知到站内 `NotificationsView`。

---

### 8. 安全审计日志（`/admin/audit-logs`）
- 只读流水表，自动记录以下关键操作：
  - 管理员修改用户角色、封禁账号、下架内容、授予徽章
  - 修改热榜智能体配置、发布全站公告
  - 文件上传安全拦截日志（非法后缀、魔数不匹配告警）
- 支持按操作人、动作类型、时间范围检索与导出。

---

## 三、权限与前端落地建议

1. **访问控制**：
   - 在 `AppHeader.vue` 用户下拉菜单或导航栏中，仅当 `authStore.isAdmin === true` 时显示 **「管理后台」** 入口（`/admin`）。
   - `router/index.ts` 增加 `beforeEach` 守卫：未登录或非 `ADMIN` 访问 `/admin/*` 时提示无权限并重定向回首页。
2. **数据联动优先（原型阶段）**：
   - 建议先将 `studyhub.ts` 中的 `reports`、`documents`、`topics`、`circles`、`notifications`、`grantManualBadge` 直接接入管理端页面，做到 **“后台下架一条被举报评论 / 颁发一枚徽章 / 发布一条公告，切回前台立刻生效”**，后续再平滑替换为 `studyhub-app` 后端接口。
