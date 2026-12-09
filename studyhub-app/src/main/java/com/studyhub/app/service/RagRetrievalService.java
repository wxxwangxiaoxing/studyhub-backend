package com.studyhub.app.service;

import com.studyhub.domain.enums.DocStatus;
import com.studyhub.domain.model.StudyDocument;
import com.studyhub.domain.port.AiGatewayClient;
import com.studyhub.domain.port.AiGatewayClient.RagHit;
import com.studyhub.domain.port.DocumentRepository;
import com.studyhub.domain.port.RagIndexRepository;
import com.studyhub.domain.port.RagIndexRepository.SyncedRevision;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class RagRetrievalService {

    private final AiGatewayClient gateway;
    private final DocumentRepository documents;
    private final RagIndexRepository index;

    public List<RagHit> forChat(String question, String scope) {
        String requested = scope == null ? "ALL" : scope.trim();
        if (requested.regionMatches(true, 0, "DOC:", 0, 4)) {
            return documents.findById(requested.substring(4).trim())
                    .filter(doc -> Integer.valueOf(DocStatus.PUBLISHED.getCode()).equals(doc.getStatus()))
                    .map(StudyDocument::getId)
                    .map(id -> find(question, id, null, 3))
                    .orElseGet(List::of);
        }
        return switch (requested.toUpperCase(Locale.ROOT)) {
            case "ALL", "DOCS" -> find(question, null, null, 3);
            default -> List.of();
        };
    }

    public List<SyncedRevision> forLibrary(String keyword, String category) {
        return find(keyword, null, category == null || category.isBlank() || "ALL".equals(category) ? null : category, 100)
                .stream().map(hit -> new SyncedRevision(hit.docId(), hit.revision())).distinct().toList();
    }

    public Map<String, Long> publicRevisions(List<String> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return index.publicRevisions(ids.stream().distinct().toList()).stream()
                .collect(Collectors.toMap(SyncedRevision::documentId, SyncedRevision::revision));
    }

    private List<RagHit> find(String query, String docId, String category, int limit) {
        if (!gateway.ragEnabled() || query == null || query.codePoints().noneMatch(Character::isLetterOrDigit)) {
            return List.of();
        }
        List<RagHit> candidates;
        try {
            candidates = gateway.searchRag(query, docId, category, Math.min(limit * 4, 100));
        } catch (RuntimeException ex) {
            log.debug("向量检索暂不可用：{}", ex.getMessage());
            return List.of();
        }
        Map<String, Long> allowed = publicRevisions(candidates.stream().map(RagHit::docId).toList());
        return candidates.stream()
                .filter(hit -> docId == null || docId.equals(hit.docId()))
                .filter(hit -> Long.valueOf(hit.revision()).equals(allowed.get(hit.docId())))
                .limit(limit)
                .toList();
    }
}
