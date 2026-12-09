CREATE TABLE document_revision (
    document_id VARCHAR(64) NOT NULL,
    revision BIGINT NOT NULL,
    editor_id BIGINT NULL,
    origin VARCHAR(16) NOT NULL,
    title VARCHAR(200) NOT NULL,
    summary VARCHAR(500) NOT NULL,
    summary_source VARCHAR(16) NOT NULL,
    category VARCHAR(32) NOT NULL,
    tags_json LONGTEXT NOT NULL,
    content_md LONGTEXT NOT NULL,
    status TINYINT NOT NULL,
    saved_at DATETIME(6) NOT NULL,
    PRIMARY KEY (document_id, revision)
);

-- 为已有文档登记上线时的内容。原编辑人未知，保留空值。
INSERT INTO document_revision (document_id, revision, editor_id, origin, title, summary, summary_source,
                               category, tags_json, content_md, status, saved_at)
SELECT id, version, NULL, 'BASELINE', title, summary, summary_source,
       category, tags_json, content_md, status, updated_at
FROM study_document;
