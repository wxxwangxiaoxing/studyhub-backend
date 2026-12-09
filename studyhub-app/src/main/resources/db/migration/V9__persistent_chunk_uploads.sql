-- 持久化分片上传会话与分片元数据。故意不添加外键，引用完整性由业务服务维护。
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
