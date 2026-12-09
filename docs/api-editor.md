# StudyHub 创作工作台（`/editor/:id?`）API 接口文档

> **适用页面**：`EditorView.vue`（Markdown 分屏编辑器、本地 `.md` 导入、图片拖拽上传、大附件/压缩包分片上传、AI 整理原始资料成文）。  
> **接口前缀**：`/api/v1`  
> **统一响应包装**：`Result<T>`（`code`、`message`、`data`、`timestamp`）。  
> **全局权限基线**：除只读查询外，创作工作台所有写操作均要求角色为 **`AUTHOR` 或 `ADMIN`**（`MEMBER` / `GUEST` 返回 `40301`）。

---

## 一、接口总览清单

| 序号 | 功能模块 | Method & Path | 鉴权 | 说明 |
| --- | --- | --- | --- | --- |
| 1 | 文档回显 | `GET /api/v1/documents/{docId}` | 作者 / `ADMIN` | 编辑已有文档或草稿时加载详情与附件 |
| 2 | 草稿箱 | `GET /api/v1/users/me/drafts` | `AUTHOR / ADMIN` | 获取当前用户的草稿箱列表 |
| 3 | 新建保存 | `POST /api/v1/documents` | `AUTHOR / ADMIN` | 保存草稿（`DRAFT`）或正式发布（`PUBLISHED`） |
| 4 | 更新保存 | `PUT /api/v1/documents/{docId}` | 作者 / `ADMIN` | 更新已有草稿或已发布文档 |
| 5 | 移入回收站 | `DELETE /api/v1/documents/{docId}` | 作者 / `ADMIN` | 移入回收站并保留 30 天。审核下架文档由管理员处理。见 [回收站说明](feature-document-trash.md)。 |
| 6 | 编辑器插图 | `POST /api/v1/uploads/images` | 文档作者（`AUTHOR`）或 `ADMIN` | 上传图片并绑定已有文档 |
| 7 | 分片初始化 | `POST /api/v1/uploads/init` | 文档作者（`AUTHOR`）或 `ADMIN` | 绑定已有文档，查询同文档的重复文件 |
| 8 | 分片上传 | `PUT /api/v1/uploads/{uploadId}/chunks/{index}` | `AUTHOR / ADMIN` | 5MB/片 并发分片上传 |
| 9 | 断点查询 | `GET /api/v1/uploads/{uploadId}/status` | `AUTHOR / ADMIN` | 查询已成功落盘的分片索引（断点续传） |
| 10 | 合并校验 | `POST /api/v1/uploads/{uploadId}/complete` | `AUTHOR / ADMIN` | 流式合并分片 + 魔数校验（严禁解压） |
| 11 | 移除附件 | `DELETE /api/v1/attachments/{attId}` | 文档作者（`AUTHOR`）或 `ADMIN` | 移除指定文档的附件 |
| 12 | AI 整理成文 | `POST /api/v1/ai/organize-document` | `AUTHOR / ADMIN` | 上传 PDF/TXT/MD，AI 提炼并填充创作台 |

---

## 二、文档草稿、发布与回显接口

### 1. 编辑回显文档 / 草稿
- **URL**：`GET /api/v1/documents/{docId}`
- **权限校验**：草稿（`DRAFT`）仅允许 `authorId == currentUserId` 或 `ADMIN` 读取。
- **响应核心字段**：`id`、`title`、`summary`、`category`、`tags`、`status`、`contentMd`、`attachments[]`、`updatedAt`。

### 2. 新建 / 更新并发布文档
- **新建**：`POST /api/v1/documents`
- **更新**：`PUT /api/v1/documents/{docId}`
- **请求体**：
```json
{
  "title": "Hadoop 3.1.3 完全分布式集群搭建实战（附安装包与配置模板）",
  "summary": "涵盖 3 节点虚拟机规划、SSH 免密、JDK 1.8/17 环境变量、HDFS + YARN 核心参数调优。",
  "category": "后端架构",
  "tags": ["Hadoop 3.1.3", "分布式集群", "大数据", "安装包"],
  "status": "PUBLISHED",
  "contentMd": "# Hadoop 3.1.3 完全分布式集群搭建实战\n\n...",
  "attachmentIds": ["att-hadoop-pkg", "att-hadoop-conf", "att-hadoop-pdf"]
}
```
- **字段校验规则**：
  - `title`：必填，`1 ~ 150` 字符。
  - `summary`：可选；为空时服务端自动从 `contentMd` 剥离 Markdown 标记截取前 140 字。
  - `category`：从 `GET /api/v1/dicts/doc_category` 返回的启用字典标签中选择。
  - `tags`：最多 5 个。
  - `status`：`DRAFT` 或 `PUBLISHED`。
