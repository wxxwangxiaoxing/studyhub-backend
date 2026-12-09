# StudyHub 知识库体系（`/library` · `/docs/:id` · `/editor`）API 接口文档

> **适用页面**：`HomeView.vue`（知识库广场）、`DocumentDetailView.vue`（文档详情与评论）、`EditorView.vue`（Markdown 创作台与附件分片上传）。  
> **接口前缀**：`/api/v1`  
> **统一响应包装**：`Result<T>`（`code`、`message`、`data`、`timestamp`）。

---

## 一、接口总览清单

| 序号 | 所属页面 | Method & Path | 鉴权 | 说明 |
| --- | --- | --- | --- | --- |
| 1 | `/library` | `GET /api/v1/documents` | 公开（草稿需本人） | 知识库文档分页列表（分类/排序/检索） |
| 2 | `/library` | `POST /api/v1/users/me/checkin` | 需登录 | 每日学习签到（更新连续天数与热力图） |
| 3 | `/library` | `GET /api/v1/users/me/badges` | 需登录 | 获取个人荣誉墙徽章进度与置顶徽章 |
| 4 | `/docs/:id` | `GET /api/v1/documents/{docId}` | 公开（草稿需权限） | 获取文档详情、附件列表与互动状态 |
| 5 | `/docs/:id` | `PUT / DELETE /api/v1/documents/{docId}/like` | 需登录 | 点赞 / 取消点赞文档 |
| 6 | `/docs/:id` | `PUT / DELETE /api/v1/documents/{docId}/save` | 需登录 | 收藏 / 取消收藏文档 |
| 7 | `/docs/:id` | `GET /api/v1/attachments/{attId}/preview` | 发布后公开，未公开文档仅作者或管理员 | PDF 和图片安全预览（`nosniff`） |
| 8 | `/docs/:id` | `GET /api/v1/attachments/{attId}/download` | 压缩包需登录 | 支持 `HTTP 206 Range` 断点续传下载 |
| 8a | `/docs/:id` | `POST /api/v1/attachments/{attId}/download-ticket` | 需登录并具备附件下载权限 | 设置单附件下载 Cookie，供浏览器直接下载 |
| 9 | `/docs/:id` | `GET /api/v1/documents/{docId}/comments` | 公开 | 获取二级嵌套评论列表 |
| 10 | `/docs/:id` | `POST /api/v1/documents/{docId}/comments` | 需登录 | 发表评论/回复（自动解析 `@提及` 推通知） |
| 11 | `/docs/:id` | `DELETE /api/v1/comments/{commentId}` | 作者/管理员 | 删除评论或回复 |
| 12 | `/docs/:id` | `POST /api/v1/reports` | 需登录 | 提交文档或评论举报工单 |
| 13 | `/editor` | `POST /api/v1/documents` | `AUTHOR / ADMIN` | 创建草稿或正式发布文档，发布时记录索引同步任务 |
| 14 | `/editor` | `PUT /api/v1/documents/{docId}` | 作者 / `ADMIN` | 更新已有文档 |
| 15 | `/editor` | `DELETE /api/v1/documents/{docId}` | 作者 / `ADMIN` | 删除文档 |
| 16 | `/editor` | `POST /api/v1/uploads/init` | `AUTHOR / ADMIN` | 分片上传初始化与 SHA-256 秒传校验 |
| 17 | `/editor` | `PUT /api/v1/uploads/{uploadId}/chunks/{index}` | `AUTHOR / ADMIN` | 上传单个文件分片（5MB/片） |
| 18 | `/editor` | `POST /api/v1/uploads/{uploadId}/complete` | `AUTHOR / ADMIN` | 合并分片并执行文件魔数安全校验 |
| 19 | `/editor` | `POST /api/v1/ai/organize-document` | `AUTHOR / ADMIN` | 上传 PDF/TXT/MD 资料，AI 一键整理成草稿 |

---

## 二、知识库广场接口（`/library`）

### 1. 获取知识库文档列表
- **URL**：`GET /api/v1/documents`
- **Query 参数**：
  - `category`（可选）：`ALL`（默认） / `后端架构` / `前端工程` / `数据库` / `AI 工程` / `工程规范`
  - `sortBy`（可选）：`updatedAt`（最新） / `viewCount`（最热） / `likeCount`（最多赞）。无关键词时默认按更新时间排序，有关键词时默认按相关性排序。
  - `keyword`（可选）：在公开文档中匹配标题、摘要、Markdown 正文、标签及附件名，同时从 Qdrant 召回相关文档。响应总量为精确匹配与向量候选合并后的结果数，单次查询最多召回 100 个向量候选。向量服务不可用时保留精确匹配。
  - `status`（可选）：`PUBLISHED`（默认） / `DRAFT`（仅当 `authorId == currentUserId` 时允许查询本人草稿）
  - `page`（默认 `1`）、`size`（默认 `10`）
