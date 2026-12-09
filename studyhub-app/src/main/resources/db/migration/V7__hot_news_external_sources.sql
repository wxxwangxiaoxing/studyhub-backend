-- P3 外部热榜抓取配置。保留管理员已有的启停与抓取间隔，不添加外键。
ALTER TABLE hot_news_source ADD COLUMN source_type VARCHAR(16) NULL;
ALTER TABLE hot_news_source ADD COLUMN source_url VARCHAR(500) NULL;
ALTER TABLE hot_news_source ADD COLUMN max_items INT NULL;
ALTER TABLE hot_news_source ADD COLUMN last_error TEXT NULL;

INSERT INTO hot_news_source (id, name, source_key, source_type, source_url, max_items, enabled, interval_minutes)
VALUES
    ('src-github', 'GitHub Trending', 'GITHUB', 'HTML', 'https://github.com/trending?since=daily', 20, 1, 20),
    ('src-hn', 'Hacker News Top Stories', 'HN', 'JSON_API', 'https://hacker-news.firebaseio.com/v0', 20, 1, 15),
    ('src-cn', 'V2EX 热门话题', 'CN', 'RSS', 'https://www.v2ex.com/index.xml', 20, 1, 30)
ON DUPLICATE KEY UPDATE
    source_type = VALUES(source_type),
    source_url = VALUES(source_url),
    max_items = VALUES(max_items);
