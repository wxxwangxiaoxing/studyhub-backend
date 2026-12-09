# StudyHub 产品需求文档（PRD v1.1）

> **项目代号**：StudyHub（`study-blog-circle`）  
> **文档状态**：待评审定稿（前期环节一）  
> **技术基线**：Java 17 + Spring Boot 3.x（Maven 多模块）+ MySQL 8.0 + MyBatis + Redis + Spring Security JWT + Vue 3 + TypeScript + Tailwind CSS + MySQL 异步任务对接 Python AI 服务

---

## 1. 产品概述与核心价值

### 1.1 背景与痛点
个人开发者与技术学习者在日常学习中常面临三类割裂：
1. **资料分散**：本地 Markdown 笔记、PDF 论文/电子书、架构图散落在不同目录，缺乏统一检索与在线阅读体验；
2. **输出孤岛**：传统个人博客只有单向展示，缺乏围绕特定技术主题（如“分布式架构”“AI 工程”）的圈子化深度讨论；
3. **智能化缺失**：积累了大量学习文档后，缺少面向未来 AI 向量检索（RAG）与自动摘要的标准化事件管线。

### 1.2 产品定位
**StudyHub** 是一个面向企业级工程标准设计的**个人学习文档知识库与圈子讨论社区平台**，核心闭环为：
**文档沉淀（Markdown + 多格式上传） → 结构化阅读（TOC + PDF/图片预览） → 圈子讨论（话题 + 嵌套回复 + 点赞） → AI 事件预留（异步推送 Python 服务）**。

---

## 2. 用户画像与 RBAC 权限矩阵

### 2.1 角色定义
| 角色标识 | 中文名称 | 说明 |
| --- | --- | --- |
| `GUEST` | 访客 | 未登录的浏览者 |
| `MEMBER` | 普通成员 | 已注册登录的社区用户 |
| `AUTHOR` | 创作者 | 具备个人学习文档发布与附件上传权限的成员（可由管理员授予或注册默认/申请开通） |
| `CIRCLE_OWNER` / `MODERATOR` | 圈主 / 版主 | 特定学习圈子的创建者或管理员（圈级局部权限） |
| `ADMIN` | 系统管理员 | 平台全站治理与审计权限 |

### 2.2 权限矩阵（RBAC + 资源归属校验）
| 功能动作 | GUEST | MEMBER | AUTHOR | CIRCLE_OWNER | ADMIN |
| --- | :---: | :---: | :---: | :---: | :---: |
| 浏览 `PUBLISHED` 公开文档与检索 | ✅ | ✅ | ✅ | ✅ | ✅ |
| 在线预览公开文档的 PDF/图片附件 | ✅ | ✅ | ✅ | ✅ | ✅ |
| 下载大型压缩包附件（`.zip`/`.tar.gz`/`.7z`） | ❌ | ✅ | ✅ | ✅ | ✅ |
| 浏览他人 `DRAFT` 草稿文档 | ❌ | ❌ | 仅本人 | ❌ | ✅ |
| 创建/编辑/发布/删除**本人**学习文档 | ❌ | ❌ | ✅ | ❌ | ✅ |
| 上传 `.md` / `.pdf` / 图片附件 | ❌ | ❌ | ✅ | ❌ | ✅ |
| 加入/退出公开圈子、浏览圈子话题 | 仅浏览 | ✅ | ✅ | ✅ | ✅ |
| 创建新学习圈子 | ❌ | ✅ | ✅ | ✅ | ✅ |
| 在已加入的圈子内发布讨论话题 | ❌ | ✅ | ✅ | ✅ | ✅ |
| 置顶/取消置顶/删除**本圈内**话题 | ❌ | ❌ | ❌ | ✅ | ✅ |
| 对公开文档或圈内话题发表评论/嵌套回复 | ❌ | ✅ | ✅ | ✅ | ✅ |
| 删除**本人**发表的评论/话题 | ❌ | ✅ | ✅ | ✅ | ✅ |
| 点赞 / 取消点赞（文档、话题、评论） | ❌ | ✅ | ✅ | ✅ | ✅ |
| 管理用户角色、全站下线违规内容 | ❌ | ❌ | ❌ | ❌ | ✅ |

> **硬性安全规则**：所有“本人资源”操作（编辑/删除文档、删除话题/评论、读取草稿）必须在服务端 Service 层校验 `resource.authorId == currentUser.id || currentUser.role == ADMIN`，严禁仅依赖前端隐藏按钮（防 IDOR 越权）。