- **响应示例**：
```json
{
  "code": 0,
  "message": "ok",
  "data": {
    "total": 24,
    "page": 1,
    "size": 10,
    "items": [
      {
        "id": "doc-hadoop-cluster",
        "authorId": 101,
        "authorName": "林致远 · 资深全栈",
        "authorAvatar": "https://api.dicebear.com/9.x/avataaars/svg?seed=LinArch",
        "authorRole": "AUTHOR",
        "title": "Hadoop 3.1.3 完全分布式集群搭建实战（附安装包与配置模板）",
        "summary": "涵盖 3 节点虚拟机规划、SSH 免密、JDK 1.8/17 环境变量、HDFS + YARN 核心参数调优...",
        "category": "后端架构",
        "tags": ["Hadoop 3.1.3", "分布式集群", "大数据"],
        "status": "PUBLISHED",
        "aiIndexed": true,
        "attachmentCount": 3,
        "viewCount": 1680,
        "likeCount": 214,
        "commentCount": 6,
        "isLiked": true,
        "isSaved": false,
        "updatedAt": "2026-11-28 09:30"
      }
    ]
  }
}
```

### 2. 每日学习签到
- **URL**：`POST /api/v1/users/me/checkin`
- **鉴权**：需登录
- **逻辑**：按 `(user_id, CURRENT_DATE)` 写入 `user_checkin_log`（唯一索引防重复签到），同步累加 `sys_user.streak_days`。
- **响应示例**：
```json
{
  "code": 0,
  "message": "ok",
  "data": {
    "checkedInToday": true,
    "streakDays": 7,
    "alreadyCheckedIn": false
  }
}
```

---

## 三、文档详情与安全附件接口（`/docs/:id`）

### 3. 获取文档详情
- **URL**：`GET /api/v1/documents/{docId}`
- **权限校验**：若 `status == 'DRAFT'`，仅允许 `doc.authorId == currentUserId` 或 `ADMIN` 访问，否则返回 `40301`。
- **响应示例**：
```json
{
  "code": 0,
  "message": "ok",
  "data": {
    "id": "doc-hadoop-cluster",
    "authorId": 101,
    "authorName": "林致远 · 资深全栈",
    "authorAvatar": "https://api.dicebear.com/9.x/avataaars/svg?seed=LinArch",
    "authorPinnedBadges": [
      { "code": "DOC_ARCH", "name": "知识架构师", "tier": "GOLD", "imagePath": "/badges/doc.jpg" }
    ],
    "title": "Hadoop 3.1.3 完全分布式集群搭建实战（附安装包与配置模板）",
    "contentMd": "# Hadoop 3.1.3 完全分布式集群搭建实战...",
    "category": "后端架构",
    "tags": ["Hadoop 3.1.3", "分布式集群"],
    "status": "PUBLISHED",
    "aiIndexed": true,
    "viewCount": 1681,
    "likeCount": 214,
    "commentCount": 6,
    "isLiked": false,
    "isSaved": true,
    "inReadLater": true,
    "attachments": [
      {
        "id": "att-hadoop-pkg",
        "fileName": "hadoop-3.1.3.tar.gz",
        "ext": "tar.gz",
        "sizeBytes": 354840576,
        "sha256": "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
        "kind": "ARCHIVE",
        "requiresAuth": true,
        "downloadCount": 412
      }
    ],
    "updatedAt": "2026-11-28 09:30"
  }
}
```

### 4. 点赞 / 收藏文档
- **点赞**：`PUT /api/v1/documents/{docId}/like`（取消：`DELETE /api/v1/documents/{docId}/like`）
- **收藏**：`PUT /api/v1/documents/{docId}/save`（取消：`DELETE /api/v1/documents/{docId}/save`）
- **事务约束**：写入/删除 `doc_reaction` 与更新 `study_document.like_count` 必须处于同一本地事务；点赞成功同步向文档作者推送 `LIKE` 通知（通过 `dedup_key` 幂等防刷）。

### 5. 附件安全预览与断点续传下载
- 预览和下载均校验附件关联的文档。未公开文档仅作者或管理员可访问。无法关联到有效文档的旧附件返回 `404`。
- **安全内联预览**：`GET /api/v1/attachments/{attId}/preview`
  - 仅允许 `PDF` 与 `IMAGE`（`.png/.jpg/.webp`），禁止 `.svg/.html` 内联输出。
  - 响应头强制：`X-Content-Type-Options: nosniff`、`Content-Disposition: inline; filename*=UTF-8''...`。
  - 文档详情中的 PDF 逐页渲染到画布，草稿附件通过登录请求读取。
