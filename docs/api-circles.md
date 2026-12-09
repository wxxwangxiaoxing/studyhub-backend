# StudyHub 学习圈子体系（`/circles` · `/circles/:id` · `/topics/:id`）API 接口文档

> **适用页面**：`CirclesView.vue`（圈子广场与话题流）、`CircleDetailView.vue`（圈子详情与圈主审批面板）、`TopicDetailView.vue`（话题讨论详情）、`CreateCircleModal.vue`、`PublishTopicModal.vue`。  
> **接口前缀**：`/api/v1`  
> **统一响应包装**：`Result<T>`（`code`、`message`、`data`、`timestamp`）。

---

## 一、接口总览清单

本地设置 `studyhub.swagger.enabled=true` 后，可在 `/swagger-ui/index.html` 的「学习圈子」分组查看圈子接口，也可通过 `/v3/api-docs` 查看 OpenAPI JSON。调试标记为需登录的接口时，在 Swagger 的 Authorize 对话框中输入登录返回的 Access Token。

| 序号 | 所属模块 | Method & Path | 鉴权 | 说明 |
| --- | --- | --- | --- | --- |
| 1 | 圈子广场 | `GET /api/v1/circles` | 公开（登录态增强） | 获取学习圈子列表（支持分类/推荐/加入状态） |
| 2 | 圈子广场 | `POST /api/v1/circles` | 需登录 | 创建新学习圈子（创建者自动成为圈主 `OWNER`） |
| 3 | 圈子广场 | `GET /api/v1/topics` | 公开（登录态增强） | 获取全站或指定圈子的话题列表 |
| 4 | 圈子详情 | `GET /api/v1/circles/{circleId}` | 公开（登录态增强） | 获取圈子详情、公约、待审状态与推荐文档 |
| 5 | 入圈流 | `POST /api/v1/circles/{circleId}/join` | 需登录 | 一键加入公开圈子（`PUBLIC`） |
| 6 | 入圈流 | `DELETE /api/v1/circles/{circleId}/leave` | 需登录 | 退出已加入的圈子 |
| 7 | 入圈审批 | `POST /api/v1/circles/{circleId}/join-requests` | 需登录 | 申请加入需审批圈子（`APPROVAL`），通知圈主 |
| 8 | 入圈审批 | `DELETE /api/v1/circles/{circleId}/join-requests/me` | 需登录 | 撤回本人待审批入圈申请 |
| 9 | 圈主治理 | `GET /api/v1/circles/{circleId}/join-requests` | 圈主 / `ADMIN` | 查看圈子待审批入圈申请列表 |
| 10 | 圈主治理 | `POST /api/v1/circles/{circleId}/join-requests/{reqId}/review` | 圈主 / `ADMIN` | 审批通过或拒绝入圈申请，双向通知申请人 |
| 11 | 圈主治理 | `PATCH /api/v1/circles/{circleId}/policy` | 圈主 / `ADMIN` | 切换圈子准入策略（`PUBLIC` / `APPROVAL`） |
| 12 | 话题发布 | `POST /api/v1/circles/{circleId}/topics` | 圈成员 / `ADMIN` | 在圈子内发布新话题（支持关联文档） |
| 13 | 话题详情 | `GET /api/v1/topics/{topicId}` | 公开（登录态增强） | 获取话题正文、关联文档与所属圈子信息 |
| 14 | 话题治理 | `PATCH /api/v1/topics/{topicId}/moderation` | 圈主 / `ADMIN` | 话题置顶（`isPinned`）与加精（`isEssence`） |
| 15 | 话题治理 | `DELETE /api/v1/topics/{topicId}` | 作者/圈主/`ADMIN` | 删除话题 |
| 16 | 话题互动 | `PUT / DELETE /api/v1/topics/{topicId}/like` | 需登录 | 点赞 / 取消点赞话题 |
| 17 | 话题评论 | `GET / POST /api/v1/topics/{topicId}/comments` | 公开 / 需登录 | 获取或发表话题二级嵌套评论（含 `@提及`） |

