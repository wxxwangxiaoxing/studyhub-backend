# StudyHub 首页（`/`）完整 API 接口文档

> **适用页面**：`PortalHomeView.vue`（AI 工具导航 + 编程实时热榜 + 站内文档/圈子联动）及首页顶部壳层（`AnnouncementBar`、`AppHeader` 未读角标）。  
> **接口前缀**：`/api/v1`  
> **统一响应包装**：沿用 `studyhub-common` 中的 `Result<T>` 结构：

```json
{
  "code": 0,
  "message": "ok",
  "data": {},
  "timestamp": "2026-11-28T18:38:00+08:00"
}
```

> **鉴权约定**：标注「需登录」的接口需在请求头携带 `Authorization: Bearer <access_token>`；标注「公开（登录态增强）」的接口未登录时返回公共视图，登录后额外返回当前用户的置顶、收藏、入圈等个性化状态。

---

## 一、接口总览清单

| 序号 | 模块 | Method & Path | 鉴权 | 说明 |
| --- | --- | --- | --- | --- |
| 1 | 首页外壳 | `GET /api/v1/announcements/active` | 公开 | 获取当前生效的顶部全站公告 |
| 2 | 首页外壳 | `GET /api/v1/notifications/unread-count` | 需登录 | 获取未读通知数（Redis 缓存轻量轮询） |
| 3 | AI 工具导航 | `GET /api/v1/portal/tools` | 公开（登录态增强） | 获取官方工具 + 个人自定义工具及置顶状态 |
| 4 | AI 工具导航 | `PUT /api/v1/portal/tools/{toolId}/pin` | 需登录 | 置顶常用工具 |
| 5 | AI 工具导航 | `DELETE /api/v1/portal/tools/{toolId}/pin` | 需登录 | 取消置顶工具 |
| 6 | AI 工具导航 | `POST /api/v1/portal/tools/custom` | 需登录 | 新增个人自定义工具并自动置顶 |
| 7 | AI 工具导航 | `DELETE /api/v1/portal/tools/custom/{toolId}` | 需登录 | 删除个人自定义工具 |
| 8 | 编程实时热榜 | `GET /api/v1/portal/hot-news` | 公开（登录态增强） | 获取 Redis 缓存热榜列表（支持按来源筛选） |
| 9 | 稍后阅读 | `POST /api/v1/users/me/read-later` | 需登录 | 将热榜或文档加入个人「稍后阅读」 |
| 10 | 稍后阅读 | `DELETE /api/v1/users/me/read-later/{refId}` | 需登录 | 从「稍后阅读」移除 |
| 11 | 小星速读 | `POST /api/v1/ai/speed-read` | 需登录 | 针对单条热榜生成 3 要点速读（SSE 流式） |
| 12 | 站内联动 | `GET /api/v1/documents` | 公开 | 获取首页底部「最新知识沉淀」（2 篇） |
| 13 | 站内联动 | `GET /api/v1/circles` | 公开（登录态增强） | 获取「活跃技术学习圈」（2 个）及加入状态 |
| 14 | 站内联动 | `POST /api/v1/circles/{circleId}/join` | 需登录 | 一键加入公开圈子（`PUBLIC`） |
| 15 | 站内联动 | `POST /api/v1/circles/{circleId}/join-requests` | 需登录 | 提交入圈审批申请（`APPROVAL`） |
| 16 | 站内联动 | `DELETE /api/v1/circles/{circleId}/leave` | 需登录 | 退出已加入的圈子 |
| 17 | 热榜讨论 | `POST /api/v1/circles/{circleId}/topics` | 需登录 | 点击「去圈子聊聊」发布热榜讨论话题 |

---

## 二、接口详细定义

### 1. 获取当前生效全站公告
- **URL**：`GET /api/v1/announcements/active`
- **鉴权**：公开
- **响应示例**：
```json
{
  "code": 0,
  "message": "ok",
  "data": {
    "id": "ann-1",
    "badge": "v2.0 升级",
    "content": "StudyHub 全新上线「AI 工具导航与编程实时热榜」首页，支持小星助手一键速读与转存笔记。",
    "linkText": "立即体验",
    "linkUrl": "/assistant"
  }
}
```
> 若当前无生效公告，`data` 返回 `null`。

