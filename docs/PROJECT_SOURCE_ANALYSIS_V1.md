# 项目整体架构与源码深度分析报告 V1.0

分析对象：`D:/2_Workspace/study-blog-circle`。日期：2026-12-04（北京时间）。本报告记录当前文件快照，不代表生产环境状态。

## 0. 分析方法、范围与证据边界

已按“文件清点 → 构建和启动配置 → Controller → Service → Repository → Mapper SQL → 前端调用 → Python 服务与工作流 → 测试”的顺序分析。历史审计文档仅作为背景，本文问题均重新追踪当前源码。没有修改业务代码、表结构、API、安全配置或运行中服务；只新增本报告。测试产生的 target、临时文件、缓存属于构建副产物。

事实表示源码可以直接确认；“风险／待验证”表示尚未在真实 MySQL、并发或部署环境复现。没有读取业务数据库、上传文件正文或真实环境密钥，没有进行在线 CVE 查询、外部模型调用、生产启动或数据迁移。当前 `git status` 返回“不在 Git 仓库”，因此不能给出 commit、分支、差异清单或确认远端同步情况。

正文解释架构与业务，附录 A 列出完整一方文件目录树，附录 B 列出全部 Spring Controller 路由、签名和权限注解，附录 C 列出迁移表及字段／索引定义，附录 D 列出实体与 DTO 字段，附录 E 列出业务与基础设施方法索引。目录树明确折叠第三方依赖、构建输出、运行缓存，不把这些文件冒充项目源码。

## 1. 项目概述与当前定位

StudyHub 是学习笔记、公开知识库、学习圈子与社区治理平台，已扩展为“双 Vue 应用 + Java 模块化单体 + Python AI 辅助服务”。主要业务包括文档草稿／发布／搜索／互动、修订历史、30 天回收站、附件分片上传、安全预览与下载、入圈审批、话题、嵌套评论、站内通知、成长徽章、创作者认证、管理员治理、工具导航、外部热榜、AI 会话／整理／摘要及 RAG。

源码与最初项目说明存在差异：Element Plus 不在实际前端依赖中，界面使用 Tailwind CSS、自建 Vue 组件和 Lucide；AI 已实现而非仅预留；Spring 事件及 MySQL 持久任务已实现，Redis Stream、RabbitMQ、Kafka 均没有落地；MyBatis 分页通过 SQL LIMIT/OFFSET 实现，没有发现声明中的分页／审计拦截器；Testcontainers 没有实际 Maven 依赖，Playwright 只有根开发依赖，未找到专用 E2E 测试与配置。`prompts/` 目录不存在，Python 提示词集中在 `app/prompts.py`。

依据：`studyhub-web/package.json:1`、`admin-ui/package.json:1`、`studyhub-app/pom.xml:1`、`studyhub-infra/src/main/java/com/studyhub/infra/event/SpringDomainEventPublisher.java:10`（`publish`）、`studyhub-ai/app/main.py:1`。

## 2. 目录职责与模块依赖

| 路径 | 从实际实现确认的职责 |
| --- | --- |
| `pom.xml` | Spring Boot 父 POM、Java 17、四模块聚合、依赖版本管理 |
| `studyhub-common` | Result/PageQuery/PageResult、错误码、业务异常、权限主体与策略、常量、文件魔数工具；只有 Lombok 依赖 |
| `studyhub-domain` | 可变领域数据对象、业务枚举、事件、Repository/Storage/AiGateway 端口；没有 Spring 业务实现 |
| `studyhub-infra` | MyBatis 接口及 26 个 XML、端口实现、Redis 黑名单与限流、JWT/Security、JDK HTTP AI 客户端、本地磁盘存储 |
| `studyhub-app` | 可执行启动类、Controller、DTO/VO、全部业务 Service、事务、定时任务、异常／日志、Flyway、Java 测试 |
| `studyhub-web` | 面向用户的 Vue SPA：知识库、编辑器、圈子、通知、个人中心、AI 助手 |
| `admin-ui` | 独立管理员 Vue SPA，真实 API 与显式启用的 fixtures 两种数据路径 |
| `shared` | 两前端共享类型／常量／主题、fetch HTTP/SSE、内存令牌、附件上传会话及 Node 测试；通过 alias 引用源码 |
| `studyhub-ai` | FastAPI 内部服务、LangChain/Graph、文件解析、外部新闻采集、Qdrant 混合检索和 SQLite revision 记录 |
| `docs` | 产品、API、数据模型、架构、安全、AI、部署资料；应按真实实现维护 |
| `.github/workflows/ci.yml` | 后端、共享层、两套前端和 Python 五类 CI 作业 |
| `docker-compose.yml` | MySQL、Redis、Qdrant 基础设施；没有 Java、Python、前端应用容器 |
| `studyhub_schema.sql` | 独立建表快照，不是 V11 的完整最终结构，不能与 Flyway 重复初始化 |
| `storage`、AI `data/storage` | 本地运行数据、附件、SQLite/Qdrant/embedding 缓存；不作为业务源码分析 |
| 根部 `*_REVIEW.md` | 既有审阅记录，不作为当前问题的直接证据 |

Maven 编译依赖为 app → infra → domain → common；app 的 Spring Boot/Web/Validation/Flyway/Actuator 测试依赖单独声明。运行时 app 注入 domain 的端口，由 infra 实现，业务编排在 app。app 的认证实现引用 infra 的 JWT 配置／工具，因此不是彻底与基础设施隔离的纯六边形架构。没有跨服务 Java RPC、注册中心、网关或分布式事务。

```mermaid
flowchart TD
  W[用户 Vue 应用] --> A[Java app 业务与接口]
  M[管理 Vue 应用] --> A
  W --> S[shared 源码]
  M --> S
  A --> I[infra 端口实现]
  A --> D[domain 数据与端口]
  I --> D
  D --> C[common 公共契约]
  I --> DB[MySQL]
  I --> R[Redis]
  I --> F[隔离磁盘]
  I --> P[Python AI HTTP 服务]
  P --> Q[Qdrant]
  P --> V[SQLite 版本记录]
  P --> L[模型与外部新闻源]
```

## 3. 技术栈、依赖关系与环境

| 层面 | 清单／版本依据 | 用途与限制 |
| --- | --- | --- |
| Java | 编译目标 17，Spring Boot 3.4.0 | Maven 多模块；传递依赖由 Boot BOM 管理，不应把本机 JDK 版本等同编译目标 |
| 持久化 | MySQL 8.0；MyBatis starter 3.0.4；Flyway core/mysql | 手写 XML、参数绑定、Repository 适配；无 JPA |
| 认证 | Spring Security；JJWT 0.12.6；BCrypt | Access/Refresh JWT、Redis 撤销、数据库角色重载 |
| 中间件 | Redis 7-alpine | 黑名单、Lua 固定窗口限流；不是当前异步任务队列或业务缓存层 |
| 可观测性 | Actuator/Micrometer/Prometheus；logstash encoder 8.0 | requestId、结构化日志、执行器／AI／任务／限流指标 |
| API 文档 | Springdoc 2.7.0 | 默认拒绝 Swagger 路径，通过配置启用 |
| 用户前端 | Vue ^3.5.13、Pinia ^2.2.6、Router ^4.4.5、TS ^5.6.3、Vite ^5.2.0 plugin | 具体 Vite 由 lockfile 锁定；marked ^15、DOMPurify ^3.2、md-editor-v3 ^7.1.2、pdfjs-dist 6.5.438 |
| 管理前端 | 同系 Vue/Pinia/Router/TS + Tailwind ^4 | fixtures 由 VITE_ENABLE_ADMIN_FIXTURES 显式启用；不能用演示数据验收接口 |
| HTTP | 共享 fetch；Java JDK HttpClient；Python httpx | package 声明 axios，但共享主链路实际使用 fetch；SSE 经 HTTP 流传输 |
| Python | CI 3.12；FastAPI ≥0.115、Uvicorn ≥0.32、Pydantic settings ≥2.6 | requirements 是区间依赖，无锁定解析结果的 Python lockfile |
| AI | langchain-core ≥1.8,<1.9；langchain-openai ≥1.6.3,<2；langgraph ≥1.2,<1.3 | 主备 OpenAI 兼容模型；可切 legacy；不是自主工具 Agent |
| 检索 | qdrant-client ≥1.20,<1.21；Compose Qdrant v1.20.2；fastembed ≥0.9.1,<1 | dense + sparse + RRF，默认 BAAI/bge-small-zh-v1.5 / 512 维 |
| 文件和采集 | pypdf ≥5.1、feedparser ≥6.0.11、selectolax ≥0.3.27 | PDF 提取、RSS、HTML；无 OCR 或云对象存储 SDK 实现 |
| 测试 | JUnit 5、Mockito、MockMvc、H2；Python pytest；Node tsx --test | 真实 MySQL/Redis/Qdrant 全栈验证不等于上述离线测试 |

版本来源为 POM／package.json／requirements，前端精确解析版本见附录 F。未发现可直接断言的版本冲突；Python 宽松下界、无 lockfile 会导致重装漂移。现有测试通过不构成无漏洞证明。Spring Boot 3.4.0 等版本是否有当前公告风险应另行执行依赖安全审计，本文不凭版本号虚构漏洞。

## 4. 启动入口与总体请求执行

Java 入口 `StudyHubApplication.main`：扫描 `com.studyhub`、扫描 infra mapper，启用异步和调度，加载 datasource、Redis、Security、存储、Service，再由 Flyway 执行 V1—V11。存储构造器创建上传根目录；ApplicationReady 会触发上传清理；随后调度器认领任务。因此“启动看看”并非只读操作，本次没有启动完整业务进程。依据：`studyhub-app/src/main/java/com/studyhub/app/StudyHubApplication.java:1`、`studyhub-app/src/main/java/com/studyhub/app/service/UploadSessionCleanupService.java:42`（`cleanupOnStartup`）。

普通请求：Vue 页面 → Pinia store → shared/api/http.ts → `/api/v1` → requestId／认证及限流过滤链 → Controller 参数绑定／@Valid／权限注解 → Service 业务校验及事务 → domain Repository 端口 → infra Repository → Mapper XML → MySQL → VO → Result。认证、异常和响应转换均有实际实现，Controller 没有发现直接注入 Mapper。

Python 入口 `uvicorn app.main:app`：模块导入读取 Settings 并验证内部 token，创建 FastAPI／requestId middleware、路由和 SQLite revision store；Qdrant collection 和 embedding 模型按使用延迟初始化。`Settings.host/port` 不是自动传给 Uvicorn 的参数，命令行仍须明确绑定地址和端口。

前端入口均为 `index.html` → `src/main.ts` → `createApp(App)` + Pinia + Router → mount。用户端路由按 requiresAuth 恢复会话，管理端 ensureSession 并检查 ADMIN。两套 Vite 分别默认 5173/5174，将 `/api` 代理至 8080；生产需要自行提供静态服务器、SPA history fallback 和 API/SSE 代理。

## 5. 认证、权限与错误契约

登录：LoginRequest(account/password/deviceInfo) → AuthController.login → 用户名或邮箱查询 → 封禁／BCrypt 校验 → 登录日志／lastLogin → 查询 roles/permissions → issueTokenPair → access JWT 返回 JSON；refresh JWT 哈希及 jti 持久化，仅通过 HttpOnly、SameSite=Strict Cookie 返回，TokenResponse.refreshToken 标记 @JsonIgnore。Access 默认 900 秒，Refresh JWT 默认 604800 秒。Access 仅保存在 JS 模块内存，没有 localStorage token 持久化。

刷新：请求体 token 或 Cookie → JWT 类型／签名／过期 → 数据库存储／撤销／用户封禁／passwordUpdatedAt 校验 → 撤销旧 jti → 生成新对。shared 层用 refreshPromise 合并同一个 JS 运行上下文内的 401 刷新，并只重试一次；不同标签页不共享此锁。登出将当前 access jti 写 Redis TTL 并撤销给定 refresh；改密撤销用户全部 refresh 和当前 access。其他 access 未按 passwordUpdatedAt 检查，见风险表。

每个携带有效 Access 的请求都检查 Redis 黑名单、数据库用户和最新角色／权限，因此封禁／降权无需等 JWT 过期；代价是每请求多次 I/O。SecurityConfig 公开文档／圈子／话题读取、公告／字典／门户和附件 GET，但 Service 再判断文档状态及附件访问；公开 URL 不等于全部文件公开。ADMIN URL 前缀保护与方法注解叠加。圈主不是全局 `OWNER` JWT 角色，主要是 circle.owner_id 和成员角色业务判断。普通 MEMBER 可以发文，AUTHOR 才能用高级附件和 AI 整理。

RBAC 有 role／permission 数据模型与权限装载，Controller 主要使用 RolePolicy 的角色表达式，未形成每个动作都基于 perm_code 的细粒度授权。assignUserRoles 对管理员集合和目标用户加锁，防止自我去权、最后管理员移除，角色修改撤销 Refresh 并审计。

Redis 黑名单默认 fail-closed；限流 Redis 不可用返回 503。认证默认固定窗口登录 10／注册 5／刷新 30 次每分钟，AI 默认 20，具体见 RateLimitProperties。来源使用 Servlet 连接地址，默认不信任转发头。Cookie Secure 默认 true，本地纯 HTTP 必须显式关闭；生产保持 HTTPS。CSRF 被关闭，Cookie 使用 Strict 并限定路径，需要部署时保持这一边界。

普通响应实际为 `{code,message,data,timestamp}`；分页 data 为 `{items,total,page,size}`，页大小最大 50。项目要求的 `details` 字段未实现。错误由 BizException/ErrorCode 映射 HTTP；校验只返回首个字段错误，未知异常记录日志并返回 INTERNAL_ERROR。SSE、附件二进制、健康探针是普通 Result 契约的例外。所有请求通过 X-Request-Id 关联日志，不能把敏感字段写进报告。

依据：`studyhub-app/src/main/java/com/studyhub/app/service/impl/AuthServiceImpl.java:57`（`refresh`）、`studyhub-infra/src/main/java/com/studyhub/infra/security/JwtAuthenticationFilter.java:50`（`doFilterInternal`）、`shared/api/http.ts:46`（`refreshAccessToken`）、`studyhub-app/src/main/java/com/studyhub/app/service/RbacService.java:49`（`assignUserRoles`）、`studyhub-common/src/main/java/com/studyhub/common/api/Result.java:1`、`studyhub-app/src/main/java/com/studyhub/app/exception/GlobalExceptionHandler.java:1`。

## 6. 核心业务流程与规则

### 6.1 文档创建、更新、发布及搜索

输入 SaveDocumentRequest：title 非空且 ≤150、summary ≤500、category 非空、tags ≤5、status 非空、contentMd 非空。Service 再校验启用分类字典及仅 DRAFT/PUBLISHED。createDocument → 生成 doc-ID／作者／version=1／计数初值 → insertDocument → Repository.insert → study_document，发布状态同时写 rag_document_sync → capture 初始修订 → 发布 DocumentPublishedEvent → 组装作者、附件、互动、AI 摘要详情。

updateDocument 对文档 FOR UPDATE，校验作者／ADMIN，已下架仅 ADMIN；规范化输入、判断快照是否实际变化、递增 version、更新正文和状态，必要时 capture 修订；Repository.update 同事务安排索引同步。发布事件在提交后触发徽章重算与摘要任务。版本号是服务器递增，SaveDocumentRequest 没有 expectedVersion；行锁避免同一时刻交错写，但不能拒绝旧编辑器覆盖，属于待补并发编辑协议。

详情公开已发布内容；草稿／下架需作者或 ADMIN。已发布详情每次访问递增 view_count。点赞通过 doc_reaction 联合主键、insertIgnore／实际影响行数调整 like_count，实现同用户幂等，取消同理；收藏记录 reaction，不单独更新计数。没有独立的浏览去重、防机器人刷阅读量机制。

搜索结合标题／摘要／正文／标签／附件名 LIKE 与可选 RAG docId/revision 候选，排序列由服务白名单和 XML choose 映射，没有用户输入 `${}` 插值。Repository 转义 `!/%/_`。SQL 使用 COUNT + LIMIT/OFFSET，列表省略大正文，作者及互动状态批量装配。不是 MySQL FULLTEXT，也没有 Elasticsearch；大规模正文 LIKE 和 count 属于性能风险。

依据：`studyhub-app/src/main/java/com/studyhub/app/service/impl/DocumentServiceImpl.java:136`（`createDocument`）、`studyhub-app/src/main/java/com/studyhub/app/service/impl/DocumentServiceImpl.java:151`（`updateDocument`）、`studyhub-infra/src/main/java/com/studyhub/infra/repository/DocumentRepositoryImpl.java:159`（`addLike`）、`studyhub-infra/src/main/resources/mapper/StudyDocumentMapper.xml:18`（`FilterWhere`）。

### 6.2 修订历史与回收站

修订表保存正文／标题／摘要／分类／标签／状态／编辑者和来源，主键(document_id,revision)。V10 为既存文档建立 BASELINE；有变化的保存记录 SAVE。restoreRevision 不覆盖原文，而以当前操作者为作者创建新 ID 的 DRAFT 并记录 RESTORE；没有克隆附件行，历史正文中的旧附件链接需要特别验证授权与生命周期。

删除文档实际调用 DocumentTrashService.moveToTrash：锁包含回收项的文档，检查管理权限，登记 deleted_at/deleted_by/deleted_status/purge_at，默认 30 天；写索引删除任务并审计。恢复保留原 ID，通常恢复草稿；原下架内容保持下架。永久删除请求把 purge 时间推进，后台按批清理关联数据／修订／互动／附件记录／话题关联，持久化待删除 object_key，事务提交后独立删磁盘对象并重试。这比直接把数据库事务与文件系统删除绑定更可靠。

依据：`studyhub-app/src/main/java/com/studyhub/app/service/impl/DocumentServiceImpl.java:205`（`restoreRevision`）、`studyhub-app/src/main/java/com/studyhub/app/service/DocumentTrashService.java:95`（`purgeDue`）、`studyhub-app/src/main/java/com/studyhub/app/service/DocumentTrashCleanup.java:20`（`run`）、`studyhub-app/src/main/resources/db/migration/V10__document_revision_history.sql:1`、`studyhub-app/src/main/resources/db/migration/V11__document_trash.sql:1`。

### 6.3 附件与大文件上传

AUTHOR/ADMIN 先保存可管理的文档 → POST uploads/init，输入 docId/fileName/sizeBytes/sha256/mimeType/description，可带 Idempotency-Key → 扩展名／大小／文档归属校验 → 同文档 hash+ext 秒传或持久化 upload_session → PUT chunks(index)，先限长流式暂存、算 SHA256，再锁 session、重验权限与状态、写磁盘分片和 upload_chunk → GET status 支持续传 → complete 锁 session 和 doc，验证每片索引／大小／哈希／实际文件，流式合并、验证整文件 hash／大小／magic → promote 到 UUID 对象 → 唯一约束去重插入 doc_attachment → 会话 COMPLETED → 提交后清理分片。失败有临时对象清理和回滚补偿。

图片可 multipart 小文件批量上传，允许扩展名和魔数并验。LocalIsolatedStorageService.normalize+startsWith(root)、UUID 命名、受限 uploadId 阻止常规路径穿越。当前只实现本地盘，MinIO/OSS 为端口扩展方向。一般附件白名单是图片/PDF/压缩包；`.md/.txt` 并不是这个上传端点自动入文档库，而是前端导入／AI organize 的另一条链路。

预览先判文档可见性，仅支持可预览类型；下载归档还需登录。浏览器大文件下载通过单附件、短时、HttpOnly Cookie ticket，绑定 access jti／附件／有效期，每次恢复身份并查黑名单／用户／权限。支持单 Range、206、Content-Range、SHA256 ETag、If-Range、suffix range，文件流不整体加载；非法 Range 当前返回 400。PDF 前端通过 pdfjs canvas 渲染，不能仅因 inline header 就断言无风险。

依据：`studyhub-app/src/main/java/com/studyhub/app/service/impl/AttachmentServiceImpl.java:295`（`completeChunkUpload`）、`studyhub-infra/src/main/java/com/studyhub/infra/storage/LocalIsolatedStorageService.java:53`（`resolveSafePath`）、`studyhub-app/src/main/java/com/studyhub/app/service/AttachmentDownloadTicketService.java:43`（`issue`）、`studyhub-app/src/main/java/com/studyhub/app/controller/AttachmentController.java:177`（`parseByteRange`）、`studyhub-web/src/components/common/PdfAttachmentPreview.vue:1`。

### 6.4 圈子、入圈与话题

创建圈子校验字典、joinPolicy 和头像 URL，插 circle 并把创建者登记为 OWNER 成员，member_count=1。公开入圈锁 circle、验证 active 和 PUBLIC、幂等新增成员并调整计数；圈主不可直接退出。审批圈 submitJoinRequest 锁 circle、防已加入／重复 PENDING，插申请并通知圈主；review 再锁 circle／request、校验 owner/admin、CAS 更新申请状态，通过后同事务添加成员并通知。V6 生成列唯一索引保证同圈同申请者只有一个 pending。

发话题：登录 → active circle → 成员或 ADMIN → SpeakingPolicy 禁言 → TopicKind 校验 → 关联文档必须已发布且锁定 → 写 circle_topic、增话题计数、徽章事件。圈主／ADMIN 可置顶或精华并通知作者；作者／圈主／ADMIN 可删话题。帖子内容是 Markdown。普通用户可以公开读取话题和评论，APPROVAL 主要限制加入，不是私密阅读策略；评论写入没有强制入圈检查，应与产品规则确认。

依据：`studyhub-app/src/main/java/com/studyhub/app/service/impl/CircleServiceImpl.java:241`（`reviewJoinRequest`）、`studyhub-app/src/main/java/com/studyhub/app/service/impl/TopicServiceImpl.java:99`（`createTopic`）、`studyhub-app/src/main/java/com/studyhub/app/service/SpeakingPolicy.java:1`。

### 6.5 评论与通知

文档评论要求文档已发布；话题评论要求话题存在。CreateCommentRequest → createCommentInternal → 禁言校验 → parent 必须存在、未删除、同目标，replyTo 若给定需真实且与 parent 作者一致 → insert comment → 更新对应 comment/reply count → 给内容作者／回复对象发通知（自己不通知自己）→ 徽章事件。查询按 target 一次加载全部评论，批量加载作者并构成树；删除是软删除并扣计数。

sendNotification 同事务 insertIgnore，recipient+dedup_key 唯一；只在提交后发 NotificationCreated/StateChangedEvent。NotificationSseHub 维护本机内存连接，每人最多 5，15 秒心跳，1 小时连接超时，事件包括 connected、unread-count、notification-created、notification-state；客户端再请求持久化通知列表。多实例事件不跨节点广播，列表仍存 MySQL。

依据：`studyhub-app/src/main/java/com/studyhub/app/service/impl/CommentServiceImpl.java:81`（`createCommentInternal`）、`studyhub-app/src/main/java/com/studyhub/app/service/impl/NotificationServiceImpl.java:80`（`publishAfterCommit`）、`studyhub-app/src/main/java/com/studyhub/app/service/NotificationSseHub.java:1`。

### 6.6 成长、认证、门户与管理

签到以(user_id,checkin_date)唯一，昨日连续则 streak+1，否则重置 1；稍后读以用户／类型／ref 去重；follow 防止自关注，DB 关联表防重复。徽章由 HonorBadgeProgressService 锁用户后重算活动，自动徽章达标解锁后保持，手工徽章由管理授予，最多佩戴 3 枚。badge definitions 的 SQL seed 独立放在 db/seed，不在 Flyway migration 自动扫描路径，空库初始化后应核对是否已按运营流程导入。

创作者申请支持人工审核和达标自助认证；自动条件是“公开文档 ≥3 篇 **或** 获赞 ≥10”，不是同时达标。锁用户后授 AUTHOR，更新 pending 申请、审计和通知。未认证 MEMBER 仍可写普通文档，AUTHOR 提供附件／整理权限，避免最初只能作者发文造成认证闭环。

门户提供官方／用户自定义工具、分类检索和置顶，热榜来源／内容管理。热榜调度每分钟检查各源 interval 和 lastSync，数据库幂等创建 HOT_NEWS_AGENT；Python 从 GitHub Trending HTML、HN JSON API、V2EX RSS 抓取、过滤／去重／可选 LLM 摘要；Java 持久化、保留人工置顶／屏蔽、更新来源同步状态／usage 和运行日志。采集具 URL/DNS/peer 校验、重定向校验、响应体限制，不能将“后端抓 URL”直接报告成已确认 SSRF。

治理支持举报快照／防重复、IGNORE/WARN/TAKEDOWN 处理、条件更新防重复裁决、下架文档或移除话题／评论及计数调整；公告维护与单 active 意图；管理员用户封禁／禁言、文档状态、圈子、工具、来源、字典、角色、审计及任务查询。AuditLogRecorder 对 token/password/key 等递归脱敏及截断。生产是否足够细粒度授权需按运营矩阵另验。

依据：`studyhub-app/src/main/java/com/studyhub/app/service/impl/UserGrowthServiceImpl.java:58`（`checkin`）、`studyhub-app/src/main/java/com/studyhub/app/service/impl/CreatorApplicationServiceImpl.java:110`（`autoUpgradeIfEligible`）、`studyhub-app/src/main/java/com/studyhub/app/service/impl/GovernanceServiceImpl.java:118`（`resolveReport`）、`studyhub-app/src/main/java/com/studyhub/app/service/HotNewsCollectionScheduler.java:1`、`studyhub-ai/app/services/hot_news_crawler.py:95`（`validate_public_url`）、`studyhub-app/src/main/java/com/studyhub/app/service/AuditLogRecorder.java:1`。

## 7. AI、RAG 与异步任务机制

AI 会话属 user；每次读／删／发消息验证所有者。streamChat 读取最近历史、先写 user message → aiStreamExecutor → RagRetrievalService 查询 → HTTP Python stream → 转发 delta/reset/error → 收集完整答复／citations／usage → 写 assistant message／touch session → citations、usage、done。SseEmitter 60 秒，超时尝试中断执行线程。shared/api/http.ts 用 fetch reader 解析 SSE，支持 Authorization 和 401 刷新；没有 WebSocket。

RAG 索引链路与发布数据同事务登记 rag_document_sync；Coordinator 每 3 秒认领最多 10，300 秒租约和 claim_token+revision CAS 防迟到确认，失败指数抖动重试、10 次 DEAD。Python markdown 按标题和字符窗口分块，FastEmbed dense、词项 sparse，经 Qdrant RRF 融合；SQLite 保存每文档最高 revision 和 chunk_count（删除为 0），64 个进程内分片锁串行同文档操作、失败清理新块、旧版本重放短路。SQLite/Qdrant 不在同一数据库事务中，多 worker／多副本需专门验证一致性。

搜索返回候选后，Java 再查 MySQL 公共可见且 SYNCED 的 revision，按 docId+revision 过滤；发布转草稿／下架／回收项立即失去召回资格，不等待物理向量删除。问答 DOC:scope 也先核对该文档已发布。RAG 不是对私有草稿进行当前授权检索。常规附件上传不会自动把 PDF 内容加入主文档 RAG；当前同步 content 是 study_document.content_md。

AI 整理：AUTHOR/ADMIN 上传 md/txt/pdf → Java 大小／类型／PDF magic → 带字典候选和 Base64 调 Python → organize graph parse / complete / validate → pypdf 或 UTF-8 取文、LLM JSON 修正／分类白名单／本地规则 fallback → 返回建议标题／摘要／分类／标签／正文，用户保存才写文档库。没有 OCR；PDF 提取失败后会尝试解码原字节，结果质量需验证。

AI 摘要：发布事件 AFTER_COMMIT 异步创建按文档版本幂等的 AI_SUMMARY；也可手动为文档／圈子建任务。执行前后校验源版本，过期记 STALE；文档摘要 ≤500 字符，只在非 MANUAL 来源时回填；圈子摘要以话题／评论内容散列为 sourceVersion，≤2000。LLM 调用在数据库短事务之外，持久化阶段重新加锁。发布事件到持久任务之间仍有进程崩溃丢事件窗口。

统一 async_task 包含 type/status/progress/attempt/maxAttempts/nextAttemptAt/lease/claimToken/payload/result/error/createdBy/idempotencyKey；Dispatcher 每秒认领最多 10，依次执行 RAG_REINDEX/RAG_REBUILD/HOT_NEWS_AGENT/AI_SUMMARY。租约 7200 秒，条件更新限定 claim_token。没有观察到续租 heartbeat；不能据有线程池就声称 Dispatcher 并行执行十个任务。domainEventExecutor、agentRunExecutor、aiStreamExecutor 定义独立容量与 CallerRunsPolicy／指标，任务实际在哪运行要以调用路径为准。

Python 内部 API 统一 X-Internal-Token 比较，必填强度检查，无用户 JWT；Java 是业务权限边界，AI 进程应保持内网。LangGraph 默认 graph／LangChain 默认 langchain，支持 legacy；多数 graph 是有限确定节点编排，不是多 Agent。LLM 主备 OpenAI 兼容服务、失败 reset、防残留内容、usage 来源区分 PROVIDER/ESTIMATED/LOCAL 等；模型不可用时可能返回本地降级，不能把成功 HTTP 当作真实模型成功。速读只把标题和 URL 提示给 LLM，当前工作流没有下载文章全文，效果不能验收为全文阅读理解。

AI_ENABLED 默认 false 时，问答／整理等部分功能走 Java 本地 fallback、RAG 检索不启用；但 Coordinator.syncRag 仍尝试后台维护并 HTTP 调 Python。因此 Python 缺席时任务会重试乃至 DEAD，不能把开关解释成“完全停止所有 AI 网络调用”。

依据：`studyhub-app/src/main/java/com/studyhub/app/service/impl/AiServiceImpl.java:125`（`streamChat`）、`studyhub-app/src/main/java/com/studyhub/app/service/RagRetrievalService.java:31`（`find`）、`studyhub-infra/src/main/java/com/studyhub/infra/repository/RagIndexRepositoryImpl.java:1`、`studyhub-ai/app/services/rag_store.py:260`（`sync`）、`studyhub-app/src/main/java/com/studyhub/app/service/AsyncTaskDispatcher.java:26`（`dispatchDue`）、`studyhub-app/src/main/java/com/studyhub/app/service/impl/AsyncTaskServiceImpl.java:28`（`LEASE_SECONDS`）、`studyhub-app/src/main/java/com/studyhub/app/service/impl/AiSummaryServiceImpl.java:214`（`persistDocumentSummary`）、`studyhub-ai/app/services/workflows/speed_read_graph.py:1`、`studyhub-infra/src/main/java/com/studyhub/infra/ai/HttpAiGatewayClient.java:317`（`syncRagInternal`）。

## 8. 数据库、数据对象与关系

MySQL 是业务事实源，Redis 是安全状态；Qdrant 是派生检索索引，SQLite 是 AI 端版本屏障。MySQL Flyway V1—V11 共建立 42 张业务表（以附录 C 自动统计为准），没有声明外键，关系完整性由事务／条件更新／清理维护。所有表、字段和原始索引定义列在附录 C；新增列及索引按迁移版本顺序补充，不能只看初始 CREATE。

| 业务域 | 表 | 关键字段与关系 |
| --- | --- | --- |
| 身份 | sys_user, sys_role, sys_permission, sys_user_role, sys_role_permission | user username/email 唯一，角色／权限 code 唯一，两个中间表联合主键 |
| 会话 | sys_refresh_token, sys_login_log | user_id 关联用户；jti/token_hash 唯一；refresh 存 hash 不存原文 |
| 文档 | study_document, document_revision | author_id；状态/version/summary_source；revision 文档+版本主键；V11 软删除字段 |
| 附件 | doc_attachment, upload_session, upload_chunk | doc_id；对象 hash+ext；session(user,idempotency)唯一、chunk(upload,index)主键 |
| 文档回收 | document_trash_object_cleanup | object_key 主键；attempts/next_attempt_at，物理文件清理重试 |
| 互动 | doc_reaction, content_comment | doc+user+reaction 主键；comment targetType+targetId 多态，parent 自关联 |
| 通知 | user_notification | recipient/actor；category/eventType；recipient+dedup_key 唯一 |
| 圈子 | study_circle, circle_member, circle_join_request, circle_topic | owner；circle+user 成员主键；pending 生成列唯一；topic.related_doc_id 可空 |
| 治理 | content_report, sys_announcement, sys_audit_log | reporter+target 唯一；resolver/operator，快照／处理备注／JSON 审计 |
| 成长 | user_checkin_log, user_read_later, user_follow, honor_badge_def, user_honor_badge, creator_application | 签到联合主键，关注联合主键，badge+user 关联，pending 申请生成列唯一 |
| 门户 | portal_ai_tool, user_pinned_tool, hot_news_source, hot_news_item, hot_news_agent_log, hot_news_agent_policy | tool.owner_id NULL 为官方；source_key 唯一；hot_news source+lower(url)生成列唯一 |
| AI | ai_chat_session, ai_chat_message, ai_summary | session.user_id；message.session_id；summary(targetType,targetId,sourceVersion)唯一 |
| 字典 | sys_dict_type, sys_dict_data | dict_type；type+label 唯一；active/default/sort 控制分类 |
| 任务 | rag_document_sync, async_task | 文档主键 revision 屏障；统一任务 user+type+key 幂等、租约／重试 |

```mermaid
erDiagram
  SYS_USER ||--o{ STUDY_DOCUMENT : authors
  STUDY_DOCUMENT ||--o{ DOCUMENT_REVISION : snapshots
  STUDY_DOCUMENT ||--o{ DOC_ATTACHMENT : contains
  STUDY_DOCUMENT ||--o| RAG_DOCUMENT_SYNC : schedules
  SYS_USER ||--o{ STUDY_CIRCLE : owns
  STUDY_CIRCLE ||--o{ CIRCLE_MEMBER : members
  STUDY_CIRCLE ||--o{ CIRCLE_TOPIC : topics
  SYS_USER ||--o{ AI_CHAT_SESSION : owns
  AI_CHAT_SESSION ||--o{ AI_CHAT_MESSAGE : messages
```

以上图表示业务关联，不代表数据库外键。Entity 是 domain/model 的 Lombok 数据对象，MyBatis resultType 直接映射，不存在独立 PO/JPA Entity 转换层。DTO 负责 HTTP 入参校验，VO 负责前端输出，部分查询聚合使用 port 内嵌 record／Map；JSON list 字段多存 LONGTEXT，再由 ObjectMapper 编解码，SQL JSON_SEARCH 与应用容错并存。

迁移：V1 全套基础表与四角色种子；V2 RAG 同步表和既存公开文档回填；V3 scope 默认 ALL；V4 六分类字典；V5 管理治理及热榜策略；V6 去重／生成列唯一／任务租约；V7 外部热榜来源元数据与种子；V8 usage 和摘要；V9 持久分片；V10 修订历史和 baseline；V11 回收站及对象清理。V6 有清理历史重复记录的 DELETE/UPDATE，生产升级必须先备份并审核；本次没有执行迁移。Flyway baseline=false/validate=true，空库直接让 Flyway 初始化；已有手工 schema 的库不能无脑再次 V1。

## 9. API、前端状态与通信

全部路由与 Controller 签名见附录 B，全部 DTO/VO 字段见附录 D。典型契约：

| 域 | 路径／方法举例 | 输入／输出及权限 |
| --- | --- | --- |
| 认证 | POST /api/v1/auth/login/register/refresh；GET me；PUT password | 登录／注册 DTO；TokenResponse 或 AuthUserVO，公开入口与登录入口分离 |
| 文档 | GET/POST /documents；GET/PUT/DELETE /documents/{docId} | DocumentQueryRequest／SaveDocumentRequest；PageResult/ListItem 或 Detail；读按可见性，写 MEMBER/AUTHOR/ADMIN+归属 |
| 修订／回收 | GET revisions；POST revisions/{revision}/restore；GET users/me/trash/documents | 修订 VO／恢复草稿／回收项；作者或管理，回收站另外检查下架限制 |
| 互动 | PUT/DELETE documents/{docId}/like 或 save | ReactionStateVO，登录且 published |
| 附件 | uploads/init、chunks、status、complete；attachments preview/download/ticket | JSON、二进制／multipart、Range；上传 AUTHOR/ADMIN，下载 Service 再鉴权 |
| 圈子 | GET/POST circles；POST join/join-requests；POST review | CircleQuery／CreateCircle／Review；创建需登录，管理需圈主／ADMIN |
| 话题／评论 | POST circles/{id}/topics；PATCH moderation；documents/topics/{id}/comments | CreateTopic/CreateComment；列表或嵌套 VO；发帖成员，评论禁言校验 |
| 通知 | GET notifications、unread-count、stream；PATCH read/read-all | 当前用户分页／SSE；禁止按他人收件箱 ID 操作 |
| 成长 | users/me/checkin/read-later/badges；users/{id}/follow | 当前用户／公开佩戴徽章；管理授章仅 ADMIN |
| AI | sessions、messages、chat、speed-read、organize-document、summaries | JSON/SSE/multipart；会话归属，整理 AUTHOR/ADMIN，摘要按目标权限 |
| 门户／治理 | portal/tools/hot-news；reports；announcements/active | 公共门户、登录自定义／举报 |
| 管理 | /admin/{users,documents,circles,rbac,portal,ai,...} | 前缀 ADMIN + 类级角色注解；参数及路径以附录为准 |

