# AI 编程助手项目工作流指南（StudyHub 实战版）：从需求到上线

> 本文基于《AI 编程助手项目工作流指南（通用版）》针对 **StudyHub（个人学习文档博客与圈子讨论平台，项目路径：`D:\2_Workspace\study-blog-circle`）** 进行了企业级实战改造。核心工作流不变：**Research → Plan → Execute → Review → Ship**，以及 **40-20-40 法则**；所有示例、宪法文件、技术选型、数据模型、安全审计与里程碑均已对齐本项目需求。

很多人把 AI 编程助手当成“高级代码补全工具”，打开就开始让它写代码。这是最常见的错误用法。AI 编程助手真正的价值，是让它参与你从需求分析到项目上线的**每一个阶段**——尤其是在面向企业级设计的全栈项目中，前期的架构边界与安全设计决定了后续的可维护性。

---

## 先理解一个核心原则

所有成功的 AI 辅助开发工作流都遵循同一个模式：

**Research → Plan → Execute → Review → Ship**

翻译过来就是：调研 → 规划 → 执行 → 审查 → 交付。

这不是什么新发明——这就是软件工程的基本流程。但 AI 时代的关键区别在于：**AI 编程助手可以在每个阶段扮演不同的角色**，而不仅仅是“帮你写代码”那一步。

软件工程中有一个经典的 **40-20-40 法则**：40% 的时间应该花在规划和设计上，20% 花在编码上，40% 花在测试、安全审计和部署上。大多数人用 AI 工具时，把 90% 的注意力放在了那 20% 的编码上，这就是问题所在。

**通用版的关键认知**：不同 AI 工具的功能菜单各不相同，但支撑这套工作流的能力只有五种通用模式——

| 专属概念 | 通用模式 | 一句话说明 |
| --- | --- | --- |
| CLAUDE.md / GEMINI.md | **项目宪法文件** | 一份每次对话都会被 AI 遵守的持久规则文件（建议统一用 `AGENTS.md`） |
| Plan Mode | **只读规划纪律** | 规划期只讨论不改码：用工具自带的规划模式，或用明确指令约束 |
| Skill / Custom Prompt | **可复用提示词模板** | 把重复流程写成模板文件（如 `/prompts/implement.md`），需要时引用或粘贴 |
| Subagent（子代理） | **受限子会话** | 新开会话 + 只读约束 + 明确范围，隔离大任务（如安全审计、跨模块重构） |
| `/clear`、`/compact` | **会话卫生** | 每任务一个会话；长对话用“总结接力”压缩 |

---

## 第零步：项目初始化——搭好骨架再开工

在做任何事情之前，先完成两件事：**创建项目仓库（`D:\2_Workspace\study-blog-circle`）** 和 **写好项目宪法文件**。

### 创建项目宪法文件

宪法文件是项目的“根本大法”——每次 AI 参与开发时都应自动加载或被要求遵守。所以里面应该放那些**永远成立、每次对话都该遵守**的信息。

**放哪、叫什么**（不同工具的约定文件名）：

- 通用标准：`AGENTS.md`（建议作为**唯一事实源**）
- 各工具专属：Cursor 用 `.cursor/rules/`，GitHub Copilot 用 `.github/copilot-instructions.md`，Gemini CLI / Antigravity 用 `GEMINI.md`，Trae 用 `.trae/rules/`……
- **单源同步技巧**：以 `AGENTS.md` 为唯一事实源，各工具的专属文件只写一句“遵循本仓库 `AGENTS.md` 的全部约定”。

本项目的宪法文件（`AGENTS.md`）示例：

