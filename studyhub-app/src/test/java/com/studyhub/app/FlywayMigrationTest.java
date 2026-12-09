package com.studyhub.app;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FlywayMigrationTest {

    @Test
    void migrationsCreateCoreSchemaAndDocumentCategorySeed() throws SQLException {
        String url = "jdbc:h2:mem:studyhub_flyway;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1";
        Flyway flyway = Flyway.configure()
                .dataSource(url, "sa", "")
                .locations("classpath:db/migration")
                .cleanDisabled(false)
                .load();

        MigrateResult result = flyway.migrate();

        assertEquals(11, result.migrationsExecuted);
        try (Connection connection = DriverManager.getConnection(url, "sa", "");
             Statement statement = connection.createStatement()) {
            assertTableExists(statement, "study_document");
            assertTableExists(statement, "sys_user");
            assertTableExists(statement, "rag_document_sync");
            assertTableExists(statement, "sys_dict_data");
            assertTableExists(statement, "async_task");
            assertTableExists(statement, "ai_summary");
            assertTableExists(statement, "upload_session");
            assertTableExists(statement, "upload_chunk");
            assertTableExists(statement, "document_revision");
            assertTableExists(statement, "document_trash_object_cleanup");
            try (ResultSet rows = statement.executeQuery(
                    "SELECT COUNT(*) FROM sys_dict_data WHERE dict_type = 'doc_category' AND status = 0")) {
                assertTrue(rows.next());
                assertEquals(6, rows.getInt(1));
            }
            try (ResultSet rows = statement.executeQuery("SELECT COUNT(*) FROM hot_news_source")) {
                assertTrue(rows.next());
                assertEquals(3, rows.getInt(1));
            }
            try (ResultSet rows = statement.executeQuery(
                    "SELECT COUNT(*) FROM hot_news_source WHERE max_items = 20 AND source_type IN ('HTML', 'JSON_API', 'RSS') AND source_url LIKE 'https://%'")) {
                assertTrue(rows.next());
                assertEquals(3, rows.getInt(1));
            }
            try (ResultSet rows = statement.executeQuery(
                    "SELECT COUNT(*) FROM information_schema.columns WHERE lower(table_name) = 'hot_news_source' AND lower(column_name) = 'last_error'")) {
                assertTrue(rows.next());
                assertEquals(1, rows.getInt(1));
            }
            try (ResultSet rows = statement.executeQuery("SELECT COUNT(*) FROM hot_news_agent_policy WHERE id = 1")) {
                assertTrue(rows.next());
                assertEquals(1, rows.getInt(1));
            }
            try (ResultSet rows = statement.executeQuery(
                    "SELECT COUNT(*) FROM information_schema.columns WHERE lower(table_name) = 'sys_user' AND lower(column_name) = 'muted_until'")) {
                assertTrue(rows.next());
                assertEquals(1, rows.getInt(1));
            }
            try (ResultSet rows = statement.executeQuery(
                    "SELECT COUNT(*) FROM information_schema.columns WHERE lower(table_name) = 'rag_document_sync' AND lower(column_name) = 'last_error'")) {
                assertTrue(rows.next());
                assertEquals(1, rows.getInt(1));
            }
            try (ResultSet rows = statement.executeQuery(
                    "SELECT COUNT(*) FROM information_schema.columns WHERE lower(table_name) = 'ai_chat_message' AND lower(column_name) IN ('model_name','prompt_tokens','completion_tokens','total_tokens','usage_source','llm_latency_ms')")) {
                assertTrue(rows.next());
                assertEquals(6, rows.getInt(1));
            }
            try (ResultSet rows = statement.executeQuery(
                    "SELECT COUNT(*) FROM information_schema.columns WHERE lower(table_name) = 'hot_news_agent_log' AND lower(column_name) IN ('model_name','prompt_tokens','completion_tokens','total_tokens','usage_source','llm_latency_ms')")) {
                assertTrue(rows.next());
                assertEquals(6, rows.getInt(1));
            }
            try (ResultSet rows = statement.executeQuery(
                    "SELECT is_nullable FROM information_schema.columns WHERE lower(table_name) = 'hot_news_agent_log' AND lower(column_name) = 'tokens_used'")) {
                assertTrue(rows.next());
                assertEquals("YES", rows.getString(1));
            }
            try (ResultSet rows = statement.executeQuery(
                    "SELECT column_default FROM information_schema.columns WHERE lower(table_name) = 'study_document' AND lower(column_name) = 'summary_source'")) {
                assertTrue(rows.next());
                assertTrue(rows.getString(1).contains("RULE"));
            }
            try (ResultSet rows = statement.executeQuery(
                    "SELECT COUNT(*) FROM information_schema.columns WHERE lower(table_name) = 'upload_session' AND lower(column_name) IN ('upload_id','user_id','document_id','file_name','file_ext','size_bytes','sha256','mime_type','description','chunk_size_bytes','total_chunks','status','created_at','updated_at','expires_at','completed_attachment_id','idempotency_key','version')")) {
                assertTrue(rows.next());
                assertEquals(18, rows.getInt(1));
            }
        }
    }

    @Test
    void versionHistoryMigrationCapturesExistingDocuments() throws SQLException {
        String url = "jdbc:h2:mem:studyhub_revision_upgrade;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1";
        Flyway.configure().dataSource(url, "sa", "").target("9").load().migrate();
        try (Connection connection = DriverManager.getConnection(url, "sa", "");
             Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    INSERT INTO study_document (id, author_id, title, summary, content_md, category, tags_json, status, version)
                    VALUES ('doc-before-upgrade', 101, '标题', '旧摘要', '旧内容', '数据库', '[]', 1, 4)
                    """);
            Flyway.configure().dataSource(url, "sa", "").load().migrate();
            try (ResultSet rows = statement.executeQuery("""
                    SELECT revision, origin, editor_id, content_md, status FROM document_revision
                    WHERE document_id = 'doc-before-upgrade'
                    """)) {
                assertTrue(rows.next());
                assertEquals(4, rows.getLong("revision"));
                assertEquals("BASELINE", rows.getString("origin"));
                assertEquals(null, rows.getObject("editor_id"));
                assertEquals("旧内容", rows.getString("content_md"));
                assertEquals(1, rows.getInt("status"));
            }
        }
    }

    private void assertTableExists(Statement statement, String table) throws SQLException {
        try (ResultSet rows = statement.executeQuery(
                "SELECT COUNT(*) FROM information_schema.tables WHERE lower(table_name) = '" + table + "'")) {
            assertTrue(rows.next());
            assertEquals(1, rows.getInt(1), "缺少迁移建表：" + table);
        }
    }
}
