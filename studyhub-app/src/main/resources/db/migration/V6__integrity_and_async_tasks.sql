-- P2 数据完整性与异步任务。故意不添加外键，引用完整性由业务服务维护。
-- 所有唯一约束均先清理历史重复，再创建索引；语法兼容 MySQL 8 与 H2 MySQL 模式。

-- 1. 附件幂等：同一文档、内容哈希和扩展名只保留一条。
DELETE FROM doc_attachment
WHERE id NOT IN (
    SELECT keep_id FROM (
        SELECT MIN(id) AS keep_id
        FROM doc_attachment
        GROUP BY doc_id, sha256, ext
    ) duplicate_attachments
);
CREATE UNIQUE INDEX uk_doc_attachment_content ON doc_attachment (doc_id, sha256, ext);

-- 2. 创作者申请：同一用户最多一条 pending 申请。
DELETE FROM creator_application
WHERE status = 0
  AND id NOT IN (
      SELECT keep_id FROM (
          SELECT MIN(id) AS keep_id
          FROM creator_application
          WHERE status = 0
          GROUP BY user_id
      ) duplicate_creator_applications
  );
ALTER TABLE creator_application
    ADD COLUMN pending_user_id BIGINT GENERATED ALWAYS AS (CASE WHEN status = 0 THEN user_id ELSE NULL END);
CREATE UNIQUE INDEX uk_creator_application_pending_user ON creator_application (pending_user_id);

-- 3. 入圈申请：同一圈子、申请人最多一条 pending 申请。
DELETE FROM circle_join_request
WHERE status = 0
  AND id NOT IN (
      SELECT keep_id FROM (
          SELECT MIN(id) AS keep_id
          FROM circle_join_request
          WHERE status = 0
          GROUP BY circle_id, applicant_id
      ) duplicate_join_requests
  );
ALTER TABLE circle_join_request
    ADD COLUMN pending_circle_id VARCHAR(64) GENERATED ALWAYS AS (CASE WHEN status = 0 THEN circle_id ELSE NULL END);
ALTER TABLE circle_join_request
    ADD COLUMN pending_applicant_id BIGINT GENERATED ALWAYS AS (CASE WHEN status = 0 THEN applicant_id ELSE NULL END);
CREATE UNIQUE INDEX uk_circle_join_pending_request ON circle_join_request (pending_circle_id, pending_applicant_id);

-- 4. 通知幂等：同一收件人的同一 dedup_key 只保留一条。
UPDATE user_notification SET dedup_key = NULL WHERE dedup_key = '';
DELETE FROM user_notification
WHERE dedup_key IS NOT NULL
  AND id NOT IN (
      SELECT keep_id FROM (
          SELECT MIN(id) AS keep_id
          FROM user_notification
          WHERE dedup_key IS NOT NULL
          GROUP BY recipient_id, dedup_key
      ) duplicate_notifications
  );
CREATE UNIQUE INDEX uk_user_notification_dedup ON user_notification (recipient_id, dedup_key);

-- 5. 举报幂等：同一举报人对同一目标只保留一条。
DELETE FROM content_report
WHERE id NOT IN (
    SELECT keep_id FROM (
        SELECT MIN(id) AS keep_id
        FROM content_report
        GROUP BY reporter_id, target_type, target_id
    ) duplicate_reports
);
CREATE UNIQUE INDEX uk_content_report_reporter_target ON content_report (reporter_id, target_type, target_id);

-- 6. 热榜去重。使用规范化 URL 作为跨 MySQL/H2 的稳定 url_hash，避免数据库特定哈希函数。
DELETE FROM hot_news_item
WHERE id NOT IN (
    SELECT keep_id FROM (
        SELECT MIN(id) AS keep_id
        FROM hot_news_item
        GROUP BY source_key, LOWER(url)
    ) duplicate_hot_news
);
ALTER TABLE hot_news_item
    ADD COLUMN url_hash VARCHAR(500) GENERATED ALWAYS AS (LOWER(url));
CREATE UNIQUE INDEX uk_hot_news_source_url ON hot_news_item (source_key, url_hash);
CREATE INDEX idx_hot_news_source_published ON hot_news_item (source_key, published_at);

-- 7. RAG 领取租约与死信错误。
ALTER TABLE rag_document_sync ADD COLUMN claim_token VARCHAR(64) NULL;
ALTER TABLE rag_document_sync ADD COLUMN locked_until DATETIME(6) NULL;
ALTER TABLE rag_document_sync ADD COLUMN last_error TEXT NULL;
CREATE INDEX idx_rag_sync_claim ON rag_document_sync (status, locked_until, next_attempt_at, document_id);

-- 8. 统一异步任务。created_by 记录操作人；唯一幂等键按操作人、任务类型和请求键隔离。
CREATE TABLE async_task (
    id VARCHAR(64) NOT NULL PRIMARY KEY,
    type VARCHAR(32) NOT NULL,
    status VARCHAR(16) NOT NULL,
    progress INT NOT NULL DEFAULT 0,
    attempt INT NOT NULL DEFAULT 0,
    max_attempts INT NOT NULL DEFAULT 3,
    next_attempt_at DATETIME(6) NULL,
    started_at DATETIME(6) NULL,
    finished_at DATETIME(6) NULL,
    error_code VARCHAR(64) NULL,
    error_message VARCHAR(1000) NULL,
    result_json LONGTEXT NULL,
    payload_json LONGTEXT NULL,
    idempotency_key VARCHAR(128) NULL,
    claim_token VARCHAR(64) NULL,
    lease_until DATETIME(6) NULL,
    created_by BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE KEY uk_async_task_idempotency (created_by, type, idempotency_key),
    KEY idx_async_task_due (status, next_attempt_at, id)
);