---

### 2. 获取未读通知数（轻量轮询）
- **URL**：`GET /api/v1/notifications/unread-count`
- **鉴权**：需登录
- **缓存策略**：优先读取 Redis `studyhub:notif:unread:{userId}`（TTL 5 分钟），数据库变更时删除失效。
- **响应示例**：
```json
{
  "code": 0,
  "message": "ok",
  "data": {
    "unreadCount": 3
  }
}
```

---

### 3. 获取首页 AI 工具导航列表
- **URL**：`GET /api/v1/portal/tools`
- **Query 参数**：
  - `category`（可选）：`ALL`（默认） / `CHAT` / `CODING` / `UTILITY`
  - `keyword`（可选）：关键词模糊匹配名称、标签或描述
- **响应示例**：
```json
{
  "code": 0,
  "message": "ok",
  "data": {
    "pinnedToolIds": ["chatgpt", "gemini", "cc-switch", "magpie"],
    "items": [
      {
        "id": "cc-switch",
        "name": "cc-switch",
        "category": "UTILITY",
        "categoryLabel": "效率与切换",
        "tag": "配置切换器",
        "description": "一键切换 Claude Code / Codex / Gemini CLI 的 API 供应商、端点与模型配置。",
        "url": "https://github.com/farion1231/cc-switch",
        "isCustom": false,
        "isPinned": true
      },
      {
        "id": "magpie",
        "name": "Magpie",
        "category": "UTILITY",
        "categoryLabel": "效率与切换",
        "tag": "Windows 窗口超分",
        "description": "Windows 开源高质量窗口缩放与超分辨率工具（FSR / Anime4K / NIS）。",
        "url": "https://github.com/Blinue/Magpie",
        "isCustom": false,
        "isPinned": true
      }
    ]
  }
}
```

---

### 4. 置顶 / 取消置顶工具
- **置顶**：`PUT /api/v1/portal/tools/{toolId}/pin`
- **取消置顶**：`DELETE /api/v1/portal/tools/{toolId}/pin`
- **鉴权**：需登录
- **响应示例**：
```json
{
  "code": 0,
  "message": "ok",
  "data": {
    "toolId": "magpie",
    "pinned": true
  }
}
```

---

### 5. 新增 / 删除个人自定义工具
- **新增**：`POST /api/v1/portal/tools/custom`
- **请求体**：
```json
{
  "name": "本地 Ollama",
  "category": "CHAT",
  "tag": "本地大模型",
  "description": "内网本地部署的 Qwen / DeepSeek 推理服务",
  "url": "http://localhost:11434"
}
```
> 服务端需校验 `url` 协议仅允许 `http://` 或 `https://`，防止 `javascript:` XSS 注入。
- **响应示例**：返回新建的 `CustomAiTool` 对象（并自动写入 `user_pinned_tool`）。
- **删除**：`DELETE /api/v1/portal/tools/custom/{toolId}`（需校验 `owner_id == currentUserId`）。

---

### 6. 获取编程消息实时热榜
- **URL**：`GET /api/v1/portal/hot-news`
- **Query 参数**：
  - `source`（可选）：`ALL`（默认） / `GITHUB` / `HN` / `CN`
  - `limit`（可选）：默认 `8`，最大 `20`
- **缓存策略**：直接读取 Redis `studyhub:hotnews:{source}`（由 Python 热榜智能体每 15~30 分钟定时刷新写入），接口响应 `< 10ms`。
- **响应示例**：
```json
{
  "code": 0,
  "message": "ok",
  "data": {
    "lastSyncedAt": "2026-11-28T18:30:00+08:00",
    "items": [
      {
        "id": "news-1",
        "title": "MCP Server 工具生态爆发：如何用统一协议接入本地知识库与 CLI",
        "source": "GITHUB",
        "sourceLabel": "GitHub Trending",
        "heat": "4.8k ★",
        "tag": "AI 工程",
        "url": "https://github.com/trending",
        "aiSummary": "统一上下文协议连接本地工具与大模型工作流。",
        "isPinned": true,
        "inReadLater": false,
        "publishedAt": "18 分钟前"
      }
    ]
  }
}
```