- **断点续传下载**：`GET /api/v1/attachments/{attId}/download`
  - 请求头可携带 `Range: bytes=0-1048575`，服务端返回 `HTTP 206 Partial Content` 与 `Content-Range`。
  - 有 SHA-256 的附件返回强 `ETag`。续传时 `If-Range` 不匹配会返回完整文件。
  - 若 `requiresAuth == true`（如 `.zip/.tar.gz/.7z` 压缩包），没有有效登录身份或下载凭证时返回 `401`。响应头使用 `Content-Disposition: attachment` 与 `X-Content-Type-Options: nosniff`。
- **浏览器下载凭证**：`POST /api/v1/attachments/{attId}/download-ticket`，使用 Access Token，成功后通过 `Set-Cookie` 设置仅用于该附件下载路径的 `HttpOnly` Cookie。
  - 凭证最长有效 15 分钟，且不会晚于原 Access Token 过期时间。每次下载和续传均复核账号及文档权限。过期后可回到详情页重新点击下载。
  - Cookie 默认仅通过 HTTPS 发送，沿用 `studyhub.auth.cookie-secure`。普通 HTTP 本地联调可按项目的开发配置调整。

### 6. 评论与 `@提及` 联动
- **获取评论**：`GET /api/v1/documents/{docId}/comments`（返回主评论及嵌套 `replies` 数组）。
- **发表评论**：`POST /api/v1/documents/{docId}/comments`
  - 请求体：
```json
{
  "parentId": null,
  "replyToUserId": null,
  "content": "> 建议先核对校验和再解压\n\n@陈小墨 · 学习者 这块我补充一下，JDK 17 需要额外加 JVM 参数。"
}
```
  - **后端副作用**：
    1. 向文档作者推送 `DOC_COMMENT`（或被回复人 `COMMENT_REPLY`）通知。
    2. 正则解析 `@用户名` / `@昵称`，向被提及成员推送 `COMMENT_MENTION` 通知，`targetRoute` 自动附带 `?commentId={newId}` 以便前端定位闪烁高亮。

---

## 四、创作工作台与 AI 整理接口（`/editor`）

### 7. 发布 / 保存文档
- **新建**：`POST /api/v1/documents`
- **更新**：`PUT /api/v1/documents/{docId}`
- **请求体**：
```json
{
  "title": "Java 17 + Spring Boot 3 Maven 多模块企业分层实战指南",
  "summary": "深入拆解 common / domain / infra / app 四模块边界约束...",
  "category": "后端架构",
  "tags": ["Java 17", "Spring Boot 3", "Maven多模块"],
  "status": "PUBLISHED",
  "contentMd": "# Java 17 + Spring Boot 3...",
  "attachmentIds": ["att-spring-pdf"]
}
```
- **后端副作用**：当 `status == 'PUBLISHED'` 时，文档变更会在同一事务中写入 `rag_document_sync` 任务，由后台协调器调用 Python AI 服务异步更新向量索引；当前未使用 Redis Stream。

### 8. 大附件分片上传与魔数安全校验
1. **初始化与秒传检查**：`POST /api/v1/uploads/init`
   - 入参：`{ "fileName": "hadoop-3.1.3.tar.gz", "sizeBytes": 354840576, "sha256": "...", "mimeType": "application/gzip" }`
   - 校验扩展名白名单（拒绝 `.svg/.html/.js/.exe/.sh/.bat`）；若 `doc_attachment` 已存在相同 `sha256`，直接秒传返回 `instantUpload: true` 与 `attachment`。
2. **并发分片上传**：`PUT /api/v1/uploads/{uploadId}/chunks/{chunkIndex}`（`multipart/form-data` 或 `application/octet-stream`）。
3. **合并与魔数校验**：`POST /api/v1/uploads/{uploadId}/complete`
   - 合并后读取文件头魔数（Magic Bytes）验证与扩展名一致（如 `%PDF-`、`PK\x03\x04`、`\x1f\x8b`），落盘使用 UUID `object_key`，**严禁服务端解压**。

### 9. 上传资料 AI 一键整理成文
- **URL**：`POST /api/v1/ai/organize-document`
- **鉴权**：`AUTHOR / ADMIN`
- **Content-Type**：`multipart/form-data`（字段 `file`，支持 `.pdf` / `.txt` / `.md`，最大 20MB）
- **分类来源**：服务端从 `doc_category` 字典读取候选分类与默认项，AI 返回分类必须属于候选集。
- **响应示例**：
```json
{
  "code": 0,
  "message": "ok",
  "data": {
    "suggestedTitle": "Spring Boot 3 源码解析 · 小星 AI 精读与实战笔记",
    "suggestedSummary": "基于上传资料自动提炼的结构化学习笔记，涵盖核心启动流程与自动装配机制。",
    "suggestedCategory": "后端架构",
    "suggestedTags": ["Spring Boot 3", "AI整理", "学习笔记"],
    "contentMd": "# Spring Boot 3 源码解析...\n\n## 1. 核心内容提炼..."
  }
}
```
> 当前接口不自动持久化原 PDF；如需保留附件，前端在整理后单独调用附件上传接口。