```markdown
# 项目：StudyHub — 企业级个人学习文档博客与圈子讨论平台

## 业务定位
- 个人知识沉淀与学习社区：支持 Markdown 在线编写与实时预览、多格式学习文档上传（.md / .pdf / 图片）、学习圈子话题讨论（发帖、嵌套评论、点赞）、基于角色的权限控制（管理员 / 作者 / 普通成员 / 访客）。

## 技术栈（企业级可演进架构）
- 后端：Java 17 + Spring Boot 3.x + Maven 多模块工程（`studyhub-common` / `studyhub-domain` / `studyhub-infra` / `studyhub-app`）
- 数据库与 ORM：MySQL 8.0 + MyBatis（XML 映射 + Flyway 迁移）
- 认证与安全：Spring Security + JWT（Access/Refresh 双 Token）+ `@PreAuthorize` RBAC 注解鉴权
- 文件与内容：抽象 `StorageService`（本地磁盘隔离存储 + 预留 MinIO/OSS）+ 文件魔数校验 + Marked/DOMPurify（XSS 消毒）
- 异步与 AI 扩展：当前使用 MySQL `rag_document_sync` 任务表与后台协调器，后续可替换为 Redis Stream / RabbitMQ / Kafka，对接 Python FastAPI AI 服务
- 前端：Vue 3 + TypeScript + Vite + Tailwind CSS + Pinia
- 测试与部署：JUnit 5 + Mockito + Testcontainers + Playwright（E2E）+ Docker Compose

## 项目结构
- `/studyhub-common` — 统一响应 `Result<T>`、错误码、安全与校验工具
- `/studyhub-domain` — 领域实体、枚举、领域事件、Service 与抽象接口
- `/studyhub-infra` — MyBatis Mapper/XML、MySQL/Redis 实现、本地存储实现、Spring Security 配置
- `/studyhub-app` — 启动类、Controller、DTO、全局异常处理、Flyway 脚本
- `/studyhub-web` — Vue 3 + TS + Tailwind CSS 前端工程
- `/storage/uploads` — 受控文件上传目录（与代码隔离，禁止脚本执行）
- `/docs` — 设计文档、ADR 架构决策记录、OpenAPI 契约
- `/prompts` — 可复用的 AI 提示词模板

## AI 协作规范
- 用中文交流，代码注释与提交信息保持清晰专业
- 涉及方案、表结构、接口变更类问题时，先给出计划并等我确认，再动手改代码
- 改动范围尽量小：不做需求之外的“顺手优化”
- 严禁绕过安全校验（如文件类型检查、RBAC 权限校验、XSS 过滤）
- 每完成一个模块，主动建议更新 /docs 中的相关文档

## 开发规范
- Git 提交遵循 Conventional Commits 格式（feat/fix/refactor/test/docs/chore）
- 新增核心业务逻辑与 API 必须有对应的集成测试用例
- 严格分层：Controller 不直接写 SQL，SQL 统一收敛在 Repository 层并使用参数化查询
- 统一错误响应格式：`{ code: string, message: string, details?: unknown }`

## 分支策略
- main：生产分支，只接受 PR 合并
- develop：集成分支
- feature/*：功能分支，从 develop 创建
```

**进阶技巧：分层宪法。** 你可以在 `/src/server/` 放后端专属规范（如参数化查询、错误码规范、文件流校验），在 `/src/client/` 放前端专属规范（如无障碍语义、XSS 防护、乐观更新回滚规则）。

### 搭建工程基础设施

这一步不要推迟到“开发阶段再说”，提前搭好会让后面所有阶段都更顺畅。你可以直接让 AI 帮你做：

```
帮我在 D:\2_Workspace\study-blog-circle 初始化工程骨架：
1. 初始化 Node.js ESM 项目，配置 TypeScript / ESLint + Prettier
2. 搭建分层目录结构（routes / controllers / services / repositories / middlewares / storage）
3. 配置 Husky + commitlint，规范提交信息
4. 创建基础 CI 流水线（GitHub Actions）：push 时执行 lint + test + build
5. 编写 Dockerfile 与 docker-compose.yml（含持久化卷映射：数据库文件与 /storage/uploads）
```

产出物：一个干净的、具备企业级工程基线的项目骨架。

---

## 前期：花 40% 的时间想清楚（写代码之前）

前期是整个项目中**投入产出比最高**的阶段。

### 只读规划纪律（通用版 Plan Mode）

任何工具都可以用下面任一方式做到“只读、只分析、不改代码”：

1. **工具自带规划模式优先**：使用 IDE/CLI 自带的 Plan 模式；
2. **没有规划模式就用指令约束**：在规划对话开头声明——
   ```
   本轮是规划讨论。只输出分析和方案，不要修改、创建或删除任何文件，
   也不要运行会改动状态的命令。我确认方案后才会让你动手。
   ```