上述表中除认证完整写出的前缀外，业务路径统一位于 `/api/v1`。附件 GET、SSE 成功响应和 Python 内部健康检查不套普通 JSON Result。

Python 只有 `/health` 公开；内部 GET rag/stats、POST rag/sync、rag/search、chat/stream、speed-read/stream、hot-news/collect、organize-document、summarize 均在 `/internal/ai` 下并校验 internal token，模型输入类型由 Pydantic 定义。没有 Redis Stream consumer、WebSocket、RPC、TCP 自定义协议代码。

用户端 store 按 auth/documents/circles/topics/growth/notifications/portal/social/creator/ai 拆分；studyhub store 是兼容 facade，session bootstrap 批量载入公共前 50 项和个人草稿／稍后读。mutation 层实现部分乐观更新及回滚。shared 抽取 HTTP、SSE、上传会话恢复、类型、主题；apiGetBlob 用于鉴权预览。admin 按业务 store 分工，api/admin.ts 统一请求，fixtures 显式开关。部分 public profile／settings UI 还停留在不完整连接状态，见问题表。

Markdown 内容入库存原文，HTML 输出在用户端 `sanitizeMarkdownHtml` 用 DOMPurify 白名单，编辑器／预览应共同调用。当前不是后端持久化“过滤后的 HTML”。是否每一个未来 consumer 都使用同一过滤器，是扩展边界；不能为了重构绕过过滤。CSP 主要由 Java 响应配置，部署独立静态前端需要在静态服务器再设相应响应头。

## 10. 运行、构建、测试与发布

运行环境：JDK 17+、Maven、Node 22.13+（项目说明和 CI 22）、Python 3.12（CI）、MySQL 8、Redis 7；AI 检索还需 Qdrant、embedding 模型及可写磁盘。真实 LLM 需要模型密钥；无模型密钥有本地降级，不代表 RAG embedding 不需模型文件。MySQL URL 配置 serverTimezone=Asia/Shanghai，但 LocalDateTime/LocalDate 及 systemDefault 时间仍依赖 JVM／机器时区，部署应统一核对。

| 配置 | 用途／默认 |
| --- | --- |
| MYSQL_HOST/PORT/DB/USER、MYSQL_PASSWORD | JDBC；password 必需；Java 默认 user=root，Compose 默认 user=studyhub，需显式保持一致 |
| MYSQL_ROOT_PASSWORD | Compose MySQL 初始化必需 |
| REDIS_HOST/PORT | Redis；部署凭据／TLS 可经 Spring 配置，但 Compose 当前未配置认证 |
| JWT_SECRET | Java JWT 签名，必须使用强随机值，不写入文档 |
| STUDYHUB_UPLOAD_DIR | Java 上传目录，默认 ./storage/uploads，需持久磁盘与最小权限 |
| CORS_ALLOWED_ORIGINS | 默认两个本地开发源，生产设置实际域名 |
| AI_GATEWAY_ENABLED、AI_SERVICE_URL、AI_INTERNAL_TOKEN | AI 业务开关／Python URL／内部认证，与 Python token 一致 |
| STUDYHUB_AI_INTERNAL_TOKEN | Python 启动必需，至少 32 字符且拒绝常见示例值 |
| STUDYHUB_AI_QDRANT_URL/PATH/API_KEY/COLLECTION | 服务或本地 Qdrant；PATH 适合单进程 |
| STUDYHUB_AI_RAG_DB_PATH、EMBEDDING_CACHE_DIR、EMBEDDING_MODEL/VECTOR_SIZE | SQLite、模型缓存及集合维度匹配 |
| STUDYHUB_AI_OPENAI_*、FALLBACK_* | 兼容模型配置；密钥仅环境注入 |
| STUDYHUB_AI_LLM_BACKEND、STUDYHUB_AI_ORCHESTRATOR | langchain/legacy 与 graph/legacy |
| VITE_DEV_PORT、VITE_API_PROXY_TARGET | 前端开发端口／代理，变量由 Vite loadEnv 使用 |
| VITE_ENABLE_ADMIN_FIXTURES | 明确启用管理演示模式，生产构建不要误开 |
| studyhub.auth.cookie-secure、studyhub.swagger.enabled | 默认 true／false；本地 HTTP 与开发文档按需显式配置 |

建议开发顺序（仅作为操作说明，本次未启动服务）：

1. 以进程环境或受控密钥管理设置上述必需变量；不把真实值写到命令历史或报告。显式设置 MYSQL_USER，避免 Compose 和 Java 默认用户不一致。
2. `docker compose up -d mysql redis qdrant`；空库交给 Flyway，不先导入根 schema。已有库先核对 flyway_schema_history 与备份。
3. 根目录 `mvn test`；`mvn -pl studyhub-app -am package` 生成 boot jar；用 `java -jar studyhub-app/target/studyhub-app-0.1.0-SNAPSHOT.jar` 启动。若用 spring-boot:run，先 install 依赖模块再在 app 执行，不把所有聚合模块当可执行应用运行。
4. Python 独立虚拟环境，安装 `requirements.txt`，设置内部 token 与 Qdrant／模型目录，`uvicorn app.main:app --host 127.0.0.1 --port 8001`。不要随意启多个共享 SQLite／本地 Qdrant 的 workers。
5. 根目录／两个前端分别 `npm ci`（各自 lockfile），根目录 `npm test`；两前端各自 `npm run dev`。本地 HTTP 时给 Java 配置 `--studyhub.auth.cookie-secure=false`，该选项不用于 HTTPS 生产。
6. 两前端分别 `npm run typecheck`、`npm run build`；Python `python -m pytest -q`。最终发布需要反代／HTTPS／history fallback／SSE 无缓冲、长连接超时与上传限额适配。

CI 五作业分别测 Java、shared、用户前端、管理前端、AI；没有实际发布作业、应用 Dockerfile 或完整应用 Compose 编排。Git 分支规则来自 AGENTS，但当前快照无法验证。监控、持久卷备份（MySQL + 上传目录 + Qdrant + SQLite）、密钥轮换和迁移回滚演练需要部署环境验证，本文未声称已有可用生产流水线。

### 本次验证结果

| 检查 | 实际结果 | 边界 |
| --- | --- | --- |
| 文件／路由／迁移清点 | 638 个一方源码／配置文件；134 个 Controller 映射；42 张 Flyway 表 | 目录统计排除依赖／构建输出／运行数据；完整附录可复核 |
| Python `python -m pytest -q -p no:cacheprovider` | **91 passed，1 warning，11.49 秒** | Starlette TestClient 的 AnyIO deprecated alias 警告；测试使用隔离／Mock，不证明外部模型或真实服务可用 |
| Java `mvn -o -B test` | 离线 reactor 到达 app 测试；HttpAiGatewayClientTest 2 项、AsyncConfigTest 1 项通过；随后停在 AsyncTaskMetricsTest，长时间无新增输出，已中断 | 无最终 BUILD SUCCESS，不能报告全套通过；编译显示已有类 up-to-date，因此不是 clean build。还出现本机 Maven settings 无效 mirror xmlns、Mockito 动态 agent 警告；卡住原因未确认 |
| 根目录 `npm test` | 启动失败：本机 nvm 未配置活动 Node.js 版本 | shared 测试未执行；没有擅自安装或切换 Node。两前端 typecheck/build 未执行，不能认定通过 |
| Java 运行时版本探测 | `java -version` 同样未及时返回，已中断 | 仅能确认 POM 编译目标 17，不能确认当前 launcher 的运行时版本 |
| Git 状态 | 当前路径不是 Git 仓库 | 不推断分支、提交或变更基线 |
| 生产／基础设施 | 未启动完整应用、未连接业务库、未执行 SQL 迁移／Docker 启动／真实 LLM | 不改变既有服务或数据，运行可用性待环境验收 |

已存在的历史 surefire-reports 文件只作历史产物，不混算成本次结果。

## 11. 代码质量评估

优点：Controller 与 Mapper 隔离；domain 端口使服务单测可 Mock；核心多表写入有事务；圈子审批／管理员保护／文档保存采用行锁或 CAS；点赞、上传、通知、任务有数据库唯一键兜底；文件白名单／magic／路径规范化／分片 hash／下载鉴权覆盖较全；RAG 召回有 MySQL 二次可见性校验；副作用后提交事件、回收站对象清理持久化体现了可靠性考虑；日志 requestId 和 usage 来源区分清晰。

技术债：app 业务与基础设施工具耦合，infra 同时承载持久化和 Web Security／AI；多业务重复 JSON 列表编解码、UUID ID、作者装配和权限判断；若反序列化失败多静默返回空列表；studyhub facade 暴露大量历史接口及缓存，继续有状态同步维护成本；AI legacy/graph 双路径扩大测试面；缺少真实 MySQL 兼容回归、端到端路径与生产构建证明。上述不是建议本次顺手重构，而是后续有目标迭代项。

## 12. 已确认问题及待验证风险

优先级按影响排序，P1 应优先进入开发修复；本次只记录，不改动。静态确认表示代码缺陷或接口缺失已存在，具体外部影响仍需集成复现。

| 编号／优先级 | 状态 | 问题、证据与影响 | 后续验证／建议 |
| --- | --- | --- | --- |
| F01 / P1 | 确认 | AuthController.login/register/refresh 把 token.expiresIn 传给 writeRefreshCookie，expiresIn 来自 access=900 秒，refresh JWT 则 7 天；浏览器 Cookie 15 分钟消失，破坏长期会话 | Cookie 使用 refresh 有效期，补时效断言 |
| F02 / P1 | 确认竞争窗口，未压测 | AuthService.refresh 普通 SELECT 后检查 revoked，再 UPDATE；Repository revokeByJti 返回 void，忽略 CAS 影响行数。并发刷新都可先读未撤销并各发新 token | 原子消费／锁定并判断结果；双请求真实 MySQL 用例 |
| F03 / P1 | 确认 | changePassword 仅拉黑当前 access，JWT filter 不比较 passwordUpdatedAt；其他会话 access 仍可用至其到期（默认最长 15 分钟） | 明确全会话改密失效语义并补版本／签发时间校验 |
| F04 / P1 | 确认 | social.ts 请求 GET users/{id}、followers、following；全部 Controller 无对应 GET 映射。public profile／关注列表无法靠现有后端完成 | 补契约前先确认公开字段和隐私策略 |
| F05 / P1 | 确认 | auth.updateProfile 只改内存，ProfileSettings.saveProfile 立即 toast 保存成功；GitHub／2FA 仅切 boolean，未实现 OAuth 或二次校验 | 明确标识未实现或补真实持久接口；不能把开关当安全功能 |
| F06 / P2 | 确认 | StudyDocumentMapper.update 不更新 updated_at，V1 study_document 也无 ON UPDATE；无模型回填时手工编辑后列表时间／最新排序不变，AI later 更新可能掩盖 | 保存 SQL 明确更新时间并回归排序 |
| F07 / P2 | 确认 | TopicService.deleteTopic → TopicRepositoryImpl → CircleTopicMapper 只删话题；没有清评论／稍后读等派生对象；无数据库外键自动清理 | 定义软删或事务清理策略，验证孤儿数据 |
| F08 / P2 | 确认竞争窗口 | CommentService.deleteComment 先读未删除再 softDelete，Repository 返回不被检查，却总扣 comment/reply count；并发重复删除可扣两次 | CAS 成功时才扣计数，真实并发验证 |
| F09 / P2 | 确认 | 普通 AttachmentService.deleteAttachment 提交后删除失败只记录日志，区别于回收站的持久 object 清理队列；可残留磁盘对象 | 将普通删除也交可靠清理任务 |
| F10 / P2 | 确认能力缺口 | 话题点赞页面提示接口未开放；topic/comment 虽有 like_count 不代表存在完整点赞业务。getMentionableUsers 返回空；设置部分是原型 | 按真实能力验收，避免完成度虚高 |
| F11 / P2 | 确认契约偏差 | Result 无 AGENTS 要求的 details 字段 | 涉及 API 契约变化，先给方案再确认 |
| F12 / P2 | 确认范围限制 | Compose 只有基础设施；未发现应用镜像／自动发布／真实 E2E。H2 测试不足以证明 MySQL JSON／生成列／锁兼容 | 增真实 MySQL 集成与关键 E2E，独立发布演练 |
| R01 / P1 | 待验证 | Java 发布成功到 AFTER_COMMIT 异步创建摘要任务之间可崩溃；Spring 事件无持久 outbox；徽章虽可重算，摘要不一定自动补齐 | 故障注入后检查缺任务补偿，评估 outbox |
| R02 / P2 | 待验证 | save DTO 没 expectedVersion；行锁无法发现用户基于旧版本保存 | 两编辑器顺序覆盖测试，先确认 API 变更方案 |
| R03 / P2 | 已确认单节点边界 | NotificationSseHub 只有本机连接和 Spring event，横向扩容会漏另一节点即时推送；长连接创建后不持续重验角色／token | 多节点事件广播和撤权连接清理设计 |
| R04 / P2 | 待验证 | Python 文档锁是进程内；SQLite 与 Qdrant 无分布式事务，共享本地存储多 worker 风险 | 保持单 worker 基线，做跨进程 revision 竞争验证 |
| R05 / P2 | 待验证 | Dispatcher 顺序执行慢 I/O，RAG batch 先认领再执行、租约 300 秒；统一任务租约 2 小时无续租，可能等待长或跨节点重认领 | 慢网／大文档压测、租约与并发容量匹配 |
| R06 / P2 | 确认查询形态，性能待测 | 评论一次全量建树、会话／消息全量读后截取历史，全文 LIKE/JSON_SEARCH、深 OFFSET；某些用户列表角色查询需检视 N+1 | 按规模压测和 EXPLAIN 后再选择索引／分页 |
| R07 / P2 | 待验证 | 历史脏评论环路处理只保证 reachability，未剪断 replies 中的环，序列化仍可能递归；新接口不能自然制造环 | 构造 A↔B 历史脏数据回归 |
| R08 / P2 | 配置事实，部署影响待验 | Compose MySQL/Redis 发布端口未限定 loopback，Redis 未配置认证；AI 内部 token 依赖内网／TLS，静态站点 CSP 需独立配置 | 按实际防火墙／网络和反代核验，不直接认定已公网暴露 |
| R09 / P2 | 待验证 | JVM LocalDateTime/systemDefault、SQL DATETIME 与 trash VO 固定 UTC 转换并存，JDBC 指定上海不统一进程时区 | 固定时区回归签到、过期及回收时间 |
| R10 / P2 | 配置事实 | 独立 schema 缺后续迁移；badge seed 不自动运行；AI disabled 仍发 RAG sync | 更新首次初始化与禁用语义文档，验证空库能力 |

关键证据定位：

- F01—F03：`studyhub-app/src/main/java/com/studyhub/app/controller/AuthController.java:54`（`writeRefreshCookie`）；`studyhub-app/src/main/java/com/studyhub/app/service/impl/AuthServiceImpl.java:91`（`issueTokenPair`）；`studyhub-infra/src/main/resources/mapper/SysRefreshTokenMapper.xml:14`（`selectByTokenHash`）；`studyhub-infra/src/main/java/com/studyhub/infra/repository/RefreshTokenRepositoryImpl.java:29`（`revokeByJti`）；`studyhub-infra/src/main/java/com/studyhub/infra/security/JwtAuthenticationFilter.java:50`（`doFilterInternal`）。
- F04—F05：`studyhub-web/src/stores/social.ts:33`（`loadPublicUserProfile`）；`studyhub-app/src/main/java/com/studyhub/app/controller/UserGrowthController.java:1`；`studyhub-web/src/stores/auth.ts:71`（`updateProfile`）；`studyhub-web/src/views/profile/ProfileSettingsTab.vue:14`（`saveProfile`）。
- F06—F09：`studyhub-infra/src/main/resources/mapper/StudyDocumentMapper.xml:127`（`<update id="update">`）；`studyhub-app/src/main/java/com/studyhub/app/service/impl/TopicServiceImpl.java:194`（`deleteTopic`）；`studyhub-infra/src/main/resources/mapper/CircleTopicMapper.xml:75`（`deleteById`）；`studyhub-app/src/main/java/com/studyhub/app/service/impl/CommentServiceImpl.java:128`（`deleteComment`）；`studyhub-app/src/main/java/com/studyhub/app/service/impl/AttachmentServiceImpl.java:430`（`deleteAttachment`）。
- R01—R07：`studyhub-app/src/main/java/com/studyhub/app/service/AiSummaryTaskListener.java:1`；`studyhub-app/src/main/java/com/studyhub/app/service/NotificationSseHub.java:1`；`studyhub-ai/app/services/rag_store.py:128`（`_document_locks`）；`studyhub-app/src/main/java/com/studyhub/app/service/AsyncTaskDispatcher.java:1`；`studyhub-app/src/main/java/com/studyhub/app/service/impl/CommentServiceImpl.java:69`（`buildNestedComments`）。

另一个确认的体验问题：CreatorApplicationService.autoUpgradeIfEligible 给自己的升级通知同时传 recipient=userId 和 actor=userId，NotificationService.sendNotification 会抑制自己通知自己，因此该自动认证通知不会写入。应在明确系统事件语义后处理 actor，而不是取消全局防自通知规则。

## 13. 当前完成度与验收边界

| 功能 | 源码状态 | 尚不能据此宣称的结果 |
| --- | --- | --- |
| 文档／草稿／修订／回收／文档点赞收藏 | 前后端、SQL、测试均有实现 | 生产迁移无损、并发编辑冲突处理完备 |
| 附件分片／续传／预览／Range 下载 | 已实现并有大量服务／WebMvc 测试 | 多节点共享盘／故障中一致性、对象存储已实现 |
| 圈子／审批／发帖／评论 | 已实现主要链路 | 话题点赞、评论点赞、私有圈阅读权限、@提及已完成 |
| 通知／徽章／认证／签到／稍后读 | 有数据及业务实现 | 多节点 SSE、空库已初始化所有徽章、所有系统通知必达 |
| 用户资料／社交主页 | 局部实现，写关注有后端，公开资料和列表缺接口 | 个人资料已持久化、OAuth/2FA 已生效 |
| 管理治理 | 多业务 API + 管理 SPA 已实现 | fixtures 模式等同真实管理验证、每动作细粒度权限已覆盖 |
| AI／RAG／整理／摘要／热榜 | 独立服务已实现、Python 离线测试可通过 | 真实外部模型可用、成本正确、OCR、全文速读、多副本一致性 |
| 工程／发布 | Maven／Vite／pytest／GitHub Actions 已配置 | 本机前端构建通过、真实 MySQL 回归、生产发布自动化完成 |

不按代码行数或有页面即完成来给总百分比。项目已经超出空壳原型，具备完整的多个业务闭环，但认证时效／会话撤销、个人资料契约、并发边界与部署验证还不足以支持“所有功能完成且可直接上线”的结论。

## 14. 后续优化和扩展建议（本次未实施）

1. 优先修复会话时效、refresh 原子消费、改密跨会话撤销；补针对性测试。涉及安全策略先提交方案并确认。
2. 明确个人资料公开字段／隐私、资料更新、followers/following API 与原型设置；接口契约确认后再实现，未实现功能不要显示已保存或已启用安全保护。
3. 补计数条件更新、更新时间、话题派生数据清理、普通附件可靠删除；复用现有任务机制，避免无范围整体重构。
4. 在真实 MySQL 8 建集成回归（JSON_SEARCH、generated columns、Flyway、FOR UPDATE、CAS），补登录→发文→上传→审批→评论→回收→恢复的端到端测试；为前端配置可用 Node 后完成 typecheck/build。
5. 对数据库持久任务、AFTER_COMMIT 事件与多节点通知分别制定故障恢复策略；先验证容量及一致性，再评估是否需要 outbox、Redis Stream 或 MQ。
6. 规范版本锁定、密钥／网络／TLS、备份、日志与指标阈值；部署工件与发布流程经环境验证后再记录为已实现。
7. 建议更新 `/docs/database-schema.md`、API 文档、RBAC、AI 工作流、附件／修订／回收站和部署说明，使其与本报告确认的行为一致。下一轮按业务模块完成时同步更新相关文档；本次没有修改原文档。

## 15. 关键文件阅读顺序与进度

入口与构建 → Security/Auth → DocumentService+Mapper → AttachmentService+Storage → Circle/Topic/Comment → Notification/Growth/Creator → Governance/Admin/Portal → Async/RAG/Summary → Python main/config/rag/llm/workflows → 两前端 router/store/shared → migrations/test/CI。附录 B—E 提供类和方法的具体文件／行号，便于后续助手直接继续追踪。

| 验收项 | 状态／证据 |
| --- | --- |
| 全部主要目录和入口 | 完成，正文 2/4 与附录 A |
| 技术栈与依赖 | 完成，正文 3 与附录 F |
| 模块分层与调用 | 完成，正文 2/4/6/7 |
| 主要业务执行链 | 完成，正文 5—7 |
| 数据模型及 SQL | 完成，正文 8 与附录 C/D |
| API 和通信 | 完成，正文 9 与附录 B |
| 构建和部署路径 | 完成静态梳理，动态结果按正文 10 的边界报告 |
| 风险和技术债 | 完成，正文 11/12，明确事实和待验证 |
| 完整报告 | 本文件；未实施任何修复／重构 |


## 附录 A. 完整一方目录树与文件统计

第三方 node_modules、Maven target、前端 dist、IDE/助手配置目录及运行数据子树折叠；不包含 `.env` 内容。运行数据只列顶层用途，避免暴露用户文件名。以下列出其余项目文件与子目录（包含 CI 与环境示例文件名）。

- `.github/`
  - `workflows/`
    - `ci.yml`
- `admin-ui/`
  - `src/`
    - `api/`
      - `admin.ts`
      - `http.ts`
    - `components/`
      - `AdminPagination.vue`
    - `fixtures/`
      - `announcements.ts`
      - `audit.ts`
      - `circles.ts`
      - `documents.ts`
      - `hotNews.ts`
      - `index.ts`
      - `reports.ts`
      - `users.ts`
    - `router/`
      - `index.ts`
    - `stores/`
      - `admin.ts`
      - `announcements.ts`
      - `audit.ts`
      - `auth.ts`
      - `circles.ts`
      - `creatorApplications.ts`
      - `documents.ts`
      - `hotNews.ts`
      - `moderation.ts`
      - `ui.ts`
      - `users.ts`
    - `types/`
      - `index.ts`
    - `views/`
      - `AnnouncementsView.vue`
      - `AuditLogsView.vue`
      - `CirclesToolsView.vue`
      - `DashboardView.vue`
      - `DocumentsSafetyView.vue`
      - `DocumentTrashView.vue`
      - `HotNewsAgentView.vue`
      - `LoginView.vue`
      - `ModerationView.vue`
      - `NotFoundView.vue`
      - `UsersGovernanceView.vue`
    - `App.vue`
    - `env.d.ts`
    - `main.ts`
    - `style.css`
  - `.env.example`
  - `index.html`
  - `package-lock.json`
  - `package.json`
  - `postcss.config.js`
  - `tsconfig.app.json`
  - `tsconfig.json`
  - `tsconfig.node.json`
  - `vite.config.ts`
- `docs/`
  - `admin-console-spec.md`
  - `adr-001-tech-stack.md`
  - `ai-workflow-guide.md`
  - `AI_MODULE_DESIGN.md`
  - `api-circles.md`
  - `api-editor.md`
  - `api-library.md`
  - `api-portal-home.md`
  - `database-schema.md`
  - `feasibility.md`
  - `feature-document-trash.md`
  - `feature-honor-wall.md`
  - `feature-notifications.md`
  - `pagination-spec.md`
  - `PRE_LAUNCH_SECURITY_AUDIT.md`
  - `RBAC_PERMISSION_DESIGN.md`
  - `requirements.md`
  - `ubuntu-24.04.3-smartx-install-guide.md`
  - `wireframes.md`
- `shared/`
  - `api/`
    - `ai.test.ts`
    - `ai.ts`
    - `attachments.test.ts`
    - `attachments.ts`
    - `document-trash.ts`
    - `http.test.ts`
    - `http.ts`
  - `auth/`
    - `session.test.ts`
    - `session.ts`
  - `constants/`
    - `ai.ts`
    - `api.ts`
    - `badges.ts`
    - `roles.ts`
    - `studyhub.ts`
    - `tools.ts`
  - `types/`
    - `admin.ts`
    - `ai.ts`
    - `domain.ts`
    - `dto.ts`
    - `uploads.ts`
    - `web.ts`
  - `utils/`
    - `ai.test.ts`
    - `ai.ts`
    - `datetime.ts`
  - `package.json`
  - `theme.css`
  - `theme.ts`
- `studyhub-ai/`
  - `app/`
    - `services/`
      - `workflows/`
        - `__init__.py`
        - `chat_graph.py`
        - `organize_graph.py`
        - `rag_search_graph.py`
        - `speed_read_graph.py`
        - `summary_graph.py`
      - `doc_parser.py`
      - `hot_news_crawler.py`
      - `llm_client.py`
      - `rag_store.py`
      - `sse.py`
    - `__init__.py`
    - `category_rules.json`
    - `config.py`
    - `constants.py`
    - `main.py`
    - `observability.py`
    - `prompts.py`
  - `tests/`
    - `fixtures/`
      - `hot_news/`
        - `github_trending.html`
        - `hn_item.json`
        - `hn_topstories.json`
        - `v2ex.xml`
    - `test_ai_api.py`
    - `test_hot_news_crawler.py`
    - `test_langgraph_migration.py`
    - `test_observability.py`
    - `test_prompts_and_config.py`
    - `test_usage_and_summary.py`
  - `.env`
  - `.env.example`
  - `pyproject.toml`
  - `README.md`
  - `requirements.txt`
- `studyhub-app/`
  - `src/`
    - `main/`
      - `java/`
        - `com/`
          - `studyhub/`
            - `app/`
              - `config/`
                - `AsyncConfig.java`
                - `AsyncTaskMetrics.java`
                - `MdcTaskDecorator.java`
              - `controller/`
                - `AdminAiAgentController.java`
                - `AdminCreatorController.java`
                - `AdminDictController.java`
                - `AdminGovernanceController.java`
                - `AdminManagementController.java`
                - `AdminPortalController.java`
                - `AdminRbacController.java`
                - `AiController.java`
                - `AttachmentController.java`
                - `AuthController.java`
                - `CircleController.java`
                - `CommentController.java`
                - `CreatorApplicationController.java`
                - `DictController.java`
                - `DocumentController.java`
                - `DocumentTrashController.java`
                - `HealthController.java`
                - `NotificationController.java`
                - `PortalController.java`
                - `ReportController.java`
                - `TopicController.java`
                - `UserGrowthController.java`
              - `dto/`
                - `admin/`
                  - `AdminAnnouncementQuery.java`
                  - `AdminCircleQuery.java`
                  - `AdminCircleVO.java`
                  - `AdminDocumentQuery.java`
                  - `AdminDocumentVO.java`
                  - `AdminHotNewsQuery.java`
                  - `AdminJoinRequestVO.java`
                  - `AdminOfficialToolVO.java`
                  - `AdminPortalToolQuery.java`
                  - `AdminUserQuery.java`
                  - `AdminUserVO.java`
                  - `AgentPolicyVO.java`
                  - `AgentRunAcceptedVO.java`
                  - `AsyncTaskAcceptedVO.java`
                  - `AsyncTaskVO.java`
                  - `DashboardVO.java`
                  - `SaveAgentPolicyRequest.java`
                  - `SaveOfficialToolRequest.java`
                  - `UpdateAdminCircleRequest.java`
                  - `UpdateDocumentStatusRequest.java`
                  - `UpdateHotNewsSourceRequest.java`
                  - `UpdateOfficialToolRequest.java`
                  - `UpdateUserStatusRequest.java`
                - `ai/`
                  - `AiChatMessageVO.java`
                  - `AiChatSessionVO.java`
                  - `AiSummaryJobVO.java`
                  - `AiSummaryVO.java`
                  - `ChatRequest.java`
                  - `CreateAiSummaryRequest.java`
                  - `CreateSessionRequest.java`
                  - `FeedbackRequest.java`
                  - `HotNewsAgentLogVO.java`
                  - `OrganizeDocumentVO.java`
                  - `SpeedReadRequest.java`
                - `attachment/`
                  - `AttachmentAccessVO.java`
                  - `AttachmentVO.java`
                  - `ChunkUploadResponse.java`
                  - `InitUploadRequest.java`
                  - `InitUploadResponse.java`
                  - `UploadImagesResponse.java`
                  - `UploadStatusResponse.java`
                - `auth/`
                  - `AssignRoleRequest.java`
                  - `AuthUserVO.java`
                  - `ChangePasswordRequest.java`
                  - `LoginLogVO.java`
                  - `LoginRequest.java`
                  - `LogoutRequest.java`
                  - `PermissionVO.java`
                  - `RefreshTokenRequest.java`
                  - `RegisterRequest.java`
                  - `RoleVO.java`
                  - `TokenResponse.java`
                - `circle/`
                  - `CircleJoinRequestVO.java`
                  - `CircleQueryRequest.java`
                  - `CircleVO.java`
                  - `CreateCircleRequest.java`
                  - `CreateTopicRequest.java`
                  - `JoinRequestBody.java`
                  - `ModerateTopicRequest.java`
                  - `ReviewJoinRequest.java`
                  - `TopicQueryRequest.java`
                  - `TopicVO.java`
                  - `UpdateCirclePolicyRequest.java`
                - `comment/`
                  - `CommentVO.java`
                  - `CreateCommentRequest.java`
                - `dict/`
                  - `DictItemVO.java`
                  - `SaveDictItemRequest.java`
                - `doc/`
                  - `DocumentDetailVO.java`
                  - `DocumentListItemVO.java`
                  - `DocumentQueryRequest.java`
                  - `DocumentRevisionDetailVO.java`
                  - `DocumentRevisionSummaryVO.java`
                  - `ReactionStateVO.java`
                  - `RestoredDocumentVO.java`
                  - `SaveDocumentRequest.java`
                  - `TrashedDocumentVO.java`
                - `governance/`
                  - `AnnouncementVO.java`
                  - `AuditLogQueryRequest.java`
                  - `AuditLogVO.java`
                  - `ReportQueryRequest.java`
                  - `ReportVO.java`
                  - `ResolveReportRequest.java`
                  - `SaveAnnouncementRequest.java`
                  - `SubmitReportRequest.java`
                - `growth/`
                  - `ApplyCreatorRequest.java`
                  - `CheckinVO.java`
                  - `CreatorApplicationVO.java`
                  - `CreatorStatusVO.java`
                  - `GrantBadgeRequest.java`
                  - `HonorBadgeVO.java`
                  - `PinBadgesRequest.java`
                  - `PinnedBadgeVO.java`
                  - `ReadLaterRequest.java`
                  - `ReadLaterVO.java`
                  - `ReviewCreatorApplicationRequest.java`
                - `notification/`
                  - `NotificationQueryRequest.java`
                  - `NotificationVO.java`
                  - `UnreadCountVO.java`
                - `portal/`
                  - `CreateCustomToolRequest.java`
                  - `HotNewsItemVO.java`
                  - `HotNewsSourceVO.java`
                  - `ModerateHotNewsRequest.java`
                  - `PortalToolsResponse.java`
                  - `PortalToolVO.java`
              - `exception/`
                - `GlobalExceptionHandler.java`
              - `filter/`
                - `RequestIdFilter.java`
              - `logging/`
                - `RequestIdJsonProvider.java`
              - `service/`
                - `impl/`
                  - `AdminServiceImpl.java`
                  - `AiServiceImpl.java`
                  - `AiSummaryServiceImpl.java`
                  - `AsyncTaskServiceImpl.java`
                  - `AttachmentServiceImpl.java`
                  - `AuthServiceImpl.java`
                  - `CircleServiceImpl.java`
                  - `CommentServiceImpl.java`
                  - `CreatorApplicationServiceImpl.java`
                  - `DictServiceImpl.java`
                  - `DocumentServiceImpl.java`
                  - `GovernanceServiceImpl.java`
                  - `HotNewsAgentServiceImpl.java`
                  - `NotificationServiceImpl.java`
                  - `PortalServiceImpl.java`
                  - `TopicServiceImpl.java`
                  - `UserGrowthServiceImpl.java`
                - `AdminService.java`
                - `AiService.java`
                - `AiSummaryService.java`
                - `AiSummaryTaskListener.java`
                - `AsyncTaskDispatcher.java`
                - `AsyncTaskService.java`
                - `AttachmentDownloadTicketService.java`
                - `AttachmentService.java`
                - `AuditLogRecorder.java`
                - `AuthService.java`
                - `CircleService.java`
                - `CommentService.java`
                - `CreatorApplicationService.java`
                - `DictService.java`
                - `DocumentService.java`
                - `DocumentTrashCleanup.java`
                - `DocumentTrashService.java`
                - `GovernanceService.java`
                - `HonorBadgeActivityListener.java`
                - `HonorBadgeProgressService.java`
                - `HotNewsAgentService.java`
                - `HotNewsCollectionScheduler.java`
                - `NotificationService.java`
                - `NotificationSseHub.java`
                - `PortalService.java`
                - `RagIndexCoordinator.java`
                - `RagRetrievalService.java`
                - `RbacService.java`
                - `SpeakingPolicy.java`
                - `TopicService.java`
                - `UploadSessionCleanupService.java`
                - `UserGrowthService.java`
              - `util/`
                - `HttpServletRequestUtils.java`
                - `UrlPolicy.java`
              - `StudyHubApplication.java`
      - `resources/`
        - `db/`
          - `migration/`
            - `V10__document_revision_history.sql`
            - `V11__document_trash.sql`
            - `V1__init_placeholder.sql`
            - `V2__rag_document_sync.sql`
            - `V3__expand_ai_chat_scope.sql`
            - `V4__seed_document_categories.sql`
            - `V5__admin_governance.sql`
            - `V6__integrity_and_async_tasks.sql`
            - `V7__hot_news_external_sources.sql`
            - `V8__ai_usage_and_summaries.sql`
            - `V9__persistent_chunk_uploads.sql`
          - `seed/`
            - `honor_badges.sql`
        - `application.yml`
        - `logback-spring.xml`
    - `test/`
      - `java/`
        - `com/`
          - `studyhub/`
            - `app/`
              - `ai/`
                - `HttpAiGatewayClientTest.java`
              - `config/`
                - `AsyncConfigTest.java`
                - `AsyncTaskMetricsTest.java`
              - `controller/`
                - `AdminManagementWebMvcTest.java`
                - `AiControllerWebMvcTest.java`
                - `AttachmentControllerWebMvcTest.java`
                - `AuthAndRbacWebMvcTest.java`
                - `CircleAndTopicWebMvcTest.java`
                - `CommentAndNotificationWebMvcTest.java`
                - `DocumentControllerWebMvcTest.java`
                - `GovernanceWebMvcTest.java`
                - `PortalControllerWebMvcTest.java`
                - `UserGrowthWebMvcTest.java`
              - `filter/`
                - `RequestIdFilterTest.java`
              - `logging/`
                - `RequestIdJsonProviderTest.java`
              - `persistence/`
                - `AiSummaryPersistenceTest.java`
                - `HotNewsPersistenceTest.java`
              - `security/`
                - `AuthControllerCookieTest.java`
                - `RedisRateLimitServiceTest.java`
                - `RedisTokenBlacklistServiceTest.java`
                - `SecurityHardeningWebMvcTest.java`
              - `service/`
                - `AdminServiceTest.java`
                - `AiServiceTest.java`
                - `AiSummaryServiceTest.java`
                - `AsyncTaskDispatcherTest.java`
                - `AttachmentServiceTest.java`
                - `AuditLogRecorderTest.java`
                - `AuthServiceTest.java`
                - `CircleAndTopicServiceTest.java`
                - `CommentAndNotificationServiceTest.java`
                - `CreatorApplicationStatusTypeHandlerTest.java`
                - `DocumentServiceTest.java`
                - `DocumentTrashServiceTest.java`
                - `GovernanceServiceTest.java`
                - `HonorBadgeProgressServiceTest.java`
                - `HotNewsAgentServiceTest.java`
                - `HotNewsCollectionSchedulerTest.java`
                - `NotificationServiceEventTest.java`
                - `NotificationSseHubTest.java`
                - `PortalServiceTest.java`
                - `RagLifecycleTest.java`
                - `RbacServiceTest.java`
                - `TestAuthenticatedUser.java`
                - `UploadPersistenceIntegrationTest.java`
                - `UserGrowthServiceTest.java`
              - `FlywayMigrationTest.java`
              - `StudyHubApplicationTests.java`
      - `resources/`
        - `application.yml`
  - `pom.xml`