- **发布副作用**：当 `status` 变为 `PUBLISHED` 时，文档变更会在同一事务中写入 `rag_document_sync` 任务，由后台协调器调用 Python AI 服务增量更新索引；当前未使用 Redis Stream。
- **响应示例**：
```json
{
  "code": 0,
  "message": "ok",
  "data": {
    "id": "doc-hadoop-cluster",
    "status": "PUBLISHED",
    "aiIndexed": false,
    "updatedAt": "2026-11-28 18:45"
  }
}
```

### 文档版本历史

打开已保存文档的创作台，点击「版本历史」。列表按版本号倒序分页，选中版本可查看标题、摘要、分类、标签和 Markdown，也可与当前编辑中的正文对比。

| 方法与路径 | 响应 |
| --- | --- |
| `GET /api/v1/documents/{docId}/revisions` | 分页返回 `revision`、`title`、`status`、`origin`、`editorId`、`savedAt`，正文在详情接口读取 |
| `GET /api/v1/documents/{docId}/revisions/{revision}` | 返回 `version` 元数据、`summary`、`category`、`tags` 和 `contentMd` |
| `POST /api/v1/documents/{docId}/revisions/{revision}/restore` | 在操作者名下创建私有草稿，返回新文档详情 |

只有文档作者和平台管理员可以查看或恢复历史。V10 迁移为已有文档保存一份上线时的快照。之后首次创建，以及可编辑内容或发布状态发生变化时，随文档写入同一事务保存新快照。删除原文档时清理其历史。

恢复生成新的文档 ID，附件需要按需重新上传。正文保留原有 Markdown 文本，其中的附件链接仍指向原地址并受原附件权限限制。

---

## 三、编辑器插图与大附件分片上传接口

### 3. Markdown 内联图片上传
- **URL**：`POST /api/v1/uploads/images`
- **Content-Type**：`multipart/form-data`（多文件使用同名 `files` 字段）
- 必填 `docId`，新文档应先保存草稿。创作台的附件与 Markdown 插图使用同一分片流程，正文中的预览地址在发布后保持有效。
- **安全防线**：
  - 仅允许 `.png / .jpg / .jpeg / .webp`，**严禁 `.svg`（防 XSS）**；
  - 单张大小 `<= 10MB`；
  - 校验文件头魔数（PNG `89 50 4E 47`、JPEG `FF D8 FF`、WebP `52 49 46 46`）；
  - 落盘文件名强制使用 `UUID`，与原始文件名解耦。
- **响应示例**：
```json
{
  "code": 0,
  "message": "ok",
  "data": {
    "urls": [
      "/api/v1/attachments/att-img-101/preview"
    ]
  }
}
```

### 4. 大附件 / 压缩包 3 段式分片上传

#### 4.1 初始化上传与 SHA-256 秒传检查
- **URL**：`POST /api/v1/uploads/init`
- **请求体**：
```json
{
  "docId": "doc-hadoop-cluster",
  "fileName": "hadoop-3.1.3.tar.gz",
  "sizeBytes": 354840576,
  "sha256": "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
  "mimeType": "application/gzip",
  "description": "Apache Hadoop 3.1.3 官方二进制压缩包"
}
```
- **安全校验**：
  - 扩展名黑名单拦截：`.svg / .html / .htm / .js / .exe / .sh / .bat` 直接返回 `40002`；
  - 允许白名单：`.pdf / .png / .jpg / .jpeg / .webp / .zip / .tar.gz / .tgz / .7z`；
  - 容量限制：压缩包 `<= 2GB`，PDF `<= 20MB`，图片 `<= 10MB`。本期创作台开放 PDF 和图片。
