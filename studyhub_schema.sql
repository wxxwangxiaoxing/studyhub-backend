-- StudyHub MySQL 8 完整基线 schema，与 Flyway V1/V2 对齐。


-- V1__init_placeholder.sql
-- StudyHub V1 完整基线；语法兼容 MySQL 8 与 H2 MySQL 模式，便于迁移回归测试。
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

CREATE TABLE sys_permission (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    perm_code VARCHAR(64) NOT NULL,
    perm_name VARCHAR(64) NOT NULL,
    module VARCHAR(32) NOT NULL,
    description VARCHAR(255) NOT NULL DEFAULT '',
    UNIQUE KEY uk_sys_permission_code (perm_code)
);

CREATE TABLE sys_user_role (
    user_id BIGINT NOT NULL,
    role_id BIGINT NOT NULL,
    assigned_by BIGINT NULL,
    PRIMARY KEY (user_id, role_id),
    KEY idx_sys_user_role_role (role_id)
);

CREATE TABLE sys_role_permission (
    role_id BIGINT NOT NULL,
    perm_id BIGINT NOT NULL,
    PRIMARY KEY (role_id, perm_id),
    KEY idx_sys_role_permission_perm (perm_id)
);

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

CREATE TABLE doc_reaction (
    doc_id VARCHAR(64) NOT NULL,
    user_id BIGINT NOT NULL,
    reaction_type TINYINT NOT NULL,
    PRIMARY KEY (doc_id, user_id, reaction_type),
    KEY idx_doc_reaction_user (user_id, reaction_type)
);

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

CREATE TABLE circle_member (
    circle_id VARCHAR(64) NOT NULL,
    user_id BIGINT NOT NULL,
    role TINYINT NOT NULL DEFAULT 0,
    joined_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (circle_id, user_id),
    KEY idx_circle_member_user (user_id)
);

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

CREATE TABLE user_checkin_log (
    user_id BIGINT NOT NULL,
    checkin_date DATE NOT NULL,
    PRIMARY KEY (user_id, checkin_date)
);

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

CREATE TABLE user_follow (
    follower_id BIGINT NOT NULL,
    followee_id BIGINT NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (follower_id, followee_id),
    KEY idx_user_follow_followee (followee_id)
);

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

CREATE TABLE user_pinned_tool (
    user_id BIGINT NOT NULL,
    tool_id VARCHAR(64) NOT NULL,
    pinned_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (user_id, tool_id)
);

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

CREATE TABLE ai_chat_session (
    id VARCHAR(64) NOT NULL PRIMARY KEY,
    user_id BIGINT NOT NULL,
    title VARCHAR(100) NOT NULL DEFAULT '新对话',
    scope VARCHAR(32) NOT NULL DEFAULT 'ALL',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_ai_chat_session_user (user_id, updated_at)
);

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

INSERT INTO sys_role (id, role_code, role_name, description, is_system) VALUES
    (1, 'ADMIN', '管理员', '平台管理员', 1),
    (2, 'AUTHOR', '认证创作者', '认证内容创作者', 1),
    (3, 'MEMBER', '普通成员', '注册用户默认角色', 1),
    (4, 'GUEST', '访客', '未登录访客', 1);


-- V2__rag_document_sync.sql
CREATE TABLE rag_document_sync (
    document_id VARCHAR(64) NOT NULL PRIMARY KEY,
    revision BIGINT NOT NULL,
    retry_count INT NOT NULL DEFAULT 0,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    next_attempt_at DATETIME(6) NULL,
    KEY idx_rag_sync_due (status, next_attempt_at, document_id)
);

-- 为基线公开文档建立索引任务；重复执行时保留已有同步状态。
INSERT INTO rag_document_sync (document_id, revision, retry_count, status, next_attempt_at)
SELECT d.id, d.version, 0, 'PENDING', CURRENT_TIMESTAMP(6)
FROM study_document d
WHERE d.status = 1
  AND NOT EXISTS (SELECT 1 FROM rag_document_sync s WHERE s.document_id = d.id);

UPDATE study_document
SET ai_indexed = 0
WHERE ai_indexed = 1
  AND EXISTS (
      SELECT 1 FROM rag_document_sync s
      WHERE s.document_id = study_document.id AND s.next_attempt_at IS NOT NULL
  );

-- V9__persistent_chunk_uploads.sql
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
