# 功能设计文档：通知消息中心（Notification Center）

> **所属项目**：StudyHub（`study-blog-circle`）  
> **文档状态**：已确认定稿  
> **关联页面**：`AppHeader.vue`（顶栏铃铛角标）、`NotificationsView.vue`（`/notifications` 通知中心）

---

## 1. 设计目标与消息分类

为学习文档评论、圈子话题讨论、点赞认可与荣誉墙解锁提供精准、低打扰的站内通知闭环。

| 分类 `category` | 事件类型 `event_type` | 触发条件 | 跳转目标 |
| --- | --- | --- | --- |
| **评论互动** (`INTERACTION`) | `DOC_COMMENT` / `TOPIC_REPLY` / `COMMENT_REPLY` | 文档被评论、话题被回复、评论被楼中楼回复 | `/docs/{id}` 或 `/topics/{id}` |
| **点赞认可** (`LIKE`) | `DOC_LIKED` / `TOPIC_LIKED` | 文档或话题收到点赞（带 `dedup_key` 幂等去重） | 对应文档/话题详情页 |
| **圈子事务** (`CIRCLE`) | `TOPIC_PINNED` / `CIRCLE_JOIN_APPLY` / `CIRCLE_JOIN_RESULT` | 话题被圈主置顶加精、审核制圈子入圈申请与结果 | `/circles/{id}` 或 `/topics/{id}` |
| **荣誉与系统** (`HONOR` / `SYSTEM`) | `BADGE_UNLOCKED` / `BADGE_GRANTED` / `SYSTEM_NOTICE` | 解锁荣誉墙徽章、管理员授予特殊徽章或系统公告 | `/profile`（荣誉墙） |

> **防自嗨规则**：操作者与接收者为同一人（`actorId == recipientId`）时跳过通知生成。

---

## 2. 已确认的技术决策

1. **未读提醒与实时性策略（P3）**：采用 **SSE 单向实时推送 + 可见页面轮询降级**。SSE 断开时前端指数退避重连，并在页面可见时保留 20 秒轮询补偿；页面隐藏时暂停轮询。
2. **点赞幂等防骚扰**：通过 `dedup_key`（如 `LIKE:DOC:101:ACTOR:102`）配合唯一索引 `UNIQUE (recipient_id, dedup_key)`，确保同一用户反复“点赞 → 取消 → 再点赞”仅触发一次通知。
3. **事务一致性**：通知仍在当前业务事务内通过 `INSERT IGNORE` 同步落库；仅插入成功且事务 `AFTER_COMMIT` 后发布领域事件。自通知、去重插入和事务回滚均不发布实时事件。

---

## 3. MySQL 数据模型草案（待环节五统一纳入 DDL）

```sql
-- 核心字段与索引示意
-- id, recipient_id, actor_id, category, event_type, target_type, target_id,
-- title, content_preview, is_read, read_at, dedup_key, created_at
-- INDEX idx_notif_recipient_read_time (recipient_id, is_read, created_at DESC)
-- UNIQUE INDEX uk_notif_dedup (recipient_id, dedup_key)
```

---

## 4. RESTful API 契约（严格防 IDOR 越权）

- `GET /api/v1/notifications/unread-count`：返回未读总数及分类未读数
- `GET /api/v1/notifications?category=ALL&unreadOnly=false&page=1&size=20`：分页查询（强制 `WHERE recipient_id = currentUser.id`）
- `PATCH /api/v1/notifications/{id}/read`：标记单条已读（校验归属权）
- `PATCH /api/v1/notifications/read-all`：一键全部已读（支持按 `category` 过滤）
- `DELETE /api/v1/notifications/{id}`：删除单条通知
- `GET /api/v1/notifications/stream`：需登录，返回 `text/event-stream` 通知实时流

---

## 5. SSE 事件协议与降级策略

连接建立后服务端依次发送：

```text
event: connected
data: {"userId":101}

event: unread-count
data: {"unreadCount":2}
```

后续事件：

| 事件名 | data | 触发时机 |
| --- | --- | --- |
| `notification-created` | `{"id":"ntf-...","unreadCount":3}` | 通知插入成功且事务提交后 |
| `notification-state` | `{"unreadCount":2}` | 单条/批量已读或删除成功且事务提交后 |

- 服务端每 15 秒发送 `: heartbeat` 注释帧；每个用户最多 5 条连接，连接超时为 60 分钟。
- 完成、超时、发送异常均清理连接与心跳任务；推送严格按当前登录 `userId` 隔离。
- 前端收到创建/状态事件后静默刷新通知列表与未读数；断线按 1、2、4、8、16、30 秒指数退避重连，收到 `connected` 后重置。
- SSE 不可用时，页面可见期间每 20 秒轮询刷新；页面隐藏暂停轮询，重新可见立即刷新。登出或 Store 销毁会 abort 流式请求与重连任务。
- **单实例边界**：当前 `NotificationSseHub` 使用 JVM 内存连接表，仅适用于单实例部署。多实例后续通过 Redis Pub/Sub 广播通知事件，将事件路由到持有目标用户连接的实例；本期不引入 Redis Stream/PubSub。