- **响应示例（未命中秒传）**：
```json
{
  "code": 0,
  "message": "ok",
  "data": {
    "instantUpload": false,
    "uploadId": "upl-8a4c2d1e",
    "chunkSizeBytes": 5242880,
    "totalChunks": 68,
    "uploadedChunks": []
  }
}
```
> 同一文档中的相同扩展名和 SHA-256 可以复用，跨文档分别保存。上传失败后创作台保留草稿，并通过状态接口查询当前会话已落盘的分片。会话失效时重新初始化。

#### 4.2 上传单个分片
- **URL**：`PUT /api/v1/uploads/{uploadId}/chunks/{chunkIndex}`
- **Content-Type**：`application/octet-stream`（或 `multipart/form-data` 字段 `chunk`）
- **响应示例**：
```json
{
  "code": 0,
  "message": "ok",
  "data": {
    "uploadId": "upl-8a4c2d1e",
    "chunkIndex": 0,
    "received": true
  }
}
```

#### 4.3 合并分片与魔数校验
- **URL**：`POST /api/v1/uploads/{uploadId}/complete`
- **安全规则**：
  1. 校验所有分片 `0 .. totalChunks-1` 完整，分片与合并后的大小须与初始化记录一致；
  2. 流式合并到隔离存储目录（UUID `object_key`），**严禁执行任何解压命令（防 Zip Slip / 炸弹）**；
  3. 校验合并后文件 `SHA-256` 与文件头魔数（`%PDF-`、`PK\x03\x04`、`\x1f\x8b`、`7z\xbc\xaf`）；
  4. 写入 `doc_attachment` 表，压缩包强制 `requires_auth = 1`。
- **响应示例**：
```json
{
  "code": 0,
  "message": "ok",
  "data": {
    "id": "att-hadoop-pkg",
    "fileName": "hadoop-3.1.3.tar.gz",
    "ext": "tar.gz",
    "sizeBytes": 354840576,
    "sha256": "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
    "kind": "ARCHIVE",
    "requiresAuth": true
  }
}
```

---

## 四、AI 整理原始资料成文接口

### 5. 上传原始资料由小星自动整理填充
- **URL**：`POST /api/v1/ai/organize-document`
- **鉴权**：`AUTHOR / ADMIN`
- **Content-Type**：`multipart/form-data`
  - `file`：支持 `.pdf / .txt / .md`（最大 `20MB`）
- **处理流程**：
  1. 校验扩展名与 PDF 文件魔数，提取纯文本；
  2. Java 从 `doc_category` 字典读取 `allowedCategories` 与 `defaultCategory`，Python 通过 LangGraph 执行解析、LLM 整理和分类校验；
  3. 模型输出分类不在候选集时回退到规则结果，规则未命中时使用字典默认分类；
  4. 当前接口不自动持久化原 PDF，前端可在需要时单独走附件上传流程。
- **响应示例**：
```json
{
  "code": 0,
  "message": "ok",
  "data": {
    "suggestedTitle": "Spring Boot 3 自动装配原理 · 小星 AI 精读与实战笔记",
    "suggestedSummary": "基于上传资料《SpringBoot3_自动装配.pdf》（2.3 MB）自动提炼的结构化学习笔记...",
    "suggestedCategory": "后端架构",
    "suggestedTags": ["Spring Boot 3", "AI整理", "学习笔记"],
    "contentMd": "# Spring Boot 3 自动装配原理...\n\n## 1. 核心流程脉络\n..."
  }
}
```

---

## 五、错误码补充约定

| 业务状态码 | HTTP Status | 含义 |
| --- | --- | --- |
| `40002` | `400` | 安全策略拦截：禁止上传可执行脚本、`.svg/.html` 或魔数不匹配 |
| `40301` | `403` | 当前角色无权发布文档或上传附件（需 `AUTHOR` 或 `ADMIN`） |
| `40904` | `409` | 分片不完整或 `SHA-256` 合并校验不一致 |
| `41300` | `413` | 文件大小超过限制（压缩包 `<= 2GB`，文档/图片 `<= 20MB`） |