- `studyhub-common/`
  - `src/`
    - `main/`
      - `java/`
        - `com/`
          - `studyhub/`
            - `common/`
              - `api/`
                - `CursorPageResult.java`
                - `PageQuery.java`
                - `PageResult.java`
                - `Result.java`
              - `auth/`
                - `AuthenticatedUser.java`
                - `RolePolicy.java`
              - `constant/`
                - `AdminConstants.java`
                - `AiConstants.java`
                - `AttachmentConstants.java`
                - `AuthConstants.java`
                - `CircleConstants.java`
                - `CommentConstants.java`
                - `DictConstants.java`
                - `DocConstants.java`
                - `GovernanceConstants.java`
                - `GrowthConstants.java`
                - `NotificationConstants.java`
                - `PortalConstants.java`
                - `RequestIdConstants.java`
              - `exception/`
                - `BizException.java`
                - `ErrorCode.java`
              - `util/`
                - `FileMagicValidator.java`
  - `pom.xml`
- `studyhub-domain/`
  - `src/`
    - `main/`
      - `java/`
        - `com/`
          - `studyhub/`
            - `domain/`
              - `enums/`
                - `AiSummaryStatus.java`
                - `AiTargetType.java`
                - `AsyncTaskStatus.java`
                - `AsyncTaskType.java`
                - `AttachmentKind.java`
                - `BadgeTier.java`
                - `CircleJoinPolicy.java`
                - `CircleJoinStatus.java`
                - `CircleMemberRole.java`
                - `CircleStatus.java`
                - `CommentTargetType.java`
                - `CreatorApplicationStatus.java`
                - `DocStatus.java`
                - `DocumentSummarySource.java`
                - `LoginStatus.java`
                - `LoginType.java`
                - `NotificationCategory.java`
                - `ReactionType.java`
                - `ReadLaterKind.java`
                - `ReportStatus.java`
                - `ReportTargetType.java`
                - `ToolCategory.java`
                - `TopicKind.java`
                - `UploadStatus.java`
                - `UserRole.java`
                - `UserStatus.java`
              - `event/`
                - `DocumentPublishedEvent.java`
                - `DomainEventPublisher.java`
                - `HonorActivityChangedEvent.java`
                - `NotificationCreatedEvent.java`
                - `NotificationStateChangedEvent.java`
              - `model/`
                - `AiChatMessage.java`
                - `AiChatSession.java`
                - `AiSummary.java`
                - `AsyncTask.java`
                - `CircleJoinRequest.java`
                - `CircleTopic.java`
                - `ContentComment.java`
                - `ContentReport.java`
                - `CreatorApplication.java`
                - `DocAttachment.java`
                - `DocumentRevision.java`
                - `HonorBadgeDef.java`
                - `HotNewsAgentLog.java`
                - `HotNewsAgentPolicy.java`
                - `HotNewsItem.java`
                - `HotNewsSource.java`
                - `PortalAiTool.java`
                - `StudyCircle.java`
                - `StudyDocument.java`
                - `SysAnnouncement.java`
                - `SysAuditLog.java`
                - `SysDictData.java`
                - `SysLoginLog.java`
                - `SysPermission.java`
                - `SysRefreshToken.java`
                - `SysRole.java`
                - `SysUser.java`
                - `UploadChunk.java`
                - `UploadSession.java`
                - `UserHonorBadge.java`
                - `UserNotification.java`
                - `UserReadLater.java`
              - `port/`
                - `AdminQueryRepository.java`
                - `AiChatRepository.java`
                - `AiGatewayClient.java`
                - `AiSummaryRepository.java`
                - `AnnouncementRepository.java`
                - `AsyncTaskRepository.java`
                - `AttachmentRepository.java`
                - `AuditLogRepository.java`
                - `CircleRepository.java`
                - `CommentRepository.java`
                - `CreatorApplicationRepository.java`
                - `DictRepository.java`
                - `DocumentRepository.java`
                - `DocumentRevisionRepository.java`
                - `DocumentTrashRepository.java`
                - `LoginLogRepository.java`
                - `NotificationRepository.java`
                - `PortalRepository.java`
                - `RagIndexRepository.java`
                - `RefreshTokenRepository.java`
                - `ReportRepository.java`
                - `RoleRepository.java`
                - `StorageService.java`
                - `TokenBlacklistService.java`
                - `TopicRepository.java`
                - `UploadRepository.java`
                - `UserGrowthRepository.java`
                - `UserRepository.java`
  - `pom.xml`
- `studyhub-infra/`
  - `src/`
    - `main/`
      - `java/`
        - `com/`
          - `studyhub/`
            - `infra/`
              - `ai/`
                - `AiServiceProperties.java`
                - `HttpAiGatewayClient.java`
                - `SseParser.java`
              - `event/`
                - `SpringDomainEventPublisher.java`
              - `mapper/`
                - `AdminMapper.java`
                - `AiChatMapper.java`
                - `AiSummaryMapper.java`
                - `AsyncTaskMapper.java`
                - `CircleTopicMapper.java`
                - `ContentCommentMapper.java`
                - `ContentReportMapper.java`
                - `CreatorApplicationMapper.java`
                - `CreatorApplicationStatusTypeHandler.java`
                - `DocAttachmentMapper.java`
                - `DocReactionMapper.java`
                - `DocumentRevisionMapper.java`
                - `DocumentTrashMapper.java`
                - `PortalMapper.java`
                - `RagIndexMapper.java`
                - `StudyCircleMapper.java`
                - `StudyDocumentMapper.java`
                - `SysAnnouncementMapper.java`
                - `SysAuditLogMapper.java`
                - `SysDictMapper.java`
                - `SysLoginLogMapper.java`
                - `SysRefreshTokenMapper.java`
                - `SysRoleMapper.java`
                - `SysUserMapper.java`
                - `UploadMapper.java`
                - `UserGrowthMapper.java`
                - `UserNotificationMapper.java`
              - `repository/`
                - `AdminQueryRepositoryImpl.java`
                - `AiChatRepositoryImpl.java`
                - `AiSummaryRepositoryImpl.java`
                - `AnnouncementRepositoryImpl.java`
                - `AsyncTaskRepositoryImpl.java`
                - `AttachmentRepositoryImpl.java`
                - `AuditLogRepositoryImpl.java`
                - `CircleRepositoryImpl.java`
                - `CommentRepositoryImpl.java`
                - `CreatorApplicationRepositoryImpl.java`
                - `DictRepositoryImpl.java`
                - `DocumentRepositoryImpl.java`
                - `DocumentRevisionRepositoryImpl.java`
                - `DocumentTrashRepositoryImpl.java`
                - `LoginLogRepositoryImpl.java`
                - `NotificationRepositoryImpl.java`
                - `PortalRepositoryImpl.java`
                - `RagIndexRepositoryImpl.java`
                - `RefreshTokenRepositoryImpl.java`
                - `ReportRepositoryImpl.java`
                - `RoleRepositoryImpl.java`
                - `TopicRepositoryImpl.java`
                - `UploadRepositoryImpl.java`
                - `UserGrowthRepositoryImpl.java`
                - `UserRepositoryImpl.java`
              - `security/`
                - `AiRateLimitInterceptor.java`
                - `AuthCookieProperties.java`
                - `AuthRateLimitFilter.java`
                - `AuthUserPrincipal.java`
                - `ClientAddress.java`
                - `JwtAuthenticationFilter.java`
                - `JwtProperties.java`
                - `JwtTokenProvider.java`
                - `RateLimitProperties.java`
                - `RateLimitService.java`
                - `RedisRateLimitService.java`
                - `RedisSecurityProperties.java`
                - `RedisTokenBlacklistService.java`
                - `RestAccessDeniedHandler.java`
                - `RestAuthenticationEntryPoint.java`
                - `SecurityConfig.java`
                - `SecurityResponseUtils.java`
                - `SwaggerProperties.java`
      - `resources/`
        - `mapper/`
          - `AdminMapper.xml`
          - `AiChatMapper.xml`
          - `AiSummaryMapper.xml`
          - `AsyncTaskMapper.xml`
          - `CircleTopicMapper.xml`
          - `ContentCommentMapper.xml`
          - `ContentReportMapper.xml`
          - `CreatorApplicationMapper.xml`
          - `DocAttachmentMapper.xml`
          - `DocReactionMapper.xml`
          - `DocumentRevisionMapper.xml`
          - `DocumentTrashMapper.xml`
          - `PortalMapper.xml`
          - `RagIndexMapper.xml`
          - `StudyCircleMapper.xml`
          - `StudyDocumentMapper.xml`
          - `SysAnnouncementMapper.xml`
          - `SysAuditLogMapper.xml`
          - `SysDictMapper.xml`
          - `SysLoginLogMapper.xml`
          - `SysRefreshTokenMapper.xml`
          - `SysRoleMapper.xml`
          - `SysUserMapper.xml`
          - `UploadMapper.xml`
          - `UserGrowthMapper.xml`
          - `UserNotificationMapper.xml`
  - `pom.xml`
- `studyhub-web/`
  - `public/`
    - `badges/`
      - `badge-ai.jpg`
      - `badge-ai.svg`
      - `badge-archive.jpg`
      - `badge-circle.jpg`
      - `badge-doc.jpg`
      - `badge-impact.jpg`
    - `circles/`
      - `avatar-bear.jpg`
      - `avatar-cat.jpg`
      - `avatar-fox.jpg`
      - `avatar-owl.jpg`
    - `hero/`
      - `hero-day.jpg`
      - `hero-night.jpg`
  - `src/`
    - `api/`
      - `attachments.ts`
      - `document-revisions.ts`
      - `http.ts`
    - `components/`
      - `ai/`
        - `AiRagDrawer.vue`
      - `common/`
        - `CommentSection.vue`
        - `HonorBadgeIcon.vue`
        - `PaginationBar.vue`
        - `PdfAttachmentPreview.vue`
        - `PinnedBadges.vue`
        - `SelectMenu.vue`
        - `ToastContainer.vue`
      - `documents/`
        - `DocumentRevisionDialog.vue`
      - `layout/`
        - `AnnouncementBar.vue`
        - `AppFooter.vue`
        - `AppHeader.vue`
        - `MobileTabBar.vue`
      - `modals/`
        - `AuthModal.vue`
        - `CreateCircleModal.vue`
        - `CreatorApplyModal.vue`
        - `PublishTopicModal.vue`
        - `ReportModal.vue`
    - `composables/`
      - `usePrivateImagePreview.ts`
      - `useSessionBootstrap.ts`
    - `router/`
      - `index.ts`
    - `stores/`
      - `ai.ts`
      - `app.ts`
      - `auth.ts`
      - `circles.ts`
      - `creator.ts`
      - `documents.ts`
      - `growth.ts`
      - `mutation.ts`
      - `notifications.ts`
      - `portal.ts`
      - `social.ts`
      - `studyhub.ts`
      - `theme.ts`
      - `toast.ts`
      - `topics.ts`
    - `types/`
      - `index.ts`
    - `utils/`
      - `clipboard.ts`
      - `format.ts`
      - `markdown-line-diff.ts`
      - `markdown.ts`
    - `views/`
      - `profile/`
        - `ProfileCirclesTab.vue`
        - `ProfileDocsTab.vue`
        - `ProfileHonorTab.vue`
        - `ProfileRbacTab.vue`
        - `ProfileSettingsTab.vue`
        - `ProfileTrashTab.vue`
      - `AssistantView.vue`
      - `CircleDetailView.vue`
      - `CirclesView.vue`
      - `DocumentDetailView.vue`
      - `EditorView.vue`
      - `HomeView.vue`
      - `NotFoundView.vue`
      - `NotificationsView.vue`
      - `PortalHomeView.vue`
      - `ProfileView.vue`
      - `PublicProfileView.vue`
      - `SearchView.vue`
      - `TopicDetailView.vue`
    - `App.vue`
    - `env.d.ts`
    - `main.ts`
    - `style.css`
  - `.env.example`
  - `index.html`
  - `package-lock.json`
  - `package.json`
  - `postcss.config.js`
  - `tsconfig.app.json`
  - `tsconfig.json`
  - `tsconfig.node.json`
  - `vite.config.ts`
- `.gitignore`
- `AGENTS.md`
- `AI_MODULE_REVIEW.md`
- `BACKEND_ARCH_REVIEW.md`
- `CODE_REVIEW_REPORT.md`
- `docker-compose.yml`
- `FRONTEND_ARCH_REVIEW.md`
- `package-lock.json`
- `package.json`
- `pom.xml`
- `README.md`
- `studyhub_schema.sql`


一方文本／构建配置统计（排除 lockfile 和数据）：

| 路径 | 文件数 |
| --- | --- |
| .github | 1 |
| admin-ui | 44 |
| docker-compose.yml | 1 |
| package.json | 1 |
| pom.xml | 1 |
| shared | 27 |
| studyhub-ai | 27 |
| studyhub-app | 247 |
| studyhub-common | 23 |
| studyhub-domain | 92 |
| studyhub-infra | 101 |
| studyhub-web | 72 |
| studyhub_schema.sql | 1 |


## 附录 B. 全部 Java API 映射及源码签名

根据当前 Controller 注解提取；权限列只反映注解，未声明不代表匿名，仍应用 SecurityConfig 与 Service 规则。签名保留注解参数及 DTO/返回类型；DTO 细节见附录 D。


### AdminAiAgentController

`studyhub-app/src/main/java/com/studyhub/app/controller/AdminAiAgentController.java:1`

| 方法 | 完整路径 | 方法签名／参数 | 权限注解 |
| --- | --- | --- | --- |
| GET | `/api/v1/admin/ai/agent-logs` | `Result<PageResult<HotNewsAgentLogVO>> listAgentLogs(PageQuery pageQuery)` | `RolePolicy.HAS_ADMIN` |
| POST | `/api/v1/admin/ai/documents/{docId}/reindex` | `ResponseEntity<Result<AsyncTaskAcceptedVO>> reindexDocument( @AuthenticationPrincipal AuthenticatedUser admin, @PathVariable String docId, @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey, HttpServletRequest httpRequest)` | `RolePolicy.HAS_ADMIN` |
| POST | `/api/v1/admin/ai/rag/rebuild` | `ResponseEntity<Result<AsyncTaskAcceptedVO>> rebuildAllRagIndexes( @AuthenticationPrincipal AuthenticatedUser admin, @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey, HttpServletRequest httpRequest)` | `RolePolicy.HAS_ADMIN` |
| GET | `/api/v1/admin/ai/tasks/{jobId}` | `Result<AsyncTaskVO> getTask(@PathVariable String jobId)` | `RolePolicy.HAS_ADMIN` |
| GET | `/api/v1/admin/ai/agent-policy` | `Result<AgentPolicyVO> getAgentPolicy()` | `RolePolicy.HAS_ADMIN` |
| PUT | `/api/v1/admin/ai/agent-policy` | `Result<AgentPolicyVO> updateAgentPolicy(@AuthenticationPrincipal AuthenticatedUser admin, @Valid @RequestBody SaveAgentPolicyRequest request, HttpServletRequest httpRequest)` | `RolePolicy.HAS_ADMIN` |
| POST | `/api/v1/admin/ai/agent-runs` | `ResponseEntity<Result<AsyncTaskAcceptedVO>> startAgentRun( @AuthenticationPrincipal AuthenticatedUser admin, @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey, HttpServletRequest httpRequest)` | `RolePolicy.HAS_ADMIN` |

### AdminCreatorController

`studyhub-app/src/main/java/com/studyhub/app/controller/AdminCreatorController.java:1`

| 方法 | 完整路径 | 方法签名／参数 | 权限注解 |
| --- | --- | --- | --- |
| GET | `/api/v1/admin/creator-applications` | `Result<List<CreatorApplicationVO>> listApplications(@RequestParam(required = false, defaultValue = "ALL") String status)` | `RolePolicy.HAS_ADMIN` |
| POST | `/api/v1/admin/creator-applications/{applicationId}/review` | `Result<CreatorApplicationVO> reviewApplication(@AuthenticationPrincipal AuthenticatedUser admin, @PathVariable Long applicationId, @Valid @RequestBody ReviewCreatorApplicationRequest request, HttpServletRequest httpRequest)` | `RolePolicy.HAS_ADMIN` |

### AdminDictController

`studyhub-app/src/main/java/com/studyhub/app/controller/AdminDictController.java:1`

| 方法 | 完整路径 | 方法签名／参数 | 权限注解 |
| --- | --- | --- | --- |
| GET | `/api/v1/admin/dicts/{dictType}` | `Result<List<DictItemVO>> listAll(@PathVariable String dictType)` | `RolePolicy.HAS_ADMIN` |
| POST | `/api/v1/admin/dicts/{dictType}` | `Result<DictItemVO> createItem(@AuthenticationPrincipal AuthenticatedUser admin, @PathVariable String dictType, @Valid @RequestBody SaveDictItemRequest request, HttpServletRequest httpRequest)` | `RolePolicy.HAS_ADMIN` |
| PUT | `/api/v1/admin/dicts/items/{id}` | `Result<DictItemVO> updateItem(@AuthenticationPrincipal AuthenticatedUser admin, @PathVariable Long id, @Valid @RequestBody SaveDictItemRequest request, HttpServletRequest httpRequest)` | `RolePolicy.HAS_ADMIN` |

### AdminGovernanceController

`studyhub-app/src/main/java/com/studyhub/app/controller/AdminGovernanceController.java:1`

| 方法 | 完整路径 | 方法签名／参数 | 权限注解 |
| --- | --- | --- | --- |
| GET | `/api/v1/admin/reports` | `Result<PageResult<ReportVO>> listReports(ReportQueryRequest query)` | `RolePolicy.HAS_ADMIN` |
| POST | `/api/v1/admin/reports/{reportId}/resolve` | `Result<ReportVO> resolveReport(@AuthenticationPrincipal AuthenticatedUser admin, @PathVariable String reportId, @Valid @RequestBody ResolveReportRequest request, HttpServletRequest httpRequest)` | `RolePolicy.HAS_ADMIN` |
| GET | `/api/v1/admin/announcements` | `Result<PageResult<AnnouncementVO>> listAllAnnouncements(AdminAnnouncementQuery query)` | `RolePolicy.HAS_ADMIN` |
| POST | `/api/v1/admin/announcements` | `Result<AnnouncementVO> createAnnouncement(@AuthenticationPrincipal AuthenticatedUser admin, @Valid @RequestBody SaveAnnouncementRequest request, HttpServletRequest httpRequest)` | `RolePolicy.HAS_ADMIN` |
| PUT | `/api/v1/admin/announcements/{id}` | `Result<AnnouncementVO> updateAnnouncement(@AuthenticationPrincipal AuthenticatedUser admin, @PathVariable Long id, @Valid @RequestBody SaveAnnouncementRequest request, HttpServletRequest httpRequest)` | `RolePolicy.HAS_ADMIN` |
| GET | `/api/v1/admin/audit-logs` | `Result<PageResult<AuditLogVO>> listAuditLogs(AuditLogQueryRequest query)` | `RolePolicy.HAS_ADMIN` |

### AdminManagementController

`studyhub-app/src/main/java/com/studyhub/app/controller/AdminManagementController.java:1`

| 方法 | 完整路径 | 方法签名／参数 | 权限注解 |
| --- | --- | --- | --- |
| GET | `/api/v1/admin/dashboard` | `Result<DashboardVO> dashboard()` | `RolePolicy.HAS_ADMIN` |
| GET | `/api/v1/admin/users` | `Result<PageResult<AdminUserVO>> listUsers(AdminUserQuery query)` | `RolePolicy.HAS_ADMIN` |
| PATCH | `/api/v1/admin/users/{id}/status` | `Result<AdminUserVO> updateUserStatus(@AuthenticationPrincipal AuthenticatedUser admin, @PathVariable Long id, @Valid @RequestBody UpdateUserStatusRequest request, HttpServletRequest httpRequest)` | `RolePolicy.HAS_ADMIN` |
| GET | `/api/v1/admin/documents` | `Result<PageResult<AdminDocumentVO>> listDocuments(AdminDocumentQuery query)` | `RolePolicy.HAS_ADMIN` |
| PATCH | `/api/v1/admin/documents/{id}/status` | `Result<AdminDocumentVO> updateDocumentStatus(@AuthenticationPrincipal AuthenticatedUser admin, @PathVariable String id, @Valid @RequestBody UpdateDocumentStatusRequest request, HttpServletRequest httpRequest)` | `RolePolicy.HAS_ADMIN` |
| GET | `/api/v1/admin/circles` | `Result<PageResult<AdminCircleVO>> listCircles(AdminCircleQuery query)` | `RolePolicy.HAS_ADMIN` |
| POST | `/api/v1/admin/circles` | `Result<AdminCircleVO> createCircle(@AuthenticationPrincipal AuthenticatedUser admin, @Valid @RequestBody CreateCircleRequest request, HttpServletRequest httpRequest)` | `RolePolicy.HAS_ADMIN` |
| PATCH | `/api/v1/admin/circles/{id}` | `Result<AdminCircleVO> updateCircle(@AuthenticationPrincipal AuthenticatedUser admin, @PathVariable String id, @Valid @RequestBody UpdateAdminCircleRequest request, HttpServletRequest httpRequest)` | `RolePolicy.HAS_ADMIN` |
| POST | `/api/v1/admin/circles/{circleId}/join-requests/{requestId}/review` | `Result<CircleJoinRequestVO> reviewJoinRequest(@AuthenticationPrincipal AuthenticatedUser admin, @PathVariable String circleId, @PathVariable String requestId, @Valid @RequestBody ReviewJoinRequest request, HttpServletRequest httpRequest)` | `RolePolicy.HAS_ADMIN` |

### AdminPortalController

`studyhub-app/src/main/java/com/studyhub/app/controller/AdminPortalController.java:1`

| 方法 | 完整路径 | 方法签名／参数 | 权限注解 |
| --- | --- | --- | --- |
| GET | `/api/v1/admin/portal/tools` | `Result<PageResult<AdminOfficialToolVO>> listTools(AdminPortalToolQuery query)` | `RolePolicy.HAS_ADMIN` |
| POST | `/api/v1/admin/portal/tools` | `Result<AdminOfficialToolVO> createTool(@AuthenticationPrincipal AuthenticatedUser admin, @Valid @RequestBody SaveOfficialToolRequest request, HttpServletRequest httpRequest)` | `RolePolicy.HAS_ADMIN` |
| PATCH | `/api/v1/admin/portal/tools/{id}` | `Result<AdminOfficialToolVO> updateTool(@AuthenticationPrincipal AuthenticatedUser admin, @PathVariable String id, @Valid @RequestBody UpdateOfficialToolRequest request, HttpServletRequest httpRequest)` | `RolePolicy.HAS_ADMIN` |
| GET | `/api/v1/admin/portal/hot-news` | `Result<PageResult<HotNewsItemVO>> listHotNews(AdminHotNewsQuery query)` | `RolePolicy.HAS_ADMIN` |
| GET | `/api/v1/admin/portal/hot-news/sources` | `Result<List<HotNewsSourceVO>> listSources()` | `RolePolicy.HAS_ADMIN` |
| PATCH | `/api/v1/admin/portal/hot-news/sources/{key}` | `Result<HotNewsSourceVO> updateSource(@AuthenticationPrincipal AuthenticatedUser admin, @PathVariable String key, @Valid @RequestBody UpdateHotNewsSourceRequest request, HttpServletRequest httpRequest)` | `RolePolicy.HAS_ADMIN` |
| PATCH | `/api/v1/admin/portal/hot-news/{newsId}/moderation` | `Result<HotNewsItemVO> moderateHotNews(@AuthenticationPrincipal AuthenticatedUser admin, @PathVariable String newsId, @Valid @RequestBody ModerateHotNewsRequest request, HttpServletRequest httpRequest)` | `RolePolicy.HAS_ADMIN` |

### AdminRbacController

`studyhub-app/src/main/java/com/studyhub/app/controller/AdminRbacController.java:1`

| 方法 | 完整路径 | 方法签名／参数 | 权限注解 |
| --- | --- | --- | --- |
| GET | `/api/v1/admin/rbac/roles` | `Result<List<RoleVO>> listRoles()` | `RolePolicy.HAS_ADMIN` |
| GET | `/api/v1/admin/rbac/permissions` | `Result<List<PermissionVO>> listPermissions()` | `RolePolicy.HAS_ADMIN` |
| PUT | `/api/v1/admin/rbac/users/{userId}/roles` | `Result<List<String>> assignUserRoles(@AuthenticationPrincipal AuthenticatedUser admin, @PathVariable Long userId, @Valid @RequestBody AssignRoleRequest request, HttpServletRequest httpRequest)` | `RolePolicy.HAS_ADMIN` |

### AiController

`studyhub-app/src/main/java/com/studyhub/app/controller/AiController.java:1`

| 方法 | 完整路径 | 方法签名／参数 | 权限注解 |
| --- | --- | --- | --- |
| GET | `/api/v1/ai/sessions` | `Result<List<AiChatSessionVO>> listSessions(@AuthenticationPrincipal AuthenticatedUser principal)` | `全局链 + Service` |
| POST | `/api/v1/ai/sessions` | `Result<AiChatSessionVO> createSession(@AuthenticationPrincipal AuthenticatedUser principal, @Valid @RequestBody(required = false) CreateSessionRequest request)` | `全局链 + Service` |
| GET | `/api/v1/ai/sessions/{sessionId}/messages` | `Result<List<AiChatMessageVO>> listMessages(@AuthenticationPrincipal AuthenticatedUser principal, @PathVariable String sessionId)` | `全局链 + Service` |
| DELETE | `/api/v1/ai/sessions/{sessionId}` | `Result<Void> deleteSession(@AuthenticationPrincipal AuthenticatedUser principal, @PathVariable String sessionId)` | `全局链 + Service` |
| POST | `/api/v1/ai/sessions/{sessionId}/chat` | `SseEmitter chat(@AuthenticationPrincipal AuthenticatedUser principal, @PathVariable String sessionId, @Valid @RequestBody ChatRequest request)` | `全局链 + Service` |
| PATCH | `/api/v1/ai/messages/{messageId}/feedback` | `Result<Void> feedback(@AuthenticationPrincipal AuthenticatedUser principal, @PathVariable String messageId, @Valid @RequestBody FeedbackRequest request)` | `全局链 + Service` |
| POST | `/api/v1/ai/speed-read` | `SseEmitter speedRead(@Valid @RequestBody SpeedReadRequest request)` | `全局链 + Service` |
| POST | `/api/v1/ai/organize-document` | `Result<OrganizeDocumentVO> organizeDocument(@RequestPart("file") MultipartFile file)` | `RolePolicy.HAS_AUTHOR_OR_ADMIN` |
| POST | `/api/v1/ai/summaries` | `ResponseEntity<Result<AsyncTaskAcceptedVO>> createSummary( @AuthenticationPrincipal AuthenticatedUser principal, @Valid @RequestBody CreateAiSummaryRequest request, @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey)` | `全局链 + Service` |
| GET | `/api/v1/ai/summaries/{jobId}` | `Result<AiSummaryJobVO> getSummary(@AuthenticationPrincipal AuthenticatedUser principal, @PathVariable String jobId)` | `全局链 + Service` |
| GET | `/api/v1/ai/circles/{circleId}/summary` | `Result<AiSummaryVO> getLatestCircleSummary(@AuthenticationPrincipal AuthenticatedUser principal, @PathVariable String circleId)` | `全局链 + Service` |

### AttachmentController

`studyhub-app/src/main/java/com/studyhub/app/controller/AttachmentController.java:1`

| 方法 | 完整路径 | 方法签名／参数 | 权限注解 |
| --- | --- | --- | --- |
| POST | `/api/v1/uploads/images` | `Result<UploadImagesResponse> uploadImages(@AuthenticationPrincipal AuthenticatedUser principal, @RequestPart("files") MultipartFile[] files, @RequestParam String docId)` | `RolePolicy.HAS_AUTHOR_OR_ADMIN` |
| POST | `/api/v1/uploads/init` | `Result<InitUploadResponse> initUpload(@AuthenticationPrincipal AuthenticatedUser principal, @Valid @RequestBody InitUploadRequest request, @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey)` | `RolePolicy.HAS_AUTHOR_OR_ADMIN` |
| PUT | `/api/v1/uploads/{uploadId}/chunks/{chunkIndex}` | `Result<ChunkUploadResponse> uploadChunk(@AuthenticationPrincipal AuthenticatedUser principal, @PathVariable String uploadId, @PathVariable int chunkIndex, @RequestPart(value = "chunk", required = false) MultipartFile chunkFile, @RequestHeader(value = "X-Chunk-SHA256", required = false) String chunkSha256, HttpServletRequest request) throws IOException` | `RolePolicy.HAS_AUTHOR_OR_ADMIN` |
| GET | `/api/v1/uploads/{uploadId}/status` | `Result<UploadStatusResponse> uploadStatus(@AuthenticationPrincipal AuthenticatedUser principal, @PathVariable String uploadId)` | `RolePolicy.HAS_AUTHOR_OR_ADMIN` |
| POST | `/api/v1/uploads/{uploadId}/complete` | `Result<AttachmentVO> completeUpload(@AuthenticationPrincipal AuthenticatedUser principal, @PathVariable String uploadId)` | `RolePolicy.HAS_AUTHOR_OR_ADMIN` |
| DELETE | `/api/v1/uploads/{uploadId}` | `Result<Void> cancelUpload(@AuthenticationPrincipal AuthenticatedUser principal, @PathVariable String uploadId)` | `RolePolicy.HAS_AUTHOR_OR_ADMIN` |
| GET | `/api/v1/attachments/{attId}/preview` | `ResponseEntity<InputStreamResource> preview(@PathVariable String attId, @AuthenticationPrincipal AuthenticatedUser principal)` | `全局链 + Service` |
| POST | `/api/v1/attachments/{attId}/download-ticket` | `ResponseEntity<Result<Void>> issueDownloadTicket(@PathVariable String attId, @AuthenticationPrincipal AuthenticatedUser principal)` | `全局链 + Service` |
| GET | `/api/v1/attachments/{attId}/download` | `ResponseEntity<InputStreamResource> download( @PathVariable String attId, @AuthenticationPrincipal AuthenticatedUser principal, @CookieValue(value = AttachmentDownloadTicketService.COOKIE_NAME, required = false) String ticket, @RequestHeader(value = HttpHeaders.RANGE, required = false) String rangeHeader, @RequestHeader(value = HttpHeaders.IF_RANGE, required = false) String ifRange)` | `全局链 + Service` |
| DELETE | `/api/v1/attachments/{attId}` | `Result<Void> deleteAttachment(@PathVariable String attId, @AuthenticationPrincipal AuthenticatedUser principal)` | `RolePolicy.HAS_AUTHOR_OR_ADMIN` |

### AuthController

`studyhub-app/src/main/java/com/studyhub/app/controller/AuthController.java:1`

| 方法 | 完整路径 | 方法签名／参数 | 权限注解 |
| --- | --- | --- | --- |
| POST | `/api/v1/auth/login` | `Result<TokenResponse> login(@Valid @RequestBody LoginRequest request, HttpServletRequest httpRequest, HttpServletResponse response)` | `全局链 + Service` |
| POST | `/api/v1/auth/register` | `Result<TokenResponse> register(@Valid @RequestBody RegisterRequest request, HttpServletRequest httpRequest, HttpServletResponse response)` | `全局链 + Service` |
| POST | `/api/v1/auth/refresh` | `Result<TokenResponse> refresh(@Valid @RequestBody(required = false) RefreshTokenRequest request, HttpServletRequest httpRequest, HttpServletResponse response)` | `全局链 + Service` |
| POST | `/api/v1/auth/logout` | `Result<Void> logout(@AuthenticationPrincipal AuthenticatedUser principal, @RequestBody(required = false) LogoutRequest request, HttpServletRequest httpRequest, HttpServletResponse response)` | `全局链 + Service` |
| GET | `/api/v1/auth/me` | `Result<AuthUserVO> me(@AuthenticationPrincipal AuthenticatedUser principal)` | `全局链 + Service` |
| PUT | `/api/v1/auth/password` | `Result<Void> changePassword(@AuthenticationPrincipal AuthenticatedUser principal, @Valid @RequestBody ChangePasswordRequest request)` | `全局链 + Service` |
| GET | `/api/v1/auth/login-logs` | `Result<PageResult<LoginLogVO>> loginLogs(@AuthenticationPrincipal AuthenticatedUser principal, PageQuery pageQuery)` | `全局链 + Service` |

### CircleController

`studyhub-app/src/main/java/com/studyhub/app/controller/CircleController.java:1`

| 方法 | 完整路径 | 方法签名／参数 | 权限注解 |
| --- | --- | --- | --- |
| GET | `/api/v1/circles` | `Result<PageResult<CircleVO>> list(@ParameterObject CircleQueryRequest query, @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser principal)` | `全局链 + Service` |
| POST | `/api/v1/circles` | `Result<CircleVO> create(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser principal, @Valid @RequestBody CreateCircleRequest request)` | `全局链 + Service` |
| GET | `/api/v1/circles/{circleId}` | `Result<CircleVO> detail(@PathVariable String circleId, @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser principal)` | `全局链 + Service` |
| POST | `/api/v1/circles/{circleId}/join` | `Result<Void> join(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser principal, @PathVariable String circleId)` | `全局链 + Service` |
| DELETE | `/api/v1/circles/{circleId}/leave` | `Result<Void> leave(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser principal, @PathVariable String circleId)` | `全局链 + Service` |
| POST | `/api/v1/circles/{circleId}/join-requests` | `Result<CircleJoinRequestVO> submitJoinRequest(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser principal, @PathVariable String circleId, @Valid @RequestBody(required = false) JoinRequestBody body)` | `全局链 + Service` |
| DELETE | `/api/v1/circles/{circleId}/join-requests/me` | `Result<Void> cancelJoinRequest(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser principal, @PathVariable String circleId)` | `全局链 + Service` |
| GET | `/api/v1/circles/{circleId}/join-requests` | `Result<List<CircleJoinRequestVO>> listJoinRequests(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser principal, @PathVariable String circleId, @Parameter(description = "PENDING、APPROVED、REJECTED，或用 ALL 查询全部状态", schema = @Schema(defaultValue = "PENDING")) @RequestParam(required = false, defaultValue = "PENDING") String status)` | `全局链 + Service` |
| POST | `/api/v1/circles/{circleId}/join-requests/{reqId}/review` | `Result<CircleJoinRequestVO> reviewJoinRequest(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser principal, @PathVariable String circleId, @PathVariable String reqId, @Valid @RequestBody ReviewJoinRequest request)` | `全局链 + Service` |
| PATCH | `/api/v1/circles/{circleId}/policy` | `Result<CircleVO> updatePolicy(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser principal, @PathVariable String circleId, @Valid @RequestBody UpdateCirclePolicyRequest request)` | `全局链 + Service` |

### CommentController

`studyhub-app/src/main/java/com/studyhub/app/controller/CommentController.java:1`

| 方法 | 完整路径 | 方法签名／参数 | 权限注解 |
| --- | --- | --- | --- |
| GET | `/api/v1/documents/{docId}/comments` | `Result<List<CommentVO>> listDocumentComments(@PathVariable String docId, @AuthenticationPrincipal AuthenticatedUser principal)` | `全局链 + Service` |
| POST | `/api/v1/documents/{docId}/comments` | `Result<CommentVO> createDocumentComment(@AuthenticationPrincipal AuthenticatedUser principal, @PathVariable String docId, @Valid @RequestBody CreateCommentRequest request)` | `全局链 + Service` |
| GET | `/api/v1/topics/{topicId}/comments` | `Result<List<CommentVO>> listTopicComments(@PathVariable String topicId)` | `全局链 + Service` |
| POST | `/api/v1/topics/{topicId}/comments` | `Result<CommentVO> createTopicComment(@AuthenticationPrincipal AuthenticatedUser principal, @PathVariable String topicId, @Valid @RequestBody CreateCommentRequest request)` | `全局链 + Service` |
| DELETE | `/api/v1/comments/{commentId}` | `Result<Void> deleteComment(@AuthenticationPrincipal AuthenticatedUser principal, @PathVariable String commentId)` | `全局链 + Service` |

### CreatorApplicationController

`studyhub-app/src/main/java/com/studyhub/app/controller/CreatorApplicationController.java:1`

