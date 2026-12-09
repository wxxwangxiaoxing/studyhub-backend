# StudyHub 统一分页规范设计（后端 `PageResult<T>` + 前端 `PaginationBar`）

> **适用范围**：`studyhub-common` / `studyhub-app` 所有列表接口、`studyhub-web` 用户端列表页、`admin-ui` 管理端表格与工单列表。

---

## 一、分页选型原则

| 场景 | 分页方式 | 适用模块 |
| --- | --- | --- |
| 传统页码跳转、需展示总条数与总页数 | **传统页码分页**（`page` + `size`） | 知识库文档流、全站检索、管理端用户/文档/举报/审计列表 |
| 高频实时追加、防翻页漏数据/重复 | **游标分页**（`cursor` + `limit`） | 评论二级回复加载、站内通知流（后期数据量大时可平滑切换） |

---

## 二、后端统一请求与响应契约（`studyhub-common`）

### 1. 请求入参基类 `PageQuery`
```java
public class PageQuery {
    private int page = 1;       // 从 1 开始，<=0 自动修正为 1
    private int size = 10;      // 默认 10，服务端强制限制 [1, 50] 防深分页拖垮 DB
    private String sortBy;      // 仅允许在 Service 层白名单映射真实列名
    private String sortOrder = "DESC"; // ASC / DESC

    public int getOffset() {
        return (Math.max(1, page) - 1) * clampSize();
    }

    public int clampSize() {
        return Math.min(50, Math.max(1, size));
    }
}
```

### 2. 统一响应体 `PageResult<T>`
```json
{
  "code": 0,
  "message": "ok",
  "data": {
    "page": 1,
    "size": 10,
    "total": 42,
    "totalPages": 5,
    "hasNext": true,
    "items": []
  },
  "timestamp": "2026-11-28T18:48:00+08:00"
}
```

### 3. 游标分页响应体 `CursorPageResult<T>`（评论/通知可选）
```json
{
  "code": 0,
  "message": "ok",
  "data": {
    "nextCursor": "notif-20261128-099",
    "hasMore": true,
    "items": []
  }
}
```

---

## 三、MyBatis / MySQL 8.0 安全与性能约束

1. **禁止深分页与超大 `size`**：服务端统一限制 `size <= 50`（管理端导出/批量上限 `100`），`page > totalPages` 时返回空 `items` 而非报错。
2. **禁止动态拼接 `ORDER BY`**：`sortBy` 必须在 Java Service 层通过 `switch` / `Map` 枚举白名单映射为安全列名，杜绝 SQL 注入。
3. **优化 `COUNT(*)`**：列表无筛选条件或高频访问的公开广场，可将 `total` 缓存至 Redis（TTL 30~60 秒）或采用覆盖索引查询。

---

## 四、前端通用分页组件（`PaginationBar.vue`）

### Props & Events
- `page: number`（当前页码，从 1 开始）
- `pageSize: number`（每页条数）
- `total: number`（总条数）
- `pageSizeOptions?: number[]`（默认 `[5, 10, 20]`）
- `@update:page` / `@update:pageSize`

### 交互规范
1. 当筛选条件（分类、关键词、标签页）变化时，必须自动将 `page` 重置为 `1`。
2. 当 `total <= pageSize` 且无需切换每页条数时，可保持精简展示总条数或隐藏页码按钮；超过 1 页时展示「上一页 / 省略号页码 / 下一页」及每页条数选择器。
3. 翻页时平滑滚动回列表顶部，避免停留在页面底部。