3. **纯聊天工具**：天然只读，输出文档后手动保存到 `/docs`。

### 环节一：需求分析

**目标**：把“学习文档博客 + 圈子讨论”的想法变成清晰的、可验收的工程需求清单。

```
我要做一个企业级设计的“个人学习文档博客与圈子讨论平台（StudyHub）”。
请扮演资深产品经理，通过提问来面试我，帮我澄清需求。一次只问一个问题。
重点了解：
1. 学习文档形态（在线 Markdown 撰写 vs 上传 .md/.pdf/图片附件的关联关系）
2. 圈子讨论机制（公开/私密圈子、话题发帖、嵌套回复深度、置顶与精华）
3. 权限模型（访客、注册成员、作者、圈主、管理员的权限边界）
4. 非功能需求（单文件大小限制、检索延迟、并发与审计日志）
```

面试结束后输出结构化文档：

```
根据刚才的讨论，输出需求规格文档到 /docs/requirements.md，包含：
功能需求清单（文档管理、文件上传、圈子讨论、用户与权限）、
非功能需求（安全、性能、可用性）、用户故事、MVP 范围界定。
```

**产出物**：`/docs/requirements.md`

### 环节二：可行性验证（Spike）

**目标**：针对最容易踩坑的技术点做快速验证，避免写到一半返工。

在本项目中，最关键的技术不确定点有三个：**文件上传安全与预览**、**Markdown XSS 消毒**、**全文检索性能**。

```
针对 StudyHub 的三个核心技术点做可行性验证（Spike 代码放 /spikes/，不污染主工程）：
1. 文件上传与安全预览：对比本地隔离目录流式输出 vs S3/MinIO 对象存储；验证 .md 上传后自动解析正文入库、.pdf 使用安全响应头内联预览、拦截伪造扩展名（Magic Number 校验）与危险文件（如 .svg/.html 脚本注入）。
2. Markdown 渲染安全：验证服务端/客户端 Marked + DOMPurify 组合对代码高亮与恶意 XSS Payload 的过滤效果。
3. 全文检索：验证 SQLite FTS5（含中文分词/前缀匹配方案）vs PostgreSQL tsvector 的复杂度与性能。

从安全性、运维成本、扩展性三个维度对比并给出推荐结论。
```

**产出物**：`/docs/feasibility.md` + `/spikes/` 验证代码

### 环节三：技术选型

**目标**：确定技术栈并记录选型理由（ADR），防止半年后忘记决策背景。

```
创建技术选型决策记录（ADR）到 /docs/adr-001-tech-stack.md：
记录我们选择“Node.js + Express + 分层架构 + SQLite WAL（带 Repository 抽象以便未来平滑切换 PostgreSQL）”的理由，
以及为什么现阶段不直接上微服务或重量级 CMS 框架。
格式用标准 ADR：背景、决策、理由、后果与演进路径。
```

**产出物**：`/docs/adr-001-tech-stack.md`

### 环节四：UI/UX 原型

**目标**：在写前端代码前，验证核心页面布局与交互流程。

```
根据需求文档，为以下 4 个核心页面设计文本线框图（输出到 /docs/wireframes.md）：
1. 知识库首页与文档阅读页（左侧分类/标签筛选、顶部全文搜索、正文目录 TOC、附件下载/PDF 内联预览、文末评论区）
2. 文档创作与上传工作台（左右分屏 Markdown 编辑与实时预览、拖拽上传 .md 自动填充、附件上传进度与格式校验提示）
3. 学习圈子广场与话题详情页（圈子卡片列表、加入/退出、置顶话题、楼中楼嵌套回复、点赞交互）
4. 个人中心与管理面板（我的文档草稿/已发布、我加入的圈子、个人资料与密码修改、权限状态展示）

每个页面包含：布局结构、关键交互状态（空状态/加载中/无权限提示）、组件列表。
```

**产出物**：`/docs/wireframes.md`

### 环节五：数据模型设计

**目标**：定义核心实体、索引、外键约束与审计字段。**改表结构的成本远高于改业务逻辑。**