| 方法 | 完整路径 | 方法签名／参数 | 权限注解 |
| --- | --- | --- | --- |
| GET | `/api/v1/users/me/creator-status` | `Result<CreatorStatusVO> getCreatorStatus(@org.springframework.security.core.annotation.AuthenticationPrincipal AuthenticatedUser principal)` | `全局链 + Service` |
| POST | `/api/v1/users/me/creator-applications` | `Result<CreatorApplicationVO> applyForCreator(@org.springframework.security.core.annotation.AuthenticationPrincipal AuthenticatedUser principal, @Valid @RequestBody ApplyCreatorRequest request)` | `全局链 + Service` |
| POST | `/api/v1/users/me/creator-upgrade` | `Result<CreatorStatusVO> autoUpgrade(@org.springframework.security.core.annotation.AuthenticationPrincipal AuthenticatedUser principal)` | `全局链 + Service` |

### DictController

`studyhub-app/src/main/java/com/studyhub/app/controller/DictController.java:1`

| 方法 | 完整路径 | 方法签名／参数 | 权限注解 |
| --- | --- | --- | --- |
| GET | `/api/v1/dicts/{dictType}` | `Result<List<DictItemVO>> listActive(@PathVariable String dictType)` | `全局链 + Service` |

### DocumentController

`studyhub-app/src/main/java/com/studyhub/app/controller/DocumentController.java:1`

| 方法 | 完整路径 | 方法签名／参数 | 权限注解 |
| --- | --- | --- | --- |
| GET | `/api/v1/documents` | `Result<PageResult<DocumentListItemVO>> listDocuments(DocumentQueryRequest query, @AuthenticationPrincipal AuthenticatedUser principal)` | `全局链 + Service` |
| GET | `/api/v1/users/me/drafts` | `Result<PageResult<DocumentListItemVO>> listMyDrafts(@AuthenticationPrincipal AuthenticatedUser principal, PageQuery pageQuery)` | `RolePolicy.HAS_MEMBER_OR_AUTHOR_OR_ADMIN` |
| GET | `/api/v1/documents/{docId}` | `Result<DocumentDetailVO> getDocumentDetail(@PathVariable String docId, @AuthenticationPrincipal AuthenticatedUser principal)` | `全局链 + Service` |
| POST | `/api/v1/documents` | `Result<DocumentDetailVO> createDocument(@AuthenticationPrincipal AuthenticatedUser principal, @Valid @RequestBody SaveDocumentRequest request)` | `RolePolicy.HAS_MEMBER_OR_AUTHOR_OR_ADMIN` |
| PUT | `/api/v1/documents/{docId}` | `Result<DocumentDetailVO> updateDocument(@AuthenticationPrincipal AuthenticatedUser principal, @PathVariable String docId, @Valid @RequestBody SaveDocumentRequest request)` | `RolePolicy.HAS_MEMBER_OR_AUTHOR_OR_ADMIN` |
| GET | `/api/v1/documents/{docId}/revisions` | `Result<PageResult<DocumentRevisionSummaryVO>> listRevisions( @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser principal, @PathVariable String docId, @ParameterObject PageQuery query)` | `RolePolicy.HAS_MEMBER_OR_AUTHOR_OR_ADMIN` |
| GET | `/api/v1/documents/{docId}/revisions/{revision}` | `Result<DocumentRevisionDetailVO> getRevision( @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser principal, @PathVariable String docId, @PathVariable long revision)` | `RolePolicy.HAS_MEMBER_OR_AUTHOR_OR_ADMIN` |
| POST | `/api/v1/documents/{docId}/revisions/{revision}/restore` | `Result<DocumentDetailVO> restoreRevision( @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser principal, @PathVariable String docId, @PathVariable long revision)` | `RolePolicy.HAS_MEMBER_OR_AUTHOR_OR_ADMIN` |
| DELETE | `/api/v1/documents/{docId}` | `Result<Void> deleteDocument(@AuthenticationPrincipal AuthenticatedUser principal, @PathVariable String docId)` | `RolePolicy.HAS_MEMBER_OR_AUTHOR_OR_ADMIN` |
| PUT | `/api/v1/documents/{docId}/like` | `Result<ReactionStateVO> likeDocument(@AuthenticationPrincipal AuthenticatedUser principal, @PathVariable String docId)` | `全局链 + Service` |
| DELETE | `/api/v1/documents/{docId}/like` | `Result<ReactionStateVO> unlikeDocument(@AuthenticationPrincipal AuthenticatedUser principal, @PathVariable String docId)` | `全局链 + Service` |
| PUT | `/api/v1/documents/{docId}/save` | `Result<ReactionStateVO> saveDocument(@AuthenticationPrincipal AuthenticatedUser principal, @PathVariable String docId)` | `全局链 + Service` |
| DELETE | `/api/v1/documents/{docId}/save` | `Result<ReactionStateVO> unsaveDocument(@AuthenticationPrincipal AuthenticatedUser principal, @PathVariable String docId)` | `全局链 + Service` |

### DocumentTrashController

`studyhub-app/src/main/java/com/studyhub/app/controller/DocumentTrashController.java:1`

| 方法 | 完整路径 | 方法签名／参数 | 权限注解 |
| --- | --- | --- | --- |
| GET | `/api/v1/users/me/trash/documents` | `Result<PageResult<TrashedDocumentVO>> listMine( @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser user, @ParameterObject PageQuery query)` | `RolePolicy.HAS_MEMBER_OR_AUTHOR_OR_ADMIN` |
| POST | `/api/v1/documents/{docId}/restore` | `Result<RestoredDocumentVO> restoreMine( @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser user, @PathVariable String docId, HttpServletRequest request)` | `RolePolicy.HAS_MEMBER_OR_AUTHOR_OR_ADMIN` |
| DELETE | `/api/v1/users/me/trash/documents/{docId}` | `Result<Void> purgeMine(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser user, @PathVariable String docId, HttpServletRequest request)` | `RolePolicy.HAS_MEMBER_OR_AUTHOR_OR_ADMIN` |
| GET | `/api/v1/admin/trash/documents` | `Result<PageResult<TrashedDocumentVO>> listAll( @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser user, @ParameterObject PageQuery query)` | `RolePolicy.HAS_ADMIN` |
| POST | `/api/v1/admin/trash/documents/{docId}/restore` | `Result<RestoredDocumentVO> restoreAsAdmin( @Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser user, @PathVariable String docId, HttpServletRequest request)` | `RolePolicy.HAS_ADMIN` |
| DELETE | `/api/v1/admin/trash/documents/{docId}` | `Result<Void> purgeAsAdmin(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser user, @PathVariable String docId, HttpServletRequest request)` | `RolePolicy.HAS_ADMIN` |

### HealthController

`studyhub-app/src/main/java/com/studyhub/app/controller/HealthController.java:1`

| 方法 | 完整路径 | 方法签名／参数 | 权限注解 |
| --- | --- | --- | --- |
| GET | `/api/health` | `Result<Map<String, String>> health()` | `全局链 + Service` |

### NotificationController

`studyhub-app/src/main/java/com/studyhub/app/controller/NotificationController.java:1`

| 方法 | 完整路径 | 方法签名／参数 | 权限注解 |
| --- | --- | --- | --- |
| GET | `/api/v1/notifications/stream` | `SseEmitter stream(@AuthenticationPrincipal AuthenticatedUser principal, HttpServletResponse response)` | `全局链 + Service` |
| GET | `/api/v1/notifications/unread-count` | `Result<UnreadCountVO> unreadCount(@AuthenticationPrincipal AuthenticatedUser principal)` | `全局链 + Service` |
| GET | `/api/v1/notifications` | `Result<PageResult<NotificationVO>> list(@AuthenticationPrincipal AuthenticatedUser principal, NotificationQueryRequest query)` | `全局链 + Service` |
| PATCH | `/api/v1/notifications/{id}/read` | `Result<Void> markRead(@AuthenticationPrincipal AuthenticatedUser principal, @PathVariable String id)` | `全局链 + Service` |
| PATCH | `/api/v1/notifications/read-all` | `Result<Map<String, Integer>> markAllRead(@AuthenticationPrincipal AuthenticatedUser principal, @RequestParam(required = false, defaultValue = "ALL") String category)` | `全局链 + Service` |
| DELETE | `/api/v1/notifications/{id}` | `Result<Void> delete(@AuthenticationPrincipal AuthenticatedUser principal, @PathVariable String id)` | `全局链 + Service` |

### PortalController

`studyhub-app/src/main/java/com/studyhub/app/controller/PortalController.java:1`

| 方法 | 完整路径 | 方法签名／参数 | 权限注解 |
| --- | --- | --- | --- |
| GET | `/api/v1/portal/tools` | `Result<PortalToolsResponse> listTools(@RequestParam(required = false, defaultValue = "ALL") String category, @RequestParam(required = false) String keyword, @AuthenticationPrincipal AuthenticatedUser principal)` | `全局链 + Service` |
| PUT | `/api/v1/portal/tools/{toolId}/pin` | `Result<Void> pinTool(@AuthenticationPrincipal AuthenticatedUser principal, @PathVariable String toolId)` | `全局链 + Service` |
| DELETE | `/api/v1/portal/tools/{toolId}/pin` | `Result<Void> unpinTool(@AuthenticationPrincipal AuthenticatedUser principal, @PathVariable String toolId)` | `全局链 + Service` |
| POST | `/api/v1/portal/tools/custom` | `Result<PortalToolVO> createCustomTool(@AuthenticationPrincipal AuthenticatedUser principal, @Valid @RequestBody CreateCustomToolRequest request)` | `全局链 + Service` |
| DELETE | `/api/v1/portal/tools/custom/{toolId}` | `Result<Void> deleteCustomTool(@AuthenticationPrincipal AuthenticatedUser principal, @PathVariable String toolId)` | `全局链 + Service` |
| GET | `/api/v1/portal/hot-news` | `Result<List<HotNewsItemVO>> listHotNews(@RequestParam(required = false, defaultValue = "ALL") String sourceKey, @AuthenticationPrincipal AuthenticatedUser principal)` | `全局链 + Service` |

### ReportController

`studyhub-app/src/main/java/com/studyhub/app/controller/ReportController.java:1`

| 方法 | 完整路径 | 方法签名／参数 | 权限注解 |
| --- | --- | --- | --- |
| POST | `/api/v1/reports` | `Result<ReportVO> submitReport(@AuthenticationPrincipal AuthenticatedUser principal, @Valid @RequestBody SubmitReportRequest request)` | `全局链 + Service` |
| GET | `/api/v1/announcements/active` | `Result<List<AnnouncementVO>> listActiveAnnouncements()` | `全局链 + Service` |

### TopicController

`studyhub-app/src/main/java/com/studyhub/app/controller/TopicController.java:1`

| 方法 | 完整路径 | 方法签名／参数 | 权限注解 |
| --- | --- | --- | --- |
| GET | `/api/v1/topics` | `Result<PageResult<TopicVO>> listTopics(TopicQueryRequest query)` | `全局链 + Service` |
| GET | `/api/v1/topics/{topicId}` | `Result<TopicVO> getTopicDetail(@PathVariable String topicId)` | `全局链 + Service` |
| POST | `/api/v1/circles/{circleId}/topics` | `Result<TopicVO> createTopic(@AuthenticationPrincipal AuthenticatedUser principal, @PathVariable String circleId, @Valid @RequestBody CreateTopicRequest request)` | `全局链 + Service` |
| PATCH | `/api/v1/topics/{topicId}/moderation` | `Result<TopicVO> moderateTopic(@AuthenticationPrincipal AuthenticatedUser principal, @PathVariable String topicId, @RequestBody ModerateTopicRequest request)` | `全局链 + Service` |
| DELETE | `/api/v1/topics/{topicId}` | `Result<Void> deleteTopic(@AuthenticationPrincipal AuthenticatedUser principal, @PathVariable String topicId)` | `全局链 + Service` |

### UserGrowthController

`studyhub-app/src/main/java/com/studyhub/app/controller/UserGrowthController.java:1`

| 方法 | 完整路径 | 方法签名／参数 | 权限注解 |
| --- | --- | --- | --- |
| POST | `/api/v1/users/me/checkin` | `Result<CheckinVO> checkin(@AuthenticationPrincipal AuthenticatedUser principal)` | `全局链 + Service` |
| GET | `/api/v1/users/me/read-later` | `Result<List<ReadLaterVO>> listReadLater(@AuthenticationPrincipal AuthenticatedUser principal)` | `全局链 + Service` |
| POST | `/api/v1/users/me/read-later` | `Result<ReadLaterVO> addReadLater(@AuthenticationPrincipal AuthenticatedUser principal, @Valid @RequestBody ReadLaterRequest request)` | `全局链 + Service` |
| DELETE | `/api/v1/users/me/read-later/{refId}` | `Result<Void> removeReadLater(@AuthenticationPrincipal AuthenticatedUser principal, @PathVariable String refId, @RequestParam String itemKind)` | `全局链 + Service` |
| GET | `/api/v1/users/me/badges` | `Result<List<HonorBadgeVO>> listMyBadges(@AuthenticationPrincipal AuthenticatedUser principal)` | `全局链 + Service` |
| PUT | `/api/v1/users/me/badges/pinned` | `Result<List<HonorBadgeVO>> updatePinnedBadges(@AuthenticationPrincipal AuthenticatedUser principal, @Valid @RequestBody PinBadgesRequest request)` | `全局链 + Service` |
| GET | `/api/v1/users/badges/pinned/batch` | `Result<Map<Long, List<PinnedBadgeVO>>> listPublicPinnedBadgesBatch(@RequestParam String ids)` | `全局链 + Service` |
| GET | `/api/v1/users/{userId}/badges/pinned` | `Result<List<PinnedBadgeVO>> listPublicPinnedBadges(@PathVariable Long userId)` | `全局链 + Service` |
| PUT | `/api/v1/users/{userId}/follow` | `Result<Void> follow(@AuthenticationPrincipal AuthenticatedUser principal, @PathVariable Long userId)` | `全局链 + Service` |
| DELETE | `/api/v1/users/{userId}/follow` | `Result<Void> unfollow(@AuthenticationPrincipal AuthenticatedUser principal, @PathVariable Long userId)` | `全局链 + Service` |
| POST | `/api/v1/admin/badges/grant` | `Result<Void> grantBadge(@AuthenticationPrincipal AuthenticatedUser admin, @Valid @RequestBody GrantBadgeRequest request, HttpServletRequest httpRequest)` | `RolePolicy.HAS_ADMIN` |


共提取 134 个 Spring 业务／健康方法映射。Actuator 和 Springdoc 由框架注册，另按 SecurityConfig 规则控制。


## 附录 C. 全量迁移表结构、字段、索引与约束

本附录只摘录 DDL；不含任何 INSERT 数据／用户／密钥。ALTER/INDEX 在对应版本列出，用于在初始 CREATE 之上推导最终结构。所有关系为业务关联，没有发现 FOREIGN KEY 定义。


### V1__init_placeholder.sql

`studyhub-app/src/main/resources/db/migration/V1__init_placeholder.sql:1`


```sql
CREATE TABLE sys_user (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    username VARCHAR(64) NOT NULL,
    display_name VARCHAR(64) NOT NULL,
    email VARCHAR(128) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    status TINYINT NOT NULL DEFAULT 0,
    avatar VARCHAR(255) NOT NULL DEFAULT '',
    title VARCHAR(64) NOT NULL DEFAULT '',
    bio VARCHAR(500) NOT NULL DEFAULT '',
    interests_json LONGTEXT NOT NULL,
    two_factor_enabled TINYINT NOT NULL DEFAULT 0,
    email_digest_enabled TINYINT NOT NULL DEFAULT 1,
    streak_days INT NOT NULL DEFAULT 0,
    last_checkin_date DATE NULL,
    last_login_at DATETIME NULL,
    last_login_ip VARCHAR(64) NULL,
    password_updated_at DATETIME NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_sys_user_username (username),
    UNIQUE KEY uk_sys_user_email (email)
);
```


```sql
CREATE TABLE sys_role (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    role_code VARCHAR(32) NOT NULL,
    role_name VARCHAR(64) NOT NULL,
    description VARCHAR(255) NOT NULL DEFAULT '',
    is_system TINYINT NOT NULL DEFAULT 0,
    status TINYINT NOT NULL DEFAULT 0,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_sys_role_code (role_code)
);
```


```sql
CREATE TABLE sys_permission (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    perm_code VARCHAR(64) NOT NULL,
    perm_name VARCHAR(64) NOT NULL,
    module VARCHAR(32) NOT NULL,
    description VARCHAR(255) NOT NULL DEFAULT '',
    UNIQUE KEY uk_sys_permission_code (perm_code)
);
```


```sql
CREATE TABLE sys_user_role (
    user_id BIGINT NOT NULL,
    role_id BIGINT NOT NULL,
    assigned_by BIGINT NULL,
    PRIMARY KEY (user_id, role_id),
    KEY idx_sys_user_role_role (role_id)
);
```


```sql
CREATE TABLE sys_role_permission (
    role_id BIGINT NOT NULL,
    perm_id BIGINT NOT NULL,
    PRIMARY KEY (role_id, perm_id),
    KEY idx_sys_role_permission_perm (perm_id)
);
```


```sql
CREATE TABLE sys_refresh_token (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    jti VARCHAR(64) NOT NULL,
    token_hash VARCHAR(64) NOT NULL,
    device_info VARCHAR(255) NOT NULL DEFAULT '',
    client_ip VARCHAR(64) NOT NULL DEFAULT '',
    expires_at DATETIME NOT NULL,
    revoked_at DATETIME NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_sys_refresh_jti (jti),
    UNIQUE KEY uk_sys_refresh_hash (token_hash),
    KEY idx_sys_refresh_user (user_id)
);
```


```sql
CREATE TABLE sys_login_log (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NULL,
    username VARCHAR(64) NOT NULL,
    login_type TINYINT NOT NULL,
    status TINYINT NOT NULL,
    fail_reason VARCHAR(255) NULL,
    client_ip VARCHAR(64) NOT NULL DEFAULT '',
    user_agent VARCHAR(255) NOT NULL DEFAULT '',
    login_at DATETIME NOT NULL,
    KEY idx_sys_login_user (user_id, login_at)
);
```


```sql
CREATE TABLE study_document (
    id VARCHAR(64) NOT NULL PRIMARY KEY,
    author_id BIGINT NOT NULL,
    title VARCHAR(200) NOT NULL,
    summary VARCHAR(500) NOT NULL DEFAULT '',
    content_md LONGTEXT NOT NULL,
    category VARCHAR(32) NOT NULL,
    tags_json LONGTEXT NOT NULL,
    status TINYINT NOT NULL DEFAULT 0,
    version BIGINT NOT NULL DEFAULT 0,
    ai_indexed TINYINT NOT NULL DEFAULT 0,
    view_count INT NOT NULL DEFAULT 0,
    like_count INT NOT NULL DEFAULT 0,
    comment_count INT NOT NULL DEFAULT 0,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_study_document_list (status, category, updated_at),
    KEY idx_study_document_author (author_id, status)
);
```


```sql
CREATE TABLE doc_attachment (
    id VARCHAR(64) NOT NULL PRIMARY KEY,
    doc_id VARCHAR(64) NOT NULL,
    object_key VARCHAR(512) NOT NULL,
    file_name VARCHAR(255) NOT NULL,
    ext VARCHAR(16) NOT NULL,
    mime_type VARCHAR(128) NOT NULL,
    size_bytes BIGINT NOT NULL,
    sha256 VARCHAR(64) NOT NULL,
    kind TINYINT NOT NULL,
    description VARCHAR(255) NOT NULL DEFAULT '',
    download_count INT NOT NULL DEFAULT 0,
    requires_auth TINYINT NOT NULL DEFAULT 0,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_doc_attachment_doc (doc_id, created_at),
    KEY idx_doc_attachment_hash (doc_id, sha256, ext)
);
```


```sql
CREATE TABLE doc_reaction (
    doc_id VARCHAR(64) NOT NULL,
    user_id BIGINT NOT NULL,
    reaction_type TINYINT NOT NULL,
    PRIMARY KEY (doc_id, user_id, reaction_type),
    KEY idx_doc_reaction_user (user_id, reaction_type)
);
```


```sql
CREATE TABLE content_comment (
    id VARCHAR(64) NOT NULL PRIMARY KEY,
    target_type TINYINT NOT NULL,
    target_id VARCHAR(64) NOT NULL,
    parent_id VARCHAR(64) NULL,
    reply_to_user_id BIGINT NULL,
    author_id BIGINT NOT NULL,
    content TEXT NOT NULL,
    like_count INT NOT NULL DEFAULT 0,
    is_deleted TINYINT NOT NULL DEFAULT 0,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_content_comment_target (target_type, target_id, is_deleted, created_at),
    KEY idx_content_comment_parent (parent_id)
);
```


```sql
CREATE TABLE user_notification (
    id VARCHAR(64) NOT NULL PRIMARY KEY,
    recipient_id BIGINT NOT NULL,
    actor_id BIGINT NULL,
    category TINYINT NOT NULL,
    event_type VARCHAR(64) NOT NULL,
    title VARCHAR(255) NOT NULL,
    content_preview VARCHAR(500) NOT NULL DEFAULT '',
    target_route VARCHAR(500) NOT NULL DEFAULT '',
    is_read TINYINT NOT NULL DEFAULT 0,
    dedup_key VARCHAR(255) NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_user_notification_recipient (recipient_id, is_read, created_at),
    KEY idx_user_notification_dedup (dedup_key)
);
```


```sql
CREATE TABLE study_circle (
    id VARCHAR(64) NOT NULL PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    slug VARCHAR(64) NOT NULL,
    category VARCHAR(32) NOT NULL,
    join_policy TINYINT NOT NULL DEFAULT 0,
    status TINYINT NOT NULL DEFAULT 0,
    description VARCHAR(1000) NOT NULL DEFAULT '',
    avatar_url VARCHAR(255) NOT NULL DEFAULT '',
    owner_id BIGINT NOT NULL,
    member_count INT NOT NULL DEFAULT 0,
    topic_count INT NOT NULL DEFAULT 0,
    recommended TINYINT NOT NULL DEFAULT 0,
    rules_json LONGTEXT NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_study_circle_slug (slug),
    KEY idx_study_circle_list (status, category, recommended)
);
```


```sql
CREATE TABLE circle_member (
    circle_id VARCHAR(64) NOT NULL,
    user_id BIGINT NOT NULL,
    role TINYINT NOT NULL DEFAULT 0,
    joined_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (circle_id, user_id),
    KEY idx_circle_member_user (user_id)
);
```


```sql
CREATE TABLE circle_join_request (
    id VARCHAR(64) NOT NULL PRIMARY KEY,
    circle_id VARCHAR(64) NOT NULL,
    applicant_id BIGINT NOT NULL,
    reason VARCHAR(500) NOT NULL DEFAULT '',
    status TINYINT NOT NULL DEFAULT 0,
    reviewer_id BIGINT NULL,
    reviewed_at DATETIME NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_circle_join_pending (circle_id, applicant_id, status),
    KEY idx_circle_join_applicant (applicant_id, status)
);
```


```sql
CREATE TABLE circle_topic (
    id VARCHAR(64) NOT NULL PRIMARY KEY,
    circle_id VARCHAR(64) NOT NULL,
    author_id BIGINT NOT NULL,
    kind TINYINT NOT NULL,
    title VARCHAR(200) NOT NULL,
    content_md LONGTEXT NOT NULL,
    tags_json LONGTEXT NOT NULL,
    related_doc_id VARCHAR(64) NULL,
    images_json LONGTEXT NOT NULL,
    is_pinned TINYINT NOT NULL DEFAULT 0,
    is_essence TINYINT NOT NULL DEFAULT 0,
    like_count INT NOT NULL DEFAULT 0,
    reply_count INT NOT NULL DEFAULT 0,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_circle_topic_list (circle_id, is_pinned, created_at),
    KEY idx_circle_topic_author (author_id)
);
```


```sql
CREATE TABLE content_report (
    id VARCHAR(64) NOT NULL PRIMARY KEY,
    reporter_id BIGINT NOT NULL,
    target_type TINYINT NOT NULL,
    target_id VARCHAR(64) NOT NULL,
    target_title VARCHAR(255) NOT NULL DEFAULT '',
    reason VARCHAR(255) NOT NULL,
    detail TEXT NULL,
    snapshot LONGTEXT NULL,
    status TINYINT NOT NULL DEFAULT 0,
    resolver_id BIGINT NULL,
    resolution_note VARCHAR(255) NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    resolved_at DATETIME NULL,
    KEY idx_content_report_status (status, created_at)
);
```


```sql
CREATE TABLE sys_announcement (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    badge VARCHAR(32) NOT NULL DEFAULT '',
    content VARCHAR(1000) NOT NULL,
    link_text VARCHAR(64) NOT NULL DEFAULT '',
    link_url VARCHAR(500) NOT NULL DEFAULT '',
    is_active TINYINT NOT NULL DEFAULT 1,
    updated_by BIGINT NULL,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_sys_announcement_active (is_active, updated_at)
);
```


```sql
CREATE TABLE sys_audit_log (
    id VARCHAR(64) NOT NULL PRIMARY KEY,
    operator_id BIGINT NULL,
    action_type VARCHAR(64) NOT NULL,
    target VARCHAR(255) NOT NULL DEFAULT '',
    detail TEXT NULL,
    client_ip VARCHAR(64) NOT NULL DEFAULT '',
    created_at DATETIME NOT NULL,
    KEY idx_sys_audit_created (created_at),
    KEY idx_sys_audit_operator (operator_id)
);
```


```sql
CREATE TABLE user_checkin_log (
    user_id BIGINT NOT NULL,
    checkin_date DATE NOT NULL,
    PRIMARY KEY (user_id, checkin_date)
);
```


```sql
CREATE TABLE user_read_later (
    id VARCHAR(64) NOT NULL PRIMARY KEY,
    user_id BIGINT NOT NULL,
    item_kind TINYINT NOT NULL,
    ref_id VARCHAR(128) NOT NULL,
    title VARCHAR(255) NOT NULL,
    source_label VARCHAR(64) NOT NULL DEFAULT '',
    target_url VARCHAR(500) NOT NULL,
    is_external TINYINT NOT NULL DEFAULT 0,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_user_read_later_ref (user_id, item_kind, ref_id)
);
```


```sql
CREATE TABLE user_follow (
    follower_id BIGINT NOT NULL,
    followee_id BIGINT NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (follower_id, followee_id),
    KEY idx_user_follow_followee (followee_id)
);
```


```sql
CREATE TABLE honor_badge_def (
    code VARCHAR(64) NOT NULL PRIMARY KEY,
    name VARCHAR(64) NOT NULL,
    description VARCHAR(255) NOT NULL,
    category VARCHAR(32) NOT NULL,
    tier TINYINT NOT NULL DEFAULT 0,
    image_path VARCHAR(255) NOT NULL,
    target_value INT NOT NULL DEFAULT 1,
    is_manual TINYINT NOT NULL DEFAULT 0
);
```


```sql
CREATE TABLE user_honor_badge (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    badge_code VARCHAR(64) NOT NULL,
    current_value INT NOT NULL DEFAULT 0,
    is_unlocked TINYINT NOT NULL DEFAULT 0,
    unlocked_at DATETIME NULL,
    is_pinned TINYINT NOT NULL DEFAULT 0,
    pin_order TINYINT NULL,
    UNIQUE KEY uk_user_honor_badge (user_id, badge_code),
    KEY idx_user_honor_pinned (user_id, is_pinned, pin_order)
);
```


```sql
CREATE TABLE creator_application (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    specialty VARCHAR(100) NOT NULL,
    sample_doc_url VARCHAR(255) NOT NULL DEFAULT '',
    reason VARCHAR(500) NOT NULL DEFAULT '',
    status TINYINT NOT NULL DEFAULT 0,
    reviewer_id BIGINT NULL,
    review_note VARCHAR(255) NOT NULL DEFAULT '',
    reviewed_at DATETIME NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_creator_application_user (user_id, status),
    KEY idx_creator_application_status (status, created_at)
);
```


```sql
CREATE TABLE portal_ai_tool (
    id VARCHAR(64) NOT NULL PRIMARY KEY,
    owner_id BIGINT NULL,
    name VARCHAR(100) NOT NULL,
    category VARCHAR(32) NOT NULL,
    tag VARCHAR(64) NOT NULL DEFAULT '',
    description VARCHAR(255) NOT NULL DEFAULT '',
    url VARCHAR(500) NOT NULL,
    enabled TINYINT NOT NULL DEFAULT 1,
    sort_order INT NOT NULL DEFAULT 0,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_portal_ai_tool_visible (enabled, sort_order)
);
```


```sql
CREATE TABLE user_pinned_tool (
    user_id BIGINT NOT NULL,
    tool_id VARCHAR(64) NOT NULL,
    pinned_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (user_id, tool_id)
);
```


```sql
CREATE TABLE hot_news_source (
    id VARCHAR(64) NOT NULL PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    source_key VARCHAR(64) NOT NULL,
    enabled TINYINT NOT NULL DEFAULT 1,
    interval_minutes INT NOT NULL DEFAULT 30,
    last_sync_at DATETIME NULL,
    last_status TINYINT NULL,
    UNIQUE KEY uk_hot_news_source_key (source_key)
);
```


```sql
CREATE TABLE hot_news_item (
    id VARCHAR(64) NOT NULL PRIMARY KEY,
    source_key VARCHAR(64) NOT NULL,
    source_label VARCHAR(64) NOT NULL,
    title VARCHAR(255) NOT NULL,
    ai_summary TEXT NOT NULL,
    tag VARCHAR(64) NOT NULL DEFAULT '',
    heat_text VARCHAR(64) NOT NULL DEFAULT '',
    url VARCHAR(500) NOT NULL,
    is_pinned TINYINT NOT NULL DEFAULT 0,
    is_blocked TINYINT NOT NULL DEFAULT 0,
    batch_id VARCHAR(64) NOT NULL DEFAULT '',
    published_at DATETIME NOT NULL,
    KEY idx_hot_news_item_list (is_blocked, source_key, published_at)
);
```


```sql
CREATE TABLE hot_news_agent_log (
    id VARCHAR(64) NOT NULL PRIMARY KEY,
    triggered_by TINYINT NOT NULL,
    started_at DATETIME NOT NULL,
    duration_ms INT NOT NULL DEFAULT 0,
    fetched_raw INT NOT NULL DEFAULT 0,
    published_count INT NOT NULL DEFAULT 0,
    tokens_used INT NOT NULL DEFAULT 0,
    status TINYINT NOT NULL,
    message TEXT NULL,
    KEY idx_hot_news_agent_started (started_at)
);
```


```sql
CREATE TABLE ai_chat_session (
    id VARCHAR(64) NOT NULL PRIMARY KEY,
    user_id BIGINT NOT NULL,
    title VARCHAR(100) NOT NULL DEFAULT '新对话',
    scope VARCHAR(32) NOT NULL DEFAULT 'ALL',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_ai_chat_session_user (user_id, updated_at)
);
```


```sql
CREATE TABLE ai_chat_message (
    id VARCHAR(64) NOT NULL PRIMARY KEY,
    session_id VARCHAR(64) NOT NULL,
    role VARCHAR(16) NOT NULL,
    content LONGTEXT NOT NULL,
    citations_json LONGTEXT NULL,
    feedback TINYINT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_ai_chat_message_session (session_id, created_at)
);
```


```sql
CREATE TABLE sys_dict_type (
    dict_type VARCHAR(64) NOT NULL PRIMARY KEY,
    dict_name VARCHAR(64) NOT NULL,
    status TINYINT NOT NULL DEFAULT 0,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
);
```


```sql
CREATE TABLE sys_dict_data (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    dict_type VARCHAR(64) NOT NULL,
    dict_sort INT NOT NULL DEFAULT 0,
    dict_label VARCHAR(100) NOT NULL,
    dict_value INT NOT NULL,
    css_class VARCHAR(100) NOT NULL DEFAULT '',
    is_default TINYINT NOT NULL DEFAULT 0,
    status TINYINT NOT NULL DEFAULT 0,
    remark VARCHAR(255) NOT NULL DEFAULT '',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_sys_dict_data_label (dict_type, dict_label),
    KEY idx_sys_dict_data_type (dict_type, dict_sort)
);
```


### V2__rag_document_sync.sql

`studyhub-app/src/main/resources/db/migration/V2__rag_document_sync.sql:1`


```sql
CREATE TABLE rag_document_sync (
    document_id VARCHAR(64) NOT NULL PRIMARY KEY,
    revision BIGINT NOT NULL,
    retry_count INT NOT NULL DEFAULT 0,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    next_attempt_at DATETIME(6) NULL,
    KEY idx_rag_sync_due (status, next_attempt_at, document_id)
);
```


### V3__expand_ai_chat_scope.sql

`studyhub-app/src/main/resources/db/migration/V3__expand_ai_chat_scope.sql:1`


```sql
ALTER TABLE ai_chat_session ALTER COLUMN scope SET DEFAULT 'ALL';
```


### V4__seed_document_categories.sql

`studyhub-app/src/main/resources/db/migration/V4__seed_document_categories.sql:1`


### V5__admin_governance.sql

`studyhub-app/src/main/resources/db/migration/V5__admin_governance.sql:1`


```sql
ALTER TABLE sys_user ADD COLUMN muted_until DATETIME NULL;
```


```sql
ALTER TABLE circle_join_request ADD COLUMN review_note VARCHAR(255) NOT NULL DEFAULT '';
```


```sql
CREATE TABLE hot_news_agent_policy (
    id BIGINT NOT NULL PRIMARY KEY,
    model_name VARCHAR(100) NOT NULL,
    max_batch_items INT NOT NULL,
    auto_translate_zh TINYINT NOT NULL,
    auto_circle_prompt TINYINT NOT NULL,
    blocked_keywords TEXT NOT NULL,
    updated_by BIGINT NULL,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
);
```


```sql
CREATE INDEX idx_sys_audit_action_created ON sys_audit_log (action_type, created_at);
```


### V6__integrity_and_async_tasks.sql

`studyhub-app/src/main/resources/db/migration/V6__integrity_and_async_tasks.sql:1`


```sql
CREATE UNIQUE INDEX uk_doc_attachment_content ON doc_attachment (doc_id, sha256, ext);
```


```sql
ALTER TABLE creator_application
    ADD COLUMN pending_user_id BIGINT GENERATED ALWAYS AS (CASE WHEN status = 0 THEN user_id ELSE NULL END);
```


```sql
CREATE UNIQUE INDEX uk_creator_application_pending_user ON creator_application (pending_user_id);
```


```sql
ALTER TABLE circle_join_request
    ADD COLUMN pending_circle_id VARCHAR(64) GENERATED ALWAYS AS (CASE WHEN status = 0 THEN circle_id ELSE NULL END);
```


```sql
ALTER TABLE circle_join_request
    ADD COLUMN pending_applicant_id BIGINT GENERATED ALWAYS AS (CASE WHEN status = 0 THEN applicant_id ELSE NULL END);
```


```sql
CREATE UNIQUE INDEX uk_circle_join_pending_request ON circle_join_request (pending_circle_id, pending_applicant_id);
```


```sql
CREATE UNIQUE INDEX uk_user_notification_dedup ON user_notification (recipient_id, dedup_key);
```


```sql
CREATE UNIQUE INDEX uk_content_report_reporter_target ON content_report (reporter_id, target_type, target_id);
```


```sql
ALTER TABLE hot_news_item
    ADD COLUMN url_hash VARCHAR(500) GENERATED ALWAYS AS (LOWER(url));
```


```sql
CREATE UNIQUE INDEX uk_hot_news_source_url ON hot_news_item (source_key, url_hash);
```


```sql
CREATE INDEX idx_hot_news_source_published ON hot_news_item (source_key, published_at);
```


```sql
ALTER TABLE rag_document_sync ADD COLUMN claim_token VARCHAR(64) NULL;
```


```sql
ALTER TABLE rag_document_sync ADD COLUMN locked_until DATETIME(6) NULL;
```


```sql
ALTER TABLE rag_document_sync ADD COLUMN last_error TEXT NULL;
```


```sql
CREATE INDEX idx_rag_sync_claim ON rag_document_sync (status, locked_until, next_attempt_at, document_id);
```


```sql
CREATE TABLE async_task (
    id VARCHAR(64) NOT NULL PRIMARY KEY,
    type VARCHAR(32) NOT NULL,
    status VARCHAR(16) NOT NULL,
    progress INT NOT NULL DEFAULT 0,
    attempt INT NOT NULL DEFAULT 0,
    max_attempts INT NOT NULL DEFAULT 3,
    next_attempt_at DATETIME(6) NULL,
    started_at DATETIME(6) NULL,
    finished_at DATETIME(6) NULL,
    error_code VARCHAR(64) NULL,
    error_message VARCHAR(1000) NULL,
    result_json LONGTEXT NULL,
    payload_json LONGTEXT NULL,
    idempotency_key VARCHAR(128) NULL,
    claim_token VARCHAR(64) NULL,
    lease_until DATETIME(6) NULL,
    created_by BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE KEY uk_async_task_idempotency (created_by, type, idempotency_key),
    KEY idx_async_task_due (status, next_attempt_at, id)
);
```


### V7__hot_news_external_sources.sql