---

## 二、圈子广场与创建接口（`/circles`）

### 1. 获取圈子列表
- **URL**：`GET /api/v1/circles`
- **Query 参数**：
  - `category`（可选）：`ALL` / `后端架构` / `前端工程` / `数据库` / `AI 工程` / `工程规范`
  - `recommended`（可选）：`true` / `false`
  - `joinedOnly`（可选，需登录）：`true` 仅看我已加入的圈子
  - `page`、`size`
- **响应示例**：
```json
{
  "code": 0,
  "message": "ok",
  "data": {
    "total": 4,
    "items": [
      {
        "id": "cir-ai-rag",
        "name": "AI 工程与 RAG 实践",
        "slug": "ai-rag-engineering",
        "category": "AI 工程",
        "joinPolicy": "APPROVAL",
        "status": "ACTIVE",
        "description": "探讨 Python FastAPI、向量数据库、Redis Stream 异步管线与大模型评估实战。",
        "avatarUrl": "/circles/avatar-owl.jpg",
        "ownerId": 1,
        "ownerName": "系统管理员",
        "memberCount": 512,
        "topicCount": 14,
        "joined": false,
        "hasPendingRequest": true
      }
    ]
  }
}
```

### 2. 创建学习圈子
- **URL**：`POST /api/v1/circles`
- **鉴权**：需登录
- **请求体**：
```json
{
  "name": "Rust 与系统编程研习社",
  "category": "后端架构",
  "joinPolicy": "APPROVAL",
  "description": "交流 Rust 所有权模型、Tokio 异步运行时与高性能网络编程。",
  "avatarUrl": "/circles/avatar-fox.jpg",
  "rules": [
    "提问请贴出最小可复现代码与 Cargo.toml 依赖版本",
    "严禁发布与技术无关的广告"
  ]
}
```
- **后端逻辑**：在事务内写入 `study_circle`（`owner_id = currentUserId`）并向 `circle_member` 插入一条 `role = 'OWNER'` 记录。

---

## 三、入圈与圈主审批闭环（`/circles/:id`）

### 3. 公开圈子一键加入 / 退出
- **加入**：`POST /api/v1/circles/{circleId}/join`
  - 校验 `circle.status == 'ACTIVE'` 且 `circle.join_policy == 'PUBLIC'`（若为 `APPROVAL`，返回 `40901` 提示改走申请接口）。
  - 写入 `circle_member` 并原子 `+1` `study_circle.member_count`。
- **退出**：`DELETE /api/v1/circles/{circleId}/leave`
  - 若当前用户为圈主（`owner_id == currentUserId`），返回 `40902`（需先移交圈主再退出）。

### 4. 需审批圈子：提交 / 撤回申请
- **提交申请**：`POST /api/v1/circles/{circleId}/join-requests`
  - 请求体：`{ "reason": "正在学习 Spring Boot 3 多模块分层，希望进圈交流实践。" }`
  - 校验是否已加入或已有 `PENDING` 申请（防重复提交）。
  - **副作用**：向 `circle.owner_id` 推送一条 `CIRCLE_JOIN_REQUEST` 站内通知，`targetRoute` 为 `/circles/{circleId}`。
- **撤回申请**：`DELETE /api/v1/circles/{circleId}/join-requests/me`

### 5. 圈主 / 管理员：查看与审批入圈申请
- **查看待审列表**：`GET /api/v1/circles/{circleId}/join-requests?status=PENDING`
  - 鉴权：仅 `circle.owner_id == currentUserId` 或 `ADMIN` 可访问，否则返回 `40301`。
  - 响应示例：