---

### 7. 加入 / 移除「稍后阅读」
- **加入**：`POST /api/v1/users/me/read-later`
- **请求体**：
```json
{
  "itemKind": "NEWS",
  "refId": "news-1",
  "title": "MCP Server 工具生态爆发：如何用统一协议接入本地知识库与 CLI",
  "sourceLabel": "GitHub Trending · AI 工程",
  "targetUrl": "https://github.com/trending",
  "isExternal": true
}
```
- **移除**：`DELETE /api/v1/users/me/read-later/{refId}?itemKind=NEWS`

---

### 8. 小星速读单条热榜（SSE 流式）
- **URL**：`POST /api/v1/ai/speed-read`
- **鉴权**：需登录
- **Content-Type**：`text/event-stream`
- **请求体**：
```json
{
  "newsId": "news-1",
  "title": "MCP Server 工具生态爆发：如何用统一协议接入本地知识库与 CLI",
  "url": "https://github.com/trending"
}
```
- **SSE 事件流示例**：
```text
event: delta
data: {"text":"• **核心事件**：聚焦开发效率与工程基础设施演进..."}

event: done
data: {"sessionId":"sess-901","citations":[{"title":"MCP 协议实践","route":"/docs/doc-mcp"}]}
```

---

### 9. 站内最新知识沉淀（首页底部左卡）
- **URL**：`GET /api/v1/documents`
- **Query 参数**：`status=PUBLISHED&sortBy=updatedAt&page=1&size=2`
- **响应示例**：
```json
{
  "code": 0,
  "message": "ok",
  "data": {
    "total": 42,
    "items": [
      {
        "id": "doc-hadoop-cluster",
        "title": "Hadoop 3.1.3 完全分布式集群搭建实战（附安装包与配置模板）",
        "authorId": 101,
        "authorName": "林致远 · 资深全栈",
        "category": "后端架构",
        "updatedAt": "2026-11-28 09:30"
      }
    ]
  }
}
```

---

### 10. 活跃学习圈与入圈操作（首页底部右卡）
- **获取推荐圈子**：`GET /api/v1/circles?recommended=true&page=1&size=2`
  - 返回 `id`, `name`, `avatarUrl`, `category`, `joinPolicy` (`PUBLIC` / `APPROVAL`), `memberCount`, `topicCount`, `joined`, `hasPendingRequest`。
- **加入公开圈子**：`POST /api/v1/circles/{circleId}/join`
  - 若 `joinPolicy == 'APPROVAL'`，返回业务码 `40901`（提示请走申请审批接口）。
- **提交入圈申请**：`POST /api/v1/circles/{circleId}/join-requests`
  - 请求体：`{ "reason": "正在学习 Spring Boot 3 多模块分层..." }`
  - 副作用：向圈主推送一条 `CIRCLE_JOIN_REQUEST` 站内通知。
- **退出圈子**：`DELETE /api/v1/circles/{circleId}/leave`

---

### 11. 「去圈子聊聊」发布热榜讨论话题
- **URL**：`POST /api/v1/circles/{circleId}/topics`
- **鉴权**：需登录（且需为圈子成员或管理员）
- **请求体**：
```json
{
  "kind": "DISCUSSION",
  "title": "【热榜讨论】MCP Server 工具生态爆发：如何用统一协议接入本地知识库与 CLI",
  "contentMd": "大家在实际项目里有用 MCP 接入本地文档库或命令行工具吗？欢迎分享经验。",
  "tags": ["AI 工程", "热榜讨论"]
}
```

---

## 三、常见错误码约定

| 业务状态码 | HTTP Status | 含义 |
| --- | --- | --- |
| `0` | `200` | 请求成功 |
| `40001` | `400` | 参数校验失败（如自定义工具 URL 非法） |
| `40100` | `401` | 未登录或 Access Token 已过期 |
| `40301` | `403` | 无权操作（如未加入圈子即发话题、账号处于禁言状态） |
| `40901` | `409` | 该圈子需圈主审批加入，请改用申请接口 |
| `42900` | `429` | 触发限流（如 AI 速读接口单用户每分钟限 10 次） |
