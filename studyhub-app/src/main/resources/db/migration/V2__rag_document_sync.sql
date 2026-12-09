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
