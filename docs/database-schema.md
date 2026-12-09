# StudyHub 数据库表设计文档（MySQL 8.0 + Redis）

> **数据库基线**：MySQL 8.0（`InnoDB` 引擎、`utf8mb4` / `utf8mb4_unicode_ci`）、Flyway 版本化迁移（`studyhub-app/src/main/resources/db/migration/`）。  
> **配套缓存**：Redis 7（用于未读通知计数、热榜快照、JWT 吊销黑名单、AI 文档向量化 Stream 队列）。  
> **设计原则**：高频计数冗余字段（`like_count`、`comment_count`、`member_count`）与明细表同事务更新；逻辑外键/显式索引兼顾查询性能与模块化隔离。

---

## 一、全局 ER 分域概览

| 业务域 | 核心表 | 支撑功能 |
| --- | --- | --- |
| 1. 系统权限与登录安全（`sys_*`） | `sys_user`, `sys_role`, `sys_permission`, `sys_user_role`, `sys_role_permission`, `sys_login_log`, `sys_refresh_token`, `sys_user_oauth`, `user_follow`, `user_checkin_log` | 标准 RBAC 多角色权限矩阵、双 Token 刷新与吊销、登录审计、OAuth 绑定、关注与签到热力图 |
| 2. 知识库与附件 | `study_document`, `doc_attachment`, `doc_reaction`, `user_read_later` | Markdown 文档、草稿隔离、SHA-256 大附件、收藏与稍后阅读 |
| 3. 学习圈子与话题 | `study_circle`, `circle_member`, `circle_join_request`, `circle_topic` | 圈子广场、自由/审批入圈、圈主审批流、话题置顶与精华 |
| 4. 评论与通知 | `content_comment`, `user_notification` | 二级嵌套评论、`@提及` 解析与跳转定位、站内消息中心 |
| 5. 荣誉墙体系 | `honor_badge_def`, `user_honor_badge` | 徽章进度追踪、最多 3 枚置顶佩戴、管理员人工授予 |
| 6. AI 助手与热榜 | `ai_chat_session`, `ai_chat_message`, `portal_ai_tool`, `user_pinned_tool`, `hot_news_source`, `hot_news_item`, `hot_news_agent_log` | 小星 WebUI 多轮对话、首页工具导航、热榜抓取智能体与人工干预 |
| 7. 管理端风控审计 | `content_report`, `sys_announcement`, `sys_audit_log` | 内容举报审核工单、全站公告发布、敏感操作安全审计 |

---

## 二、详细表结构（MySQL 8.0 DDL）

### 1. 系统权限、用户与登录安全域（`sys_*`）

#### 1.1 `sys_user`（用户主表）
```sql
CREATE TABLE sys_user (
  id                   BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  username             VARCHAR(64)     NOT NULL COMMENT '登录账号（唯一）',
  display_name         VARCHAR(64)     NOT NULL COMMENT '显示昵称',
  email                VARCHAR(128)    NOT NULL COMMENT '绑定邮箱',
  password_hash        VARCHAR(255)    NOT NULL COMMENT 'BCrypt 密码哈希',
  status               VARCHAR(20)     NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE / MUTED / BANNED',
  avatar               VARCHAR(512)    NOT NULL DEFAULT '' COMMENT '头像 URL',
  title                VARCHAR(100)    NOT NULL DEFAULT '' COMMENT '职业头衔',
  bio                  VARCHAR(300)    NOT NULL DEFAULT '' COMMENT '个人简介',
  interests_json       JSON            NULL     COMMENT '技术栈标签数组',
  two_factor_enabled   TINYINT(1)      NOT NULL DEFAULT 0 COMMENT '是否开启 2FA',
  email_digest_enabled TINYINT(1)      NOT NULL DEFAULT 1 COMMENT '是否开启邮件周报',
  streak_days          INT UNSIGNED    NOT NULL DEFAULT 0 COMMENT '连续签到天数',
  last_checkin_date    DATE            NULL     COMMENT '最近签到日期',
  last_login_at        DATETIME        NULL     COMMENT '最近登录时间',
  last_login_ip        VARCHAR(64)     NULL     COMMENT '最近登录 IP',
  password_updated_at  DATETIME        NULL     COMMENT '最近修改密码时间（用于 JWT 吊销校验）',
  created_at           DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at           DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_username (username),
  UNIQUE KEY uk_email (email),
  KEY idx_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='平台用户主表';
```