```
根据需求文档，设计 StudyHub 的数据模型（输出到 /docs/data-model.md）：
1. 画出实体关系图（Mermaid erDiagram），涵盖：
   - users（角色 role: admin/author/member、密码哈希、个人简介）
   - documents（作者、标题、slug、summary、content_md、category、tags、status: draft/published、附件元数据、阅读/点赞计数）
   - circles（名称、slug、简介、圈主 owner_id、成员/话题计数）
   - circle_members（联合主键 circle_id + user_id、圈内角色 owner/moderator/member）
   - topics（所属圈子、作者、标题、正文、is_pinned、回复/点赞计数）
   - comments（多态关联 target_type: document/topic + target_id、自关联 parent_id 支持嵌套回复）
   - likes（user_id + target_type + target_id 联合唯一索引，防重复点赞）
2. 标注所有高频查询的索引设计（如 documents(status, created_at)、topics(circle_id, is_pinned, updated_at)、comments(target_type, target_id, created_at)）
3. 说明软删除（deleted_at）、乐观锁/计数一致性策略及审计字段（created_at, updated_at）。
```

**产出物**：`/docs/data-model.md` + 数据库初始化/迁移脚本

### 环节六：API 契约设计

**目标**：定义前后端通信的“合同”，让前端与后端可以并行开发、互不阻塞。

```
根据需求和数据模型，设计 RESTful API（输出 /docs/api-spec.yaml 与 /docs/api-design.md）：
1. 认证与用户：POST /api/auth/register、login、logout、GET /api/auth/me、PATCH /api/auth/profile
2. 文档与附件：
   - GET /api/documents（支持 q 全文检索、category、tag、status、游标/页码分页）
   - POST /api/documents（支持 JSON 与 multipart/form-data 上传 .md/.pdf/图片）
   - GET/PATCH/DELETE /api/documents/:id（严格校验作者/管理员权限与草稿可见性）
   - GET /api/uploads/:filename（受控访问与安全响应头）
3. 圈子与话题：
   - GET/POST /api/circles、POST /api/circles/:id/join
   - GET/POST /api/circles/:id/topics、GET/DELETE /api/topics/:id、PATCH /api/topics/:id/pin
4. 互动（评论与点赞）：
   - GET/POST /api/comments、DELETE /api/comments/:id
   - POST /api/likes/toggle

约定：
- 统一错误响应：{ code: string, message: string, details?: object }
- 认证方式：HttpOnly Cookie + Bearer Token 双支持
- 明确标注每个接口的最低权限要求（Public / Member / Author / CircleOwner / Admin）
```

**产出物**：`/docs/api-spec.yaml` + `/docs/api-design.md`

### 环节七：架构设计

**目标**：确定系统组件边界、请求链路与部署拓扑。

```
输出系统架构设计到 /docs/architecture.md：
1. 画系统组件图（Mermaid flowchart）：浏览器端、API 网关/限流层、Express 业务分层（Middleware -> Controller -> Service -> Repository）、SQLite/PostgreSQL、本地隔离存储/对象存储。
2. 描述两条核心数据流：
   - 文档上传链路（请求鉴权 -> Multer 临时落盘 -> 魔数与大小校验 -> .md 解析/附件归档 -> 入库 -> 返回安全 URL）
   - 圈子话题与嵌套回复链路（鉴权 -> 圈子成员校验 -> 事务写入评论并更新话题 reply_count）
3. 设计部署架构：本地开发环境 vs 生产单机/容器化环境（Nginx 静态资源与反向代理、上传目录禁执行权限配置）。
```

**产出物**：`/docs/architecture.md`

### 环节八：风险识别

**目标**：在写业务代码前，把企业级项目最容易出事的漏洞和风险提前暴露。

```
基于当前设计做风险评估，输出到 /docs/risk-assessment.md：
1. 安全风险（高优）：
   - 恶意文件上传（伪造 MIME、SVG/HTML 引发存储型 XSS、路径穿越 `../`）
   - Markdown 渲染 XSS（未消毒的 `<script>`、`javascript:` 伪协议、`onerror` 属性）
   - 越权访问（IDOR：未授权用户读取他人草稿、普通成员删除他人评论或置顶话题）
   - 暴力破解与刷赞（登录接口、点赞接口缺少速率限制）
2. 性能与数据一致性风险：
   - 嵌套评论查询的 N+1 问题
   - 点赞/回复计数与明细表不一致（需事务保证）
   - 大文件上传阻塞事件循环或耗尽磁盘
3. 进度风险：若需提前交付 MVP，优先保留核心文档读写+圈子发帖，延后复杂全文分词与通知推送。

每项给出：概率、影响程度、具体技术应对措施。
```