---

## 3. 核心业务流程

### 3.1 学习文档创作、上传与发布流程
```mermaid
flowchart TD
    A["作者进入创作工作台"] --> B{"选择录入方式"}
    B -->|"在线编写"| C["分屏 Markdown 编辑器实时预览"]
    B -->|"导入 .md 文件"| D["上传 .md -> 服务端解析正文填充编辑器"]
    C --> E["可选：上传附件（.pdf / .png / .jpg / .webp）"]
    D --> E
    E --> F["服务端校验：扩展名 + 文件魔数 + 大小 <= 20MB"]
    F -->|"校验失败"| G["返回 400/413 错误提示"]
    F -->|"校验通过"| H["UUID 重命名并写入隔离目录 /storage/uploads"]
    H --> I{"保存动作"}
    I -->|"存为草稿"| J["status = DRAFT（仅作者本人可见）"]
    I -->|"正式发布"| K["status = PUBLISHED"]
    K --> L["异步发布 DocumentPublishedEvent（预留推送 Python AI 服务）"]
```

### 3.2 圈子讨论与嵌套互动流程
```mermaid
flowchart LR
    U["已登录成员"] --> J["加入学习圈子（写入 circle_members）"]
    J --> T["在圈内发布话题（Markdown 正文）"]
    T --> R["成员对话题或文档发表评论 / 嵌套回复（parent_id）"]
    R --> L["点赞/取消点赞（事务更新 likes 表与冗余计数）"]
```

---

## 4. 详细功能需求（Functional Requirements）

### 4.1 模块一：认证与个人中心（Auth & Profile）

#### FR-AUTH-01 用户注册与登录
- **注册**：支持 `username`（3-32 位字母/数字/下划线，唯一）、`email`（标准格式，唯一）、`password`（8-64 位，至少包含字母和数字）。密码使用 `BCryptPasswordEncoder` 加盐哈希存储。
- **登录**：支持用户名或邮箱 + 密码登录。校验成功后签发双令牌：
  - `accessToken`：JWT（HS256），有效期 15 分钟，用于接口鉴权；
  - `refreshToken`：长期令牌（7 天），仅通过 `HttpOnly; Secure; SameSite=Strict` Cookie 保存，用于无感刷新 `accessToken`；登出时将对应令牌标识写入 Redis 黑名单直至自然过期。
- **限流**：同一 IP/账号连续登录失败 5 次，触发短暂锁定或 429 速率限制。

#### FR-AUTH-02 个人中心
- 查看与修改个人资料：`displayName`（昵称）、`bio`（个人简介，<= 300 字）、`avatarUrl`（头像）。
- 修改密码：需校验原密码正确，修改成功后吊销现有 Refresh Token。
- 个人工作台视图：
  - **我的文档**：按 `DRAFT` / `PUBLISHED` 筛选，支持快速编辑、发布/转草稿、删除；
  - **我的圈子**：展示已加入及自己担任圈主的圈子列表。

---

### 4.2 模块二：学习文档与知识库（Document & Storage）

#### FR-DOC-01 文档创作与 Markdown 编辑器
- 支持字段：`title`（必填，<= 150 字）、`summary`（摘要，<= 500 字；未填时发布自动截取正文前 200 字纯文本）、`contentMd`（Markdown 正文）、`category`（分类，如后端架构/前端工程/AI 笔记/数据库）、`tags`（最多 5 个标签）、`status`（`DRAFT` / `PUBLISHED`）。
- 编辑器支持左右分屏实时预览、代码块语法高亮、常用 Markdown 快捷工具栏。
- 支持拖拽或选择本地 `.md` 文件（<= 5MB）上传，服务端读取 UTF-8 文本后返回或直接填充正文与标题（取文件名或首个 `# H1`）。

#### FR-DOC-02 多附件管理、压缩包分片上传与安全隔离（`StorageService`）
- **一对多附件模型**：单篇学习文档支持挂载多个附件（`file_objects` 内容寻址去重 + `document_attachments` 关联），例如同时附带配置手册 `.pdf`、架构图 `.png` 与软件安装包 `.tar.gz`。
- **允许格式与大小上限**：
  - 图片（插图/封面）：`.png`、`.jpg`、`.jpeg`、`.webp`（单文件 <= 10MB）；
  - 文档附件：`.pdf`、`.md`（单文件 <= 20MB）；
  - **压缩归档包**：`.zip`、`.tar.gz`、`.tgz`、`.7z`（单文件 <= 2GB，如 `hadoop-3.1.3.tar.gz`）；
  - **明确禁止**：`.html`、`.htm`、`.svg`、`.js`、`.exe`、`.sh`、`.bat` 等可执行或可嵌脚本格式。
