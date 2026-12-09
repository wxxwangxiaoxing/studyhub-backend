package com.studyhub.app.persistence;

import com.studyhub.domain.model.HotNewsItem;
import com.studyhub.domain.model.HotNewsSource;
import com.studyhub.infra.mapper.PortalMapper;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactory;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.SqlSessionFactoryBean;
import org.springframework.core.io.ClassPathResource;

import javax.sql.DataSource;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HotNewsPersistenceTest {

    @Test
    void upsertUsesSourceUrlUniqueKeyAndPreservesModeration() throws Exception {
        String url = "jdbc:h2:mem:hot_news_" + UUID.randomUUID() + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1";
        Flyway.configure().dataSource(url, "sa", "").locations("classpath:db/migration")
                .cleanDisabled(false).load().migrate();
        SqlSessionFactory factory = sessionFactory(url);

        try (SqlSession session = factory.openSession(true)) {
            PortalMapper mapper = session.getMapper(PortalMapper.class);
            LocalDateTime published = LocalDateTime.of(2026, 11, 30, 10, 0);
            HotNewsItem first = item("news-1", "GITHUB", "https://example.com/Story", "old title", "batch-1", published);
            mapper.upsertHotNews(first);
            mapper.updateHotNewsModerationIfCurrent("news-1", false, false, true, true);

            HotNewsItem second = item("news-2", "GITHUB", "https://example.com/Story", "new title", "batch-2", published.plusMinutes(1));
            mapper.upsertHotNews(second);

            List<HotNewsItem> stored = mapper.selectHotNews(null, 0, 10);
            assertEquals(1, stored.size());
            HotNewsItem current = stored.get(0);
            assertEquals("news-1", current.getId());
            assertEquals("new title", current.getTitle());
            assertEquals("batch-2", current.getBatchId());
            assertEquals("https://example.com/story", current.getUrlHash());
            assertTrue(current.getIsPinned());
            assertTrue(current.getIsBlocked());

            mapper.upsertHotNews(item("news-3", "CN", "https://example.com/Story", "other source", "batch-3", published));
            assertEquals(2, mapper.selectHotNews(null, 0, 10).size());

            LocalDateTime synced = LocalDateTime.of(2026, 11, 30, 12, 0);
            assertEquals(1, mapper.updateHotNewsSourceStatus("GITHUB", synced, 2, "timeout"));
            HotNewsSource source = mapper.selectHotNewsSourceByKey("GITHUB");
            assertNotNull(source);
            assertEquals("HTML", source.getSourceType());
            assertEquals("https://github.com/trending?since=daily", source.getSourceUrl());
            assertEquals(20, source.getMaxItems());
            assertEquals(1, source.getFetchedCount());
            assertEquals(synced, source.getLastSyncAt());
            assertEquals("timeout", source.getLastError());

            assertEquals(1, mapper.updateHotNewsSourceStatus("GITHUB", synced.plusMinutes(1), 0, null));
            assertNull(mapper.selectHotNewsSourceByKey("GITHUB").getLastError());
        }
    }

    private SqlSessionFactory sessionFactory(String url) throws Exception {
        DataSource dataSource = new org.springframework.jdbc.datasource.DriverManagerDataSource(url, "sa", "");
        SqlSessionFactoryBean bean = new SqlSessionFactoryBean();
        bean.setDataSource(dataSource);
        org.apache.ibatis.session.Configuration configuration = new org.apache.ibatis.session.Configuration();
        configuration.setMapUnderscoreToCamelCase(true);
        bean.setConfiguration(configuration);
        bean.setMapperLocations(new ClassPathResource("mapper/PortalMapper.xml"));
        return bean.getObject();
    }

    private HotNewsItem item(String id, String sourceKey, String url, String title, String batchId, LocalDateTime published) {
        return HotNewsItem.builder().id(id).sourceKey(sourceKey).sourceLabel(sourceKey)
                .title(title).aiSummary("summary").tag("tag").heatText("10 points").url(url)
                .urlHash(url.toLowerCase(java.util.Locale.ROOT)).isPinned(false).isBlocked(false)
                .batchId(batchId).publishedAt(published).build();
    }
}
