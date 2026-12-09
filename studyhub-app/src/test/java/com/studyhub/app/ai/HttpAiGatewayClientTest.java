package com.studyhub.app.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyhub.common.constant.RequestIdConstants;
import com.studyhub.domain.port.RagIndexRepository.RagTask;
import com.studyhub.infra.ai.AiServiceProperties;
import com.studyhub.infra.ai.HttpAiGatewayClient;
import com.sun.net.httpserver.HttpServer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class HttpAiGatewayClientTest {

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    void jsonAndSseRequestsForwardTheSameRequestId() throws Exception {
        AtomicReference<String> jsonRequestId = new AtomicReference<>();
        AtomicReference<String> sseRequestId = new AtomicReference<>();
        AtomicReference<String> summarizeRequestId = new AtomicReference<>();
        AtomicReference<String> summarizeBody = new AtomicReference<>();
        java.util.concurrent.atomic.AtomicInteger resets = new java.util.concurrent.atomic.AtomicInteger();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/internal/ai/rag/sync", exchange -> {
            exchange.getRequestBody().readAllBytes();
            jsonRequestId.set(exchange.getRequestHeaders().getFirst(RequestIdConstants.HEADER));
            respond(exchange, 200, "application/json", "{\"documentId\":\"doc-1\",\"revision\":1}");
        });
        server.createContext("/internal/ai/hot-news/collect", exchange -> {
            exchange.getRequestBody().readAllBytes();
            jsonRequestId.set(exchange.getRequestHeaders().getFirst(RequestIdConstants.HEADER));
            respond(exchange, 200, "application/json", "{\"items\":[{\"sourceKey\":\"HN\",\"sourceLabel\":\"Hacker News\",\"title\":\"title\",\"summary\":\"summary\",\"tag\":\"AI\",\"heat\":\"10 points\",\"url\":\"https://example.com/news\",\"publishedAt\":\"2026-11-30T10:00:00Z\"}],\"errors\":{},\"usage\":{\"model\":\"hot-model\",\"promptTokens\":10,\"completionTokens\":5,\"totalTokens\":15,\"source\":\"PROVIDER\",\"latencyMs\":50}}");
        });
        server.createContext("/internal/ai/organize-document", exchange -> {
            exchange.getRequestBody().readAllBytes();
            jsonRequestId.set(exchange.getRequestHeaders().getFirst(RequestIdConstants.HEADER));
            respond(exchange, 200, "application/json", "{\"suggestedTitle\":\"title\",\"suggestedSummary\":\"summary\",\"suggestedCategory\":\"cat\",\"suggestedTags\":[],\"contentMd\":\"# title\",\"usage\":{\"model\":\"organize-model\",\"promptTokens\":20,\"completionTokens\":8,\"totalTokens\":28,\"source\":\"PROVIDER\",\"latencyMs\":70}}");
        });
        server.createContext("/internal/ai/summarize", exchange -> {
            summarizeBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            summarizeRequestId.set(exchange.getRequestHeaders().getFirst(RequestIdConstants.HEADER));
            respond(exchange, 200, "application/json", "{\"summaryMd\":\"## 总结\",\"usage\":{\"model\":\"summary-model\",\"promptTokens\":30,\"completionTokens\":12,\"totalTokens\":42,\"source\":\"PROVIDER\",\"latencyMs\":90}}");
        });
        server.createContext("/internal/ai/chat/stream", exchange -> {
            exchange.getRequestBody().readAllBytes();
            sseRequestId.set(exchange.getRequestHeaders().getFirst(RequestIdConstants.HEADER));
            respond(exchange, 200, "text/event-stream",
                    "event: delta\ndata: {\"text\":\"old\"}\n\n"
                            + "event: usage\ndata: {\"model\":\"old-model\",\"promptTokens\":1,\"completionTokens\":1,\"totalTokens\":2,\"source\":\"PROVIDER\",\"latencyMs\":10}\n\n"
                            + "event: reset\ndata: {}\n\n"
                            + "event: delta\ndata: {\"text\":\"hello\"}\n\n"
                            + "event: usage\ndata: {\"model\":\"chat-model\",\"promptTokens\":100,\"completionTokens\":20,\"totalTokens\":120,\"source\":\"PROVIDER\",\"latencyMs\":80}\n\n"
                            + "event: done\ndata: {}\n\n");
        });
        server.start();

        try {
            AiServiceProperties properties = properties(server);
            SimpleMeterRegistry registry = new SimpleMeterRegistry();
            HttpAiGatewayClient client = new HttpAiGatewayClient(properties, new ObjectMapper(), registry);
            MDC.put(RequestIdConstants.MDC_KEY, "req-ai-1");

            client.syncRag(new RagTask("doc-1", 1, 0, true, "标题", "分类", "正文", "claim-1"));
            var collected = client.collectHotNews(List.of(Map.of("sourceKey", "HN")), List.of("spam"), 5);
            var organized = client.organizeDocument("notes.md", "# notes".getBytes(StandardCharsets.UTF_8),
                    "text/markdown", List.of("cat"), "cat");
            var summarized = client.summarize("CIRCLE", "cir-1", "圈子", "讨论内容",
                    List.of(Map.of("type", "TOPIC", "content", "话题")), 500);
            var chat = client.streamChat("hello", "ALL", List.of(), List.of(), delta -> { }, resets::incrementAndGet, error -> { });

            assertEquals("title", collected.items().get(0).title());
            assertEquals(15, collected.usage().totalTokens());
            assertEquals("organize-model", organized.usage().model());
            assertEquals("## 总结", summarized.summaryMd());
            assertEquals(42, summarized.usage().totalTokens());
            assertEquals("hello", chat.fullContent());
            assertEquals("chat-model", chat.usage().model());
            assertEquals(1, resets.get());
            assertEquals("req-ai-1", jsonRequestId.get());
            assertEquals("req-ai-1", sseRequestId.get());
            assertEquals("req-ai-1", summarizeRequestId.get());
            org.junit.jupiter.api.Assertions.assertTrue(summarizeBody.get().contains("\"targetType\":\"CIRCLE\""));
            assertEquals(5, registry.get("studyhub.ai.requests.total").tag("operation", "rag_sync").counter().count()
                    + registry.get("studyhub.ai.requests.total").tag("operation", "chat").counter().count()
                    + registry.get("studyhub.ai.requests.total").tag("operation", "hot_news_collect").counter().count()
                    + registry.get("studyhub.ai.requests.total").tag("operation", "organize_document").counter().count()
                    + registry.get("studyhub.ai.requests.total").tag("operation", "summarize").counter().count());
            assertEquals(5, registry.find("studyhub.ai.request.duration").timers().stream()
                    .mapToLong(timer -> timer.count()).sum());
            registry.close();
        } finally {
            server.stop(0);
        }
    }

    @Test
    void disabledGatewayCountsLocalFallbackWithoutPythonRequest() {
        AiServiceProperties properties = new AiServiceProperties();
        properties.setEnabled(false);
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        HttpAiGatewayClient client = new HttpAiGatewayClient(properties, new ObjectMapper(), registry);

        client.streamChat("hello", "ALL", List.of(), List.of(), delta -> { }, () -> { }, error -> { });

        assertEquals(1, registry.get("studyhub.ai.fallbacks.total").tag("operation", "chat").counter().count());
        assertNull(registry.find("studyhub.ai.requests.total").counter());
        registry.close();
    }

    private AiServiceProperties properties(HttpServer server) {
        AiServiceProperties properties = new AiServiceProperties();
        properties.setEnabled(true);
        properties.setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort());
        properties.setInternalToken("test-internal-token");
        properties.setTimeoutSeconds(5);
        return properties;
    }

    private void respond(com.sun.net.httpserver.HttpExchange exchange, int status,
                         String contentType, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }
}