- **分片上传与秒传**：针对大体积压缩包采用 `init -> chunk PUT -> complete` 分片上传流程（支持断点续传与基于 `SHA-256` 的全站秒传去重）。
- **安全校验与禁止解压**：
  - 服务端校验扩展名与文件头魔数（PDF `%PDF-`、PNG `89 50 4E 47`、JPEG `FF D8 FF`、ZIP `50 4B 03 04`、GZIP `1F 8B`、7Z `37 7A BC AF 27 1C`）；
  - **严禁服务端自动解压**，彻底免疫 Zip Bomb 与 Zip Slip 路径穿越。
- **存储与权限访问**：
  - 通过 `StorageService` 接口屏蔽底层实现（一期 `LocalIsolatedStorageService`，二期平滑切换 MinIO/OSS 预签名直传）；
  - 下载接口支持 `HTTP Range`（206 断点续传），强制 `X-Content-Type-Options: nosniff`；压缩包强制 `Content-Disposition: attachment`；
  - **访问权限**：`DRAFT` 草稿附件仅作者与管理员可见；**所有压缩包及 > 50MB 大附件必须登录（`MEMBER+`）才可下载**，并展示 `SHA-256` 校验码供读者验证。

#### FR-DOC-03 知识库检索与阅读页
- **列表筛选与搜索**：支持按 `keyword`（标题/摘要/正文关键词搜索）、`category`、标签 `tag`、排序（最新更新 `latest` / 最多阅读 `views` / 最多点赞 `likes`）及分页查询（默认每页 12 条，最大 50 条）。
- **阅读页**：
  - 安全渲染 Markdown（前端 `marked + DOMPurify` 消毒，剔除 `<script>`、`<iframe>`、`on*` 事件与 `javascript:` 伪协议）；
  - 自动提取 `H1-H3` 生成右侧浮动目录（TOC）；
  - 若存在 `.pdf` 附件，提供页面内嵌预览卡片与独立下载按钮；
  - 进入阅读页异步累加阅读量 `viewCount`（同一用户/IP 短时间内防重复刷量）。

---

### 4.3 模块三：学习圈子与讨论社区（Circle & Discussion）

#### FR-CIR-01 圈子管理与成员关系
- 圈子属性：`name`（唯一，<= 40 字）、`slug`（URL 友好唯一标识）、`description`（<= 300 字）、`icon` / `coverColor`、`ownerId`、`memberCount`、`topicCount`。
- 成员操作：
  - 创建圈子时，创建者自动成为 `CIRCLE_OWNER` 并计入成员数；
  - 普通成员可点击“加入圈子 / 退出圈子”（圈主不可直接退出，需先转让或联系管理员）；
  - 圈子列表支持按成员数/活跃度排序及关键词搜索。

#### FR-CIR-02 圈内话题（Topic）
- 仅**已加入该圈子的成员**（或 `ADMIN`）可在圈内发布话题（`title` <= 150 字，`contentMd` Markdown 正文）。
- 话题列表支持“置顶优先 + 按最后活跃/创建时间倒序”。
- **管理操作**：`CIRCLE_OWNER`（本圈）与 `ADMIN` 可执行“置顶/取消置顶”或“删除违规话题”。

#### FR-CIR-03 多态嵌套评论（Comment）
- 通过 `targetType`（`DOCUMENT` | `TOPIC`）与 `targetId` 统一承载**文档评论**与**话题回复**。
- 支持通过 `parentId` 与 `rootId` 实现两级/多级嵌套回复展示（列表查询一次性加载并内存中组装树，严禁 N+1 查询）。
- 权限：已登录成员可发表评论；仅评论作者、所属圈主（针对圈内话题评论）或 `ADMIN` 可删除评论。

#### FR-CIR-04 事务性点赞（Like）
- 通过 `likes` 表联合唯一约束 `(user_id, target_type, target_id)` 防止重复点赞。
- `POST /api/likes/toggle` 在同一个数据库事务内完成：
  - 插入/删除 `likes` 记录；
  - 原子增减对应 `documents` / `topics` / `comments` 的 `like_count`（保证 `like_count >= 0`）；
  - 返回最新点赞状态（`liked: boolean`）与 `likeCount`。