`studyhub-app/src/main/resources/db/migration/V7__hot_news_external_sources.sql:1`


```sql
ALTER TABLE hot_news_source ADD COLUMN source_type VARCHAR(16) NULL;
```


```sql
ALTER TABLE hot_news_source ADD COLUMN source_url VARCHAR(500) NULL;
```


```sql
ALTER TABLE hot_news_source ADD COLUMN max_items INT NULL;
```


```sql
ALTER TABLE hot_news_source ADD COLUMN last_error TEXT NULL;
```


### V8__ai_usage_and_summaries.sql

`studyhub-app/src/main/resources/db/migration/V8__ai_usage_and_summaries.sql:1`


```sql
ALTER TABLE ai_chat_message ADD COLUMN model_name VARCHAR(128) NULL;
```


```sql
ALTER TABLE ai_chat_message ADD COLUMN prompt_tokens INT NULL;
```


```sql
ALTER TABLE ai_chat_message ADD COLUMN completion_tokens INT NULL;
```


```sql
ALTER TABLE ai_chat_message ADD COLUMN total_tokens INT NULL;
```


```sql
ALTER TABLE ai_chat_message ADD COLUMN usage_source VARCHAR(16) NULL;
```


```sql
ALTER TABLE ai_chat_message ADD COLUMN llm_latency_ms INT NULL;
```


```sql
ALTER TABLE hot_news_agent_log ADD COLUMN model_name VARCHAR(128) NULL;
```


```sql
ALTER TABLE hot_news_agent_log ADD COLUMN prompt_tokens INT NULL;
```


```sql
ALTER TABLE hot_news_agent_log ADD COLUMN completion_tokens INT NULL;
```


```sql
ALTER TABLE hot_news_agent_log ADD COLUMN total_tokens INT NULL;
```


```sql
ALTER TABLE hot_news_agent_log ADD COLUMN usage_source VARCHAR(16) NULL;
```


```sql
ALTER TABLE hot_news_agent_log ADD COLUMN llm_latency_ms INT NULL;
```


```sql
ALTER TABLE hot_news_agent_log MODIFY COLUMN tokens_used INT NULL;
```


```sql
ALTER TABLE study_document ADD COLUMN summary_source VARCHAR(16) NOT NULL DEFAULT 'RULE';
```


```sql
CREATE TABLE ai_summary (
    id VARCHAR(64) NOT NULL PRIMARY KEY,
    target_type VARCHAR(16) NOT NULL,
    target_id VARCHAR(64) NOT NULL,
    source_version VARCHAR(128) NOT NULL,
    summary_md LONGTEXT NULL,
    status VARCHAR(16) NOT NULL,
    task_id VARCHAR(64) NOT NULL,
    model_name VARCHAR(128) NULL,
    prompt_tokens INT NULL,
    completion_tokens INT NULL,
    total_tokens INT NULL,
    usage_source VARCHAR(16) NULL,
    latency_ms INT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE KEY uk_ai_summary_target_version (target_type, target_id, source_version),
    KEY idx_ai_summary_latest (target_type, target_id, status, created_at),
    KEY idx_ai_summary_task (task_id)
);
```


### V9__persistent_chunk_uploads.sql

`studyhub-app/src/main/resources/db/migration/V9__persistent_chunk_uploads.sql:1`


```sql
CREATE TABLE upload_session (
    upload_id VARCHAR(64) NOT NULL PRIMARY KEY,
    user_id BIGINT NOT NULL,
    document_id VARCHAR(64) NOT NULL,
    file_name VARCHAR(255) NOT NULL,
    file_ext VARCHAR(16) NOT NULL,
    size_bytes BIGINT NOT NULL,
    sha256 VARCHAR(64) NOT NULL,
    mime_type VARCHAR(128) NOT NULL,
    description VARCHAR(255) NOT NULL DEFAULT '',
    chunk_size_bytes INT NOT NULL,
    total_chunks INT NOT NULL,
    status VARCHAR(16) NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    expires_at DATETIME(6) NOT NULL,
    completed_attachment_id VARCHAR(64) NULL,
    idempotency_key VARCHAR(128) NULL,
    version BIGINT NOT NULL DEFAULT 0,
    UNIQUE KEY uk_upload_session_idempotency (user_id, idempotency_key),
    KEY idx_upload_session_expiry (status, expires_at),
    KEY idx_upload_session_document (user_id, document_id, created_at)
);
```


```sql
CREATE TABLE upload_chunk (
    upload_id VARCHAR(64) NOT NULL,
    chunk_index INT NOT NULL,
    size_bytes BIGINT NOT NULL,
    sha256 VARCHAR(64) NOT NULL,
    object_key VARCHAR(512) NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (upload_id, chunk_index)
);
```


### V10__document_revision_history.sql

`studyhub-app/src/main/resources/db/migration/V10__document_revision_history.sql:1`


```sql
CREATE TABLE document_revision (
    document_id VARCHAR(64) NOT NULL,
    revision BIGINT NOT NULL,
    editor_id BIGINT NULL,
    origin VARCHAR(16) NOT NULL,
    title VARCHAR(200) NOT NULL,
    summary VARCHAR(500) NOT NULL,
    summary_source VARCHAR(16) NOT NULL,
    category VARCHAR(32) NOT NULL,
    tags_json LONGTEXT NOT NULL,
    content_md LONGTEXT NOT NULL,
    status TINYINT NOT NULL,
    saved_at DATETIME(6) NOT NULL,
    PRIMARY KEY (document_id, revision)
);
```


### V11__document_trash.sql

`studyhub-app/src/main/resources/db/migration/V11__document_trash.sql:1`


```sql
ALTER TABLE study_document ADD COLUMN deleted_at DATETIME(6) NULL;
```


```sql
ALTER TABLE study_document ADD COLUMN deleted_by BIGINT NULL;
```


```sql
ALTER TABLE study_document ADD COLUMN deleted_status TINYINT NULL;
```


```sql
ALTER TABLE study_document ADD COLUMN purge_at DATETIME(6) NULL;
```


```sql
CREATE INDEX idx_document_trash_due ON study_document (purge_at, id);
```


```sql
CREATE INDEX idx_document_trash_owner ON study_document (author_id, deleted_at, id);
```


```sql
CREATE INDEX idx_attachment_object_key ON doc_attachment (object_key);
```


```sql
CREATE TABLE document_trash_object_cleanup (
    object_key VARCHAR(512) NOT NULL PRIMARY KEY,
    attempts INT NOT NULL DEFAULT 0,
    next_attempt_at DATETIME(6) NOT NULL,
    KEY idx_trash_object_cleanup_due (next_attempt_at)
);
```


迁移创建表总数：**42**。

`sys_user`, `sys_role`, `sys_permission`, `sys_user_role`, `sys_role_permission`, `sys_refresh_token`, `sys_login_log`, `study_document`, `doc_attachment`, `doc_reaction`, `content_comment`, `user_notification`, `study_circle`, `circle_member`, `circle_join_request`, `circle_topic`, `content_report`, `sys_announcement`, `sys_audit_log`, `user_checkin_log`, `user_read_later`, `user_follow`, `honor_badge_def`, `user_honor_badge`, `creator_application`, `portal_ai_tool`, `user_pinned_tool`, `hot_news_source`, `hot_news_item`, `hot_news_agent_log`, `ai_chat_session`, `ai_chat_message`, `sys_dict_type`, `sys_dict_data`, `rag_document_sync`, `hot_news_agent_policy`, `async_task`, `ai_summary`, `upload_session`, `upload_chunk`, `document_revision`, `document_trash_object_cleanup`


## 附录 D. Entity、DTO 与 VO 字段索引

依据 Java 声明提取字段类型与校验注解，不含敏感字段的实际值。record 保留组件签名。字段是否输出还须看 JsonIgnore（如 refreshToken）及 Controller 返回类型。


### AiChatMessage

`studyhub-domain/src/main/java/com/studyhub/domain/model/AiChatMessage.java:1`

`private String id;`; `private String sessionId;`; `private String role;`; `private String content;`; `private String citationsJson;`; `private Integer feedback;`; `private String modelName;`; `private Integer promptTokens;`; `private Integer completionTokens;`; `private Integer totalTokens;`; `private String usageSource;`; `private Integer llmLatencyMs;`; `private LocalDateTime createdAt;`

### AiChatSession

`studyhub-domain/src/main/java/com/studyhub/domain/model/AiChatSession.java:1`

`private String id;`; `private Long userId;`; `private String title;`; `private String scope;`; `private LocalDateTime createdAt;`; `private LocalDateTime updatedAt;`

### AiSummary

`studyhub-domain/src/main/java/com/studyhub/domain/model/AiSummary.java:1`

`private String id;`; `private String targetType;`; `private String targetId;`; `private String sourceVersion;`; `private String summaryMd;`; `private String status;`; `private String taskId;`; `private String modelName;`; `private Integer promptTokens;`; `private Integer completionTokens;`; `private Integer totalTokens;`; `private String usageSource;`; `private Integer latencyMs;`; `private LocalDateTime createdAt;`; `private LocalDateTime updatedAt;`

### AsyncTask

`studyhub-domain/src/main/java/com/studyhub/domain/model/AsyncTask.java:1`

`private String id;`; `private String type;`; `private String status;`; `private Integer progress;`; `private Integer attempt;`; `private Integer maxAttempts;`; `private LocalDateTime nextAttemptAt;`; `private LocalDateTime startedAt;`; `private LocalDateTime finishedAt;`; `private String errorCode;`; `private String errorMessage;`; `private String resultJson;`; `private String payloadJson;`; `private String idempotencyKey;`; `private String claimToken;`; `private LocalDateTime leaseUntil;`; `private Long createdBy;`; `private LocalDateTime createdAt;`; `private LocalDateTime updatedAt;`

### CircleJoinRequest

`studyhub-domain/src/main/java/com/studyhub/domain/model/CircleJoinRequest.java:1`

`private String id;`; `private String circleId;`; `private Long applicantId;`; `private String reason;`; `private Integer status;`; `private Long reviewerId;`; `private String reviewNote;`; `private LocalDateTime reviewedAt;`; `private LocalDateTime createdAt;`

### CircleTopic

`studyhub-domain/src/main/java/com/studyhub/domain/model/CircleTopic.java:1`

`private String id;`; `private String circleId;`; `private Long authorId;`; `private Integer kind;`; `private String title;`; `private String contentMd;`; `private String tagsJson;`; `private String relatedDocId;`; `private String imagesJson;`; `private Boolean isPinned;`; `private Boolean isEssence;`; `private Integer likeCount;`; `private Integer replyCount;`; `private LocalDateTime createdAt;`; `private LocalDateTime updatedAt;`

### ContentComment

`studyhub-domain/src/main/java/com/studyhub/domain/model/ContentComment.java:1`

`private String id;`; `private Integer targetType;`; `private String targetId;`; `private String parentId;`; `private Long replyToUserId;`; `private Long authorId;`; `private String content;`; `private Integer likeCount;`; `private Boolean isDeleted;`; `private LocalDateTime createdAt;`

### ContentReport

`studyhub-domain/src/main/java/com/studyhub/domain/model/ContentReport.java:1`

`private String id;`; `private Long reporterId;`; `private Integer targetType;`; `private String targetId;`; `private String targetTitle;`; `private String reason;`; `private String detail;`; `private String snapshot;`; `private Integer status;`; `private Long resolverId;`; `private String resolutionNote;`; `private LocalDateTime createdAt;`; `private LocalDateTime resolvedAt;`

### CreatorApplication

`studyhub-domain/src/main/java/com/studyhub/domain/model/CreatorApplication.java:1`

`private Long id;`; `private Long userId;`; `private String specialty;`; `private String sampleDocUrl;`; `private String reason;`; `private CreatorApplicationStatus status;`; `private Long reviewerId;`; `private String reviewNote;`; `private LocalDateTime reviewedAt;`; `private LocalDateTime createdAt;`; `private LocalDateTime updatedAt;`

### DocAttachment

`studyhub-domain/src/main/java/com/studyhub/domain/model/DocAttachment.java:1`

`private String id;`; `private String docId;`; `private String objectKey;`; `private String fileName;`; `private String ext;`; `private String mimeType;`; `private Long sizeBytes;`; `private String sha256;`; `private Integer kind;`; `private String description;`; `private Integer downloadCount;`; `private Boolean requiresAuth;`; `private LocalDateTime createdAt;`

### DocumentRevision

`studyhub-domain/src/main/java/com/studyhub/domain/model/DocumentRevision.java:1`

`private String documentId;`; `private long revision;`; `private Long editorId;`; `private String origin;`; `private String title;`; `private String summary;`; `private String summarySource;`; `private String category;`; `private String tagsJson;`; `private String contentMd;`; `private int status;`; `private LocalDateTime savedAt;`

### HonorBadgeDef

`studyhub-domain/src/main/java/com/studyhub/domain/model/HonorBadgeDef.java:1`

`private String code;`; `private String name;`; `private String description;`; `private String category;`; `private Integer tier;`; `private String imagePath;`; `private Integer targetValue;`; `private Boolean isManual;`

### HotNewsAgentLog

`studyhub-domain/src/main/java/com/studyhub/domain/model/HotNewsAgentLog.java:1`

`private String id;`; `private Integer triggeredBy;`; `private LocalDateTime startedAt;`; `private Integer durationMs;`; `private Integer fetchedRaw;`; `private Integer publishedCount;`; `private Integer tokensUsed;`; `private String modelName;`; `private Integer promptTokens;`; `private Integer completionTokens;`; `private Integer totalTokens;`; `private String usageSource;`; `private Integer llmLatencyMs;`; `private Integer status;`; `private String message;`

### HotNewsAgentPolicy

`studyhub-domain/src/main/java/com/studyhub/domain/model/HotNewsAgentPolicy.java:1`

`private Long id;`; `private String modelName;`; `private Integer maxBatchItems;`; `private Boolean autoTranslateZh;`; `private Boolean autoCirclePrompt;`; `private String blockedKeywords;`; `private Long updatedBy;`; `private LocalDateTime updatedAt;`

### HotNewsItem

`studyhub-domain/src/main/java/com/studyhub/domain/model/HotNewsItem.java:1`

`private String id;`; `private String sourceKey;`; `private String sourceLabel;`; `private String title;`; `private String aiSummary;`; `private String tag;`; `private String heatText;`; `private String url;`; `private String urlHash;`; `private Boolean isPinned;`; `private Boolean isBlocked;`; `private String batchId;`; `private LocalDateTime publishedAt;`

### HotNewsSource

`studyhub-domain/src/main/java/com/studyhub/domain/model/HotNewsSource.java:1`

`private String id;`; `private String name;`; `private String sourceKey;`; `private String sourceType;`; `private String sourceUrl;`; `private Integer maxItems;`; `private Boolean enabled;`; `private Integer intervalMinutes;`; `private LocalDateTime lastSyncAt;`; `private Integer lastStatus;`; `private String lastError;`; `private Integer fetchedCount;`

### PortalAiTool

`studyhub-domain/src/main/java/com/studyhub/domain/model/PortalAiTool.java:1`

`private String id;`; `private Long ownerId;`; `private String name;`; `private Integer category;`; `private String tag;`; `private String description;`; `private String url;`; `private Boolean enabled;`; `private Integer sortOrder;`; `private LocalDateTime createdAt;`

### StudyCircle

`studyhub-domain/src/main/java/com/studyhub/domain/model/StudyCircle.java:1`

`private String id;`; `private String name;`; `private String slug;`; `private String category;`; `private Integer joinPolicy;`; `private Integer status;`; `private String description;`; `private String avatarUrl;`; `private Long ownerId;`; `private Integer memberCount;`; `private Integer topicCount;`; `private Boolean recommended;`; `private String rulesJson;`; `private LocalDateTime createdAt;`; `private LocalDateTime updatedAt;`

### StudyDocument

`studyhub-domain/src/main/java/com/studyhub/domain/model/StudyDocument.java:1`

`private String id;`; `private Long authorId;`; `private String title;`; `private String summary;`; `private String summarySource;`; `private String contentMd;`; `private String category;`; `private String tagsJson;`; `private Integer status;`; `private Long version;`; `private Boolean aiIndexed;`; `private Integer viewCount;`; `private Integer likeCount;`; `private Integer commentCount;`; `private LocalDateTime createdAt;`; `private LocalDateTime updatedAt;`; `private LocalDateTime deletedAt;`; `private Long deletedBy;`; `private Integer deletedStatus;`; `private LocalDateTime purgeAt;`

### SysAnnouncement

`studyhub-domain/src/main/java/com/studyhub/domain/model/SysAnnouncement.java:1`

`private Long id;`; `private String badge;`; `private String content;`; `private String linkText;`; `private String linkUrl;`; `private Boolean isActive;`; `private Long updatedBy;`; `private LocalDateTime updatedAt;`

### SysAuditLog

`studyhub-domain/src/main/java/com/studyhub/domain/model/SysAuditLog.java:1`

`private String id;`; `private Long operatorId;`; `private String actionType;`; `private String target;`; `private String detail;`; `private String clientIp;`; `private LocalDateTime createdAt;`

### SysDictData

`studyhub-domain/src/main/java/com/studyhub/domain/model/SysDictData.java:1`

`private Long id;`; `private String dictType;`; `private Integer dictSort;`; `private String dictLabel;`; `private Integer dictValue;`; `private String cssClass;`; `private Boolean isDefault;`; `private Integer status;`; `private String remark;`; `private LocalDateTime createdAt;`

### SysLoginLog

`studyhub-domain/src/main/java/com/studyhub/domain/model/SysLoginLog.java:1`

`private Long id;`; `private Long userId;`; `private String username;`; `private Integer loginType;`; `private Integer status;`; `private String failReason;`; `private String clientIp;`; `private String userAgent;`; `private LocalDateTime loginAt;`

### SysPermission

`studyhub-domain/src/main/java/com/studyhub/domain/model/SysPermission.java:1`

`private Long id;`; `private String permCode;`; `private String permName;`; `private String module;`; `private String description;`

### SysRefreshToken

`studyhub-domain/src/main/java/com/studyhub/domain/model/SysRefreshToken.java:1`

`private Long id;`; `private Long userId;`; `private String jti;`; `private String tokenHash;`; `private String deviceInfo;`; `private String clientIp;`; `private LocalDateTime expiresAt;`; `private LocalDateTime revokedAt;`; `private LocalDateTime createdAt;`

### SysRole

`studyhub-domain/src/main/java/com/studyhub/domain/model/SysRole.java:1`

`private Long id;`; `private String roleCode;`; `private String roleName;`; `private String description;`; `private Boolean isSystem;`; `private Integer status;`; `private LocalDateTime createdAt;`

### SysUser

`studyhub-domain/src/main/java/com/studyhub/domain/model/SysUser.java:1`

`private Long id;`; `private String username;`; `private String displayName;`; `private String email;`; `private String passwordHash;`; `private Integer status;`; `private String avatar;`; `private String title;`; `private String bio;`; `private String interestsJson;`; `private Boolean twoFactorEnabled;`; `private Boolean emailDigestEnabled;`; `private Integer streakDays;`; `private LocalDate lastCheckinDate;`; `private LocalDateTime lastLoginAt;`; `private LocalDateTime mutedUntil;`; `private String lastLoginIp;`; `private LocalDateTime passwordUpdatedAt;`; `private LocalDateTime createdAt;`; `private LocalDateTime updatedAt;`

### UploadChunk

`studyhub-domain/src/main/java/com/studyhub/domain/model/UploadChunk.java:1`

`private String uploadId;`; `private Integer chunkIndex;`; `private Long sizeBytes;`; `private String sha256;`; `private String objectKey;`; `private LocalDateTime createdAt;`; `private LocalDateTime updatedAt;`

### UploadSession

`studyhub-domain/src/main/java/com/studyhub/domain/model/UploadSession.java:1`

`private String uploadId;`; `private Long userId;`; `private String documentId;`; `private String fileName;`; `private String fileExt;`; `private Long sizeBytes;`; `private String sha256;`; `private String mimeType;`; `private String description;`; `private Integer chunkSizeBytes;`; `private Integer totalChunks;`; `private UploadStatus status;`; `private LocalDateTime createdAt;`; `private LocalDateTime updatedAt;`; `private LocalDateTime expiresAt;`; `private String completedAttachmentId;`; `private String idempotencyKey;`; `private Long version;`

### UserHonorBadge

`studyhub-domain/src/main/java/com/studyhub/domain/model/UserHonorBadge.java:1`

`private Long id;`; `private Long userId;`; `private String badgeCode;`; `private Integer currentValue;`; `private Boolean isUnlocked;`; `private LocalDateTime unlockedAt;`; `private Boolean isPinned;`; `private Integer pinOrder;`

### UserNotification

`studyhub-domain/src/main/java/com/studyhub/domain/model/UserNotification.java:1`

`private String id;`; `private Long recipientId;`; `private Long actorId;`; `private Integer category;`; `private String eventType;`; `private String title;`; `private String contentPreview;`; `private String targetRoute;`; `private Boolean isRead;`; `private String dedupKey;`; `private LocalDateTime createdAt;`

### UserReadLater

`studyhub-domain/src/main/java/com/studyhub/domain/model/UserReadLater.java:1`

`private String id;`; `private Long userId;`; `private Integer itemKind;`; `private String refId;`; `private String title;`; `private String sourceLabel;`; `private String targetUrl;`; `private Boolean isExternal;`; `private LocalDateTime createdAt;`

### AdminAnnouncementQuery

`studyhub-app/src/main/java/com/studyhub/app/dto/admin/AdminAnnouncementQuery.java:1`

`private String keyword;`

### AdminCircleQuery

`studyhub-app/src/main/java/com/studyhub/app/dto/admin/AdminCircleQuery.java:1`

`private String keyword;`; `private String category;`; `private String status;`

### AdminCircleVO

`studyhub-app/src/main/java/com/studyhub/app/dto/admin/AdminCircleVO.java:1`

`private String id;`; `private String name;`; `private String category;`; `private String description;`; `private Long ownerId;`; `private String ownerName;`; `private String joinPolicy;`; `private String status;`; `private int memberCount;`; `private int topicCount;`; `private Boolean recommended;`; `private List<AdminJoinRequestVO> pendingRequests;`

### AdminDocumentQuery

`studyhub-app/src/main/java/com/studyhub/app/dto/admin/AdminDocumentQuery.java:1`

`private String keyword;`; `private String status;`; `private String category;`

### AdminDocumentVO

`studyhub-app/src/main/java/com/studyhub/app/dto/admin/AdminDocumentVO.java:1`

`private String id;`; `private String title;`; `private String authorName;`; `private String category;`; `private String status;`; `private long attachmentCount;`; `private long archiveCount;`; `private Boolean aiIndexed;`; `private int viewCount;`; `private LocalDateTime updatedAt;`

### AdminHotNewsQuery

`studyhub-app/src/main/java/com/studyhub/app/dto/admin/AdminHotNewsQuery.java:1`

`private String status;`

### AdminJoinRequestVO

`studyhub-app/src/main/java/com/studyhub/app/dto/admin/AdminJoinRequestVO.java:1`

`private String id;`; `private String applicantName;`; `private String reason;`; `private LocalDateTime appliedAt;`

### AdminOfficialToolVO

`studyhub-app/src/main/java/com/studyhub/app/dto/admin/AdminOfficialToolVO.java:1`

`private String id;`; `private String name;`; `private String category;`; `private String tag;`; `private String url;`; `private Boolean isActive;`; `private Boolean enabled;`; `private Integer sortOrder;`

### AdminPortalToolQuery

`studyhub-app/src/main/java/com/studyhub/app/dto/admin/AdminPortalToolQuery.java:1`

`private String keyword;`

### AdminUserQuery

`studyhub-app/src/main/java/com/studyhub/app/dto/admin/AdminUserQuery.java:1`

`private String keyword;`; `private String role;`; `private String status;`

### AdminUserVO

`studyhub-app/src/main/java/com/studyhub/app/dto/admin/AdminUserVO.java:1`

`private Long id;`; `private String username;`; `private String displayName;`; `private String email;`; `private String avatar;`; `private String role;`; `private List<String> roleCodes;`; `private String status;`; `private LocalDateTime mutedUntil;`; `private long docCount;`; `private long topicCount;`; `private List<String> badges;`; `private LocalDateTime lastActiveAt;`

### AgentPolicyVO

`studyhub-app/src/main/java/com/studyhub/app/dto/admin/AgentPolicyVO.java:1`

`private String modelName;`; `private Integer maxBatchItems;`; `private Boolean autoTranslateZh;`; `private Boolean autoCirclePrompt;`; `private String blockedKeywords;`; `private LocalDateTime updatedAt;`

### AgentRunAcceptedVO

`studyhub-app/src/main/java/com/studyhub/app/dto/admin/AgentRunAcceptedVO.java:1`

`private String runId;`

### AsyncTaskAcceptedVO

`studyhub-app/src/main/java/com/studyhub/app/dto/admin/AsyncTaskAcceptedVO.java:1`

`private String jobId;`; `private String statusUrl;`

### AsyncTaskVO

`studyhub-app/src/main/java/com/studyhub/app/dto/admin/AsyncTaskVO.java:1`

`private String jobId;`; `private String type;`; `private String status;`; `private Integer progress;`; `private Integer attempt;`; `private Integer maxAttempts;`; `private LocalDateTime nextAttemptAt;`; `private LocalDateTime startedAt;`; `private LocalDateTime finishedAt;`; `private String errorCode;`; `private String errorMessage;`; `private JsonNode result;`; `private Long createdBy;`; `private LocalDateTime createdAt;`; `private LocalDateTime updatedAt;`

### DashboardVO

`studyhub-app/src/main/java/com/studyhub/app/dto/admin/DashboardVO.java:1`

`private long totalUsers;`; `private long totalDocuments;`; `private long publishedDocuments;`; `private long pendingReports;`; `private long activeCircles;`; `private long pendingRagTasks;`; `private long deadRagTasks;`; `private List<ReportVO> recentReports;`; `private List<HotNewsAgentLogVO> recentAgentRuns;`; `private List<HotNewsSourceVO> sourceStatus;`

### SaveAgentPolicyRequest

`studyhub-app/src/main/java/com/studyhub/app/dto/admin/SaveAgentPolicyRequest.java:1`

`private String modelName;` @NotBlank @Size(max = 100); `private Integer maxBatchItems;` @NotNull @Min(1) @Max(100); `private Boolean autoTranslateZh;` @NotNull; `private Boolean autoCirclePrompt;` @NotNull; `private String blockedKeywords;` @Size(max = 2000)

### SaveOfficialToolRequest

`studyhub-app/src/main/java/com/studyhub/app/dto/admin/SaveOfficialToolRequest.java:1`

`private String name;` @NotBlank() @Size(max = 100); `private String url;` @NotBlank() @Size(max = 500); `private String category;` @NotBlank @Pattern(regexp = "CHAT|CODING|UTILITY", ); `private String tag;` @Size(max = 64); `private Boolean isActive;`; `private Integer sortOrder;`

### UpdateAdminCircleRequest

`studyhub-app/src/main/java/com/studyhub/app/dto/admin/UpdateAdminCircleRequest.java:1`

`private Long ownerId;`; `private String joinPolicy;` @Pattern(regexp = "PUBLIC|APPROVAL", ); `private String status;` @Pattern(regexp = "ACTIVE|ARCHIVED", ); `private Boolean recommended;`

### UpdateDocumentStatusRequest

`studyhub-app/src/main/java/com/studyhub/app/dto/admin/UpdateDocumentStatusRequest.java:1`

`private String status;` @NotBlank @Pattern(regexp = "PUBLISHED|TAKEN_DOWN|DRAFT", ); `private String reason;` @NotBlank() @Size(max = 255, )

### UpdateHotNewsSourceRequest

`studyhub-app/src/main/java/com/studyhub/app/dto/admin/UpdateHotNewsSourceRequest.java:1`

`private Boolean enabled;` @NotNull; `private Integer intervalMinutes;` @NotNull @Min(1) @Max(1440)

### UpdateOfficialToolRequest

`studyhub-app/src/main/java/com/studyhub/app/dto/admin/UpdateOfficialToolRequest.java:1`

`private String name;` @Size(max = 100); `private String url;` @Size(max = 500); `private String category;` @Pattern(regexp = "CHAT|CODING|UTILITY", ); `private String tag;` @Size(max = 64); `private Boolean enabled;`; `private Integer sortOrder;`

### UpdateUserStatusRequest

`studyhub-app/src/main/java/com/studyhub/app/dto/admin/UpdateUserStatusRequest.java:1`

`private String status;` @NotBlank @Pattern(regexp = "ACTIVE|MUTED|BANNED", ); `private String reason;` @Size(max = 255, ); `private LocalDateTime mutedUntil;`

### AiChatMessageVO

`studyhub-app/src/main/java/com/studyhub/app/dto/ai/AiChatMessageVO.java:1`

`private String id;`; `private String sessionId;`; `private String role;`; `private String content;`; `private String citationsJson;`; `private Integer feedback;`; `private String modelName;`; `private Integer promptTokens;`; `private Integer completionTokens;`; `private Integer totalTokens;`; `private String usageSource;`; `private Integer llmLatencyMs;`; `private AiUsage usage;`; `private LocalDateTime createdAt;`

### AiChatSessionVO

`studyhub-app/src/main/java/com/studyhub/app/dto/ai/AiChatSessionVO.java:1`

`private String id;`; `private String title;`; `private String scope;`; `private LocalDateTime createdAt;`; `private LocalDateTime updatedAt;`

### AiSummaryJobVO

`studyhub-app/src/main/java/com/studyhub/app/dto/ai/AiSummaryJobVO.java:1`

`private String jobId;`; `private String type;`; `private String status;`; `private Integer progress;`; `private Integer attempt;`; `private Integer maxAttempts;`; `private String errorCode;`; `private String errorMessage;`; `private String targetType;`; `private String targetId;`; `private String sourceVersion;`; `private String summaryStatus;`; `private String summaryMd;`; `private AiUsage usage;`; `private LocalDateTime createdAt;`; `private LocalDateTime updatedAt;`

### AiSummaryVO

`studyhub-app/src/main/java/com/studyhub/app/dto/ai/AiSummaryVO.java:1`

`private String targetType;`; `private String targetId;`; `private String sourceVersion;`; `private String summaryMd;`; `private String status;`; `private AiUsage usage;`; `private LocalDateTime createdAt;`

### ChatRequest

`studyhub-app/src/main/java/com/studyhub/app/dto/ai/ChatRequest.java:1`

`private String message;` @NotBlank() @Size(max = 4000, )

### CreateAiSummaryRequest

`studyhub-app/src/main/java/com/studyhub/app/dto/ai/CreateAiSummaryRequest.java:1`

`private String targetType;` @NotBlank(); `private String targetId;` @NotBlank() @Size(max = 64, )

### CreateSessionRequest

`studyhub-app/src/main/java/com/studyhub/app/dto/ai/CreateSessionRequest.java:1`

`private String title;` @Size(max = 100, ); `private String scope = "ALL";`

### FeedbackRequest

`studyhub-app/src/main/java/com/studyhub/app/dto/ai/FeedbackRequest.java:1`

`private int feedback;` @Min(value = 0, ) @Max(value = 2, )

### HotNewsAgentLogVO

`studyhub-app/src/main/java/com/studyhub/app/dto/ai/HotNewsAgentLogVO.java:1`

`private String id;`; `private String triggeredBy;`; `private LocalDateTime startedAt;`; `private Integer durationMs;`; `private Integer fetchedRaw;`; `private Integer publishedCount;`; `private Integer tokensUsed;`; `private String modelName;`; `private Integer promptTokens;`; `private Integer completionTokens;`; `private Integer totalTokens;`; `private String usageSource;`; `private Integer llmLatencyMs;`; `private String status;`; `private String message;`

### OrganizeDocumentVO

`studyhub-app/src/main/java/com/studyhub/app/dto/ai/OrganizeDocumentVO.java:1`

`private String suggestedTitle;`; `private String suggestedSummary;`; `private String suggestedCategory;`; `private List<String> suggestedTags;`; `private String contentMd;`; `private AiUsage usage;`

### SpeedReadRequest

`studyhub-app/src/main/java/com/studyhub/app/dto/ai/SpeedReadRequest.java:1`

`private String newsId;` @NotBlank(); `private String title;` @NotBlank(); `private String url;`

### AttachmentAccessVO

`studyhub-app/src/main/java/com/studyhub/app/dto/attachment/AttachmentAccessVO.java:1`

`private String objectKey;`; `private String fileName;`; `private String mimeType;`; `private Long sizeBytes;`; `private String sha256;`; `private Boolean requiresAuth;`

### AttachmentVO

`studyhub-app/src/main/java/com/studyhub/app/dto/attachment/AttachmentVO.java:1`

`private String id;`; `private String docId;`; `private String fileName;`; `private String ext;`; `private String mimeType;`; `private Long sizeBytes;`; `private String sha256;`; `private String kind;`; `private String description;`; `private Integer downloadCount;`; `private Boolean requiresAuth;`

### ChunkUploadResponse

`studyhub-app/src/main/java/com/studyhub/app/dto/attachment/ChunkUploadResponse.java:1`

`private String uploadId;`; `private int chunkIndex;`; `private boolean received;`; `private boolean duplicate;`; `private String sha256;`

### InitUploadRequest

`studyhub-app/src/main/java/com/studyhub/app/dto/attachment/InitUploadRequest.java:1`

`private String fileName;` @NotBlank() @Size(max = 255, ); `private long sizeBytes;` @Positive(); `private String sha256;`; `private String mimeType;`; `private String description;` @Size(max = 255, ); `private String docId;` @NotBlank() @Size(max = 64, )

### InitUploadResponse

`studyhub-app/src/main/java/com/studyhub/app/dto/attachment/InitUploadResponse.java:1`

`private boolean instantUpload;`; `private String uploadId;`; `private int chunkSizeBytes;`; `private int totalChunks;`; `private List<Integer> uploadedChunks;`; `private long receivedBytes;`; `private LocalDateTime expiresAt;`; `private String status;`; `private AttachmentVO attachment;`

### UploadImagesResponse

`studyhub-app/src/main/java/com/studyhub/app/dto/attachment/UploadImagesResponse.java:1`

`private List<String> urls;`

### UploadStatusResponse

`studyhub-app/src/main/java/com/studyhub/app/dto/attachment/UploadStatusResponse.java:1`

`private String uploadId;`; `private int totalChunks;`; `private List<Integer> uploadedChunks;`; `private long receivedBytes;`; `private long totalBytes;`; `private LocalDateTime expiresAt;`; `private String status;`

### AssignRoleRequest

`studyhub-app/src/main/java/com/studyhub/app/dto/auth/AssignRoleRequest.java:1`

`private List<String> roleCodes;` @NotEmpty()

### AuthUserVO

`studyhub-app/src/main/java/com/studyhub/app/dto/auth/AuthUserVO.java:1`

`private Long id;`; `private String username;`; `private String displayName;`; `private String email;`; `private String role;`; `private List<String> roles;`; `private List<String> permissions;`; `private Integer status;`; `private String avatar;`; `private String title;`; `private String bio;`; `private List<String> interests;`; `private Integer streakDays;`; `private Boolean checkedInToday;`

### ChangePasswordRequest

`studyhub-app/src/main/java/com/studyhub/app/dto/auth/ChangePasswordRequest.java:1`

`private String currentPassword;` @NotBlank(); `private String newPassword;` @NotBlank() @Size(min = 6, max = 64, )

### LoginLogVO

`studyhub-app/src/main/java/com/studyhub/app/dto/auth/LoginLogVO.java:1`

`private Long id;`; `private String username;`; `private Integer loginType;`; `private Integer status;`; `private String failReason;`; `private String clientIp;`; `private String userAgent;`; `private LocalDateTime loginAt;`

### LoginRequest

`studyhub-app/src/main/java/com/studyhub/app/dto/auth/LoginRequest.java:1`

`private String account;` @NotBlank(); `private String password;` @NotBlank(); `private String deviceInfo;`

### LogoutRequest

`studyhub-app/src/main/java/com/studyhub/app/dto/auth/LogoutRequest.java:1`

`private String refreshToken;`

### PermissionVO

`studyhub-app/src/main/java/com/studyhub/app/dto/auth/PermissionVO.java:1`

`private Long id;`; `private String permCode;`; `private String permName;`; `private String module;`; `private String description;`

### RefreshTokenRequest

`studyhub-app/src/main/java/com/studyhub/app/dto/auth/RefreshTokenRequest.java:1`

`private String refreshToken;`; `private String deviceInfo;`

### RegisterRequest

`studyhub-app/src/main/java/com/studyhub/app/dto/auth/RegisterRequest.java:1`

`private String username;` @NotBlank() @Size(min = 3, max = 32, ) @Pattern(regexp = "^[a-zA-Z0-9_]+$", ); `private String displayName;` @NotBlank() @Size(max = 64, ); `private String email;` @NotBlank() @Email(); `private String password;` @NotBlank() @Size(min = 6, max = 64, )