**产出物**：`/docs/risk-assessment.md`

### 环节九：计划拆分

**目标**：把设计拆成粒度为 1-4 小时的可交付里程碑。

```
输出开发计划到 /docs/project-plan.md，按 4 个里程碑拆解：
- M1（基座与认证）：工程骨架 + 数据库 Schema + 注册/登录/RBAC 中间件 + 统一错误处理与日志
- M2（学习文档与上传）：文档 CRUD + Markdown 分屏编辑器 + .md 解析与 .pdf/图片安全上传及预览
- M3（圈子与讨论社区）：圈子管理 + 加入/退出 + 话题发帖与置顶 + 嵌套评论 + 事务性点赞
- M4（企业级加固与交付）：全文搜索 + 集成/E2E 测试 + 只读安全审计 + 性能调优 + Docker 部署文档
```

**产出物**：`/docs/project-plan.md`

### 前期总结

前期结束时，`/docs` 目录应沉淀这 10 份核心文档：

```
/docs
├── requirements.md          # 需求规格（文档/上传/圈子/RBAC）
├── feasibility.md           # 可行性验证（文件安全/XSS/全文检索）
├── adr-001-tech-stack.md    # 技术选型决策
├── wireframes.md            # 核心页面线框图
├── data-model.md            # 数据模型与索引设计
├── api-spec.yaml            # OpenAPI 契约
├── api-design.md            # 接口可读文档
├── architecture.md          # 系统架构与安全边界
├── risk-assessment.md       # 风险与安全防护清单
└── project-plan.md          # 4 阶段里程碑计划
```

**它们不仅是给团队看的文档，更是给后续每一轮 AI 对话的“持久外部记忆”。**

---

## 中期：集中精力写代码（20%）

有了清晰的设计与契约，中期只需用 **提示词模板** 固化开发动作，保持高内聚、低返工。

### 推荐创建的 3 个项目模板（存放于 `/prompts/`）

#### 模板 1：implement（功能实现 — TDD 流程）

保存为 `/prompts/implement.md`：

```markdown
# 提示词模板：implement

按以下步骤实现 StudyHub 功能：

1. **对齐契约**：阅读 /docs/requirements.md、/docs/data-model.md 与 /docs/api-design.md 中对应章节；有歧义先提问。
2. **测试先行（Red）**：编写单元或 API 集成测试，必须覆盖：正常路径、边界条件、**权限越权（401/403）** 与非法输入（400）。运行测试确认失败。
3. **最小实现（Green）**：严格按 Repository -> Service -> Controller -> Route 分层编写最少代码让测试通过；禁止在 Controller 写 SQL。
4. **重构与安全自检**：消除重复逻辑，检查输入校验、XSS 过滤与事务边界；再次运行测试确认通过。
5. **变更总结**：列出修改文件与测试结果；若发现 /docs 契约需同步更新，主动提示。

使用方式："用 implement 流程实现：<功能名称>"
```

#### 模板 2：review（企业级代码审查）

保存为 `/prompts/review.md`：

```markdown
# 提示词模板：review

对指定代码做以下维度的只读审查（不直接改代码）：

1. **正确性与事务**：边界条件、空值、点赞/回复计数是否在事务中原子更新？
2. **安全性（重点）**：
   - 是否存在 IDOR 越权（如未校验 `doc.author_id === req.user.id`）？
   - 文件上传是否校验了扩展名、MIME、大小并使用随机安全文件名？
   - Markdown 输出是否经过消毒？SQL 是否全参数化？
3. **性能**：评论树/列表是否存在 N+1 查询？分页查询是否命中索引？
4. **规范性**：是否遵守 AGENTS.md 的分层与统一错误码约定？
5. **测试覆盖**：权限边界和异常分支是否有对应测试？

按 🔴必须修复 / 🟡建议改进 / 🟢可选优化 分类输出，附具体文件路径、行号与修复示例。
```

#### 模板 3：commit（提交变更）

