-- P1 管理端治理扩展。所有变更均向后兼容，不重写既有业务数据。
ALTER TABLE sys_user ADD COLUMN muted_until DATETIME NULL;
ALTER TABLE circle_join_request ADD COLUMN review_note VARCHAR(255) NOT NULL DEFAULT '';

CREATE TABLE hot_news_agent_policy (
    id BIGINT NOT NULL PRIMARY KEY,
    model_name VARCHAR(100) NOT NULL,
    max_batch_items INT NOT NULL,
    auto_translate_zh TINYINT NOT NULL,
    auto_circle_prompt TINYINT NOT NULL,
    blocked_keywords TEXT NOT NULL,
    updated_by BIGINT NULL,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 默认数据源仅在缺失时插入，保留管理员已有的启停和抓取间隔配置。
INSERT INTO hot_news_source (id, name, source_key, enabled, interval_minutes)
VALUES
    ('src-github', 'GitHub Trending & Releases', 'GITHUB', 1, 20),
    ('src-hn', 'Hacker News Top Stories', 'HN', 1, 15),
    ('src-cn', '国内技术社区（V2EX / 掘金 RSS）', 'CN', 1, 30)
ON DUPLICATE KEY UPDATE source_key = VALUES(source_key);

INSERT INTO hot_news_agent_policy (
    id, model_name, max_batch_items, auto_translate_zh, auto_circle_prompt, blocked_keywords
)
SELECT 1, 'gemini-2.5-flash', 25, 1, 1, '培训班, 包过, 刷单, 代考'
WHERE NOT EXISTS (SELECT 1 FROM hot_news_agent_policy WHERE id = 1);

CREATE INDEX idx_sys_audit_action_created ON sys_audit_log (action_type, created_at);