### RoleVO

`studyhub-app/src/main/java/com/studyhub/app/dto/auth/RoleVO.java:1`

`private Long id;`; `private String roleCode;`; `private String roleName;`; `private String description;`; `private Boolean isSystem;`; `private Integer status;`

### TokenResponse

`studyhub-app/src/main/java/com/studyhub/app/dto/auth/TokenResponse.java:1`

`private String accessToken;`; `private String refreshToken;` @JsonIgnore; `private String tokenType;`; `private long expiresIn;`; `private AuthUserVO user;`

### CircleJoinRequestVO

`studyhub-app/src/main/java/com/studyhub/app/dto/circle/CircleJoinRequestVO.java:1`

`private String id;`; `private String circleId;`; `private Long applicantId;`; `private String applicantName;`; `private String applicantAvatar;`; `private String reason;`; `private String status;`; `private LocalDateTime createdAt;`

### CircleQueryRequest

`studyhub-app/src/main/java/com/studyhub/app/dto/circle/CircleQueryRequest.java:1`

`private String category;`; `private Boolean recommended;`; `private boolean joinedOnly = false;`

### CircleVO

`studyhub-app/src/main/java/com/studyhub/app/dto/circle/CircleVO.java:1`

`private String id;`; `private String name;`; `private String slug;`; `private String category;`; `private String joinPolicy;`; `private String status;`; `private String description;`; `private String avatarUrl;`; `private Long ownerId;`; `private String ownerName;`; `private Integer memberCount;`; `private Integer topicCount;`; `private Boolean recommended;`; `private List<String> rules;`; `private Boolean joined;`; `private Boolean hasPendingRequest;`; `private LocalDateTime createdAt;`

### CreateCircleRequest

`studyhub-app/src/main/java/com/studyhub/app/dto/circle/CreateCircleRequest.java:1`

`private String name;` @NotBlank() @Size(max = 80, ); `private String category;` @NotBlank(); `private String joinPolicy;` @NotBlank(); `private String description;` @Size(max = 500, ); `private String avatarUrl;`; `private List<String> rules;` @Size(max = 10, )

### CreateTopicRequest

`studyhub-app/src/main/java/com/studyhub/app/dto/circle/CreateTopicRequest.java:1`

`private String kind;` @NotBlank(); `private String title;` @NotBlank() @Size(max = 150, ); `private String contentMd;` @NotBlank(); `private List<String> tags;` @Size(max = 5, ); `private String relatedDocId;`; `private List<String> images;`

### JoinRequestBody

`studyhub-app/src/main/java/com/studyhub/app/dto/circle/JoinRequestBody.java:1`

`private String reason;` @Size(max = 300, )

### ModerateTopicRequest

`studyhub-app/src/main/java/com/studyhub/app/dto/circle/ModerateTopicRequest.java:1`

`private Boolean isPinned;`; `private Boolean isEssence;`

### ReviewJoinRequest

`studyhub-app/src/main/java/com/studyhub/app/dto/circle/ReviewJoinRequest.java:1`

`private Boolean approved;` @NotNull(); `private String reviewNote;` @Size(max = 255, )

### TopicQueryRequest

`studyhub-app/src/main/java/com/studyhub/app/dto/circle/TopicQueryRequest.java:1`

`private String circleId;`; `private String kind = "ALL";`

### TopicVO

`studyhub-app/src/main/java/com/studyhub/app/dto/circle/TopicVO.java:1`

`private String id;`; `private String circleId;`; `private String circleName;`; `private Long authorId;`; `private String authorName;`; `private String authorAvatar;`; `private String kind;`; `private String title;`; `private String contentMd;`; `private List<String> tags;`; `private String relatedDocId;`; `private List<String> images;`; `private Boolean isPinned;`; `private Boolean isEssence;`; `private Integer likeCount;`; `private Integer replyCount;`; `private LocalDateTime createdAt;`

### UpdateCirclePolicyRequest

`studyhub-app/src/main/java/com/studyhub/app/dto/circle/UpdateCirclePolicyRequest.java:1`

`private String joinPolicy;` @NotBlank()

### CommentVO

`studyhub-app/src/main/java/com/studyhub/app/dto/comment/CommentVO.java:1`

`private String id;`; `private String parentId;`; `private Long authorId;`; `private String authorName;`; `private String authorAvatar;`; `private Long replyToUserId;`; `private String replyToUserName;`; `private String content;`; `private Integer likeCount;`; `private LocalDateTime createdAt;`; `private List<CommentVO> replies;`

### CreateCommentRequest

`studyhub-app/src/main/java/com/studyhub/app/dto/comment/CreateCommentRequest.java:1`

`private String parentId;`; `private Long replyToUserId;`; `private String content;` @NotBlank() @Size(max = 2000, )

### DictItemVO

`studyhub-app/src/main/java/com/studyhub/app/dto/dict/DictItemVO.java:1`

`private Long id;`; `private String dictType;`; `private Integer dictSort;`; `private String dictLabel;`; `private Integer dictValue;`; `private String cssClass;`; `private Boolean isDefault;`; `private Integer status;`; `private String remark;`

### SaveDictItemRequest

`studyhub-app/src/main/java/com/studyhub/app/dto/dict/SaveDictItemRequest.java:1`

`private String dictLabel;` @NotBlank() @Size(max = 100, ); `private Integer dictSort = 0;` @Min(value = 0, ); `private String cssClass = "";` @Size(max = 64, ); `private Boolean isDefault = false;`; `private Integer status = 0;` @Min(value = 0, ) @Max(value = 1, ); `private String remark = "";` @Size(max = 255, )

### DocumentDetailVO

`studyhub-app/src/main/java/com/studyhub/app/dto/doc/DocumentDetailVO.java:1`

`private String id;`; `private Long authorId;`; `private String authorName;`; `private String authorAvatar;`; `private String title;`; `private String summary;`; `private String aiSummary;`; `private String contentMd;`; `private String category;`; `private List<String> tags;`; `private List<AttachmentVO> attachments;`; `private String status;`; `private Boolean aiIndexed;`; `private Integer viewCount;`; `private Integer likeCount;`; `private Integer commentCount;`; `private Boolean isLiked;`; `private Boolean isSaved;`; `private LocalDateTime createdAt;`; `private LocalDateTime updatedAt;`

### DocumentListItemVO

`studyhub-app/src/main/java/com/studyhub/app/dto/doc/DocumentListItemVO.java:1`

`private String id;`; `private Long authorId;`; `private String authorName;`; `private String authorAvatar;`; `private String title;`; `private String summary;`; `private String category;`; `private List<String> tags;`; `private String status;`; `private Boolean aiIndexed;`; `private Integer viewCount;`; `private Integer likeCount;`; `private Integer commentCount;`; `private Boolean isLiked;`; `private Boolean isSaved;`; `private LocalDateTime updatedAt;`

### DocumentQueryRequest

`studyhub-app/src/main/java/com/studyhub/app/dto/doc/DocumentQueryRequest.java:1`

`private String category;`; `private String keyword;`; `private String status;`

### DocumentRevisionDetailVO

`studyhub-app/src/main/java/com/studyhub/app/dto/doc/DocumentRevisionDetailVO.java:1`

`record DocumentRevisionDetailVO(DocumentRevisionSummaryVO version, String summary, String category, List<String> tags, String contentMd)`

### DocumentRevisionSummaryVO

`studyhub-app/src/main/java/com/studyhub/app/dto/doc/DocumentRevisionSummaryVO.java:1`

`record DocumentRevisionSummaryVO(long revision, String title, String status, String origin, Long editorId, LocalDateTime savedAt)`

### ReactionStateVO

`studyhub-app/src/main/java/com/studyhub/app/dto/doc/ReactionStateVO.java:1`

`private String docId;`; `private Boolean isLiked;`; `private Boolean isSaved;`; `private Integer likeCount;`

### RestoredDocumentVO

`studyhub-app/src/main/java/com/studyhub/app/dto/doc/RestoredDocumentVO.java:1`

`record RestoredDocumentVO(String id, String status)`

### SaveDocumentRequest

`studyhub-app/src/main/java/com/studyhub/app/dto/doc/SaveDocumentRequest.java:1`

`private String title;` @NotBlank() @Size(max = 150, ); `private String summary;` @Size(max = 500, ); `private String category;` @NotBlank(); `private List<String> tags;` @Size(max = 5, ); `private String status;` @NotBlank(); `private String contentMd;` @NotBlank()

### TrashedDocumentVO

`studyhub-app/src/main/java/com/studyhub/app/dto/doc/TrashedDocumentVO.java:1`

`record TrashedDocumentVO(String id, Long authorId, String title, String previousStatus, String currentStatus, Instant deletedAt, Instant purgeAt, boolean canManage)`

### AnnouncementVO

`studyhub-app/src/main/java/com/studyhub/app/dto/governance/AnnouncementVO.java:1`

`private Long id;`; `private String badge;`; `private String content;`; `private String linkText;`; `private String linkUrl;`; `private Boolean isActive;`; `private Long updatedBy;`; `private LocalDateTime updatedAt;`

### AuditLogQueryRequest

`studyhub-app/src/main/java/com/studyhub/app/dto/governance/AuditLogQueryRequest.java:1`

`private String actionType;`; `private Long operatorId;`; `private LocalDateTime from;`; `private LocalDateTime to;`

### AuditLogVO

`studyhub-app/src/main/java/com/studyhub/app/dto/governance/AuditLogVO.java:1`

`private String id;`; `private Long operatorId;`; `private String operatorName;`; `private String actionType;`; `private String target;`; `private String detail;`; `private String clientIp;`; `private LocalDateTime createdAt;`

### ReportQueryRequest

`studyhub-app/src/main/java/com/studyhub/app/dto/governance/ReportQueryRequest.java:1`

`private String status = "ALL";`; `private String targetType;`

### ReportVO

`studyhub-app/src/main/java/com/studyhub/app/dto/governance/ReportVO.java:1`

`private String id;`; `private Long reporterId;`; `private String reporterName;`; `private String targetType;`; `private String targetId;`; `private String targetTitle;`; `private String targetAuthorName;`; `private String reason;`; `private String detail;`; `private String snapshot;`; `private String status;`; `private Long resolverId;`; `private String resolutionNote;`; `private LocalDateTime createdAt;`; `private LocalDateTime resolvedAt;`

### ResolveReportRequest

`studyhub-app/src/main/java/com/studyhub/app/dto/governance/ResolveReportRequest.java:1`

`private String action;` @NotBlank() @Pattern(regexp = "TAKEDOWN|WARN|IGNORE", ); `private String resolutionNote;` @NotBlank() @Size(max = 300, )

### SaveAnnouncementRequest

`studyhub-app/src/main/java/com/studyhub/app/dto/governance/SaveAnnouncementRequest.java:1`

`private String badge;` @NotBlank() @Size(max = 32, ); `private String content;` @NotBlank() @Size(max = 300, ); `private String linkText;` @Size(max = 32, ); `private String linkUrl;` @Size(max = 255, ); `private Boolean isActive = true;`

### SubmitReportRequest

`studyhub-app/src/main/java/com/studyhub/app/dto/governance/SubmitReportRequest.java:1`

`private String targetType;` @NotBlank(); `private String targetId;` @NotBlank(); `private String reason;` @NotBlank() @Size(max = 64, ); `private String detail;` @Size(max = 300, )

### ApplyCreatorRequest

`studyhub-app/src/main/java/com/studyhub/app/dto/growth/ApplyCreatorRequest.java:1`

`private String specialty;` @NotBlank() @Size(max = 100, ); `private String sampleDocUrl = "";` @Size(max = 255, ); `private String reason = "";` @Size(max = 500, )

### CheckinVO

`studyhub-app/src/main/java/com/studyhub/app/dto/growth/CheckinVO.java:1`

`private boolean checkedInToday;`; `private int streakDays;`; `private boolean alreadyCheckedIn;`

### CreatorApplicationVO

`studyhub-app/src/main/java/com/studyhub/app/dto/growth/CreatorApplicationVO.java:1`

`private Long id;`; `private Long userId;`; `private String username;`; `private String displayName;`; `private String avatar;`; `private String specialty;`; `private String sampleDocUrl;`; `private String reason;`; `private String status;`; `private String reviewNote;`; `private LocalDateTime reviewedAt;`; `private LocalDateTime createdAt;`

### CreatorStatusVO

`studyhub-app/src/main/java/com/studyhub/app/dto/growth/CreatorStatusVO.java:1`

`private String currentRole;`; `private boolean authorOrAdmin;`; `private int publishedDocCount;`; `private int totalLikes;`; `private int requiredDocs;`; `private int requiredLikes;`; `private boolean eligibleForAutoUpgrade;`; `private CreatorApplicationVO latestApplication;`

### GrantBadgeRequest

`studyhub-app/src/main/java/com/studyhub/app/dto/growth/GrantBadgeRequest.java:1`

`private Long userId;` @NotNull(); `private String badgeCode;` @NotBlank(); `private String reason;` @Size(max = 200, )

### HonorBadgeVO

`studyhub-app/src/main/java/com/studyhub/app/dto/growth/HonorBadgeVO.java:1`

`private String code;`; `private String name;`; `private String description;`; `private String category;`; `private String tier;`; `private String imagePath;`; `private Integer currentValue;`; `private Integer targetValue;`; `private Boolean isUnlocked;`; `private LocalDateTime unlockedAt;`; `private Boolean isPinned;`; `private Integer pinOrder;`; `private Boolean isManual;`

### PinBadgesRequest

`studyhub-app/src/main/java/com/studyhub/app/dto/growth/PinBadgesRequest.java:1`

`private List<String> badgeCodes;` @Size(max = 3, )

### PinnedBadgeVO

`studyhub-app/src/main/java/com/studyhub/app/dto/growth/PinnedBadgeVO.java:1`

`record PinnedBadgeVO(String code, String name, String description, String tier, String imagePath, LocalDateTime unlockedAt)`

### ReadLaterRequest

`studyhub-app/src/main/java/com/studyhub/app/dto/growth/ReadLaterRequest.java:1`

`private String itemKind;` @NotBlank(); `private String refId;` @NotBlank() @Size(max = 64, ); `private String title;` @NotBlank() @Size(max = 200, ); `private String sourceLabel;` @Size(max = 100, ); `private String targetUrl;` @NotBlank() @Size(max = 512, ); `private Boolean isExternal = false;`

### ReadLaterVO

`studyhub-app/src/main/java/com/studyhub/app/dto/growth/ReadLaterVO.java:1`

`private String id;`; `private String itemKind;`; `private String refId;`; `private String title;`; `private String sourceLabel;`; `private String targetUrl;`; `private Boolean isExternal;`; `private LocalDateTime createdAt;`

### ReviewCreatorApplicationRequest

`studyhub-app/src/main/java/com/studyhub/app/dto/growth/ReviewCreatorApplicationRequest.java:1`

`private Boolean approved;` @NotNull(); `private String reviewNote = "";` @Size(max = 255, )

### NotificationQueryRequest

`studyhub-app/src/main/java/com/studyhub/app/dto/notification/NotificationQueryRequest.java:1`

`private String category = "ALL";`; `private boolean unreadOnly = false;`

### NotificationVO

`studyhub-app/src/main/java/com/studyhub/app/dto/notification/NotificationVO.java:1`

`private String id;`; `private Long actorId;`; `private String actorName;`; `private String actorAvatar;`; `private String category;`; `private String eventType;`; `private String title;`; `private String contentPreview;`; `private String targetRoute;`; `private Boolean isRead;`; `private LocalDateTime createdAt;`

### UnreadCountVO

`studyhub-app/src/main/java/com/studyhub/app/dto/notification/UnreadCountVO.java:1`

`private long total;`; `private Map<String, Long> byCategory;`

### CreateCustomToolRequest

`studyhub-app/src/main/java/com/studyhub/app/dto/portal/CreateCustomToolRequest.java:1`

`private String name;` @NotBlank() @Size(max = 64, ); `private String category;` @NotBlank(); `private String tag;` @Size(max = 32, ); `private String description;` @Size(max = 255, ); `private String url;` @NotBlank() @Size(max = 512, )

### HotNewsItemVO

`studyhub-app/src/main/java/com/studyhub/app/dto/portal/HotNewsItemVO.java:1`

`private String id;`; `private String sourceKey;`; `private String sourceLabel;`; `private String title;`; `private String aiSummary;`; `private String tag;`; `private String heatText;`; `private String url;`; `private Boolean isPinned;`; `private Boolean isBlocked;`; `private Boolean inReadLater;`; `private LocalDateTime publishedAt;`

### HotNewsSourceVO

`studyhub-app/src/main/java/com/studyhub/app/dto/portal/HotNewsSourceVO.java:1`

`private String id;`; `private String name;`; `private String key;`; `private String sourceKey;`; `private String sourceType;`; `private String sourceUrl;`; `private Integer maxItems;`; `private Boolean enabled;`; `private Integer intervalMinutes;`; `private LocalDateTime lastSyncAt;`; `private String lastStatus;`; `private String lastError;`; `private Integer fetchedCount;`

### ModerateHotNewsRequest

`studyhub-app/src/main/java/com/studyhub/app/dto/portal/ModerateHotNewsRequest.java:1`

`private Boolean isPinned;`; `private Boolean isBlocked;`

### PortalToolsResponse

`studyhub-app/src/main/java/com/studyhub/app/dto/portal/PortalToolsResponse.java:1`

`private List<String> pinnedToolIds;`; `private List<PortalToolVO> items;`

### PortalToolVO

`studyhub-app/src/main/java/com/studyhub/app/dto/portal/PortalToolVO.java:1`

`private String id;`; `private String name;`; `private String category;`; `private String tag;`; `private String description;`; `private String url;`; `private Boolean enabled;`; `private Boolean isCustom;`; `private Boolean isPinned;`; `private Integer sortOrder;`


## 附录 E. Service、端口与基础设施方法索引

本附录是导航索引，业务结论以正文追踪的调用链为准，不把方法存在等同功能可用。


### studyhub-ai/app/config.py

- L77 `def validate_internal_token(cls, value: str) -> str:`

### studyhub-ai/app/main.py

- L53 `def require_internal_token(api_key: str | None = Security(internal_api_key_header)) -> str:`
- L126 `def validate_categories(self):`
- L154 `def validate_target_input(self):`
- L167 `def _decode_organize_content(content_base64: str) -> bytes:`
- L184 `async def health() -> dict:`
- L188 `async def _encode_graph_events(events) -> AsyncIterator[str]:`
- L194 `async def rag_stats() -> dict:`
- L199 `def sync_document(req: SyncDocRequest) -> dict:`
- L205 `async def search_rag(req: RagSearchRequest) -> list[RagHit]:`
- L212 `async def chat_stream(req: ChatStreamRequest) -> StreamingResponse:`
- L231 `async def speed_read_stream(req: SpeedReadRequest) -> StreamingResponse:`
- L245 `async def collect_external_hot_news(req: HotNewsCollectRequest) -> dict:`
- L255 `async def organize_document(req: OrganizeDocRequest) -> dict:`
- L273 `async def summarize_target(req: SummarizeRequest) -> dict:`

### studyhub-ai/app/observability.py

- L20 `def get_request_id() -> str | None:`
- L24 `def normalize_or_generate(value: str | None) -> str:`
- L30 `def _redact(value: str) -> str:`
- L39 `def filter(self, record: logging.LogRecord) -> bool:`
- L45 `def format(self, record: logging.LogRecord) -> str:`
- L62 `def __init__(self, app: Callable[..., Awaitable[None]]) -> None:`
- L65 `async def __call__(self, scope: dict, receive: Callable, send: Callable) -> None:`
- L80 `async def send_with_request_id(message: dict) -> None:`
- L114 `def configure_logging() -> None:`

### studyhub-ai/app/prompts.py

- L31 `def build_reference_context(citations: Iterable[dict]) -> str:`
- L39 `def build_chat_prompt(message: str, context_text: str = "") -> str:`
- L45 `def build_speed_read_prompt(title: str, url: str) -> str:`
- L49 `def build_organize_prompt(`
- L62 `def build_summary_prompt(target_type: str, payload: dict, max_chars: int) -> str:`

### studyhub-ai/app/services/doc_parser.py

- L27 `def _load_category_rules() -> dict[str, list[str]]:`
- L35 `def extract_text_from_upload(filename: str, raw_bytes: bytes) -> str:`
- L51 `def _organize_from_text(`
- L89 `def _parse_and_build_fallback(`
- L99 `def organize_markdown_draft(`
- L109 `def build_organize_prompt(filename: str, raw_text: str, allowed_categories: list[str]) -> str:`
- L118 `def validate_organize_reply(`
- L149 `async def organize_markdown_draft_with_llm(`

### studyhub-ai/app/services/hot_news_crawler.py

- L39 `def __init__(self) -> None:`
- L44 `def handle_starttag(self, tag: str, attrs: list) -> None:`
- L48 `def handle_endtag(self, tag: str) -> None:`
- L52 `def handle_data(self, data: str) -> None:`
- L57 `def _clean_text(value: Any, limit: int) -> str:`
- L66 `def _public_addresses(hostname: str, port: int) -> list[str]:`
- L95 `def validate_public_url(url: str) -> str:`
- L110 `def normalize_url(url: str) -> str:`
- L124 `def normalize_published_at(value: Any) -> str:`
- L145 `def _rule_tag(text: str) -> str:`
- L158 `def _candidate(source: dict, title: Any, summary: Any, url: Any, heat: Any,`
- L177 `def _safe_error(exc: Exception) -> str:`
- L187 `async def _assert_public_peer(response: httpx.Response) -> None:`
- L205 `async def _fetch(client: httpx.AsyncClient, url: str) -> tuple[bytes, str]:`
- L230 `def _parse_hacker_news(source: dict, payload: Any) -> list[dict]:`
- L246 `async def _collect_hacker_news(client: httpx.AsyncClient, source: dict, max_items: int) -> list[dict]:`
- L254 `async def load(story_id: Any) -> list[dict]:`
- L271 `def _parse_github(source: dict, body: bytes) -> list[dict]:`
- L294 `def _parse_rss(source: dict, body: bytes) -> list[dict]:`
- L315 `async def _collect_source(client: httpx.AsyncClient, source: dict) -> list[dict]:`
- L328 `def _keyword_list(values: list[str] | str | None) -> list[str]:`
- L334 `def _is_blocked(item: dict, keywords: list[str]) -> bool:`
- L339 `def _deduplicate(items: list[dict]) -> list[dict]:`
- L353 `async def _enrich_with_llm(items: list[dict], limit: int,`
- L404 `async def collect_hot_news(sources: list[dict], blocked_keywords: list[str] | str | None = None,`

### studyhub-ai/app/services/llm_client.py

- L39 `def _token_count(value: Any) -> int | None:`
- L48 `def _metadata_value(metadata: Any, *names: str) -> Any:`
- L57 `def _provider_usage(metadata: Any, model: str, latency_ms: int) -> dict | None:`
- L81 `def unavailable_usage(model: str = "") -> dict:`
- L92 `def local_usage() -> dict:`
- L103 `def _estimate_tokens(text: str) -> int:`
- L112 `def estimate_usage(model: str, prompt: Any, completion: str, latency_ms: int) -> dict:`
- L127 `def aggregate_usage(usages: list[dict], model: str = "") -> dict:`
- L152 `def _looks_like_usage(data: dict) -> bool:`
- L167 `def _build_messages(`
- L186 `def _sse_event(event: str, data: dict) -> str:`
- L191 `def _extract_text(content: Any) -> str:`
- L208 `def _chat_model(base_url: str, api_key: str, model: str) -> ChatOpenAI:`
- L220 `async def _stream_langchain(`
- L255 `async def _stream_legacy_http(`
- L316 `async def _stream_openai_compatible(`
- L332 `def _providers() -> list[tuple[str, str, str, str]]:`
- L339 `async def stream_chat_events(`
- L429 `async def stream_chat_completion(`
- L440 `async def chat_completion_with_usage(`
- L487 `async def chat_completion_once(`

### studyhub-ai/app/services/rag_store.py

- L31 `def _tokenize(text: str, query: bool = False) -> Dict[str, int]:`
- L45 `def _sparse(text: str, query: bool = False) -> models.SparseVector:`
- L54 `def chunk_markdown(`
- L67 `def current_breadcrumb() -> str:`
- L111 `def _retrieval_window_size(top_k: int) -> int:`
- L121 `def __init__(self, db_path: Optional[str] = None, client=None, embedder=None) -> None:`
- L142 `def _connect(self) -> sqlite3.Connection:`
- L145 `def _ensure_collection(self):`
- L175 `def _embedding_model(self):`
- L186 `def _document_filter(self, doc_id: str, revision: Optional[models.Range] = None) -> models.Filter:`
- L192 `def _read_revision(self, doc_id: str) -> Optional[tuple[int, int]]:`
- L198 `def _lock_for_document(self, doc_id: str) -> threading.Lock:`
- L201 `def _build_points(self, doc_id: str, revision: int, title: str,`
- L231 `def _persist_revision(self, doc_id: str, revision: int,`
- L250 `def _compensate_new_chunks(self, client, doc_id: str, revision: int) -> None:`
- L260 `def sync(self, doc_id: str, revision: int, published: bool, title: str = "",`
- L299 `def stats(self) -> dict:`
- L306 `def search(self, query: str, top_k: int = 3, doc_id: Optional[str] = None,`

### studyhub-ai/app/services/sse.py

- L6 `def sse_event(event: str, data: dict) -> str:`
- L10 `def encode_event(event) -> str:`

### studyhub-ai/app/services/workflows/chat_graph.py

- L20 `async def complete_chat(state: ChatState, config: RunnableConfig) -> dict[str, Any]:`
- L32 `def build_chat_graph():`
- L43 `async def stream_chat_events_graph(`

### studyhub-ai/app/services/workflows/organize_graph.py

- L24 `async def parse_node(state: OrganizeState) -> dict:`
- L35 `async def llm_node(state: OrganizeState) -> dict:`
- L46 `async def validate_node(state: OrganizeState) -> dict:`
- L57 `def build_organize_graph():`
- L72 `async def organize_document_graph(`

### studyhub-ai/app/services/workflows/rag_search_graph.py

- L20 `async def search_node(state: RagState) -> dict:`
- L27 `def build_rag_search_graph():`
- L38 `async def search_rag_graph(query: str, limit: int = 10, doc_id: str | None = None,`

### studyhub-ai/app/services/workflows/speed_read_graph.py

- L10 `def build_speed_read_graph():`
- L21 `async def stream_speed_read_events_graph(title: str, url: str):`

### studyhub-ai/app/services/workflows/summary_graph.py

- L33 `def _take_text(value: Any, limit: int, remaining: int) -> str:`
- L38 `def _bounded_payload(target_type: str, title: str, content: str, items: list[dict]) -> dict:`
- L74 `def _local_summary(target_type: str, payload: dict, max_chars: int) -> str:`
- L97 `async def prepare_node(state: SummaryState) -> dict:`
- L109 `async def summarize_node(state: SummaryState) -> dict:`
- L123 `def build_summary_graph():`
- L136 `async def summarize_target_graph(`

### AiSummaryTaskListener

`studyhub-app/src/main/java/com/studyhub/app/service/AiSummaryTaskListener.java:1`

- L21 `void onDocumentPublished(DocumentPublishedEvent event)`

### AsyncTaskDispatcher

`studyhub-app/src/main/java/com/studyhub/app/service/AsyncTaskDispatcher.java:1`

- L26 `void dispatchDue()`

### AttachmentDownloadTicketService

`studyhub-app/src/main/java/com/studyhub/app/service/AttachmentDownloadTicketService.java:1`

- L43 `ResponseCookie issue(String attachmentId, AuthenticatedUser principal)`
- L69 `AuthenticatedUser resolveUser(String attachmentId, String ticket)`

### AuditLogRecorder

`studyhub-app/src/main/java/com/studyhub/app/service/AuditLogRecorder.java:1`

- L34 `void record(Long operatorId, String actionType, String target, Object before, Object after, String detail, String clientIp)`

### DocumentTrashCleanup

`studyhub-app/src/main/java/com/studyhub/app/service/DocumentTrashCleanup.java:1`

- L20 `void run()`

### DocumentTrashService

`studyhub-app/src/main/java/com/studyhub/app/service/DocumentTrashService.java:1`

- L48 `PageResult<TrashedDocumentVO> list(AuthenticatedUser user, boolean all, PageQuery query)`
- L59 `void moveToTrash(AuthenticatedUser user, String id)`
- L72 `RestoredDocumentVO restore(AuthenticatedUser user, String id, boolean adminView, String clientIp)`
- L85 `void requestPurge(AuthenticatedUser user, String id, boolean adminView, String clientIp)`
- L95 `void purgeDue(String id)`

### HonorBadgeActivityListener

`studyhub-app/src/main/java/com/studyhub/app/service/HonorBadgeActivityListener.java:1`

- L22 `void onDocumentPublished(DocumentPublishedEvent event)`
- L28 `void onHonorActivityChanged(HonorActivityChangedEvent event)`

### HonorBadgeProgressService

`studyhub-app/src/main/java/com/studyhub/app/service/HonorBadgeProgressService.java:1`

- L26 `void refresh(Long userId)`
- L31 `void refresh(Long userId, boolean topicPinnedByAnotherUser)`

### HotNewsCollectionScheduler

`studyhub-app/src/main/java/com/studyhub/app/service/HotNewsCollectionScheduler.java:1`

- L27 `void enqueueDueSources()`

### AdminServiceImpl

`studyhub-app/src/main/java/com/studyhub/app/service/impl/AdminServiceImpl.java:1`

- L82 `DashboardVO dashboard()`
- L105 `PageResult<AdminUserVO> listUsers(AdminUserQuery query)`
- L131 `AdminUserVO updateUserStatus(AuthenticatedUser admin, Long userId, UpdateUserStatusRequest request, String clientIp)`
- L175 `PageResult<AdminDocumentVO> listDocuments(AdminDocumentQuery query)`
- L187 `AdminDocumentVO updateDocumentStatus(AuthenticatedUser admin, String docId, UpdateDocumentStatusRequest request, String clientIp)`
- L214 `PageResult<AdminCircleVO> listCircles(AdminCircleQuery query)`
- L235 `AdminCircleVO createCircle(AuthenticatedUser admin, CreateCircleRequest request, String clientIp)`
- L246 `AdminCircleVO updateCircle(AuthenticatedUser admin, String circleId, UpdateAdminCircleRequest request, String clientIp)`
- L282 `CircleJoinRequestVO reviewJoinRequest(AuthenticatedUser admin, String circleId, String requestId, ReviewJoinRequest request, String clientIp)`

### AiServiceImpl

`studyhub-app/src/main/java/com/studyhub/app/service/impl/AiServiceImpl.java:1`

- L82 `List<AiChatSessionVO> listSessions(Long userId)`
- L89 `AiChatSessionVO createSession(Long userId, CreateSessionRequest request)`
- L111 `List<AiChatMessageVO> listMessages(Long userId, String sessionId)`
- L119 `void deleteSession(Long userId, String sessionId)`
- L125 `SseEmitter streamChat(Long userId, String sessionId, ChatRequest request)`
- L185 `void updateFeedback(Long userId, String messageId, int feedback)`
- L196 `SseEmitter streamSpeedRead(SpeedReadRequest request)`
- L210 `OrganizeDocumentVO organizeDocument(MultipartFile file)`
- L255 `PageResult<HotNewsAgentLogVO> listAgentLogs(PageQuery pageQuery)`
- L285 `AsyncTaskAcceptedVO reindexDocument(AuthenticatedUser admin, String docId, String clientIp, String idempotencyKey)`
- L298 `AsyncTaskAcceptedVO rebuildAllRagIndexes(AuthenticatedUser admin, String clientIp, String idempotencyKey)`

### AiSummaryServiceImpl

`studyhub-app/src/main/java/com/studyhub/app/service/impl/AiSummaryServiceImpl.java:1`

- L83 `void createDocumentSummaryTask(DocumentPublishedEvent event)`
- L101 `AsyncTaskAcceptedVO createSummary(AuthenticatedUser user, String targetType, String targetId, String idempotencyKey)`
- L128 `AiSummaryJobVO getSummaryJob(AuthenticatedUser user, String jobId)`
- L165 `AiSummaryVO getLatestCircleSummary(AuthenticatedUser user, String circleId)`
- L188 `void executeTask(AsyncTask task)`

### AsyncTaskServiceImpl

`studyhub-app/src/main/java/com/studyhub/app/service/impl/AsyncTaskServiceImpl.java:1`

- L36 `AsyncTask create(String type, Long createdBy, String idempotencyKey, String payloadJson, int maxAttempts)`
- L69 `Optional<AsyncTask> findById(String jobId)`
- L74 `AsyncTaskVO getTask(String jobId)`
- L81 `List<AsyncTask> claimDue(int limit)`
- L93 `void updateProgress(AsyncTask task, int progress)`
- L99 `void succeed(AsyncTask task, Object result)`
- L107 `void fail(AsyncTask task, String errorCode, String errorMessage)`

### AttachmentServiceImpl

`studyhub-app/src/main/java/com/studyhub/app/service/impl/AttachmentServiceImpl.java:1`

- L76 `UploadImagesResponse uploadInlineImages(AuthenticatedUser principal, MultipartFile[] files, String docId)`
- L143 `InitUploadResponse initChunkUpload(AuthenticatedUser principal, InitUploadRequest request)`
- L149 `InitUploadResponse initChunkUpload(AuthenticatedUser principal, InitUploadRequest request, String idempotencyKey)`
- L208 `ChunkUploadResponse uploadChunk(AuthenticatedUser principal, String uploadId, int chunkIndex, InputStream chunkStream)`
- L215 `ChunkUploadResponse uploadChunk(AuthenticatedUser principal, String uploadId, int chunkIndex, InputStream chunkStream, String chunkSha256)`
- L270 `UploadStatusResponse getUploadStatus(AuthenticatedUser principal, String uploadId)`
- L295 `AttachmentVO completeChunkUpload(AuthenticatedUser principal, String uploadId)`
- L366 `void cancelUpload(AuthenticatedUser principal, String uploadId)`
- L382 `AttachmentAccessVO getForPreview(String attId, AuthenticatedUser currentUser)`
- L393 `AttachmentAccessVO getForDownload(String attId, AuthenticatedUser currentUser)`
- L414 `InputStream openStream(String objectKey)`
- L419 `InputStream openRangeStream(String objectKey, long offset, long length)`
- L424 `void recordDownload(String attId)`
- L430 `void deleteAttachment(String attId, AuthenticatedUser principal)`
- L437 `void afterCommit()`
- L488 `void afterCompletion(int status)`
- L674 `void afterCommit()`

### AuthServiceImpl

`studyhub-app/src/main/java/com/studyhub/app/service/impl/AuthServiceImpl.java:1`

- L66 `TokenResponse login(LoginRequest request, String clientIp, String userAgent)`
- L96 `TokenResponse register(RegisterRequest request, String clientIp, String userAgent)`
- L135 `TokenResponse refresh(RefreshTokenRequest request, String clientIp, String userAgent)`
- L178 `void logout(AuthenticatedUser principal, String refreshToken)`
- L194 `AuthUserVO getCurrentUser(Long userId)`
- L202 `void changePassword(AuthenticatedUser principal, ChangePasswordRequest request)`
- L221 `PageResult<LoginLogVO> listMyLoginLogs(Long userId, PageQuery pageQuery)`

### CircleServiceImpl

`studyhub-app/src/main/java/com/studyhub/app/service/impl/CircleServiceImpl.java:1`

- L64 `PageResult<CircleVO> listCircles(CircleQueryRequest query, AuthenticatedUser currentUser)`
- L98 `CircleVO getCircleDetail(String circleId, AuthenticatedUser currentUser)`
- L105 `CircleVO createCircle(AuthenticatedUser principal, CreateCircleRequest request)`
- L141 `void joinCircle(Long userId, String circleId)`
- L156 `void leaveCircle(Long userId, String circleId)`
- L167 `CircleJoinRequestVO submitJoinRequest(Long userId, String circleId, JoinRequestBody body)`
- L214 `void cancelJoinRequest(Long userId, String circleId)`
- L221 `List<CircleJoinRequestVO> listJoinRequests(AuthenticatedUser principal, String circleId, String status)`
- L241 `CircleJoinRequestVO reviewJoinRequest(AuthenticatedUser principal, String circleId, String reqId, ReviewJoinRequest request)`
- L279 `CircleVO updatePolicy(AuthenticatedUser principal, String circleId, UpdateCirclePolicyRequest request)`

### CommentServiceImpl

`studyhub-app/src/main/java/com/studyhub/app/service/impl/CommentServiceImpl.java:1`

