# StudyHub RBAC 权限体系设计文档

## 1. 设计原则

StudyHub 面向「技术知识库 + 学习圈子 + AI 学习助手」场景，采用 **「RBAC 四级角色权限 + 资源归属局部治理」** 的双层权限模型：

1. **最小权限与渐进式引导**：`访客`免登录即可浏览公开知识库与预览图片/PDF；登录成为`学习成员`后即可参与圈子讨论、创建学习笔记、使用 AI 问答与下载附件，降低新用户使用门槛。
2. **基础创作 vs 高阶能力分层**：将「Markdown 学习笔记创作、导入 `.md`、个人草稿箱」下放给所有`学习成员`；将「大型压缩包分片上传、AI 智能整理文档」等高资源消耗或专业创作能力保留给`认证创作者`。
3. **局部治理与全站治理分离**：明确区分「圈主（资源归属校验：`circle.ownerId == currentUserId`）」的本圈治理权，与`平台管理员`的全站级治理权，避免所有日常圈务都依赖平台管理员。

---

## 2. 角色体系定义

| 角色编码 | 中文名称 | 角色定位 | 获取方式 |
| :--- | :--- | :--- | :--- |
| `GUEST` | 访客 | 未登录匿名浏览者 | 默认未登录态 |
| `MEMBER` | 学习成员 | 社区主力学习者，支持笔记创作、加圈交流、建圈与 AI 问答 | 用户注册默认角色 |
| `AUTHOR` | 认证创作者 | 高阶内容生产者，具备附件/压缩包上传与 AI 文档整理能力 | 管理员授权 / 认证升级 |
| `ADMIN` | 平台管理员 | 平台全站治理、审核、字典/公告配置与审计人员 | 系统初始化 / 管理员指定 |

> **补充：局部治理身份（非独立全局角色）**  
> - **圈主**：任意`学习成员`及以上角色创建圈子后，即成为该圈 `ownerId`，自动拥有**本圈内**的入圈审批、加圈策略修改、话题置顶/加精/删帖权。  
> - **作者**：文档或话题的 `authorId` 本人，拥有对本人内容的编辑与删除权。

---

## 3. 完整功能权限矩阵

| 功能模块 | 功能权限项 | 访客 (`GUEST`) | 学习成员 (`MEMBER`) | 认证创作者 (`AUTHOR`) | 平台管理员 (`ADMIN`) | 后端校验方式 |
| :--- | :--- | :---: | :---: | :---: | :---: | :--- |
| 知识库浏览 | 浏览公开文档与 PDF/图片预览 | ✓ | ✓ | ✓ | ✓ | `SecurityConfig` `permitAll` |
| 知识库附件 | 下载大型压缩包附件（`.zip`/`.tar.gz`/`.7z`） | — | ✓ | ✓ | ✓ | 登录态鉴权 |
| 知识库笔记 | Markdown 创作、导入 `.md` 与发布学习笔记 | — | ✓ | ✓ | ✓ | `@PreAuthorize("hasAnyRole('MEMBER', 'AUTHOR', 'ADMIN')")` |
| 个人草稿箱 | 查看、编辑、删除本人草稿（`DRAFT`） | — | ✓ | ✓ | ✓ | `@PreAuthorize` + `authorId` 归属校验 |
| 圈子互动 | 加入学习圈子、发话题、嵌套评论与点赞 | — | ✓ | ✓ | ✓ | 登录态 + 成员状态校验 |
| 建圈与圈主治理 | 创建学习圈子，在**本人圈子**内审批入圈、置顶/加精/删帖 | — | ✓ | ✓ | ✓ | `circle.ownerId == userId \|\| ADMIN` |
| AI 学习助手 | AI 知识库问答（RAG）与文档速读（`speed-read`） | — | ✓ | ✓ | ✓ | 登录态鉴权 |
| 高阶创作工具 | 上传附件/大型压缩包与 AI 智能整理文档（`organize-document`） | — | — | ✓ | ✓ | `@PreAuthorize("hasAnyRole('AUTHOR', 'ADMIN')")` |
| 平台全站治理 | 跨圈删帖/下架、举报审核、字典/公告配置、审计与授予徽章 | — | — | — | ✓ | `@PreAuthorize("hasRole('ADMIN')")` |

---

## 4. 数据库与代码实现映射

### 4.1 核心权限表（`studyhub_schema.sql`）
- `sys_role`：`ADMIN`（1）、`AUTHOR`（2）、`MEMBER`（3）、`GUEST`（4），由 Flyway 基线迁移初始化。
- `sys_permission`：定义细粒度权限码，如 `doc:read`、`doc:write`、`attachment:archive:download`、`circle:participate`、`circle:approve`、`admin:moderation`、`admin:agent`、`admin:badge:grant`。
- `sys_role_permission`：
  - `MEMBER`（`role_id = 2`）已包含 `doc:read`、`doc:write`、`attachment:archive:download`、`circle:participate`。

### 4.2 后端关键控制点
- **知识库文档与草稿箱**：[DocumentController.java](file:///d:/2_Workspace/study-blog-circle/studyhub-app/src/main/java/com/studyhub/app/controller/DocumentController.java) 中 `/users/me/drafts`、`POST /documents`、`PUT /documents/{docId}`、`DELETE /documents/{docId}` 均放行 `MEMBER` / `AUTHOR` / `ADMIN`，并在 `DocumentServiceImpl` 中校验文档作者归属。
- **附件上传与 AI 整理**：[AttachmentController.java](file:///d:/2_Workspace/study-blog-circle/studyhub-app/src/main/java/com/studyhub/app/controller/AttachmentController.java) 与 [AiController.java](file:///d:/2_Workspace/study-blog-circle/studyhub-app/src/main/java/com/studyhub/app/controller/AiController.java) 的 `/organize-document` 保留 `AUTHOR` / `ADMIN` 限制。
- **圈主局部治理**：[CircleServiceImpl.java](file:///d:/2_Workspace/study-blog-circle/studyhub-app/src/main/java/com/studyhub/app/service/impl/CircleServiceImpl.java) 的 `requireOwnerOrAdmin` 与 [TopicServiceImpl.java](file:///d:/2_Workspace/study-blog-circle/studyhub-app/src/main/java/com/studyhub/app/service/impl/TopicServiceImpl.java) 的 `moderateTopic` / `deleteTopic` 均同时校验 `circle.ownerId` 与 `ADMIN`。
- **全站管理与字典配置**：[AdminGovernanceController.java](file:///d:/2_Workspace/study-blog-circle/studyhub-app/src/main/java/com/studyhub/app/controller/AdminGovernanceController.java)、[AdminDictController.java](file:///d:/2_Workspace/study-blog-circle/studyhub-app/src/main/java/com/studyhub/app/controller/AdminDictController.java) 等类级别标注 `@PreAuthorize("hasRole('ADMIN')")`。

### 4.3 前端联动点
- **角色中文映射**：[shared/constants/roles.ts](../shared/constants/roles.ts) 提供统一角色标签，用户端与管理端共用。
- **权限状态计算**：[auth.ts](file:///d:/2_Workspace/study-blog-circle/studyhub-web/src/stores/auth.ts) 中 `canPublishDoc` 允许 `MEMBER` / `AUTHOR` / `ADMIN`；`isAdmin` 仅允许 `ADMIN`。
- **可视化权限矩阵**：[ProfileView.vue](file:///d:/2_Workspace/study-blog-circle/studyhub-web/src/views/ProfileView.vue) 的「RBAC 权限矩阵」页签实时高亮当前登录角色所对应的权限列。