```json
{
  "code": 0,
  "message": "ok",
  "data": [
    {
      "id": "cjr-1001",
      "circleId": "cir-java-arch",
      "applicantId": 102,
      "applicantName": "陈小墨 · 学习者",
      "applicantAvatar": "https://api.dicebear.com/9.x/avataaars/svg?seed=ChenLearner",
      "reason": "正在学习 Spring Boot 3 多模块分层，希望进圈交流 MyBatis 事务边界实践。",
      "status": "PENDING",
      "createdAt": "15 分钟前"
    }
  ]
}
```
- **审批动作**：`POST /api/v1/circles/{circleId}/join-requests/{reqId}/review`
  - 请求体：`{ "approved": true }`
  - **事务与副作用**：
    1. 更新 `circle_join_request.status` 为 `APPROVED` / `REJECTED`（记录 `reviewer_id` 与 `reviewed_at`）。
    2. 若 `approved == true`，写入 `circle_member` 并原子更新 `study_circle.member_count + 1`。
    3. 向 `applicant_id` 推送一条 `CIRCLE_JOIN_APPROVED`（或 `CIRCLE_JOIN_REJECTED`）站内通知，点击直达 `/circles/{circleId}`。

### 6. 圈主切换入圈策略
- **URL**：`PATCH /api/v1/circles/{circleId}/policy`
- **请求体**：`{ "joinPolicy": "APPROVAL" }`（`PUBLIC` / `APPROVAL`）

---

## 四、圈子话题与治理接口（`/circles/:id` · `/topics/:id`）

### 7. 获取话题流 / 发布话题
- **获取列表**：`GET /api/v1/topics`
  - Query：`circleId`（可选）、`kind`（`ALL` / `ESSENCE` / `QUESTION` / `SHARE` / `DISCUSSION`）、`page`、`size`。
  - 排序规则：同圈内 `is_pinned DESC, created_at DESC`。
- **发布话题**：`POST /api/v1/circles/{circleId}/topics`
  - 校验当前用户已加入该圈子（或为 `ADMIN`）且账号未处于 `MUTED` 禁言状态。
  - 请求体：
```json
{
  "kind": "QUESTION",
  "title": "Maven 多模块划分中，Domain 层到底该不该依赖 MyBatis 注解？",
  "contentMd": "目前在做 studyhub-domain 设计，想确认实体类是否应该保持纯净 POJO...",
  "tags": ["Maven多模块", "架构边界"],
  "relatedDocId": "doc-spring-modular",
  "images": []
}
```

### 8. 话题置顶、加精与删除
- **置顶 / 加精**：`PATCH /api/v1/topics/{topicId}/moderation`
  - 鉴权：圈主（`circle.owner_id == currentUserId`）或 `ADMIN`。
  - 请求体：`{ "isPinned": true, "isEssence": true }`
  - 副作用：若设为置顶或精华，向话题作者推送 `CIRCLE` 荣誉/精选通知。
- **删除话题**：`DELETE /api/v1/topics/{topicId}`（作者本人、圈主或 `ADMIN` 可删除，同步扣减 `study_circle.topic_count`）。

### 9. 话题点赞与评论
- **点赞 / 取消**：`PUT /api/v1/topics/{topicId}/like`、`DELETE /api/v1/topics/{topicId}/like`
- **评论列表 / 发表**：`GET /api/v1/topics/{topicId}/comments`、`POST /api/v1/topics/{topicId}/comments`
  - 发表评论时同样解析 `@用户名` 并向话题作者及被 `@` 成员推送带 `?commentId={id}` 的 `INTERACTION` 通知。

---

## 五、错误码补充约定

| 业务状态码 | HTTP Status | 含义 |
| --- | --- | --- |
| `40301` | `403` | 非圈子成员不可发话题 / 非圈主无权审批 |
| `40302` | `403` | 账号处于禁言状态（`MUTED`），禁止发布话题或评论 |
| `40901` | `409` | 该圈子已开启审批，请调用 `/join-requests` 提交申请 |
| `40902` | `409` | 圈主不可直接退出圈子，请先移交圈主权限 |
| `40903` | `409` | 已有待审批的入圈申请，请勿重复提交 |