---

### 4.4 模块四：异步事件与 Python AI 扩展预留（AI Hook）

#### FR-AI-01 领域事件定义与解耦
- 当学习文档状态变为 `PUBLISHED` 或已发布文档正文/附件发生更新时，后端在同一事务中写入 `rag_document_sync` 任务，由后台协调器调用 Python FastAPI AI 服务增量同步；Spring 领域事件用于荣誉、通知等进程内扩展。
- 后续可将任务发布替换为 **Redis Stream**（如 `stream:studyhub:doc-events`），Python 服务保持不变，用于：
  1. 文档文本与 PDF 切片向量化入库（支撑个人知识库 RAG 智能问答）；
  2. 自动生成文档摘要与技术标签推荐。

---

## 5. 非功能需求（NFR）

| 维度 | 具体指标与工程要求 |
| --- | --- |
| **安全性** | 全站无状态 JWT + BCrypt；MyBatis 禁用 `${}`；排序字段白名单；Markdown 渲染前后端双重 XSS 防护；上传目录隔离 + 魔数校验 + `nosniff`；登录/AI 限流；认证撤销 Redis 故障默认 fail-closed；显式 CSP、HSTS、Referrer-Policy、Permissions-Policy；Swagger 默认关闭 |
| **性能** | 常规列表与详情 API P95 响应时间 < 150ms；单次分页上限 50 条；评论加载无 N+1 查询；Redis 缓存热点文档计数与令牌黑名单；异步任务使用受控线程池与租约/CAS |
| **数据一致性** | Flyway 管理所有 MySQL DDL 变更；不依赖数据库外键，使用 Service 事务、唯一索引、状态条件更新、行锁和孤儿数据清理保证一致性；点赞、评论计数、圈子成员计数均在 `@Transactional` 事务内原子维护；核心表保留 `created_at` / `updated_at` / `deleted_at` |
| **可观测性** | 统一结构化错误码 `Result<T>`；全局异常处理器隐藏生产堆栈；提供 `/api/health` 健康检查、Actuator/Prometheus 指标、`X-Request-Id` 链路 ID、MDC 链路日志与异步任务状态查询；SpringDoc OpenAPI 3.0 仅显式环境启用 |

#### 可观测性端点与运行约定

- Actuator 仅暴露 `health/info/metrics/prometheus`。`/actuator/health` 公开且不返回详情；`/actuator/info` 需登录；`/actuator/metrics/**` 与 `/actuator/prometheus` 仅 `ADMIN` 可访问，默认不公开。
- 请求头 `X-Request-Id` 接受 1–64 位字母、数字、点、下划线或连字符，缺失或非法时由服务端生成 UUID；响应始终回写该头。MDC 键为 `requestId`，异步执行器会复制并清理上下文，V6 后台任务使用 `jobId` 作为关联 ID。
- Java 调用 Python 的所有 HTTP/SSE 请求透传 `X-Request-Id`；Python 通过 ContextVar 记录并回写该头，前端普通请求、Blob 与 SSE 错误统一携带 `ApiError.requestId`。
- 业务指标使用 `studyhub.rag.sync.*`、`studyhub.ai.*`、`studyhub.rate_limit.rejected.*`、`studyhub.async.*`、`studyhub.executor.*`；HTTP QPS、错误率与 P95 使用 Actuator 的 `http.server.requests`，Prometheus 直方图已启用。
- 日志为 JSON，包含 `timestamp/level/logger/thread/requestId/message`；审计详情递归脱敏密码、Token、Authorization、API Key 与 Secret，并限制为 500 字符。指标与日志不记录 prompt、正文或令牌。

---

## 6. 里程碑与 MVP 边界

- **M1（基座与认证中心）**：Flyway 核心表结构 + 用户注册/登录/双 Token/Redis 黑名单 + RBAC 鉴权与个人中心。
- **M2（学习文档与安全上传）**：文档 CRUD + `.md`/`.pdf`/图片魔数校验与隔离存储 + 分屏 Markdown 编辑器 + 阅读页与检索。
- **M3（圈子与讨论社区）**：圈子加入/退出 + 话题发布与置顶 + 多态嵌套评论 + 事务性点赞。
- **M4（企业级加固与 AI 桥接）**：Redis Stream 事件发布对接预留 + API 集成测试与 Playwright E2E + 只读安全审计 + Docker Compose 一键交付。