- L61 `List<CommentVO> listDocumentComments(String docId, AuthenticatedUser currentUser)`
- L74 `CommentVO createDocumentComment(AuthenticatedUser principal, String docId, CreateCommentRequest request)`
- L98 `List<CommentVO> listTopicComments(String topicId)`
- L106 `CommentVO createTopicComment(AuthenticatedUser principal, String topicId, CreateCommentRequest request)`
- L128 `void deleteComment(AuthenticatedUser principal, String commentId)`

### CreatorApplicationServiceImpl

`studyhub-app/src/main/java/com/studyhub/app/service/impl/CreatorApplicationServiceImpl.java:1`

- L51 `CreatorStatusVO getMyCreatorStatus(AuthenticatedUser principal)`
- L80 `CreatorApplicationVO applyForCreator(AuthenticatedUser principal, ApplyCreatorRequest request)`
- L110 `CreatorStatusVO autoUpgradeIfEligible(AuthenticatedUser principal)`
- L160 `List<CreatorApplicationVO> listApplications(String status)`
- L174 `CreatorApplicationVO reviewApplication(AuthenticatedUser admin, Long applicationId, ReviewCreatorApplicationRequest request, String clientIp)`

### DictServiceImpl

`studyhub-app/src/main/java/com/studyhub/app/service/impl/DictServiceImpl.java:1`

- L28 `List<DictItemVO> listActiveByType(String dictType)`
- L35 `List<String> listActiveLabelsByType(String dictType)`
- L42 `List<DictItemVO> listAllByType(String dictType)`
- L50 `DictItemVO createItem(AuthenticatedUser admin, String dictType, SaveDictItemRequest request, String clientIp)`
- L80 `DictItemVO updateItem(AuthenticatedUser admin, Long id, SaveDictItemRequest request, String clientIp)`

### DocumentServiceImpl

`studyhub-app/src/main/java/com/studyhub/app/service/impl/DocumentServiceImpl.java:1`

- L77 `PageResult<DocumentListItemVO> listDocuments(DocumentQueryRequest query, AuthenticatedUser currentUser)`
- L111 `PageResult<DocumentListItemVO> listMyDrafts(Long userId, PageQuery pageQuery)`
- L118 `DocumentDetailVO getDocumentDetail(String docId, AuthenticatedUser currentUser)`
- L136 `DocumentDetailVO createDocument(AuthenticatedUser principal, SaveDocumentRequest request)`
- L151 `DocumentDetailVO updateDocument(AuthenticatedUser principal, String docId, SaveDocumentRequest request)`
- L205 `DocumentDetailVO restoreRevision(AuthenticatedUser principal, String docId, long revision)`
- L223 `PageResult<DocumentRevisionSummaryVO> listRevisions(AuthenticatedUser principal, String docId, PageQuery query)`
- L232 `DocumentRevisionDetailVO getRevision(AuthenticatedUser principal, String docId, long revision)`
- L240 `void deleteDocument(AuthenticatedUser principal, String docId)`
- L246 `ReactionStateVO likeDocument(Long userId, String docId)`
- L255 `ReactionStateVO unlikeDocument(Long userId, String docId)`
- L263 `ReactionStateVO saveDocument(Long userId, String docId)`
- L270 `ReactionStateVO unsaveDocument(Long userId, String docId)`

### GovernanceServiceImpl

`studyhub-app/src/main/java/com/studyhub/app/service/impl/GovernanceServiceImpl.java:1`

- L71 `ReportVO submitReport(Long reporterId, SubmitReportRequest request)`
- L91 `List<AnnouncementVO> listActiveAnnouncements()`
- L96 `PageResult<ReportVO> listReports(ReportQueryRequest query)`
- L118 `ReportVO resolveReport(AuthenticatedUser admin, String reportId, ResolveReportRequest request, String clientIp)`
- L164 `PageResult<AnnouncementVO> listAllAnnouncements(AdminAnnouncementQuery query)`
- L172 `AnnouncementVO createAnnouncement(AuthenticatedUser admin, SaveAnnouncementRequest request, String clientIp)`
- L191 `AnnouncementVO updateAnnouncement(AuthenticatedUser admin, Long id, SaveAnnouncementRequest request, String clientIp)`
- L214 `PageResult<AuditLogVO> listAuditLogs(AuditLogQueryRequest query)`

### HotNewsAgentServiceImpl

`studyhub-app/src/main/java/com/studyhub/app/service/impl/HotNewsAgentServiceImpl.java:1`

- L58 `AgentPolicyVO getPolicy()`
- L65 `AgentPolicyVO updatePolicy(AuthenticatedUser admin, SaveAgentPolicyRequest request, String clientIp)`
- L86 `AsyncTaskAcceptedVO startRun(AuthenticatedUser admin, String clientIp, String idempotencyKey)`
- L92 `AsyncTaskAcceptedVO startAutomaticRun(List<String> sourceKeys, String idempotencyKey)`
- L122 `void executeTask(AsyncTask task)`

### NotificationServiceImpl

`studyhub-app/src/main/java/com/studyhub/app/service/impl/NotificationServiceImpl.java:1`

- L48 `void sendNotification(Long recipientId, Long actorId, NotificationCategory category, String eventType, String title, String contentPreview, String targetRoute, String dedupKey)`
- L85 `UnreadCountVO getUnreadCount(Long userId)`
- L99 `PageResult<NotificationVO> listNotifications(Long userId, NotificationQueryRequest query)`
- L141 `void markRead(Long userId, String notificationId)`
- L149 `int markAllRead(Long userId, String category)`
- L160 `void deleteNotification(Long userId, String notificationId)`
- L177 `void afterCommit()`

### PortalServiceImpl

`studyhub-app/src/main/java/com/studyhub/app/service/impl/PortalServiceImpl.java:1`

- L57 `PortalToolsResponse listTools(String category, String keyword, AuthenticatedUser currentUser)`
- L69 `void pinTool(Long userId, String toolId)`
- L78 `void unpinTool(Long userId, String toolId)`
- L84 `PortalToolVO createCustomTool(Long userId, CreateCustomToolRequest request)`
- L100 `void deleteCustomTool(Long userId, String toolId)`
- L111 `List<HotNewsItemVO> listHotNews(String sourceKey, AuthenticatedUser currentUser)`
- L122 `List<HotNewsSourceVO> listHotNewsSources()`
- L128 `HotNewsItemVO moderateHotNews(AuthenticatedUser admin, String newsId, ModerateHotNewsRequest request, String clientIp)`
- L147 `PageResult<AdminOfficialToolVO> listOfficialTools(AdminPortalToolQuery query)`
- L155 `AdminOfficialToolVO createOfficialTool(AuthenticatedUser admin, SaveOfficialToolRequest request, String clientIp)`
- L172 `AdminOfficialToolVO updateOfficialTool(AuthenticatedUser admin, String toolId, UpdateOfficialToolRequest request, String clientIp)`
- L209 `PageResult<HotNewsItemVO> listManagedHotNews(AdminHotNewsQuery query)`
- L218 `HotNewsSourceVO updateHotNewsSource(AuthenticatedUser admin, String sourceKey, UpdateHotNewsSourceRequest request, String clientIp)`

### TopicServiceImpl

`studyhub-app/src/main/java/com/studyhub/app/service/impl/TopicServiceImpl.java:1`

- L63 `PageResult<TopicVO> listTopics(TopicQueryRequest query)`
- L90 `TopicVO getTopicDetail(String topicId)`
- L99 `TopicVO createTopic(AuthenticatedUser principal, String circleId, CreateTopicRequest request)`
- L153 `TopicVO moderateTopic(AuthenticatedUser principal, String topicId, ModerateTopicRequest request)`
- L194 `void deleteTopic(AuthenticatedUser principal, String topicId)`

### UserGrowthServiceImpl

`studyhub-app/src/main/java/com/studyhub/app/service/impl/UserGrowthServiceImpl.java:1`

- L58 `CheckinVO checkin(Long userId)`
- L84 `List<ReadLaterVO> listReadLater(Long userId)`
- L91 `ReadLaterVO addReadLater(Long userId, ReadLaterRequest request)`
- L113 `void removeReadLater(Long userId, String itemKind, String refId)`
- L122 `List<HonorBadgeVO> listMyBadges(Long userId)`
- L153 `List<PinnedBadgeVO> listPublicPinnedBadges(Long userId)`
- L170 `Map<Long, List<PinnedBadgeVO>> listPublicPinnedBadgesBatch(List<Long> userIds)`
- L200 `List<HonorBadgeVO> updatePinnedBadges(Long userId, PinBadgesRequest request)`
- L233 `void grantBadge(AuthenticatedUser admin, GrantBadgeRequest request, String clientIp)`
- L274 `void followUser(Long followerId, Long followeeId)`
- L284 `void unfollowUser(Long followerId, Long followeeId)`

### NotificationSseHub

`studyhub-app/src/main/java/com/studyhub/app/service/NotificationSseHub.java:1`

- L45 `NotificationSseHub(ObjectMapper objectMapper)`
- L57 `SseEmitter connect(Long userId, long unreadCount)`
- L104 `void onNotificationCreated(NotificationCreatedEvent event)`
- L112 `void onNotificationStateChanged(NotificationStateChangedEvent event)`
- L164 `void shutdown()`

### RagIndexCoordinator

`studyhub-app/src/main/java/com/studyhub/app/service/RagIndexCoordinator.java:1`

- L42 `void processPending()`
- L62 `void reindexDocument(String documentId)`
- L66 `void enqueueReindex(String documentId)`
- L70 `void executeReindex(AsyncTask job)`
- L90 `void executeRebuild(AsyncTask job)`

### RagRetrievalService

`studyhub-app/src/main/java/com/studyhub/app/service/RagRetrievalService.java:1`

- L27 `List<RagHit> forChat(String question, String scope)`
- L42 `List<SyncedRevision> forLibrary(String keyword, String category)`
- L47 `Map<String, Long> publicRevisions(List<String> ids)`

### RbacService

`studyhub-app/src/main/java/com/studyhub/app/service/RbacService.java:1`

- L33 `List<RoleVO> listRoles()`
- L40 `List<PermissionVO> listPermissions()`
- L49 `List<String> assignUserRoles(AuthenticatedUser admin, Long targetUserId, AssignRoleRequest request, String clientIp)`

### SpeakingPolicy

`studyhub-app/src/main/java/com/studyhub/app/service/SpeakingPolicy.java:1`

- L17 `static SysUser requireAllowed(UserRepository userRepository, Long userId)`

### UploadSessionCleanupService

`studyhub-app/src/main/java/com/studyhub/app/service/UploadSessionCleanupService.java:1`

- L32 `UploadSessionCleanupService(PlatformTransactionManager transactionManager, UploadRepository uploadRepository, StorageService storageService)`
- L42 `void cleanupOnStartup()`
- L48 `void scheduledCleanup()`
- L51 `int cleanupExpiredSessions()`
- L66 `int cleanupTerminalSessions()`
- L82 `int cleanupOrphanChunks()`
- L112 `void afterCommit()`

### AttachmentServiceTest

`studyhub-app/src/test/java/com/studyhub/app/service/AttachmentServiceTest.java:1`

- L224 `synchronized Optional<UploadSession> findOwned(String uploadId, Long userId)`
- L230 `synchronized Optional<UploadSession> findForUpdate(String uploadId, Long userId, boolean administrator)`
- L236 `synchronized Optional<UploadSession> findByIdempotency(Long userId, String idempotencyKey)`
- L244 `synchronized int insertIgnore(UploadSession session)`
- L256 `synchronized List<UploadChunk> findChunks(String uploadId, Long userId, String documentId)`
- L273 `synchronized Optional<UploadChunk> findChunk(String uploadId, Integer chunkIndex, Long userId, String documentId)`
- L281 `synchronized int upsertChunk(UploadChunk chunk, Long userId, String documentId)`
- L293 `synchronized int updateStatus(String uploadId, Long userId, String documentId, UploadStatus status, long expectedVersion)`
- L306 `synchronized int markCompleted(String uploadId, Long userId, String documentId, String attachmentId, long expectedVersion)`
- L321 `synchronized int deleteChunks(String uploadId, Long userId, String documentId)`
- L331 `synchronized List<UploadSession> findExpired(LocalDateTime now, int limit)`
- L341 `synchronized List<UploadSession> findTerminal(LocalDateTime cutoff, int limit)`
- L352 `synchronized int touchTerminalCleanupAttempt(String uploadId, LocalDateTime attemptedAt)`
- L360 `synchronized int expire(String uploadId, LocalDateTime now)`
- L372 `synchronized Set<String> findAllUploadIds()`
- L377 `synchronized int deleteOrphanChunks()`

### NotificationServiceEventTest

`studyhub-app/src/test/java/com/studyhub/app/service/NotificationServiceEventTest.java:1`

- L54 `Object doGetTransaction()`
- L59 `void doBegin(Object transaction, TransactionDefinition definition)`
- L63 `void doCommit(DefaultTransactionStatus status)`
- L67 `void doRollback(DefaultTransactionStatus status)`

### TestAuthenticatedUser

`studyhub-app/src/test/java/com/studyhub/app/service/TestAuthenticatedUser.java:1`

- L15 `Long getUserId()`
- L20 `String getUsername()`
- L25 `String getJti()`
- L30 `Instant getTokenExpiresAt()`
- L35 `List<String> getRoles()`

### UploadPersistenceIntegrationTest

`studyhub-app/src/test/java/com/studyhub/app/service/UploadPersistenceIntegrationTest.java:1`

- L507 `MergedObject mergeChunks(String uploadId, int totalChunks, String targetExt)`

### AdminQueryRepository

`studyhub-domain/src/main/java/com/studyhub/domain/port/AdminQueryRepository.java:1`

- L18 `DashboardCounts dashboardCounts()`
- L20 `PageResult<SysUser> pageUsers(String keyword, String roleCode, Integer status, PageQuery query)`
- L22 `Map<Long, UserActivityCount> userActivityCounts(Collection<Long> userIds)`
- L24 `Map<Long, List<String>> roleCodesByUserIds(Collection<Long> userIds)`
- L26 `Map<String, AttachmentCounts> attachmentCountsByDocIds(Collection<String> docIds)`
- L28 `PageResult<StudyCircle> pageCircles(String keyword, String category, Integer status, PageQuery query)`
- L30 `List<CircleJoinRequest> listPendingJoinRequests(Collection<String> circleIds)`

### AiChatRepository

`studyhub-domain/src/main/java/com/studyhub/domain/port/AiChatRepository.java:1`

- L19 `List<AiChatSession> listSessionsByUser(Long userId)`
- L21 `Optional<AiChatSession> findSessionById(String sessionId)`
- L23 `void insertSession(AiChatSession session)`
- L25 `void touchSession(String sessionId)`
- L27 `void deleteSession(String sessionId, Long userId)`
- L29 `List<AiChatMessage> listMessagesBySession(String sessionId)`
- L31 `Optional<AiChatMessage> findMessageById(String messageId)`
- L33 `void insertMessage(AiChatMessage message)`
- L35 `void updateMessageFeedback(String messageId, int feedback)`
- L37 `PageResult<HotNewsAgentLog> pageAgentLogs(PageQuery pageQuery)`
- L39 `HotNewsAgentPolicy findAgentPolicy()`
- L41 `HotNewsAgentPolicy findAgentPolicyForUpdate()`
- L43 `int updateAgentPolicy(HotNewsAgentPolicy policy)`
- L45 `void insertAgentLog(HotNewsAgentLog log)`
- L47 `int completeAgentLog(String id, int status, int durationMs, int fetchedRaw, int publishedCount, AiUsage usage, String message)`

### AiGatewayClient

`studyhub-domain/src/main/java/com/studyhub/domain/port/AiGatewayClient.java:1`

- L52 `ChatCompletionResult(String fullContent, String citationsJson)`
- L77 `OrganizeDraftResult(String suggestedTitle, String suggestedSummary, String suggestedCategory, List<String> suggestedTags, String contentMd)`
- L90 `HotNewsCollectionResult(List<HotNewsCandidate> items, Map<String, String> errors)`
- L20 `ChatCompletionResult streamChat(String message, String scope, List<ChatTurn> history, List<RagHit> citations, Consumer<String> onDelta, Runnable onReset, Consumer<String> onError)`
- L28 `void streamSpeedRead(String newsId, String title, String url, Consumer<String> onDelta)`
- L33 `OrganizeDraftResult organizeDocument(String filename, byte[] fileBytes, String contentType, List<String> allowedCategories, String defaultCategory)`
- L36 `HotNewsCollectionResult collectHotNews(List<Map<String, Object>> sources, List<String> blockedKeywords, int llmLimit)`
- L39 `SummaryResult summarize(String targetType, String targetId, String title, String content, List<Map<String, Object>> items, int maxChars)`
- L42 `boolean ragEnabled()`
- L44 `void syncRag(RagIndexRepository.RagTask task)`
- L46 `List<RagHit> searchRag(String query, String documentId, String category, int limit)`
- L53 `this(fullContent, citationsJson, null)`
- L80 `this(suggestedTitle, suggestedSummary, suggestedCategory, suggestedTags, contentMd, null)`
- L91 `this(items, errors, null)`

### AiSummaryRepository

`studyhub-domain/src/main/java/com/studyhub/domain/port/AiSummaryRepository.java:1`

- L12 `int insertIgnore(AiSummary summary)`
- L14 `int updateStaleResult(AiSummary summary)`
- L16 `Optional<AiSummary> findByTargetAndVersion(String targetType, String targetId, String sourceVersion)`
- L18 `Optional<AiSummary> findByTaskId(String taskId)`
- L20 `Optional<AiSummary> findLatestSucceeded(String targetType, String targetId)`

### AnnouncementRepository

`studyhub-domain/src/main/java/com/studyhub/domain/port/AnnouncementRepository.java:1`

- L13 `List<SysAnnouncement> listActive()`
- L15 `PageResult<SysAnnouncement> pageAll(String keyword, PageQuery query)`
- L17 `Optional<SysAnnouncement> findById(Long id)`
- L19 `List<SysAnnouncement> lockActive()`
- L21 `void deactivateOthers(Long excludeId, Long updatedBy, LocalDateTime updatedAt)`
- L23 `void insert(SysAnnouncement announcement)`
- L25 `void update(SysAnnouncement announcement)`

### AsyncTaskRepository

`studyhub-domain/src/main/java/com/studyhub/domain/port/AsyncTaskRepository.java:1`

- L14 `int insertIgnore(AsyncTask task)`
- L16 `Optional<AsyncTask> findById(String id)`
- L18 `Optional<AsyncTask> findByCreatorTypeAndIdempotencyKey(Long createdBy, String type, String idempotencyKey)`
- L20 `List<String> selectDueIds(int limit)`
- L22 `int claim(String id, String claimToken, int leaseSeconds)`
- L24 `Optional<AsyncTask> findClaimed(String id, String claimToken)`
- L26 `int updateProgress(String id, String claimToken, int progress)`
- L28 `int succeed(String id, String claimToken, String resultJson)`
- L30 `int fail(String id, String claimToken, int retryDelaySeconds, String errorCode, String errorMessage)`
- L33 `Map<String, Integer> countByStatus()`

### AttachmentRepository

`studyhub-domain/src/main/java/com/studyhub/domain/port/AttachmentRepository.java:1`

- L13 `Optional<DocAttachment> findById(String id)`
- L15 `Optional<DocAttachment> findByDocIdAndSha256(String docId, String sha256, String ext)`
- L17 `List<DocAttachment> findByDocId(String docId)`
- L19 `void insert(DocAttachment attachment)`
- L21 `boolean insertIfAbsent(DocAttachment attachment)`
- L23 `void incrementDownloadCount(String id)`
- L25 `void deleteById(String id)`
- L27 `void deleteByDocId(String docId)`

### AuditLogRepository

`studyhub-domain/src/main/java/com/studyhub/domain/port/AuditLogRepository.java:1`

- L11 `void insert(SysAuditLog auditLog)`
- L13 `PageResult<SysAuditLog> pageLogs(String actionType, Long operatorId, LocalDateTime from, LocalDateTime to, PageQuery pageQuery)`

### CircleRepository

`studyhub-domain/src/main/java/com/studyhub/domain/port/CircleRepository.java:1`

- L19 `PageResult<StudyCircle> pageCircles(String category, Boolean recommended, Long joinedUserId, PageQuery pageQuery)`
- L21 `Optional<StudyCircle> findById(String id)`
- L23 `Optional<StudyCircle> findByIdForUpdate(String id)`
- L25 `List<StudyCircle> findByIds(Collection<String> ids)`
- L27 `void insertCircleWithOwner(StudyCircle circle)`
- L29 `void updateJoinPolicy(String circleId, int joinPolicy)`
- L31 `boolean isMember(String circleId, Long userId)`
- L33 `Set<String> findJoinedCircleIds(Long userId, List<String> circleIds)`
- L35 `void joinCircle(String circleId, Long userId, int memberRole)`
- L37 `void leaveCircle(String circleId, Long userId)`
- L39 `void adjustTopicCount(String circleId, int delta)`
- L41 `Optional<CircleJoinRequest> findPendingRequest(String circleId, Long applicantId)`
- L43 `Set<String> findPendingCircleIds(Long applicantId, List<String> circleIds)`
- L45 `Optional<CircleJoinRequest> findJoinRequestById(String reqId)`
- L47 `Optional<CircleJoinRequest> findJoinRequestByIdForUpdate(String reqId)`
- L49 `List<CircleJoinRequest> listJoinRequests(String circleId, Integer status)`
- L51 `void insertJoinRequest(CircleJoinRequest request)`
- L53 `void deletePendingJoinRequest(String circleId, Long applicantId)`
- L55 `int reviewJoinRequest(String reqId, int status, Long reviewerId, LocalDateTime reviewedAt, String reviewNote, boolean addMember)`
- L58 `int updateAdminSettings(String circleId, Long expectedOwnerId, Integer expectedJoinPolicy, Integer expectedStatus, Boolean expectedRecommended, Long ownerId, Integer joinPolicy, Integer status, Boolean recommended)`

### CommentRepository

`studyhub-domain/src/main/java/com/studyhub/domain/port/CommentRepository.java:1`

- L14 `List<ContentComment> listByTarget(int targetType, String targetId)`
- L16 `List<ContentComment> listByTargets(int targetType, Collection<String> targetIds)`
- L18 `Optional<ContentComment> findById(String id)`
- L20 `void insert(ContentComment comment)`
- L22 `void softDelete(String id)`
- L24 `void softDeleteByTarget(int targetType, String targetId)`

### CreatorApplicationRepository

`studyhub-domain/src/main/java/com/studyhub/domain/port/CreatorApplicationRepository.java:1`

- L13 `void insert(CreatorApplication application)`
- L15 `CreatorApplication selectById(Long id)`
- L17 `CreatorApplication selectByIdForUpdate(Long id)`
- L19 `CreatorApplication selectLatestByUserId(Long userId)`
- L21 `CreatorApplication selectPendingByUserId(Long userId)`
- L23 `List<CreatorApplication> selectAll(CreatorApplicationStatus status)`
- L25 `int updateReview(CreatorApplication application)`
- L27 `int countPublishedDocsByUser(Long userId)`
- L29 `int sumPublishedDocLikesByUser(Long userId)`

### DictRepository

`studyhub-domain/src/main/java/com/studyhub/domain/port/DictRepository.java:1`

- L12 `List<SysDictData> selectActiveByType(String dictType)`
- L14 `List<SysDictData> selectAllByType(String dictType)`
- L16 `SysDictData selectById(Long id)`
- L18 `Integer selectMaxDictValue(String dictType)`
- L20 `boolean existsType(String dictType)`
- L22 `boolean existsLabelInType(String dictType, String dictLabel, Long excludeId)`
- L24 `void insert(SysDictData data)`
- L26 `void update(SysDictData data)`

### DocumentRepository

`studyhub-domain/src/main/java/com/studyhub/domain/port/DocumentRepository.java:1`

- L16 `PageResult<StudyDocument> pageDocuments(String category, String keyword, Integer status, Long authorId, String sortColumn, boolean asc, PageQuery pageQuery)`
- L24 `PageResult<StudyDocument> searchDocuments(String category, String keyword, List<RagIndexRepository.SyncedRevision> semanticMatches, String sortColumn, boolean asc, PageQuery pageQuery)`
- L27 `Optional<StudyDocument> findById(String id)`
- L29 `Optional<StudyDocument> findByIdForUpdate(String id)`
- L32 `Optional<StudyDocument> findIncludingTrashedForUpdate(String id)`
- L34 `void insert(StudyDocument document)`
- L36 `void update(StudyDocument document)`
- L38 `int updateAiSummaryIfCurrent(String id, long expectedVersion, String summary)`
- L40 `void updateStatus(String id, int status)`
- L42 `int updateStatusIfCurrent(String id, int expectedStatus, int status)`
- L44 `void deleteById(String id)`
- L46 `void deleteReactionsByDocId(String docId)`
- L48 `void incrementViewCount(String id)`
- L50 `void adjustCommentCount(String id, int delta)`
- L52 `boolean hasReaction(String docId, Long userId, int reactionType)`
- L54 `Set<String> findReactedDocIds(Long userId, List<String> docIds, int reactionType)`
- L56 `void addLike(String docId, Long userId)`
- L58 `void removeLike(String docId, Long userId)`
- L60 `void addSave(String docId, Long userId)`
- L62 `void removeSave(String docId, Long userId)`

### DocumentRevisionRepository

`studyhub-domain/src/main/java/com/studyhub/domain/port/DocumentRevisionRepository.java:1`

- L14 `void capture(String documentId, Long editorId, Origin origin)`
- L16 `PageResult<DocumentRevision> page(String documentId, PageQuery query)`
- L18 `Optional<DocumentRevision> find(String documentId, long revision)`
- L20 `void deleteByDocumentId(String documentId)`

### DocumentTrashRepository

`studyhub-domain/src/main/java/com/studyhub/domain/port/DocumentTrashRepository.java:1`

- L11 `PageResult<StudyDocument> page(Long authorId, PageQuery query)`
- L12 `void moveToTrash(String id, Long operatorId, int retentionDays)`
- L13 `boolean restore(String id, int status)`
- L14 `void requestPurge(String id)`
- L15 `boolean isPurgeDue(String id)`
- L16 `List<String> findPurgeDue(int limit)`
- L17 `void deleteDerivedData(String id)`
- L18 `void enqueueObjects(List<String> keys)`
- L19 `List<PendingObject> dueObjects(int limit)`
- L20 `void acknowledgeObject(String key)`
- L21 `void retryObject(PendingObject object, int delaySeconds)`

### LoginLogRepository

`studyhub-domain/src/main/java/com/studyhub/domain/port/LoginLogRepository.java:1`

- L12 `void insert(SysLoginLog log)`
- L14 `PageResult<SysLoginLog> pageByUserId(Long userId, PageQuery pageQuery)`

### NotificationRepository

`studyhub-domain/src/main/java/com/studyhub/domain/port/NotificationRepository.java:1`

- L15 `int insertIgnore(UserNotification notification)`
- L17 `PageResult<UserNotification> pageByRecipient(Long recipientId, Integer category, boolean unreadOnly, PageQuery pageQuery)`
- L22 `long countUnreadTotal(Long recipientId)`
- L24 `Map<Integer, Long> countUnreadGroupByCategory(Long recipientId)`
- L26 `boolean markRead(String id, Long recipientId)`
- L28 `int markAllRead(Long recipientId, Integer category)`
- L30 `boolean deleteById(String id, Long recipientId)`

### PortalRepository

`studyhub-domain/src/main/java/com/studyhub/domain/port/PortalRepository.java:1`

- L18 `List<PortalAiTool> listVisibleTools(Long userId, Integer category, String keyword)`
- L20 `Optional<PortalAiTool> findToolById(String toolId)`
- L22 `void insertCustomTool(PortalAiTool tool)`
- L24 `void deleteCustomTool(String toolId, Long ownerId)`
- L26 `List<String> listPinnedToolIds(Long userId)`
- L28 `void pinToolIgnore(Long userId, String toolId)`
- L30 `void unpinTool(Long userId, String toolId)`
- L32 `List<HotNewsItem> listActiveHotNews(String sourceKey, int limit)`
- L34 `Optional<HotNewsItem> findHotNewsById(String newsId)`
- L36 `void updateHotNewsModeration(String newsId, boolean isPinned, boolean isBlocked)`
- L38 `List<HotNewsSource> listHotNewsSources()`
- L40 `Optional<HotNewsSource> findHotNewsSourceByKey(String sourceKey)`
- L42 `PageResult<PortalAiTool> pageOfficialTools(String keyword, PageQuery query)`
- L44 `void insertOfficialTool(PortalAiTool tool)`
- L46 `int updateOfficialTool(String toolId, String expectedName, String expectedUrl, Integer expectedCategory, String expectedTag, Boolean expectedEnabled, Integer expectedSortOrder, String name, String url, Integer category, String tag, Boolean enabled, Integer sortOrder)`
- L52 `PageResult<HotNewsItem> pageHotNews(Boolean blocked, PageQuery query)`
- L54 `int updateHotNewsModerationIfCurrent(String newsId, boolean expectedPinned, boolean expectedBlocked, boolean isPinned, boolean isBlocked)`
- L57 `int updateHotNewsSourceIfCurrent(String sourceKey, boolean expectedEnabled, int expectedIntervalMinutes, boolean enabled, int intervalMinutes)`
- L60 `List<HotNewsItem> listHotNewsForAgent(int limit)`
- L62 `int blockHotNewsIfCurrent(String newsId, boolean expectedBlocked)`
- L65 `int upsertHotNews(HotNewsItem item)`
- L68 `int updateHotNewsSourceStatus(String sourceKey, LocalDateTime syncedAt, Integer status, String lastError)`

### RagIndexRepository

`studyhub-domain/src/main/java/com/studyhub/domain/port/RagIndexRepository.java:1`

- L8 `void enqueue(String documentId)`
- L10 `void enqueue(String documentId, long revision)`
- L12 `void enqueueDeletion(String documentId, long revision)`
- L14 `List<RagTask> claimDue(int limit)`
- L16 `Optional<RagTask> claimDocument(String documentId)`
- L18 `Optional<RagTask> pending(String documentId)`
- L20 `boolean markSynced(String documentId, long revision, String claimToken)`
- L22 `boolean markDeleted(String documentId, long revision, String claimToken)`
- L24 `void postpone(String documentId, long revision, String claimToken, int delaySeconds, String lastError)`
- L27 `boolean isSynced(String documentId, long revision)`
- L29 `List<SyncedRevision> publicRevisions(List<String> documentIds)`
- L31 `List<String> allKnownDocumentIds(String afterId, int limit)`

### RefreshTokenRepository

`studyhub-domain/src/main/java/com/studyhub/domain/port/RefreshTokenRepository.java:1`

- L13 `void insert(SysRefreshToken token)`
- L15 `Optional<SysRefreshToken> findByTokenHash(String tokenHash)`
- L17 `void revokeByJti(String jti, LocalDateTime revokedAt)`
- L19 `void revokeAllByUserId(Long userId, LocalDateTime revokedAt)`

### ReportRepository

`studyhub-domain/src/main/java/com/studyhub/domain/port/ReportRepository.java:1`

- L12 `void insert(ContentReport report)`
- L14 `Optional<ContentReport> findById(String id)`
- L16 `PageResult<ContentReport> pageReports(Integer status, Integer targetType, PageQuery pageQuery)`
- L18 `int resolve(String id, int status, Long resolverId, String resolutionNote, LocalDateTime resolvedAt)`

### RoleRepository

`studyhub-domain/src/main/java/com/studyhub/domain/port/RoleRepository.java:1`

- L14 `List<SysRole> findRolesByUserId(Long userId)`
- L16 `List<String> findPermCodesByUserId(Long userId)`
- L18 `Optional<SysRole> findByRoleCode(String roleCode)`
- L20 `List<SysRole> listAllRoles()`
- L22 `List<SysPermission> listAllPermissions()`
- L24 `List<Long> lockAdminUserIds()`
- L26 `void replaceUserRoles(Long userId, List<Long> roleIds, Long assignedBy)`
- L28 `void addRoleIfAbsent(Long userId, Long roleId, Long assignedBy)`

### StorageService

`studyhub-domain/src/main/java/com/studyhub/domain/port/StorageService.java:1`

- L14 `String store(InputStream content, String originalFilename, String contentType)`
- L19 `InputStream load(String objectKey)`
- L24 `InputStream loadRange(String objectKey, long offset, long length)`
- L29 `byte[] readHeader(String objectKey, int maxBytes)`
- L34 `long size(String objectKey)`
- L39 `void delete(String objectKey)`
- L44 `String storeChunk(String uploadId, int chunkIndex, InputStream content)`
- L49 `List<Integer> listChunks(String uploadId)`
- L54 `void deleteChunk(String uploadId, int chunkIndex)`
- L59 `void cleanupUpload(String uploadId)`
- L64 `List<String> listUploadIds()`
- L70 `MergedObject mergeChunks(String uploadId, int totalChunks, String targetExt)`
- L75 `String promoteMergedObject(String temporaryObjectKey, String targetExt)`
- L80 `void cleanupTemporaryObjects()`

### TokenBlacklistService

`studyhub-domain/src/main/java/com/studyhub/domain/port/TokenBlacklistService.java:1`

- L8 `void blacklist(String jti, long ttlSeconds)`
- L10 `boolean isBlacklisted(String jti)`

### TopicRepository

`studyhub-domain/src/main/java/com/studyhub/domain/port/TopicRepository.java:1`

- L15 `PageResult<CircleTopic> pageTopics(String circleId, Integer kind, boolean essenceOnly, PageQuery pageQuery)`
- L17 `List<CircleTopic> listByCircle(String circleId)`
- L19 `Optional<CircleTopic> findById(String id)`
- L21 `void insert(CircleTopic topic)`
- L23 `void updateModeration(String id, boolean isPinned, boolean isEssence)`
- L25 `void deleteById(String id)`
- L27 `void clearRelatedDocId(String docId)`
- L29 `void adjustReplyCount(String id, int delta)`

### UploadRepository

`studyhub-domain/src/main/java/com/studyhub/domain/port/UploadRepository.java:1`

- L17 `Optional<UploadSession> findOwned(String uploadId, Long userId)`
- L19 `Optional<UploadSession> findForUpdate(String uploadId, Long userId, boolean administrator)`
- L21 `Optional<UploadSession> findByIdempotency(Long userId, String idempotencyKey)`
- L23 `int insertIgnore(UploadSession session)`
- L25 `List<UploadChunk> findChunks(String uploadId, Long userId, String documentId)`
- L27 `Optional<UploadChunk> findChunk(String uploadId, Integer chunkIndex, Long userId, String documentId)`
- L29 `int upsertChunk(UploadChunk chunk, Long userId, String documentId)`
- L31 `int updateStatus(String uploadId, Long userId, String documentId, UploadStatus status, long expectedVersion)`
- L33 `int markCompleted(String uploadId, Long userId, String documentId, String attachmentId, long expectedVersion)`
- L35 `int deleteChunks(String uploadId, Long userId, String documentId)`
- L37 `List<UploadSession> findExpired(LocalDateTime now, int limit)`
- L39 `List<UploadSession> findTerminal(LocalDateTime cutoff, int limit)`
- L41 `int touchTerminalCleanupAttempt(String uploadId, LocalDateTime attemptedAt)`
- L43 `int expire(String uploadId, LocalDateTime now)`
- L45 `Set<String> findAllUploadIds()`
- L47 `int deleteOrphanChunks()`

### UserGrowthRepository

`studyhub-domain/src/main/java/com/studyhub/domain/port/UserGrowthRepository.java:1`

- L18 `boolean insertCheckinIgnore(Long userId, LocalDate checkinDate)`
- L20 `void updateUserStreak(Long userId, int streakDays, LocalDate lastCheckinDate)`
- L22 `List<UserReadLater> listReadLater(Long userId)`
- L24 `void insertReadLaterIgnore(UserReadLater item)`
- L26 `void deleteReadLater(Long userId, int itemKind, String refId)`
- L28 `List<HonorBadgeDef> listAllBadgeDefs()`
- L30 `Optional<HonorBadgeDef> findBadgeDef(String code)`
- L32 `List<UserHonorBadge> listUserBadges(Long userId)`
- L34 `List<UserHonorBadge> listUserBadges(java.util.Collection<Long> userIds)`
- L36 `boolean lockBadgeOwner(Long userId)`
- L38 `Map<String, Number> countHonorActivity(Long userId)`
- L40 `void saveBadgeProgress(Long userId, String badgeCode, int currentValue)`
- L42 `void upsertUserBadgeUnlock(Long userId, String badgeCode, int targetValue, LocalDateTime unlockedAt)`
- L44 `void replacePinnedBadges(Long userId, List<String> badgeCodes)`
- L46 `void followUserIgnore(Long followerId, Long followeeId)`
- L48 `void unfollowUser(Long followerId, Long followeeId)`

### UserRepository

`studyhub-domain/src/main/java/com/studyhub/domain/port/UserRepository.java:1`

