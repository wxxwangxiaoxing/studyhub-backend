package com.studyhub.infra.ai;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyhub.common.constant.DictConstants;
import com.studyhub.common.constant.RequestIdConstants;
import com.studyhub.common.exception.BizException;
import com.studyhub.common.exception.ErrorCode;
import com.studyhub.domain.port.AiGatewayClient;
import com.studyhub.domain.port.AiGatewayClient.AiUsage;
import com.studyhub.domain.port.AiGatewayClient.SummaryResult;
import com.studyhub.domain.port.RagIndexRepository.RagTask;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/**
 * 对接独立 Python FastAPI (studyhub-ai) 的 HTTP/SSE 网关实现。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class HttpAiGatewayClient implements AiGatewayClient {

    private static final String INTERNAL_TOKEN_HEADER = "X-Internal-Token";

    private final AiServiceProperties properties;
    private final ObjectMapper objectMapper;
    private final MeterRegistry meterRegistry;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(4))
            .build();

    @Override
    public ChatCompletionResult streamChat(String message,
                                           String scope,
                                           List<ChatTurn> history,
                                           List<RagHit> citations,
                                           Consumer<String> onDelta,
                                           Runnable onReset,
                                           Consumer<String> onError) {
        return measure("chat", !properties.isEnabled(),
                () -> streamChatInternal(message, scope, history, citations, onDelta, onReset, onError));
    }

    private ChatCompletionResult streamChatInternal(String message,
                                                    String scope,
                                                    List<ChatTurn> history,
                                                    List<RagHit> citations,
                                                    Consumer<String> onDelta,
                                                    Runnable onReset,
                                                    Consumer<String> onError) {
        if (!properties.isEnabled()) {
            String fallback = "针对「" + message + "」，小星助手建议结合站内知识库文档与圈子讨论分步验证。";
            onDelta.accept(fallback);
            return new ChatCompletionResult(fallback, "[]");
        }

        try {
            String body = objectMapper.writeValueAsString(Map.of(
                    "message", message,
                    "scope", scope == null ? "ALL" : scope,
                    "history", history,
                    "citations", citations
            ));
            StringBuilder fullText = new StringBuilder();
            StringBuilder citationsJson = new StringBuilder("[]");
            AtomicReference<AiUsage> usage = new AtomicReference<>();
            consumeSse("/internal/ai/chat/stream", body, (event, dataJson) -> {
                if ("delta".equals(event)) {
                    JsonNode node = objectMapper.readTree(dataJson);
                    String text = node.path("text").asText("");
                    if (!text.isEmpty()) {
                        fullText.append(text);
                        onDelta.accept(text);
                    }
                } else if ("citations".equals(event)) {
                    JsonNode node = objectMapper.readTree(dataJson);
                    citationsJson.setLength(0);
                    citationsJson.append(objectMapper.writeValueAsString(node.path("items")));
                } else if ("usage".equals(event)) {
                    usage.set(parseUsage(objectMapper.readTree(dataJson)));
                } else if ("reset".equals(event)) {
                    fullText.setLength(0);
                    citationsJson.setLength(0);
                    citationsJson.append("[]");
                    usage.set(null);
                    onReset.run();
                } else if ("error".equals(event)) {
                    onError.accept("AI 服务暂时不可用，请稍后重试");
                    throw new BizException(ErrorCode.INTERNAL_ERROR, "AI 服务暂时不可用，请稍后重试");
                }
            });
            return new ChatCompletionResult(fullText.toString(), citationsJson.toString(), usage.get());
        } catch (BizException ex) {
            throw ex;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new BizException(ErrorCode.INTERNAL_ERROR, "AI 服务暂时不可用，请稍后重试");
        } catch (Exception ex) {
            log.warn("Python AI 对话流调用失败", ex);
            throw new BizException(ErrorCode.INTERNAL_ERROR, "AI 服务暂时不可用，请稍后重试");
        }
    }

    @Override
    public void streamSpeedRead(String newsId, String title, String url, Consumer<String> onDelta) {
        measure("speed_read", !properties.isEnabled(),
                () -> {
                    streamSpeedReadInternal(newsId, title, url, onDelta);
                    return null;
                });
    }

    private void streamSpeedReadInternal(String newsId, String title, String url, Consumer<String> onDelta) {
        if (!properties.isEnabled()) {
            onDelta.accept("• **核心事件**：聚焦《" + title + "》的工程化演进与实践价值。\n");
            onDelta.accept("• **技术亮点**：关注协议标准化、工具链集成与性能收益。\n");
            onDelta.accept("• **学习建议**：可转存至稍后阅读并在对应技术圈子发起讨论。");
            return;
        }

        try {
            String body = objectMapper.writeValueAsString(Map.of(
                    "newsId", newsId,
                    "title", title,
                    "url", url == null ? "" : url
            ));
            consumeSse("/internal/ai/speed-read/stream", body, (event, dataJson) -> {
                if ("delta".equals(event)) {
                    JsonNode node = objectMapper.readTree(dataJson);
                    String text = node.path("text").asText("");
                    if (!text.isEmpty()) {
                        onDelta.accept(text);
                    }
                } else if ("error".equals(event)) {
                    throw new BizException(ErrorCode.INTERNAL_ERROR, "AI 速读服务暂时不可用");
                }
            });
        } catch (BizException ex) {
            throw ex;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new BizException(ErrorCode.INTERNAL_ERROR, "AI 速读服务暂时不可用");
        } catch (Exception ex) {
            log.warn("Python AI 速读调用失败", ex);
            throw new BizException(ErrorCode.INTERNAL_ERROR, "AI 速读服务暂时不可用");
        }
    }

    @Override
    public OrganizeDraftResult organizeDocument(String filename, byte[] fileBytes, String contentType,
                                                List<String> allowedCategories, String defaultCategory) {
        return measure("organize_document", !properties.isEnabled(),
                () -> organizeDocumentInternal(filename, fileBytes, contentType, allowedCategories, defaultCategory));
    }

    private OrganizeDraftResult organizeDocumentInternal(String filename, byte[] fileBytes, String contentType,
                                                         List<String> allowedCategories, String defaultCategory) {
        String fallbackCategory = defaultCategory == null || defaultCategory.isBlank()
                ? DictConstants.UNCATEGORIZED_LABEL : defaultCategory;
        if (!properties.isEnabled()) {
            String raw = new String(fileBytes, StandardCharsets.UTF_8).trim();
            String baseTitle = filename.contains(".") ? filename.substring(0, filename.lastIndexOf('.')) : filename;
            String summary = raw.replaceAll("\\s+", " ");
            if (summary.length() > 140) {
                summary = summary.substring(0, 140);
            }
            return new OrganizeDraftResult(
                    baseTitle,
                    summary.isBlank() ? "基于上传资料自动整理的学习笔记" : summary,
                    fallbackCategory,
                    List.of("AI整理", "学习笔记"),
                    raw.isBlank() ? ("# " + baseTitle + "\n\n待补充正文...") : raw
            );
        }

        try {
            String payload = objectMapper.writeValueAsString(Map.of(
                    "filename", filename,
                    "contentBase64", Base64.getEncoder().encodeToString(fileBytes),
                    "allowedCategories", allowedCategories,
                    "defaultCategory", fallbackCategory
            ));
            HttpResponse<String> response = httpClient.send(internalRequest(
                            "/internal/ai/organize-document", payload, properties.getTimeoutSeconds()),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() / 100 != 2) {
                throw new BizException(ErrorCode.INTERNAL_ERROR, "AI 文档整理服务暂时不可用");
            }
            JsonNode root = objectMapper.readTree(response.body());
            List<String> tags = objectMapper.convertValue(root.path("suggestedTags"), new TypeReference<>() { });
            return new OrganizeDraftResult(
                    root.path("suggestedTitle").asText(),
                    root.path("suggestedSummary").asText(),
                    root.path("suggestedCategory").asText(fallbackCategory),
                    tags == null ? List.of() : tags,
                    root.path("contentMd").asText(),
                    parseUsage(root.path("usage"))
            );
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new BizException(ErrorCode.INTERNAL_ERROR, "AI 文档整理服务暂时不可用");
        } catch (BizException ex) {
            throw ex;
        } catch (Exception ex) {
            log.warn("Python AI 文档整理调用失败", ex);
            throw new BizException(ErrorCode.INTERNAL_ERROR, "AI 文档整理服务暂时不可用");
        }
    }

    @Override
    public HotNewsCollectionResult collectHotNews(List<Map<String, Object>> sources,
                                                  List<String> blockedKeywords, int llmLimit) {
        return measure("hot_news_collect", false, () -> {
            if (!properties.isEnabled()) {
                throw new BizException(ErrorCode.INTERNAL_ERROR, "AI 抓取服务未启用");
            }
            try {
                String payload = objectMapper.writeValueAsString(Map.of(
                        "sources", sources,
                        "blockedKeywords", blockedKeywords == null ? List.of() : blockedKeywords,
                        "llmLimit", Math.max(0, llmLimit)
                ));
                HttpResponse<String> response = httpClient.send(internalRequest(
                                "/internal/ai/hot-news/collect", payload,
                                Math.max(5, properties.getTimeoutSeconds())),
                        HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                if (response.statusCode() / 100 != 2) {
                    throw new BizException(ErrorCode.INTERNAL_ERROR, "AI 热榜抓取服务暂时不可用");
                }
                JsonNode root = objectMapper.readTree(response.body());
                List<HotNewsCandidate> items = objectMapper.convertValue(root.path("items"),
                        new TypeReference<List<HotNewsCandidate>>() { });
                Map<String, String> errors = objectMapper.convertValue(root.path("errors"),
                        new TypeReference<Map<String, String>>() { });
                return new HotNewsCollectionResult(items, errors, parseUsage(root.path("usage")));
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new BizException(ErrorCode.INTERNAL_ERROR, "AI 热榜抓取请求被中断");
            } catch (BizException ex) {
                throw ex;
            } catch (Exception ex) {
                log.warn("Python AI 热榜抓取调用失败", ex);
                throw new BizException(ErrorCode.INTERNAL_ERROR, "AI 热榜抓取服务暂时不可用");
            }
        });
    }

    @Override
    public SummaryResult summarize(String targetType, String targetId, String title, String content,
                                   List<Map<String, Object>> items, int maxChars) {
        return measure("summarize", false, () -> {
            if (!properties.isEnabled()) {
                throw new BizException(ErrorCode.INTERNAL_ERROR, "AI 摘要服务未启用");
            }
            try {
                String payload = objectMapper.writeValueAsString(Map.of(
                        "targetType", targetType,
                        "targetId", targetId,
                        "title", title == null ? "" : title,
                        "content", content == null ? "" : content,
                        "items", items == null ? List.of() : items,
                        "maxChars", Math.max(1, maxChars)
                ));
                HttpResponse<String> response = httpClient.send(internalRequest(
                                "/internal/ai/summarize", payload, properties.getTimeoutSeconds()),
                        HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                if (response.statusCode() / 100 != 2) {
                    throw new BizException(ErrorCode.INTERNAL_ERROR, "AI 摘要服务暂时不可用");
                }
                JsonNode root = objectMapper.readTree(response.body());
                return new SummaryResult(root.path("summaryMd").asText(), parseUsage(root.path("usage")));
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new BizException(ErrorCode.INTERNAL_ERROR, "AI 摘要请求被中断");
            } catch (BizException ex) {
                throw ex;
            } catch (Exception ex) {
                log.warn("Python AI 摘要调用失败", ex);
                throw new BizException(ErrorCode.INTERNAL_ERROR, "AI 摘要服务暂时不可用");
            }
        });
    }

    @Override
    public boolean ragEnabled() {
        return properties.isEnabled();
    }

    @Override
    public void syncRag(RagTask task) {
        measure("rag_sync", false, () -> {
            syncRagInternal(task);
            return null;
        });
    }

    private void syncRagInternal(RagTask task) {
        Map<String, Object> body = new HashMap<>();
        body.put("documentId", task.documentId());
        body.put("revision", task.revision());
        body.put("published", task.published());
        if (task.published()) {
            body.put("title", task.title());
            body.put("category", task.category());
            body.put("content", task.content());
        }
        JsonNode response = postRag("/internal/ai/rag/sync", body, 60);
        if (response.path("revision").asLong() != task.revision()
                || !task.documentId().equals(response.path("documentId").asText())) {
            throw new IllegalStateException("AI 服务返回了无效的同步确认");
        }
    }

    @Override
    public List<RagHit> searchRag(String query, String documentId, String category, int limit) {
        return measure("rag_search", false, () -> {
            Map<String, Object> body = new HashMap<>();
            body.put("query", query);
            body.put("docId", documentId);
            body.put("category", category);
            body.put("limit", limit);
            return objectMapper.convertValue(postRag("/internal/ai/rag/search", body, 4),
                    new TypeReference<List<RagHit>>() { });
        });
    }

    private <T> T measure(String operation, boolean fallback, AiOperation<T> action) {
        String previousRequestId = MDC.get(RequestIdConstants.MDC_KEY);
        if (!RequestIdConstants.isValid(previousRequestId)) {
            MDC.put(RequestIdConstants.MDC_KEY, UUID.randomUUID().toString());
        }
        Timer.Sample sample = Timer.start(meterRegistry);
        if (fallback) {
            incrementCounter("studyhub.ai.fallbacks.total", "AI 本地回退数量", operation);
        } else {
            incrementCounter("studyhub.ai.requests.total", "Python AI 请求数量", operation);
        }
        String outcome = fallback ? "fallback" : "success";
        try {
            return action.run();
        } catch (RuntimeException ex) {
            if (!fallback) {
                incrementCounter("studyhub.ai.failures.total", "Python AI 请求失败数量", operation);
            }
            outcome = "failure";
            throw ex;
        } finally {
            sample.stop(Timer.builder("studyhub.ai.request.duration")
                    .description("Python AI 请求耗时")
                    .tags("operation", operation, "outcome", outcome)
                    .register(meterRegistry));
            if (previousRequestId == null) {
                MDC.remove(RequestIdConstants.MDC_KEY);
            } else {
                MDC.put(RequestIdConstants.MDC_KEY, previousRequestId);
            }
        }
    }

    private void incrementCounter(String name, String description, String operation) {
        Counter.builder(name)
                .description(description)
                .tag("operation", operation)
                .register(meterRegistry)
                .increment();
    }

    private JsonNode postRag(String path, Map<String, Object> body, int timeoutSeconds) {
        try {
            String payload = objectMapper.writeValueAsString(body);
            HttpResponse<String> response = httpClient.send(internalRequest(path, payload, timeoutSeconds),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() / 100 != 2) {
                throw new IllegalStateException("AI 服务 HTTP " + response.statusCode());
            }
            return objectMapper.readTree(response.body());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("AI 请求被中断", ex);
        } catch (Exception ex) {
            throw new IllegalStateException("RAG 请求失败", ex);
        }
    }

    private HttpRequest internalRequest(String path, String jsonBody, int timeoutSeconds) {
        if (properties.getInternalToken() == null || properties.getInternalToken().isBlank()) {
            throw new IllegalStateException("AI_INTERNAL_TOKEN 未配置");
        }
        return HttpRequest.newBuilder()
                .uri(URI.create(properties.getBaseUrl().replaceAll("/+$", "") + path))
                .timeout(Duration.ofSeconds(timeoutSeconds))
                .header("Content-Type", "application/json")
                .header(INTERNAL_TOKEN_HEADER, properties.getInternalToken())
                .header(RequestIdConstants.HEADER, currentRequestId())
                .POST(HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8))
                .build();
    }

    private void consumeSse(String path, String jsonBody, SseConsumer consumer) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(properties.getBaseUrl().replaceAll("/+$", "") + path))
                .header("Content-Type", "application/json")
                .header(INTERNAL_TOKEN_HEADER, requireInternalToken())
                .header(RequestIdConstants.HEADER, currentRequestId())
                .POST(HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8))
                .build();

        HttpResponse<java.io.InputStream> response = httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
        if (response.statusCode() / 100 != 2) {
            throw new IllegalStateException("AI 服务 HTTP " + response.statusCode());
        }

        try (BufferedReader reader = new BufferedReader(new InputStreamReader(response.body(), StandardCharsets.UTF_8))) {
            SseParser parser = new SseParser();
            String line;
            while ((line = reader.readLine()) != null) {
                SseParser.SseEvent event = parser.consumeLine(line);
                if (event != null) {
                    consumer.accept(event.event(), event.data());
                }
            }
            SseParser.SseEvent last = parser.dispatch();
            if (last != null) {
                consumer.accept(last.event(), last.data());
            }
        }
    }

    private AiUsage parseUsage(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull() || node.isEmpty()) {
            return null;
        }
        return new AiUsage(
                textOrNull(node, "model"),
                integerOrNull(node, "promptTokens"),
                integerOrNull(node, "completionTokens"),
                integerOrNull(node, "totalTokens"),
                textOrNull(node, "source"),
                integerOrNull(node, "latencyMs")
        );
    }

    private String textOrNull(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asText();
    }

    private Integer integerOrNull(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() || !value.canConvertToInt() ? null : value.asInt();
    }

    private String requireInternalToken() {
        if (properties.getInternalToken() == null || properties.getInternalToken().isBlank()) {
            throw new IllegalStateException("AI_INTERNAL_TOKEN 未配置");
        }
        return properties.getInternalToken();
    }

    private String currentRequestId() {
        return RequestIdConstants.normalizeOrGenerate(MDC.get(RequestIdConstants.MDC_KEY));
    }

    @FunctionalInterface
    private interface AiOperation<T> {
        T run();
    }

    @FunctionalInterface
    private interface SseConsumer {
        void accept(String event, String data) throws Exception;
    }
}
