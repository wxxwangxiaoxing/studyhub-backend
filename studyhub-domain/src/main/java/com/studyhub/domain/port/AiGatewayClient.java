package com.studyhub.domain.port;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Python FastAPI AI 服务网关端口（由 studyhub-infra 实现）。
 */
public interface AiGatewayClient {

    default ChatCompletionResult streamChat(String message,
                                            String scope,
                                            List<ChatTurn> history,
                                            List<RagHit> citations,
                                            Consumer<String> onDelta) {
        return streamChat(message, scope, history, citations, onDelta, () -> { }, error -> { });
    }

    ChatCompletionResult streamChat(String message,
                                    String scope,
                                    List<ChatTurn> history,
                                    List<RagHit> citations,
                                    Consumer<String> onDelta,
                                    Runnable onReset,
                                    Consumer<String> onError);

    void streamSpeedRead(String newsId,
                         String title,
                         String url,
                         Consumer<String> onDelta);

    OrganizeDraftResult organizeDocument(String filename, byte[] fileBytes, String contentType,
                                         List<String> allowedCategories, String defaultCategory);

    HotNewsCollectionResult collectHotNews(List<Map<String, Object>> sources,
                                           List<String> blockedKeywords, int llmLimit);

    SummaryResult summarize(String targetType, String targetId, String title, String content,
                            List<Map<String, Object>> items, int maxChars);

    boolean ragEnabled();

    void syncRag(RagIndexRepository.RagTask task);

    List<RagHit> searchRag(String query, String documentId, String category, int limit);

    record ChatTurn(String role, String content) {
    }

    record ChatCompletionResult(String fullContent, String citationsJson, AiUsage usage) {
        public ChatCompletionResult(String fullContent, String citationsJson) {
            this(fullContent, citationsJson, null);
        }
    }

    /** Python 返回的真实模型用量；任一字段缺失时保留 null。 */
    record AiUsage(String model, Integer promptTokens, Integer completionTokens,
                   Integer totalTokens, String source, Integer latencyMs) {
    }

    record SummaryResult(String summaryMd, AiUsage usage) {
    }

    record RagHit(String docId, long revision, String title, String category, String section,
                  String snippet, double score) {
    }

    record OrganizeDraftResult(
            String suggestedTitle,
            String suggestedSummary,
            String suggestedCategory,
            List<String> suggestedTags,
            String contentMd,
            AiUsage usage
    ) {
        public OrganizeDraftResult(String suggestedTitle, String suggestedSummary,
                                   String suggestedCategory, List<String> suggestedTags,
                                   String contentMd) {
            this(suggestedTitle, suggestedSummary, suggestedCategory, suggestedTags, contentMd, null);
        }
    }

    /** Python 抓取结果的规范化候选；publishedAt 使用 UTC Instant。 */
    record HotNewsCandidate(String sourceKey, String sourceLabel, String title, String summary,
                            String tag, String heat, String url, String publishedAt) {
    }

    record HotNewsCollectionResult(List<HotNewsCandidate> items, Map<String, String> errors, AiUsage usage) {
        public HotNewsCollectionResult(List<HotNewsCandidate> items, Map<String, String> errors) {
            this(items, errors, null);
        }

        public HotNewsCollectionResult {
            items = items == null ? List.of() : items;
            errors = errors == null ? Map.of() : errors;
        }
    }
}
