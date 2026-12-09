-- AI 真实用量与异步总结。故意不添加外键，引用完整性由业务服务维护。
ALTER TABLE ai_chat_message ADD COLUMN model_name VARCHAR(128) NULL;
ALTER TABLE ai_chat_message ADD COLUMN prompt_tokens INT NULL;
ALTER TABLE ai_chat_message ADD COLUMN completion_tokens INT NULL;
ALTER TABLE ai_chat_message ADD COLUMN total_tokens INT NULL;
ALTER TABLE ai_chat_message ADD COLUMN usage_source VARCHAR(16) NULL;
ALTER TABLE ai_chat_message ADD COLUMN llm_latency_ms INT NULL;

ALTER TABLE hot_news_agent_log ADD COLUMN model_name VARCHAR(128) NULL;
ALTER TABLE hot_news_agent_log ADD COLUMN prompt_tokens INT NULL;
ALTER TABLE hot_news_agent_log ADD COLUMN completion_tokens INT NULL;
ALTER TABLE hot_news_agent_log ADD COLUMN total_tokens INT NULL;
ALTER TABLE hot_news_agent_log ADD COLUMN usage_source VARCHAR(16) NULL;
ALTER TABLE hot_news_agent_log ADD COLUMN llm_latency_ms INT NULL;
ALTER TABLE hot_news_agent_log MODIFY COLUMN tokens_used INT NULL;

ALTER TABLE study_document ADD COLUMN summary_source VARCHAR(16) NOT NULL DEFAULT 'RULE';

CREATE TABLE ai_summary (
    id VARCHAR(64) NOT NULL PRIMARY KEY,
    target_type VARCHAR(16) NOT NULL,
    target_id VARCHAR(64) NOT NULL,
    source_version VARCHAR(128) NOT NULL,
    summary_md LONGTEXT NULL,
    status VARCHAR(16) NOT NULL,
    task_id VARCHAR(64) NOT NULL,
    model_name VARCHAR(128) NULL,
    prompt_tokens INT NULL,
    completion_tokens INT NULL,
    total_tokens INT NULL,
    usage_source VARCHAR(16) NULL,
    latency_ms INT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    UNIQUE KEY uk_ai_summary_target_version (target_type, target_id, source_version),
    KEY idx_ai_summary_latest (target_type, target_id, status, created_at),
    KEY idx_ai_summary_task (task_id)
);