#### 1.2 `sys_role` & `sys_permission`（RBAC 角色与权限点表）
```sql
CREATE TABLE sys_role (
  id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  role_code   VARCHAR(32)     NOT NULL COMMENT 'GUEST / MEMBER / AUTHOR / ADMIN',
  role_name   VARCHAR(64)     NOT NULL COMMENT '角色名称（如 认证创作者）',
  description VARCHAR(255)    NOT NULL DEFAULT '',
  is_system   TINYINT(1)      NOT NULL DEFAULT 1 COMMENT '1=系统内置角色不可删除',
  status      VARCHAR(16)     NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE / DISABLED',
  created_at  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_role_code (role_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='RBAC 角色定义表';

CREATE TABLE sys_permission (
  id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  perm_code   VARCHAR(64)     NOT NULL COMMENT '权限码（如 doc:write / attachment:archive:download / admin:moderation）',
  perm_name   VARCHAR(64)     NOT NULL,
  module      VARCHAR(32)     NOT NULL COMMENT '所属模块（DOC / CIRCLE / ADMIN / AGENT）',
  description VARCHAR(255)    NOT NULL DEFAULT '',
  UNIQUE KEY uk_perm_code (perm_code),
  KEY idx_module (module)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='RBAC 权限点表';
```

#### 1.3 `sys_user_role` & `sys_role_permission`（关联映射表）
```sql
CREATE TABLE sys_user_role (
  user_id     BIGINT UNSIGNED NOT NULL,
  role_id     BIGINT UNSIGNED NOT NULL,
  assigned_by BIGINT UNSIGNED NULL     COMMENT '分配操作人ID',
  created_at  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (user_id, role_id),
  KEY idx_role_id (role_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户-角色关联表';

CREATE TABLE sys_role_permission (
  role_id    BIGINT UNSIGNED NOT NULL,
  perm_id    BIGINT UNSIGNED NOT NULL,
  created_at DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (role_id, perm_id),
  KEY idx_perm_id (perm_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='角色-权限关联表';
```

#### 1.3.1 `sys_dict_type` & `sys_dict_data`（业务字典）
`doc_category` 是文档与圈子分类的唯一候选集，同时供 AI 资料整理使用。默认分类为“未分类”，由 [V4 迁移](../studyhub-app/src/main/resources/db/migration/V4__seed_document_categories.sql) 初始化。