保存为 `/prompts/commit.md`：

```markdown
# 提示词模板：commit

1. 运行 `git status` 和 `git diff` 检查变更。
2. 按 Conventional Commits 生成中文提交信息：`type(scope): description`
   - 常用 scope：`auth` / `docs` / `upload` / `circles` / `topics` / `comments` / `ui` / `infra`
3. 若包含多个不相关改动，拆分为多个 commit；确认未误提交 `/storage/uploads` 测试文件或 `.env` 密钥。
4. 执行 `git add` 与 `git commit`。
```

### 每日开发节奏（以“文件上传与文档发布”为例）

1. **新开干净会话**：避免把认证模块的调试噪音带入文档模块。
2. **只读规划**：
   ```
   本轮先规划。我要实现 M2 的“学习文档上传与 Markdown 预览”功能。
   请阅读 /docs/api-design.md 和 /docs/risk-assessment.md 的上传安全部分，
   输出实现方案与涉及文件清单，不要改代码。
   ```
3. **确认后按模板实现**：
   ```
   方案确认。用 implement 流程实现：学习文档创建与 .md/.pdf/图片安全上传接口。
   ```
4. **审查与提交**：
   ```
   用 review 模板审查本次上传模块改动。
   ```
   修复问题后执行 `commit` 模板。
5. **长任务总结接力**：如果某个模块（如前端分屏编辑器 + PDF 预览）调试较长，让 AI 输出 500 字以内的交接摘要（目标、已完成、卡点、下一步），新开会话继续。

---

## 后期：测试、安全审计和发布（40%）

### 集成测试与 E2E 测试

中期已完成各模块的接口单测，后期重点验证**跨模块业务闭环与权限边界**：

```
根据 /docs/api-design.md，编写完整 API 集成测试与 Playwright E2E 测试：
1. 完整业务流：访客浏览公开文档 -> 注册账号 -> 登录 -> 上传 .md 学习文档并附带 .pdf -> 加入“系统架构”圈子 -> 发布讨论话题 -> 其他成员嵌套回复与点赞。
2. 权限与安全边界（重点）：
   - 访客尝试访问 `draft` 草稿文档或调用发帖接口 -> 必须返回 401/403
   - 普通成员 A 尝试修改/删除作者 B 的文档、置顶他人圈子话题 -> 必须返回 403
   - 上传伪装成图片的 `.html`/`.svg` 或超大文件 -> 必须被拦截并返回 400/413
   - 提交含 `<script>alert(1)</script>` 的 Markdown 与评论 -> 渲染输出必须被安全转义/过滤
3. 使用独立测试数据库与临时上传目录，每个用例结束后自动清理。
```

### 安全审计——受限子会话的最佳使用场景

在发布前，**新开一个完全隔离的只读会话**（如有条件切换到最强推理模型），专门做一次全库安全审计：

```
你现在是资深应用安全审计工程师，对 StudyHub（D:\2_Workspace\study-blog-circle）进行全面安全审查。

【硬性约束】
1. 本轮为只读审计：禁止创建、修改、删除任何文件，禁止执行改动状态的命令。
2. 不确定的结论标注“待人工确认”，严禁编造文件名或行号。
3. 按 /src/server、/src/client、配置文件分批扫描。

【重点审查清单】
1. 文件上传与静态资源安全
   - 上传目录是否与代码/可执行目录隔离？是否防止路径穿越（`path.basename` / 规范化路径校验）？
   - 下载/预览接口是否设置 `X-Content-Type-Options: nosniff` 与合理的 `Content-Disposition`？
2. XSS 与内容安全
   - Markdown 渲染、评论内容、用户名展示是否存在 DOM XSS 或存储型 XSS？
   - 是否配置了 CSP（Content-Security-Policy）响应头？
3. 认证、会话与 RBAC 越权（IDOR）
   - JWT 密钥是否硬编码？Token 过期与登出机制是否健壮？
   - 所有写操作及私密/草稿读操作是否均有服务端鉴权与资源归属校验？
4. 注入与数据库安全
   - 是否存在拼接 SQL 字符串的查询？
   - 排序字段（`sortBy`）与分页参数是否做了白名单校验？
5. 接口防护与信息泄露
   - 登录、注册、上传、发帖接口是否配置了速率限制（Rate Limiting）？
   - 生产环境错误响应是否隐藏了堆栈信息（Stack Trace）？

【输出】
按 Critical / High / Medium / Low 排序输出结构化报告（含位置、攻击场景、修复建议），保存或输出为 /docs/security-audit.md。
```

