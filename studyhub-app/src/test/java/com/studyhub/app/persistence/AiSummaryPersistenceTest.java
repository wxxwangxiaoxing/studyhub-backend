package com.studyhub.app.persistence;

import com.studyhub.domain.model.AiChatMessage;
import com.studyhub.domain.model.AiSummary;
import com.studyhub.domain.model.HotNewsAgentLog;
import com.studyhub.domain.model.StudyDocument;
import com.studyhub.infra.mapper.AiChatMapper;
import com.studyhub.infra.mapper.AiSummaryMapper;
import com.studyhub.infra.mapper.StudyDocumentMapper;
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
import static org.junit.jupiter.api.Assertions.assertNull;

class AiSummaryPersistenceTest {

    @Test
    void persistsUsageSummaryUniquenessAndDocumentCas() throws Exception {
        String url = "jdbc:h2:mem:ai_summary_" + UUID.randomUUID() + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1";
        Flyway.configure().dataSource(url, "sa", "").locations("classpath:db/migration")
                .cleanDisabled(false).load().migrate();
        SqlSessionFactory factory = sessionFactory(url);

        try (SqlSession session = factory.openSession(true)) {
            AiSummaryMapper summaries = session.getMapper(AiSummaryMapper.class);
            AiSummary first = summary("ais-1", "job-1", "v1");
            assertEquals(1, summaries.insertIgnore(first));
            assertEquals(0, summaries.insertIgnore(summary("ais-2", "job-2", "v1")));
            AiSummary stored = summaries.selectByTargetAndVersion("DOCUMENT", "doc-1", "v1");
            assertEquals("model", stored.getModelName());
            assertEquals(30, stored.getPromptTokens());
            assertEquals(70, stored.getTotalTokens());
            assertEquals("PROVIDER", stored.getUsageSource());
            assertEquals(1, summaries.insertIgnore(summary("ais-3", "job-3", "v2")));

            AiChatMapper chats = session.getMapper(AiChatMapper.class);
            AiChatMessage message = AiChatMessage.builder().id("aim-1").sessionId("ais-session").role("assistant")
                    .content("回答").citationsJson("[]").feedback(0).modelName("chat-model")
                    .promptTokens(10).completionTokens(5).totalTokens(15).usageSource("PROVIDER")
                    .llmLatencyMs(100).build();
            chats.insertMessage(message);
            assertEquals(15, chats.selectMessageById("aim-1").getTotalTokens());

            HotNewsAgentLog agentLog = HotNewsAgentLog.builder().id("job-hot").triggeredBy(1)
                    .startedAt(LocalDateTime.now()).status(3).message("运行中").build();
            chats.insertAgentLog(agentLog);
            assertNull(chats.selectAgentLogs(0, 10).get(0).getTokensUsed());
            assertEquals(1, chats.completeAgentLog("job-hot", 0, 100, 2, 1, 25,
                    "hot-model", 15, 10, 25, "PROVIDER", 100, "完成"));
            HotNewsAgentLog completed = chats.selectAgentLogs(0, 10).get(0);
            assertEquals(25, completed.getTokensUsed());
            assertEquals(25, completed.getTotalTokens());

            StudyDocumentMapper documents = session.getMapper(StudyDocumentMapper.class);
            documents.insert(document("doc-ai", "RULE"));
            documents.insert(document("doc-manual", "MANUAL"));
            assertEquals(1, documents.updateAiSummaryIfCurrent("doc-ai", 1L, "AI 摘要"));
            assertEquals(0, documents.updateAiSummaryIfCurrent("doc-manual", 1L, "AI 摘要"));
            assertEquals("AI 摘要", documents.selectById("doc-ai").getSummary());
            assertEquals("AI", documents.selectById("doc-ai").getSummarySource());
            assertEquals("手动摘要", documents.selectById("doc-manual").getSummary());
        }
    }

    private SqlSessionFactory sessionFactory(String url) throws Exception {
        DataSource dataSource = new org.springframework.jdbc.datasource.DriverManagerDataSource(url, "sa", "");
        SqlSessionFactoryBean bean = new SqlSessionFactoryBean();
        bean.setDataSource(dataSource);
        org.apache.ibatis.session.Configuration configuration = new org.apache.ibatis.session.Configuration();
        configuration.setMapUnderscoreToCamelCase(true);
        bean.setConfiguration(configuration);
        bean.setMapperLocations(new ClassPathResource("mapper/AiSummaryMapper.xml"),
                new ClassPathResource("mapper/AiChatMapper.xml"),
                new ClassPathResource("mapper/StudyDocumentMapper.xml"));
        return bean.getObject();
    }

    private AiSummary summary(String id, String taskId, String version) {
        return AiSummary.builder().id(id).targetType("DOCUMENT").targetId("doc-1").sourceVersion(version)
                .summaryMd("总结").status("SUCCEEDED").taskId(taskId).modelName("model")
                .promptTokens(30).completionTokens(40).totalTokens(70).usageSource("PROVIDER")
                .latencyMs(500).build();
    }

    private StudyDocument document(String id, String summarySource) {
        return StudyDocument.builder().id(id).authorId(1L).title("标题")
                .summary("MANUAL".equals(summarySource) ? "手动摘要" : "规则摘要")
                .summarySource(summarySource).contentMd("正文").category("分类").tagsJson("[]")
                .status(1).aiIndexed(false).viewCount(0).likeCount(0).commentCount(0).build();
    }
}