```sql
CREATE TABLE sys_dict_type (
  dict_type VARCHAR(64) NOT NULL PRIMARY KEY,
  dict_name VARCHAR(64) NOT NULL,
  status TINYINT NOT NULL DEFAULT 0,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
);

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

#### 1.4 `sys_login_log`（登录审计日志表）
```sql
CREATE TABLE sys_login_log (
  id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  user_id     BIGINT UNSIGNED NULL     COMMENT '登录失败且账号不存在时为 NULL',
  username    VARCHAR(64)     NOT NULL COMMENT '尝试登录的账号/邮箱',
  login_type  VARCHAR(24)     NOT NULL COMMENT 'PASSWORD / GITHUB_OAUTH / REFRESH_TOKEN',
  status      VARCHAR(16)     NOT NULL COMMENT 'SUCCESS / FAILED',
  fail_reason VARCHAR(128)    NULL     COMMENT '失败原因（密码错误 / 账号封禁 / 2FA失败）',
  client_ip   VARCHAR(64)     NOT NULL DEFAULT '',
  user_agent  VARCHAR(255)    NOT NULL DEFAULT '',
  login_at    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY idx_user_login_at (user_id, login_at),
  KEY idx_ip_login_at (client_ip, login_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户登录审计日志表';
```

#### 1.5 `sys_refresh_token` & `sys_user_oauth`（双 Token 会话与第三方绑定）
```sql
CREATE TABLE sys_refresh_token (
  id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  user_id     BIGINT UNSIGNED NOT NULL,
  jti         VARCHAR(64)     NOT NULL COMMENT 'JWT 唯一标识',
  token_hash  CHAR(64)        NOT NULL COMMENT 'Refresh Token SHA-256 摘要（不明文存储）',
  device_info VARCHAR(128)    NOT NULL DEFAULT '',
  client_ip   VARCHAR(64)     NOT NULL DEFAULT '',
  expires_at  DATETIME        NOT NULL,
  revoked_at  DATETIME        NULL     COMMENT '手动退出或改密吊销时间',
  created_at  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_jti (jti),
  UNIQUE KEY uk_token_hash (token_hash),
  KEY idx_user_expires (user_id, expires_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='双 Token Refresh 持久化表';

CREATE TABLE sys_user_oauth (
  id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  user_id      BIGINT UNSIGNED NOT NULL,
  provider     VARCHAR(32)     NOT NULL COMMENT 'GITHUB / GOOGLE',
  provider_uid VARCHAR(128)    NOT NULL COMMENT '第三方唯一用户ID',
  handle       VARCHAR(64)     NOT NULL DEFAULT '',
  bound_at     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_provider_uid (provider, provider_uid),
  UNIQUE KEY uk_user_provider (user_id, provider)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='第三方 OAuth 账号绑定表';
```

#### 1.6 `user_follow` & `user_checkin_log`（关注与每日签到表）
```sql
CREATE TABLE user_follow (
  id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  follower_id BIGINT UNSIGNED NOT NULL COMMENT '关注者用户ID',
  followee_id BIGINT UNSIGNED NOT NULL COMMENT '被关注者用户ID',
  created_at  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_follower_followee (follower_id, followee_id),
  KEY idx_followee (followee_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户关注关系表';

CREATE TABLE user_checkin_log (
  id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  user_id      BIGINT UNSIGNED NOT NULL,
  checkin_date DATE            NOT NULL,
  created_at   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_user_date (user_id, checkin_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户每日签到记录';
```

---

### 2. 知识库文档与附件安全域

#### 2.1 `study_document`（学习文档表）
```sql
CREATE TABLE study_document (
  id            VARCHAR(64)     NOT NULL PRIMARY KEY COMMENT '文档业务ID（如 doc-uuid）',
  author_id     BIGINT UNSIGNED NOT NULL,
  title         VARCHAR(150)    NOT NULL,
  summary       VARCHAR(500)    NOT NULL DEFAULT '',
  content_md    MEDIUMTEXT      NOT NULL COMMENT 'Markdown 正文',
  category      VARCHAR(32)     NOT NULL COMMENT '后端架构 / 前端工程 / 数据库 / AI 工程 / 工程规范',
  tags_json     JSON            NULL     COMMENT '标签数组（最多5个）',
  status        VARCHAR(20)     NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT / PUBLISHED / TAKEN_DOWN',
  ai_indexed    TINYINT(1)      NOT NULL DEFAULT 0 COMMENT '是否已完成 Python RAG 向量入库',
  view_count    INT UNSIGNED    NOT NULL DEFAULT 0,
  like_count    INT UNSIGNED    NOT NULL DEFAULT 0,
  comment_count INT UNSIGNED    NOT NULL DEFAULT 0,
  created_at    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  KEY idx_author_status (author_id, status),
  KEY idx_category_status_updated (category, status, updated_at),
  FULLTEXT KEY ft_title_summary (title, summary)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='知识库学习文档表';
```

`rag_document_sync` 保存每篇文档的当前索引版本、重试次数和下次执行时间。应用在文档状态或内容变更的同一事务中更新该记录。已下架或已删除文档的版本记录继续保留，用于识别迟到的同步请求。见 [V2 迁移](../studyhub-app/src/main/resources/db/migration/V2__rag_document_sync.sql)。

#### 2.2 `doc_attachment`（文档附件与大压缩包表）
```sql
CREATE TABLE doc_attachment (
  id             VARCHAR(64)     NOT NULL PRIMARY KEY,
  doc_id         VARCHAR(64)     NOT NULL,
  object_key     VARCHAR(255)    NOT NULL COMMENT '隔离存储对象键（UUID 命名，严禁原始路径）',
  file_name      VARCHAR(255)    NOT NULL COMMENT '展示用原文件名',
  ext            VARCHAR(16)     NOT NULL COMMENT 'pdf / png / jpg / zip / tar.gz / 7z',
  mime_type      VARCHAR(128)    NOT NULL,
  size_bytes     BIGINT UNSIGNED NOT NULL,
  sha256         CHAR(64)        NOT NULL COMMENT '文件 SHA-256 校验码（支持秒传与完整性核验）',
  kind           VARCHAR(16)     NOT NULL COMMENT 'PDF / IMAGE / ARCHIVE',
  description    VARCHAR(255)    NOT NULL DEFAULT '',
  download_count INT UNSIGNED    NOT NULL DEFAULT 0,
  requires_auth  TINYINT(1)      NOT NULL DEFAULT 0 COMMENT '压缩包或大文件强制登录下载',
  created_at     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY idx_doc_id (doc_id),
  KEY idx_sha256 (sha256)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='文档配套附件表';
```

#### 2.3 `doc_reaction` & `user_read_later`（点赞收藏与稍后阅读）
```sql
CREATE TABLE doc_reaction (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  doc_id        VARCHAR(64)     NOT NULL,
  user_id       BIGINT UNSIGNED NOT NULL,
  reaction_type VARCHAR(16)     NOT NULL COMMENT 'LIKE / SAVE',
  created_at    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_doc_user_type (doc_id, user_id, reaction_type),
  KEY idx_user_type (user_id, reaction_type)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='文档点赞与收藏关系表';

CREATE TABLE user_read_later (
  id           VARCHAR(64)     NOT NULL PRIMARY KEY,
  user_id      BIGINT UNSIGNED NOT NULL,
  item_kind    VARCHAR(16)     NOT NULL COMMENT 'DOC / NEWS / TOPIC',
  ref_id       VARCHAR(64)     NOT NULL COMMENT '关联资源ID',
  title        VARCHAR(200)    NOT NULL,
  source_label VARCHAR(100)    NOT NULL DEFAULT '',
  target_url   VARCHAR(512)    NOT NULL,
  is_external  TINYINT(1)      NOT NULL DEFAULT 0,
  created_at   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_user_kind_ref (user_id, item_kind, ref_id),
  KEY idx_user_created (user_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='个人稍后阅读清单';
```

---

### 3. 学习圈子与话题域

#### 3.1 `study_circle`（学习圈子表）
```sql
CREATE TABLE study_circle (
  id           VARCHAR(64)     NOT NULL PRIMARY KEY,
  name         VARCHAR(80)     NOT NULL,
  slug         VARCHAR(80)     NOT NULL,
  category     VARCHAR(32)     NOT NULL,
  join_policy  VARCHAR(16)     NOT NULL DEFAULT 'PUBLIC' COMMENT 'PUBLIC / APPROVAL',
  status       VARCHAR(16)     NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE / ARCHIVED',
  description  VARCHAR(500)    NOT NULL DEFAULT '',
  avatar_url   VARCHAR(512)    NOT NULL DEFAULT '',
  owner_id     BIGINT UNSIGNED NOT NULL COMMENT '圈主用户ID',
  member_count INT UNSIGNED    NOT NULL DEFAULT 1,
  topic_count  INT UNSIGNED    NOT NULL DEFAULT 0,
  recommended  TINYINT(1)      NOT NULL DEFAULT 0 COMMENT '是否首页推荐',
  rules_json   JSON            NULL     COMMENT '圈子公约数组',
  created_at   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_slug (slug),
  KEY idx_category_status (category, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='学习圈子主表';
```

#### 3.2 `circle_member` & `circle_join_request`（成员与入圈审批）
```sql
CREATE TABLE circle_member (
  id        BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  circle_id VARCHAR(64)     NOT NULL,
  user_id   BIGINT UNSIGNED NOT NULL,
  role      VARCHAR(16)     NOT NULL DEFAULT 'MEMBER' COMMENT 'OWNER / MODERATOR / MEMBER',
  joined_at DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_circle_user (circle_id, user_id),
  KEY idx_user_id (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='圈子成员表';

CREATE TABLE circle_join_request (
  id           VARCHAR(64)     NOT NULL PRIMARY KEY,
  circle_id    VARCHAR(64)     NOT NULL,
  applicant_id BIGINT UNSIGNED NOT NULL,
  reason       VARCHAR(300)    NOT NULL DEFAULT '',
  status       VARCHAR(16)     NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING / APPROVED / REJECTED',
  reviewer_id  BIGINT UNSIGNED NULL     COMMENT '审批人（圈主或管理员）',
  reviewed_at  DATETIME        NULL,
  created_at   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY idx_circle_status (circle_id, status),
  KEY idx_applicant (applicant_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='圈子入圈审批申请表';
```

#### 3.3 `circle_topic`（圈子话题表）
```sql
CREATE TABLE circle_topic (
  id             VARCHAR(64)     NOT NULL PRIMARY KEY,
  circle_id      VARCHAR(64)     NOT NULL,
  author_id      BIGINT UNSIGNED NOT NULL,
  kind           VARCHAR(16)     NOT NULL COMMENT 'QUESTION / SHARE / DISCUSSION',
  title          VARCHAR(150)    NOT NULL,
  content_md     TEXT            NOT NULL,
  tags_json      JSON            NULL,
  related_doc_id VARCHAR(64)     NULL,
  images_json    JSON            NULL,
  is_pinned      TINYINT(1)      NOT NULL DEFAULT 0,
  is_essence     TINYINT(1)      NOT NULL DEFAULT 0,
  like_count     INT UNSIGNED    NOT NULL DEFAULT 0,
  reply_count    INT UNSIGNED    NOT NULL DEFAULT 0,
  created_at     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  KEY idx_circle_pinned_created (circle_id, is_pinned, created_at),
  KEY idx_author (author_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='圈子话题表';
```

---

### 4. 评论与站内通知域

#### 4.1 `content_comment`（统一嵌套评论表）
```sql
CREATE TABLE content_comment (
  id               VARCHAR(64)     NOT NULL PRIMARY KEY,
  target_type      VARCHAR(16)     NOT NULL COMMENT 'DOCUMENT / TOPIC',
  target_id        VARCHAR(64)     NOT NULL,
  parent_id        VARCHAR(64)     NULL     COMMENT 'NULL 表示主评论，非空表示二级回复',
  reply_to_user_id BIGINT UNSIGNED NULL     COMMENT '被回复人ID',
  author_id        BIGINT UNSIGNED NOT NULL,
  content          TEXT            NOT NULL,
  like_count       INT UNSIGNED    NOT NULL DEFAULT 0,
  is_deleted       TINYINT(1)      NOT NULL DEFAULT 0,
  created_at       DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY idx_target_parent_created (target_type, target_id, parent_id, created_at),
  KEY idx_author (author_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='文档与话题统一评论表';
```

#### 4.2 `user_notification`（站内通知表）
```sql
CREATE TABLE user_notification (
  id              VARCHAR(64)     NOT NULL PRIMARY KEY,
  recipient_id    BIGINT UNSIGNED NOT NULL COMMENT '接收者ID',
  actor_id        BIGINT UNSIGNED NULL     COMMENT '触发者ID',
  category        VARCHAR(16)     NOT NULL COMMENT 'INTERACTION / LIKE / CIRCLE / HONOR / SYSTEM',
  event_type      VARCHAR(32)     NOT NULL COMMENT 'COMMENT_MENTION / CIRCLE_JOIN_REQUEST / BADGE_UNLOCKED 等',
  title           VARCHAR(200)    NOT NULL,
  content_preview VARCHAR(300)    NOT NULL DEFAULT '',
  target_route    VARCHAR(255)    NOT NULL COMMENT '前端跳转路径（如 /docs/doc-1?commentId=cmt-2）',
  is_read         TINYINT(1)      NOT NULL DEFAULT 0,
  dedup_key       VARCHAR(128)    NULL     COMMENT '幂等去重键（防重复推送）',
  created_at      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_recipient_dedup (recipient_id, dedup_key),
  KEY idx_recipient_read_created (recipient_id, is_read, created_at),
  KEY idx_recipient_cat (recipient_id, category, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='站内通知消息表';
```

---

### 5. 荣誉墙体系域

```sql
CREATE TABLE honor_badge_def (
  code         VARCHAR(64)  NOT NULL PRIMARY KEY,
  name         VARCHAR(64)  NOT NULL,
  description  VARCHAR(255) NOT NULL,
  category     VARCHAR(32)  NOT NULL COMMENT '知识沉淀 / 圈子讨论 / 社区影响 / AI 与共建',
  tier         VARCHAR(16)  NOT NULL COMMENT 'BRONZE / SILVER / GOLD / LEGEND',
  image_path   VARCHAR(255) NOT NULL,
  target_value INT UNSIGNED NOT NULL DEFAULT 1,
  is_manual    TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '1=仅支持管理员人工颁发'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='荣誉徽章定义表';

CREATE TABLE user_honor_badge (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
  user_id       BIGINT UNSIGNED NOT NULL,
  badge_code    VARCHAR(64)     NOT NULL,
  current_value INT UNSIGNED    NOT NULL DEFAULT 0,
  is_unlocked   TINYINT(1)      NOT NULL DEFAULT 0,
  unlocked_at   DATETIME        NULL,
  is_pinned     TINYINT(1)      NOT NULL DEFAULT 0 COMMENT '是否置顶佩戴（业务限制<=3）',
  pin_order     TINYINT         NULL,
  UNIQUE KEY uk_user_badge (user_id, badge_code),
  KEY idx_user_pinned (user_id, is_pinned, pin_order)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户荣誉徽章状态表';
```

---

### 6. AI 助手、首页工具与编程热榜域

```sql
CREATE TABLE ai_chat_session (
  id         VARCHAR(64)     NOT NULL PRIMARY KEY,
  user_id    BIGINT UNSIGNED NOT NULL,
  title      VARCHAR(100)    NOT NULL DEFAULT '新对话',
  scope      VARCHAR(32)     NOT NULL DEFAULT 'ALL' COMMENT 'ALL / MY_DOCS / CIRCLES / DOC:<document_id>',
  created_at DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  KEY idx_user_updated (user_id, updated_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='小星助手 WebUI 会话表';

CREATE TABLE ai_chat_message (
  id             VARCHAR(64) NOT NULL PRIMARY KEY,
  session_id     VARCHAR(64) NOT NULL,
  role           VARCHAR(16) NOT NULL COMMENT 'user / assistant',
  content        MEDIUMTEXT  NOT NULL,
  citations_json JSON        NULL     COMMENT '知识库溯源引用数组',
  feedback       VARCHAR(8)  NULL     COMMENT 'up / down',
  created_at     DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY idx_session_created (session_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='小星助手消息表';

CREATE TABLE portal_ai_tool (
  id          VARCHAR(64)     NOT NULL PRIMARY KEY,
  owner_id    BIGINT UNSIGNED NULL     COMMENT 'NULL 表示官方工具，非空表示用户自定义工具',
  name        VARCHAR(64)     NOT NULL,
  category    VARCHAR(16)     NOT NULL COMMENT 'CHAT / CODING / UTILITY',
  tag         VARCHAR(32)     NOT NULL DEFAULT '',
  description VARCHAR(255)    NOT NULL DEFAULT '',
  url         VARCHAR(512)    NOT NULL,
  enabled     TINYINT(1)      NOT NULL DEFAULT 1,
  sort_order  INT             NOT NULL DEFAULT 100,
  created_at  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY idx_owner_enabled (owner_id, enabled, sort_order)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='首页 AI 工具导航表';

CREATE TABLE user_pinned_tool (
  user_id    BIGINT UNSIGNED NOT NULL,
  tool_id    VARCHAR(64)     NOT NULL,
  pinned_at  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (user_id, tool_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户置顶 AI 工具表';

CREATE TABLE hot_news_source (
  id               VARCHAR(32)  NOT NULL PRIMARY KEY,
  name             VARCHAR(64)  NOT NULL,
  source_key       VARCHAR(16)  NOT NULL COMMENT 'GITHUB / HN / CN',
  enabled          TINYINT(1)   NOT NULL DEFAULT 1,
  interval_minutes INT UNSIGNED NOT NULL DEFAULT 20,
  last_sync_at     DATETIME     NULL,
  last_status      VARCHAR(16)  NOT NULL DEFAULT 'OK'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='热榜抓取数据源配置';

CREATE TABLE hot_news_item (
  id           VARCHAR(64)  NOT NULL PRIMARY KEY,
  source_key   VARCHAR(16)  NOT NULL,
  source_label VARCHAR(32)  NOT NULL,
  title        VARCHAR(200) NOT NULL,
  ai_summary   VARCHAR(500) NOT NULL DEFAULT '',
  tag          VARCHAR(32)  NOT NULL DEFAULT '',
  heat_text    VARCHAR(32)  NOT NULL DEFAULT '',
  url          VARCHAR(512) NOT NULL,
  is_pinned    TINYINT(1)   NOT NULL DEFAULT 0,
  is_blocked   TINYINT(1)   NOT NULL DEFAULT 0,
  batch_id     VARCHAR(64)  NOT NULL,
  published_at DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY idx_source_blocked_pinned (source_key, is_blocked, is_pinned, published_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='编程热榜条目表';

CREATE TABLE hot_news_agent_log (
  id              VARCHAR(64)  NOT NULL PRIMARY KEY,
  triggered_by    VARCHAR(16)  NOT NULL COMMENT 'CRON / MANUAL',
  started_at      DATETIME     NOT NULL,
  duration_ms     INT UNSIGNED NOT NULL DEFAULT 0,
  fetched_raw     INT UNSIGNED NOT NULL DEFAULT 0,
  published_count INT UNSIGNED NOT NULL DEFAULT 0,
  tokens_used     INT UNSIGNED NOT NULL DEFAULT 0,
  status          VARCHAR(16)  NOT NULL COMMENT 'SUCCESS / PARTIAL / FAILED',
  message         VARCHAR(500) NOT NULL DEFAULT ''
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='热榜智能体运行日志';
```

---

### 7. 管理端风控举报、全站公告与安全审计域

```sql
CREATE TABLE content_report (
  id              VARCHAR(64)     NOT NULL PRIMARY KEY,
  reporter_id     BIGINT UNSIGNED NOT NULL,
  target_type     VARCHAR(16)     NOT NULL COMMENT 'DOCUMENT / TOPIC / COMMENT',
  target_id       VARCHAR(64)     NOT NULL,
  target_title    VARCHAR(200)    NOT NULL,
  reason          VARCHAR(64)     NOT NULL,
  detail          VARCHAR(300)    NOT NULL DEFAULT '',
  snapshot        TEXT            NULL     COMMENT '举报瞬间的原文快照',
  status          VARCHAR(16)     NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING / RESOLVED / IGNORED',
  resolver_id     BIGINT UNSIGNED NULL,
  resolution_note VARCHAR(300)    NULL,
  created_at      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  resolved_at     DATETIME        NULL,
  KEY idx_status_created (status, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='内容举报与审核工单表';

CREATE TABLE sys_announcement (
  id         VARCHAR(64)     NOT NULL PRIMARY KEY,
  badge      VARCHAR(32)     NOT NULL,
  content    VARCHAR(300)    NOT NULL,
  link_text  VARCHAR(32)     NOT NULL DEFAULT '查看详情',
  link_url   VARCHAR(255)    NOT NULL DEFAULT '/',
  is_active  TINYINT(1)      NOT NULL DEFAULT 1,
  updated_by BIGINT UNSIGNED NOT NULL,
  updated_at DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='顶部全站公告表';

CREATE TABLE sys_audit_log (
  id            VARCHAR(64)     NOT NULL PRIMARY KEY,
  operator_id   BIGINT UNSIGNED NOT NULL,
  action_type   VARCHAR(32)     NOT NULL COMMENT 'MODERATION / USER_ROLE / BADGE / AGENT / ANNOUNCEMENT / SECURITY',
  target        VARCHAR(150)    NOT NULL,
  detail        VARCHAR(500)    NOT NULL,
  client_ip     VARCHAR(64)     NOT NULL DEFAULT '',
  created_at    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY idx_action_created (action_type, created_at),
  KEY idx_operator (operator_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='安全审计只读流水表';
```

---

## 三、Redis 缓存 Key 规范约定

| Key 格式 | 类型 | TTL | 用途 |
| --- | --- | --- | --- |
| `studyhub:notif:unread:{userId}` | String (Int) | 5 min | 顶栏铃铛未读通知数轻量轮询缓存（有新通知或已读时删除失效） |
| `studyhub:hotnews:{sourceKey}` | String (JSON) | 30 min | 首页编程实时热榜缓存（`ALL` / `GITHUB` / `HN` / `CN`） |
| `studyhub:auth:blacklist:{jti}` | String | Token 剩余有效期 | 退出登录或修改密码后的 JWT 吊销黑名单 |
| `studyhub:stream:doc_published` | Stream | 持久化 | 文档发布后异步推送给 Python Worker 进行向量切分入库 |