### 性能优化

```
针对 StudyHub 做性能基线检查与优化建议：
1. 数据库查询：检查话题列表、嵌套评论加载是否存在 N+1 问题；验证全文搜索与分页查询的执行计划（EXPLAIN QUERY PLAN）。
2. 文件传输：PDF/大图预览是否支持 HTTP Range 请求与浏览器缓存头（ETag / Cache-Control）？
3. 前端体验：Markdown 编辑器与代码高亮组件是否按需加载？列表滚动与点赞是否做了防抖与乐观更新？
```

### 文档与发布上线

```
准备 StudyHub v1.0.0 发布：
1. 完善根目录 README.md（架构亮点、本地快速启动、默认测试账号说明、目录结构）
2. 编写 /docs/deployment.md（环境变量清单、Docker Compose 生产部署、SQLite/上传目录定期备份与回滚方案）
3. 检查所有集成测试与 E2E 测试全绿、无未提交的临时测试文件
4. 更新 CHANGELOG.md 并生成发布 PR 描述
```

---

## 主流工具适配速查

| 工具 | 项目宪法文件 | 规划期做法 | 提示词模板载体 | 备注 |
| --- | --- | --- | --- | --- |
| Antigravity / Gemini CLI | `GEMINI.md` / `AGENTS.md` | 新会话 + 只读规划指令 | `/prompts/*.md` 引用 | 支持子代理隔离审计 |
| Cursor | `.cursor/rules/*.mdc` | Agent 模式先出方案再放行 | Rules（按需触发） | 支持前后端分层规则 |
| Claude Code | `CLAUDE.md` | Plan Mode（Shift+Tab ×2） | `.claude/skills/` | 支持原生 `/compact` |
| GitHub Copilot | `.github/copilot-instructions.md` | VS Code Plan 模式 | `.github/prompts/*.prompt.md` | prompt 文件即模板 |
| OpenAI Codex CLI | `AGENTS.md` | 审批模式区分规划与执行 | `/prompts/` 手动引用 | 原生遵循 `AGENTS.md` |
| Trae / Windsurf / 通义灵码 | 各自规则文件（引用 `AGENTS.md`） | 规划/问答模式先确认 | 规则文件或本地模板 | 保持规则单源同步 |

**通用兜底原则**：不要把工作流绑死在单一工具的独占功能上。把智慧沉淀在 `AGENTS.md`、`/docs` 和 `/prompts` 文件里，换任何工具都能无缝接手。

---

## 避坑指南：本项目特别需要注意的 5 条铁律

1. **不要跳过前期的表结构与权限矩阵设计**：文档草稿权限、圈子成员角色、多态评论/点赞的索引一旦线上跑起来再改，迁移成本极高。
2. **上传安全永远是第一优先级**：切勿信任前端传来的 `Content-Type` 或文件名，必须服务端重命名 + 大小限制 + 隔离存储 + 严格响应头。
3. **每个模块一个独立会话**：认证、文档上传、圈子评论分开会话开发，通过 `/docs/api-design.md` 和 `/docs/data-model.md` 对齐上下文，不要在一个超长对话里从头写到尾。
4. **文件是最好的记忆**：不要指望 AI 记住 50 轮前讨论的错误码格式，直接让它读 `/docs/api-design.md`。
5. **用只读子会话做最后一道防线**：写代码的人（或会话）容易对自己的漏洞产生盲区，务必新开只读会话按安全清单做一次“红队审计”。

---

## 总结

用 AI 编程助手构建企业级 **StudyHub** 的核心心法依然是三句话：

> **前期用只读纪律把架构、模型与安全边界想清楚，中期用提示词模板固化 TDD 与分层实现，后期用隔离的只读子会话做集成测试与安全审计。**

记住 **40-20-40 法则**——真正的资深全栈工程效率，不在于让 AI 多快吐出几千行代码，而在于前 40% 的严谨设计与后 40% 的可靠验证。