- L15 `Optional<SysUser> findById(Long id)`
- L17 `Optional<SysUser> findByIdForUpdate(Long id)`
- L19 `List<SysUser> findByIds(Collection<Long> ids)`
- L21 `Optional<SysUser> findByUsernameOrEmail(String account)`
- L23 `boolean existsByUsername(String username)`
- L25 `boolean existsByEmail(String email)`
- L27 `void insert(SysUser user)`
- L29 `void updateLastLogin(Long userId, LocalDateTime loginAt, String clientIp)`
- L31 `void updatePassword(Long userId, String passwordHash, LocalDateTime passwordUpdatedAt)`
- L33 `int updateStatusIfCurrent(Long userId, int expectedStatus, int status, LocalDateTime mutedUntil, LocalDateTime updatedAt)`

### HttpAiGatewayClient

`studyhub-infra/src/main/java/com/studyhub/infra/ai/HttpAiGatewayClient.java:1`

- L58 `ChatCompletionResult streamChat(String message, String scope, List<ChatTurn> history, List<RagHit> citations, Consumer<String> onDelta, Runnable onReset, Consumer<String> onError)`
- L130 `void streamSpeedRead(String newsId, String title, String url, Consumer<String> onDelta)`
- L175 `OrganizeDraftResult organizeDocument(String filename, byte[] fileBytes, String contentType, List<String> allowedCategories, String defaultCategory)`
- L236 `HotNewsCollectionResult collectHotNews(List<Map<String, Object>> sources, List<String> blockedKeywords, int llmLimit)`
- L274 `SummaryResult summarize(String targetType, String targetId, String title, String content, List<Map<String, Object>> items, int maxChars)`
- L310 `boolean ragEnabled()`
- L315 `void syncRag(RagTask task)`
- L340 `List<RagHit> searchRag(String query, String documentId, String category, int limit)`

### SseParser

`studyhub-infra/src/main/java/com/studyhub/infra/ai/SseParser.java:1`

- L13 `SseEvent consumeLine(String line)`
- L37 `SseEvent dispatch()`
- L44 `record SseEvent(String event, String data)`

### AdminQueryRepositoryImpl

`studyhub-infra/src/main/java/com/studyhub/infra/repository/AdminQueryRepositoryImpl.java:1`

- L27 `DashboardCounts dashboardCounts()`
- L35 `PageResult<SysUser> pageUsers(String keyword, String roleCode, Integer status, PageQuery query)`
- L46 `Map<Long, UserActivityCount> userActivityCounts(Collection<Long> userIds)`
- L57 `Map<Long, List<String>> roleCodesByUserIds(Collection<Long> userIds)`
- L68 `Map<String, AttachmentCounts> attachmentCountsByDocIds(Collection<String> docIds)`
- L79 `PageResult<StudyCircle> pageCircles(String keyword, String category, Integer status, PageQuery query)`
- L88 `List<CircleJoinRequest> listPendingJoinRequests(Collection<String> circleIds)`

### AiChatRepositoryImpl

`studyhub-infra/src/main/java/com/studyhub/infra/repository/AiChatRepositoryImpl.java:1`

- L27 `List<AiChatSession> listSessionsByUser(Long userId)`
- L32 `Optional<AiChatSession> findSessionById(String sessionId)`
- L37 `void insertSession(AiChatSession session)`
- L42 `void touchSession(String sessionId)`
- L48 `void deleteSession(String sessionId, Long userId)`
- L56 `List<AiChatMessage> listMessagesBySession(String sessionId)`
- L61 `Optional<AiChatMessage> findMessageById(String messageId)`
- L66 `void insertMessage(AiChatMessage message)`
- L71 `void updateMessageFeedback(String messageId, int feedback)`
- L76 `PageResult<HotNewsAgentLog> pageAgentLogs(PageQuery pageQuery)`
- L88 `HotNewsAgentPolicy findAgentPolicy()`
- L93 `HotNewsAgentPolicy findAgentPolicyForUpdate()`
- L98 `int updateAgentPolicy(HotNewsAgentPolicy policy)`
- L103 `void insertAgentLog(HotNewsAgentLog log)`
- L108 `int completeAgentLog(String id, int status, int durationMs, int fetchedRaw, int publishedCount, AiUsage usage, String message)`

### AiSummaryRepositoryImpl

`studyhub-infra/src/main/java/com/studyhub/infra/repository/AiSummaryRepositoryImpl.java:1`

- L18 `int insertIgnore(AiSummary summary)`
- L23 `int updateStaleResult(AiSummary summary)`
- L28 `Optional<AiSummary> findByTargetAndVersion(String targetType, String targetId, String sourceVersion)`
- L33 `Optional<AiSummary> findByTaskId(String taskId)`
- L38 `Optional<AiSummary> findLatestSucceeded(String targetType, String targetId)`

### AnnouncementRepositoryImpl

`studyhub-infra/src/main/java/com/studyhub/infra/repository/AnnouncementRepositoryImpl.java:1`

- L23 `List<SysAnnouncement> listActive()`
- L28 `PageResult<SysAnnouncement> pageAll(String keyword, PageQuery query)`
- L38 `Optional<SysAnnouncement> findById(Long id)`
- L43 `List<SysAnnouncement> lockActive()`
- L48 `void deactivateOthers(Long excludeId, Long updatedBy, LocalDateTime updatedAt)`
- L53 `void insert(SysAnnouncement announcement)`
- L58 `void update(SysAnnouncement announcement)`

### AsyncTaskRepositoryImpl

`studyhub-infra/src/main/java/com/studyhub/infra/repository/AsyncTaskRepositoryImpl.java:1`

- L22 `int insertIgnore(AsyncTask task)`
- L27 `Optional<AsyncTask> findById(String id)`
- L32 `Optional<AsyncTask> findByCreatorTypeAndIdempotencyKey(Long createdBy, String type, String idempotencyKey)`
- L40 `List<String> selectDueIds(int limit)`
- L45 `int claim(String id, String claimToken, int leaseSeconds)`
- L50 `Optional<AsyncTask> findClaimed(String id, String claimToken)`
- L55 `int updateProgress(String id, String claimToken, int progress)`
- L60 `int succeed(String id, String claimToken, String resultJson)`
- L65 `int fail(String id, String claimToken, int retryDelaySeconds, String errorCode, String errorMessage)`
- L71 `Map<String, Integer> countByStatus()`

### AttachmentRepositoryImpl

`studyhub-infra/src/main/java/com/studyhub/infra/repository/AttachmentRepositoryImpl.java:1`

- L19 `Optional<DocAttachment> findById(String id)`
- L24 `Optional<DocAttachment> findByDocIdAndSha256(String docId, String sha256, String ext)`
- L29 `List<DocAttachment> findByDocId(String docId)`
- L34 `void insert(DocAttachment attachment)`
- L39 `boolean insertIfAbsent(DocAttachment attachment)`
- L44 `void incrementDownloadCount(String id)`
- L49 `void deleteById(String id)`
- L54 `void deleteByDocId(String docId)`

### AuditLogRepositoryImpl

`studyhub-infra/src/main/java/com/studyhub/infra/repository/AuditLogRepositoryImpl.java:1`

- L21 `void insert(SysAuditLog auditLog)`
- L26 `PageResult<SysAuditLog> pageLogs(String actionType, Long operatorId, java.time.LocalDateTime from, java.time.LocalDateTime to, PageQuery pageQuery)`

### CircleRepositoryImpl

`studyhub-infra/src/main/java/com/studyhub/infra/repository/CircleRepositoryImpl.java:1`

- L30 `PageResult<StudyCircle> pageCircles(String category, Boolean recommended, Long joinedUserId, PageQuery pageQuery)`
- L43 `Optional<StudyCircle> findById(String id)`
- L48 `Optional<StudyCircle> findByIdForUpdate(String id)`
- L53 `List<StudyCircle> findByIds(Collection<String> ids)`
- L62 `void insertCircleWithOwner(StudyCircle circle)`
- L68 `void updateJoinPolicy(String circleId, int joinPolicy)`
- L73 `boolean isMember(String circleId, Long userId)`
- L78 `Set<String> findJoinedCircleIds(Long userId, List<String> circleIds)`
- L87 `void joinCircle(String circleId, Long userId, int memberRole)`
- L96 `void leaveCircle(String circleId, Long userId)`
- L104 `void adjustTopicCount(String circleId, int delta)`
- L109 `Optional<CircleJoinRequest> findPendingRequest(String circleId, Long applicantId)`
- L114 `Set<String> findPendingCircleIds(Long applicantId, List<String> circleIds)`
- L122 `Optional<CircleJoinRequest> findJoinRequestById(String reqId)`
- L127 `Optional<CircleJoinRequest> findJoinRequestByIdForUpdate(String reqId)`
- L132 `List<CircleJoinRequest> listJoinRequests(String circleId, Integer status)`
- L137 `void insertJoinRequest(CircleJoinRequest request)`
- L142 `void deletePendingJoinRequest(String circleId, Long applicantId)`
- L148 `int reviewJoinRequest(String reqId, int status, Long reviewerId, LocalDateTime reviewedAt, String reviewNote, boolean addMember)`
- L164 `int updateAdminSettings(String circleId, Long expectedOwnerId, Integer expectedJoinPolicy, Integer expectedStatus, Boolean expectedRecommended, Long ownerId, Integer joinPolicy, Integer status, Boolean recommended)`

### CommentRepositoryImpl

`studyhub-infra/src/main/java/com/studyhub/infra/repository/CommentRepositoryImpl.java:1`

- L20 `List<ContentComment> listByTarget(int targetType, String targetId)`
- L25 `List<ContentComment> listByTargets(int targetType, Collection<String> targetIds)`
- L33 `Optional<ContentComment> findById(String id)`
- L38 `void insert(ContentComment comment)`
- L43 `void softDelete(String id)`
- L48 `void softDeleteByTarget(int targetType, String targetId)`

### CreatorApplicationRepositoryImpl

`studyhub-infra/src/main/java/com/studyhub/infra/repository/CreatorApplicationRepositoryImpl.java:1`

- L22 `void insert(CreatorApplication application)`
- L27 `CreatorApplication selectById(Long id)`
- L32 `CreatorApplication selectByIdForUpdate(Long id)`
- L37 `CreatorApplication selectLatestByUserId(Long userId)`
- L42 `CreatorApplication selectPendingByUserId(Long userId)`
- L47 `List<CreatorApplication> selectAll(CreatorApplicationStatus status)`
- L52 `int updateReview(CreatorApplication application)`
- L57 `int countPublishedDocsByUser(Long userId)`
- L62 `int sumPublishedDocLikesByUser(Long userId)`

### DictRepositoryImpl

`studyhub-infra/src/main/java/com/studyhub/infra/repository/DictRepositoryImpl.java:1`

- L21 `List<SysDictData> selectActiveByType(String dictType)`
- L26 `List<SysDictData> selectAllByType(String dictType)`
- L31 `SysDictData selectById(Long id)`
- L36 `Integer selectMaxDictValue(String dictType)`
- L41 `boolean existsType(String dictType)`
- L46 `boolean existsLabelInType(String dictType, String dictLabel, Long excludeId)`
- L51 `void insert(SysDictData data)`
- L56 `void update(SysDictData data)`

### DocumentRepositoryImpl

`studyhub-infra/src/main/java/com/studyhub/infra/repository/DocumentRepositoryImpl.java:1`

- L32 `PageResult<StudyDocument> pageDocuments(String category, String keyword, Integer status, Long authorId, String sortColumn, boolean asc, PageQuery pageQuery)`
- L44 `PageResult<StudyDocument> searchDocuments(String category, String keyword, List<SyncedRevision> semanticMatches, String sortColumn, boolean asc, PageQuery pageQuery)`
- L64 `Optional<StudyDocument> findById(String id)`
- L69 `Optional<StudyDocument> findByIdForUpdate(String id)`
- L74 `Optional<StudyDocument> findIncludingTrashedForUpdate(String id)`
- L80 `void insert(StudyDocument document)`
- L89 `void update(StudyDocument document)`
- L96 `int updateAiSummaryIfCurrent(String id, long expectedVersion, String summary)`
- L102 `void updateStatus(String id, int status)`
- L109 `int updateStatusIfCurrent(String id, int expectedStatus, int status)`
- L119 `void deleteById(String id)`
- L130 `void deleteReactionsByDocId(String docId)`
- L135 `void incrementViewCount(String id)`
- L140 `void adjustCommentCount(String id, int delta)`
- L145 `boolean hasReaction(String docId, Long userId, int reactionType)`
- L150 `Set<String> findReactedDocIds(Long userId, List<String> docIds, int reactionType)`
- L159 `void addLike(String docId, Long userId)`
- L168 `void removeLike(String docId, Long userId)`
- L176 `void addSave(String docId, Long userId)`
- L181 `void removeSave(String docId, Long userId)`

### DocumentRevisionRepositoryImpl

`studyhub-infra/src/main/java/com/studyhub/infra/repository/DocumentRevisionRepositoryImpl.java:1`

- L21 `void capture(String documentId, Long editorId, Origin origin)`
- L28 `PageResult<DocumentRevision> page(String documentId, PageQuery query)`
- L36 `Optional<DocumentRevision> find(String documentId, long revision)`
- L41 `void deleteByDocumentId(String documentId)`

### DocumentTrashRepositoryImpl

`studyhub-infra/src/main/java/com/studyhub/infra/repository/DocumentTrashRepositoryImpl.java:1`

- L19 `PageResult<StudyDocument> page(Long authorId, PageQuery query)`
- L27 `void moveToTrash(String id, Long operatorId, int retentionDays)`
- L32 `boolean restore(String id, int status)`
- L37 `void requestPurge(String id)`
- L42 `boolean isPurgeDue(String id)`
- L47 `List<String> findPurgeDue(int limit)`
- L52 `void deleteDerivedData(String id)`
- L59 `void enqueueObjects(List<String> keys)`
- L64 `List<PendingObject> dueObjects(int limit)`
- L69 `void acknowledgeObject(String key)`
- L74 `void retryObject(PendingObject object, int delaySeconds)`

### LoginLogRepositoryImpl

`studyhub-infra/src/main/java/com/studyhub/infra/repository/LoginLogRepositoryImpl.java:1`

- L21 `void insert(SysLoginLog log)`
- L26 `PageResult<SysLoginLog> pageByUserId(Long userId, PageQuery pageQuery)`

### NotificationRepositoryImpl

`studyhub-infra/src/main/java/com/studyhub/infra/repository/NotificationRepositoryImpl.java:1`

- L23 `int insertIgnore(UserNotification notification)`
- L28 `PageResult<UserNotification> pageByRecipient(Long recipientId, Integer category, boolean unreadOnly, PageQuery pageQuery)`
- L44 `long countUnreadTotal(Long recipientId)`
- L49 `Map<Integer, Long> countUnreadGroupByCategory(Long recipientId)`
- L63 `boolean markRead(String id, Long recipientId)`
- L68 `int markAllRead(Long recipientId, Integer category)`
- L73 `boolean deleteById(String id, Long recipientId)`

### PortalRepositoryImpl

`studyhub-infra/src/main/java/com/studyhub/infra/repository/PortalRepositoryImpl.java:1`

- L25 `List<PortalAiTool> listVisibleTools(Long userId, Integer category, String keyword)`
- L30 `Optional<PortalAiTool> findToolById(String toolId)`
- L35 `void insertCustomTool(PortalAiTool tool)`
- L40 `void deleteCustomTool(String toolId, Long ownerId)`
- L45 `List<String> listPinnedToolIds(Long userId)`
- L51 `void pinToolIgnore(Long userId, String toolId)`
- L56 `void unpinTool(Long userId, String toolId)`
- L61 `List<HotNewsItem> listActiveHotNews(String sourceKey, int limit)`
- L66 `Optional<HotNewsItem> findHotNewsById(String newsId)`
- L71 `void updateHotNewsModeration(String newsId, boolean isPinned, boolean isBlocked)`
- L76 `List<HotNewsSource> listHotNewsSources()`
- L81 `Optional<HotNewsSource> findHotNewsSourceByKey(String sourceKey)`
- L86 `PageResult<PortalAiTool> pageOfficialTools(String keyword, PageQuery query)`
- L94 `void insertOfficialTool(PortalAiTool tool)`
- L99 `int updateOfficialTool(String toolId, String expectedName, String expectedUrl, Integer expectedCategory, String expectedTag, Boolean expectedEnabled, Integer expectedSortOrder, String name, String url, Integer category, String tag, Boolean enabled, Integer sortOrder)`
- L109 `PageResult<HotNewsItem> pageHotNews(Boolean blocked, PageQuery query)`
- L116 `int updateHotNewsModerationIfCurrent(String newsId, boolean expectedPinned, boolean expectedBlocked, boolean isPinned, boolean isBlocked)`
- L122 `int updateHotNewsSourceIfCurrent(String sourceKey, boolean expectedEnabled, int expectedIntervalMinutes, boolean enabled, int intervalMinutes)`
- L129 `List<HotNewsItem> listHotNewsForAgent(int limit)`
- L134 `int blockHotNewsIfCurrent(String newsId, boolean expectedBlocked)`
- L139 `int upsertHotNews(HotNewsItem item)`
- L144 `int updateHotNewsSourceStatus(String sourceKey, LocalDateTime syncedAt, Integer status, String lastError)`

### RagIndexRepositoryImpl

`studyhub-infra/src/main/java/com/studyhub/infra/repository/RagIndexRepositoryImpl.java:1`

- L28 `void enqueue(String documentId)`
- L38 `void enqueue(String documentId, long revision)`
- L45 `void enqueueDeletion(String documentId, long revision)`
- L51 `List<RagTask> claimDue(int limit)`
- L63 `Optional<RagTask> claimDocument(String documentId)`
- L76 `Optional<RagTask> pending(String documentId)`
- L82 `boolean markSynced(String documentId, long revision, String claimToken)`
- L92 `boolean markDeleted(String documentId, long revision, String claimToken)`
- L99 `void postpone(String documentId, long revision, String claimToken, int delaySeconds, String lastError)`
- L105 `boolean isSynced(String documentId, long revision)`
- L110 `List<SyncedRevision> publicRevisions(List<String> documentIds)`
- L115 `List<String> allKnownDocumentIds(String afterId, int limit)`

### RefreshTokenRepositoryImpl

`studyhub-infra/src/main/java/com/studyhub/infra/repository/RefreshTokenRepositoryImpl.java:1`

- L19 `void insert(SysRefreshToken token)`
- L24 `Optional<SysRefreshToken> findByTokenHash(String tokenHash)`
- L29 `void revokeByJti(String jti, LocalDateTime revokedAt)`
- L34 `void revokeAllByUserId(Long userId, LocalDateTime revokedAt)`

### ReportRepositoryImpl

`studyhub-infra/src/main/java/com/studyhub/infra/repository/ReportRepositoryImpl.java:1`

- L23 `void insert(ContentReport report)`
- L28 `Optional<ContentReport> findById(String id)`
- L33 `PageResult<ContentReport> pageReports(Integer status, Integer targetType, PageQuery pageQuery)`
- L45 `int resolve(String id, int status, Long resolverId, String resolutionNote, LocalDateTime resolvedAt)`

### RoleRepositoryImpl

`studyhub-infra/src/main/java/com/studyhub/infra/repository/RoleRepositoryImpl.java:1`

- L21 `List<SysRole> findRolesByUserId(Long userId)`
- L26 `List<String> findPermCodesByUserId(Long userId)`
- L31 `Optional<SysRole> findByRoleCode(String roleCode)`
- L36 `List<SysRole> listAllRoles()`
- L41 `List<SysPermission> listAllPermissions()`
- L46 `List<Long> lockAdminUserIds()`
- L52 `void replaceUserRoles(Long userId, List<Long> roleIds, Long assignedBy)`
- L61 `void addRoleIfAbsent(Long userId, Long roleId, Long assignedBy)`

### TopicRepositoryImpl

`studyhub-infra/src/main/java/com/studyhub/infra/repository/TopicRepositoryImpl.java:1`

- L22 `PageResult<CircleTopic> pageTopics(String circleId, Integer kind, boolean essenceOnly, PageQuery pageQuery)`
- L35 `List<CircleTopic> listByCircle(String circleId)`
- L40 `Optional<CircleTopic> findById(String id)`
- L45 `void insert(CircleTopic topic)`
- L50 `void updateModeration(String id, boolean isPinned, boolean isEssence)`
- L55 `void deleteById(String id)`
- L60 `void clearRelatedDocId(String docId)`
- L65 `void adjustReplyCount(String id, int delta)`

### UploadRepositoryImpl

`studyhub-infra/src/main/java/com/studyhub/infra/repository/UploadRepositoryImpl.java:1`

- L26 `Optional<UploadSession> findOwned(String uploadId, Long userId)`
- L31 `Optional<UploadSession> findForUpdate(String uploadId, Long userId, boolean administrator)`
- L36 `Optional<UploadSession> findByIdempotency(Long userId, String idempotencyKey)`
- L41 `int insertIgnore(UploadSession session)`
- L46 `List<UploadChunk> findChunks(String uploadId, Long userId, String documentId)`
- L51 `Optional<UploadChunk> findChunk(String uploadId, Integer chunkIndex, Long userId, String documentId)`
- L56 `int upsertChunk(UploadChunk chunk, Long userId, String documentId)`
- L61 `int updateStatus(String uploadId, Long userId, String documentId, UploadStatus status, long expectedVersion)`
- L66 `int markCompleted(String uploadId, Long userId, String documentId, String attachmentId, long expectedVersion)`
- L71 `int deleteChunks(String uploadId, Long userId, String documentId)`
- L76 `List<UploadSession> findExpired(LocalDateTime now, int limit)`
- L81 `List<UploadSession> findTerminal(LocalDateTime cutoff, int limit)`
- L86 `int touchTerminalCleanupAttempt(String uploadId, LocalDateTime attemptedAt)`
- L91 `int expire(String uploadId, LocalDateTime now)`
- L96 `Set<String> findAllUploadIds()`
- L101 `int deleteOrphanChunks()`

### UserGrowthRepositoryImpl

`studyhub-infra/src/main/java/com/studyhub/infra/repository/UserGrowthRepositoryImpl.java:1`

- L28 `boolean insertCheckinIgnore(Long userId, LocalDate checkinDate)`
- L33 `void updateUserStreak(Long userId, int streakDays, LocalDate lastCheckinDate)`
- L38 `List<UserReadLater> listReadLater(Long userId)`
- L43 `void insertReadLaterIgnore(UserReadLater item)`
- L48 `void deleteReadLater(Long userId, int itemKind, String refId)`
- L53 `List<HonorBadgeDef> listAllBadgeDefs()`
- L58 `Optional<HonorBadgeDef> findBadgeDef(String code)`
- L63 `List<UserHonorBadge> listUserBadges(Long userId)`
- L68 `List<UserHonorBadge> listUserBadges(java.util.Collection<Long> userIds)`
- L73 `boolean lockBadgeOwner(Long userId)`
- L78 `Map<String, Number> countHonorActivity(Long userId)`
- L92 `void saveBadgeProgress(Long userId, String badgeCode, int currentValue)`
- L97 `void upsertUserBadgeUnlock(Long userId, String badgeCode, int targetValue, LocalDateTime unlockedAt)`
- L103 `void replacePinnedBadges(Long userId, List<String> badgeCodes)`
- L111 `void followUserIgnore(Long followerId, Long followeeId)`
- L116 `void unfollowUser(Long followerId, Long followeeId)`

### UserRepositoryImpl

`studyhub-infra/src/main/java/com/studyhub/infra/repository/UserRepositoryImpl.java:1`

- L22 `Optional<SysUser> findById(Long id)`
- L27 `Optional<SysUser> findByIdForUpdate(Long id)`
- L32 `List<SysUser> findByIds(Collection<Long> ids)`
- L40 `Optional<SysUser> findByUsernameOrEmail(String account)`
- L45 `boolean existsByUsername(String username)`
- L50 `boolean existsByEmail(String email)`
- L55 `void insert(SysUser user)`
- L60 `void updateLastLogin(Long userId, LocalDateTime loginAt, String clientIp)`
- L65 `void updatePassword(Long userId, String passwordHash, LocalDateTime passwordUpdatedAt)`
- L70 `int updateStatusIfCurrent(Long userId, int expectedStatus, int status, LocalDateTime mutedUntil, LocalDateTime updatedAt)`

### AiRateLimitInterceptor

`studyhub-infra/src/main/java/com/studyhub/infra/security/AiRateLimitInterceptor.java:1`

- L27 `boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)`

### AuthRateLimitFilter

`studyhub-infra/src/main/java/com/studyhub/infra/security/AuthRateLimitFilter.java:1`

- L48 `void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)`
- L175 `ServletInputStream getInputStream()`
- L179 `boolean isFinished()`
- L184 `boolean isReady()`
- L189 `void setReadListener(ReadListener readListener)`
- L205 `int read()`
- L210 `int read(byte[] bytes, int offset, int length)`
- L217 `BufferedReader getReader()`
- L224 `int getContentLength()`
- L229 `long getContentLengthLong()`

### AuthUserPrincipal

`studyhub-infra/src/main/java/com/studyhub/infra/security/AuthUserPrincipal.java:1`

- L29 `AuthUserPrincipal(Long userId, String username, String jti, Instant tokenExpiresAt, List<String> roles, List<String> permissions)`
- L58 `String getPassword()`
- L63 `boolean isAccountNonExpired()`
- L68 `boolean isAccountNonLocked()`
- L73 `boolean isCredentialsNonExpired()`
- L78 `boolean isEnabled()`

### ClientAddress

`studyhub-infra/src/main/java/com/studyhub/infra/security/ClientAddress.java:1`

- L11 `static String resolve(HttpServletRequest request)`

### JwtAuthenticationFilter

`studyhub-infra/src/main/java/com/studyhub/infra/security/JwtAuthenticationFilter.java:1`

- L50 `void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)`

### JwtTokenProvider

`studyhub-infra/src/main/java/com/studyhub/infra/security/JwtTokenProvider.java:1`

- L35 `JwtTokenProvider(JwtProperties properties)`
- L40 `IssuedToken generateAccessToken(Long userId, String username, Collection<String> roles, Collection<String> permissions)`
- L63 `IssuedToken generateRefreshToken(Long userId, String username)`
- L83 `String generateAttachmentDownloadToken(Long userId, String accessTokenId, String attachmentId, Instant expiresAt)`
- L96 `AttachmentDownloadToken parseAttachmentDownloadToken(String token, String attachmentId)`
- L106 `ParsedJwt parseToken(String token)`
- L134 `static String sha256Hex(String rawToken)`
- L163 `record IssuedToken(String jti, String token, Instant expiresAt)`
- L166 `record AttachmentDownloadToken(Long userId, String accessTokenId)`
- L169 `record ParsedJwt( String jti, Long userId, String username, String tokenType, List<String> roles, List<String> permissions, Instant issuedAt, Instant expiresAt )`

### RedisRateLimitService

`studyhub-infra/src/main/java/com/studyhub/infra/security/RedisRateLimitService.java:1`

- L42 `RedisRateLimitService(StringRedisTemplate stringRedisTemplate, MeterRegistry meterRegistry)`
- L46 `RedisRateLimitService(StringRedisTemplate stringRedisTemplate)`
- L52 `RateLimitDecision tryConsume(String bucketKey, int limit, Duration window)`

### RedisTokenBlacklistService

`studyhub-infra/src/main/java/com/studyhub/infra/security/RedisTokenBlacklistService.java:1`

- L29 `void blacklist(String jti, long ttlSeconds)`
- L44 `boolean isBlacklisted(String jti)`

### RestAccessDeniedHandler

`studyhub-infra/src/main/java/com/studyhub/infra/security/RestAccessDeniedHandler.java:1`

- L27 `void handle(HttpServletRequest request, HttpServletResponse response, AccessDeniedException accessDeniedException)`

### RestAuthenticationEntryPoint

`studyhub-infra/src/main/java/com/studyhub/infra/security/RestAuthenticationEntryPoint.java:1`

- L27 `void commence(HttpServletRequest request, HttpServletResponse response, AuthenticationException authException)`

### SecurityConfig

`studyhub-infra/src/main/java/com/studyhub/infra/security/SecurityConfig.java:1`

- L80 `SecurityFilterChain securityFilterChain(HttpSecurity http, ObjectProvider<RateLimitService> rateLimitServiceProvider)`
- L149 `WebMvcConfigurer rateLimitWebMvcConfigurer(ObjectProvider<RateLimitService> rateLimitServiceProvider)`
- L160 `void addInterceptors(InterceptorRegistry registry)`
- L167 `CorsConfigurationSource corsConfigurationSource()`
- L181 `PasswordEncoder passwordEncoder()`


## 附录 F. 依赖解析与测试文件清单

前端 lockfile 中直接依赖的解析版本（不联网，不输出 registry 凭据）。

| 项目 | 依赖 | 声明 | 锁定版本 |
| --- | --- | --- | --- |
| root | @playwright/test | ^1.65.1 | 1.65.1 |
| root | mysql2 | ^3.26.0 | 3.26.0 |
| root | tsx | ^4.23.15 | 4.23.15 |
| studyhub-web | axios | ^1.7.7 | 1.21.1 |
| studyhub-web | dompurify | ^3.2.0 | 3.5.0 |
| studyhub-web | lucide-vue-next | ^0.460.0 | 0.460.0 |
| studyhub-web | marked | ^15.0.0 | 15.0.12 |
| studyhub-web | md-editor-v3 | ^7.1.2 | 7.1.2 |
| studyhub-web | pdfjs-dist | 6.5.438 | 6.5.438 |
| studyhub-web | pinia | ^2.2.6 | 2.3.1 |
| studyhub-web | vue | ^3.5.13 | 3.5.46 |
| studyhub-web | vue-router | ^4.4.5 | 4.6.5 |
| studyhub-web | @tailwindcss/postcss | ^4.0.0 | 4.3.5 |
| studyhub-web | @types/dompurify | ^3.2.0 | 3.2.0 |
| studyhub-web | @types/node | ^22.9.0 | 22.20.7 |
| studyhub-web | @vitejs/plugin-vue | ^5.2.0 | 5.2.4 |
| studyhub-web | autoprefixer | ^10.4.20 | 10.7.0 |
| studyhub-web | postcss | ^8.4.49 | 8.5.34 |
| studyhub-web | tailwindcss | ^4.0.0 | 4.3.5 |
| studyhub-web | typescript | ^5.6.3 | 5.9.3 |
| studyhub-web | vue-tsc | ^2.1.10 | 2.2.12 |
| admin-ui | axios | ^1.7.7 | 1.21.1 |
| admin-ui | lucide-vue-next | ^0.460.0 | 0.460.0 |
| admin-ui | pinia | ^2.2.6 | 2.3.1 |
| admin-ui | vue | ^3.5.13 | 3.5.46 |
| admin-ui | vue-router | ^4.4.5 | 4.6.5 |
| admin-ui | @tailwindcss/postcss | ^4.0.0 | 4.3.5 |
| admin-ui | @types/node | ^22.9.0 | 22.20.7 |
| admin-ui | @vitejs/plugin-vue | ^5.2.0 | 5.2.4 |
| admin-ui | autoprefixer | ^10.4.20 | 10.7.1 |
| admin-ui | postcss | ^8.4.49 | 8.5.34 |
| admin-ui | tailwindcss | ^4.0.0 | 4.3.5 |
| admin-ui | typescript | ^5.6.3 | 5.9.3 |
| admin-ui | vue-tsc | ^2.1.10 | 2.2.12 |


测试文件：

- `shared/api/ai.test.ts`
- `shared/api/attachments.test.ts`
- `shared/api/http.test.ts`
- `shared/auth/session.test.ts`
- `shared/storage/upload-session-store.test.ts`
- `shared/utils/ai.test.ts`
- `studyhub-ai/tests/test_ai_api.py`
- `studyhub-ai/tests/test_hot_news_crawler.py`
- `studyhub-ai/tests/test_langgraph_migration.py`
- `studyhub-ai/tests/test_observability.py`
- `studyhub-ai/tests/test_prompts_and_config.py`
- `studyhub-ai/tests/test_usage_and_summary.py`
- `studyhub-app/src/test/java/com/studyhub/app/ai/HttpAiGatewayClientTest.java`
- `studyhub-app/src/test/java/com/studyhub/app/config/AsyncConfigTest.java`
- `studyhub-app/src/test/java/com/studyhub/app/config/AsyncTaskMetricsTest.java`
- `studyhub-app/src/test/java/com/studyhub/app/controller/AdminManagementWebMvcTest.java`
- `studyhub-app/src/test/java/com/studyhub/app/controller/AiControllerWebMvcTest.java`
- `studyhub-app/src/test/java/com/studyhub/app/controller/AttachmentControllerWebMvcTest.java`
- `studyhub-app/src/test/java/com/studyhub/app/controller/AuthAndRbacWebMvcTest.java`
- `studyhub-app/src/test/java/com/studyhub/app/controller/CircleAndTopicWebMvcTest.java`
- `studyhub-app/src/test/java/com/studyhub/app/controller/CommentAndNotificationWebMvcTest.java`
- `studyhub-app/src/test/java/com/studyhub/app/controller/DocumentControllerWebMvcTest.java`
- `studyhub-app/src/test/java/com/studyhub/app/controller/GovernanceWebMvcTest.java`
- `studyhub-app/src/test/java/com/studyhub/app/controller/PortalControllerWebMvcTest.java`
- `studyhub-app/src/test/java/com/studyhub/app/controller/UserGrowthWebMvcTest.java`
- `studyhub-app/src/test/java/com/studyhub/app/filter/RequestIdFilterTest.java`
- `studyhub-app/src/test/java/com/studyhub/app/FlywayMigrationTest.java`
- `studyhub-app/src/test/java/com/studyhub/app/logging/RequestIdJsonProviderTest.java`
- `studyhub-app/src/test/java/com/studyhub/app/persistence/AiSummaryPersistenceTest.java`
- `studyhub-app/src/test/java/com/studyhub/app/persistence/HotNewsPersistenceTest.java`
- `studyhub-app/src/test/java/com/studyhub/app/security/AuthControllerCookieTest.java`
- `studyhub-app/src/test/java/com/studyhub/app/security/RedisRateLimitServiceTest.java`
- `studyhub-app/src/test/java/com/studyhub/app/security/RedisTokenBlacklistServiceTest.java`
- `studyhub-app/src/test/java/com/studyhub/app/security/SecurityHardeningWebMvcTest.java`
- `studyhub-app/src/test/java/com/studyhub/app/service/AdminServiceTest.java`
- `studyhub-app/src/test/java/com/studyhub/app/service/AiServiceTest.java`
- `studyhub-app/src/test/java/com/studyhub/app/service/AiSummaryServiceTest.java`
- `studyhub-app/src/test/java/com/studyhub/app/service/AsyncTaskDispatcherTest.java`
- `studyhub-app/src/test/java/com/studyhub/app/service/AttachmentServiceTest.java`
- `studyhub-app/src/test/java/com/studyhub/app/service/AuditLogRecorderTest.java`
- `studyhub-app/src/test/java/com/studyhub/app/service/AuthServiceTest.java`
- `studyhub-app/src/test/java/com/studyhub/app/service/CircleAndTopicServiceTest.java`
- `studyhub-app/src/test/java/com/studyhub/app/service/CommentAndNotificationServiceTest.java`
- `studyhub-app/src/test/java/com/studyhub/app/service/CreatorApplicationStatusTypeHandlerTest.java`
- `studyhub-app/src/test/java/com/studyhub/app/service/DocumentServiceTest.java`
- `studyhub-app/src/test/java/com/studyhub/app/service/DocumentTrashServiceTest.java`
- `studyhub-app/src/test/java/com/studyhub/app/service/GovernanceServiceTest.java`
- `studyhub-app/src/test/java/com/studyhub/app/service/HonorBadgeProgressServiceTest.java`
- `studyhub-app/src/test/java/com/studyhub/app/service/HotNewsAgentServiceTest.java`
- `studyhub-app/src/test/java/com/studyhub/app/service/HotNewsCollectionSchedulerTest.java`
- `studyhub-app/src/test/java/com/studyhub/app/service/NotificationServiceEventTest.java`
- `studyhub-app/src/test/java/com/studyhub/app/service/NotificationSseHubTest.java`
- `studyhub-app/src/test/java/com/studyhub/app/service/PortalServiceTest.java`
- `studyhub-app/src/test/java/com/studyhub/app/service/RagLifecycleTest.java`
- `studyhub-app/src/test/java/com/studyhub/app/service/RbacServiceTest.java`
- `studyhub-app/src/test/java/com/studyhub/app/service/TestAuthenticatedUser.java`
- `studyhub-app/src/test/java/com/studyhub/app/service/UploadPersistenceIntegrationTest.java`
- `studyhub-app/src/test/java/com/studyhub/app/service/UserGrowthServiceTest.java`
- `studyhub-app/src/test/java/com/studyhub/app/StudyHubApplicationTests.java`
- `studyhub-app/src/test/resources/application.yml`