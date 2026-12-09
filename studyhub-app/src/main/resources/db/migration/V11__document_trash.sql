ALTER TABLE study_document ADD COLUMN deleted_at DATETIME(6) NULL;
ALTER TABLE study_document ADD COLUMN deleted_by BIGINT NULL;
ALTER TABLE study_document ADD COLUMN deleted_status TINYINT NULL;
ALTER TABLE study_document ADD COLUMN purge_at DATETIME(6) NULL;
CREATE INDEX idx_document_trash_due ON study_document (purge_at, id);
CREATE INDEX idx_document_trash_owner ON study_document (author_id, deleted_at, id);
CREATE INDEX idx_attachment_object_key ON doc_attachment (object_key);

CREATE TABLE document_trash_object_cleanup (
    object_key VARCHAR(512) NOT NULL PRIMARY KEY,
    attempts INT NOT NULL DEFAULT 0,
    next_attempt_at DATETIME(6) NOT NULL,
    KEY idx_trash_object_cleanup_due (next_attempt_at)
);
