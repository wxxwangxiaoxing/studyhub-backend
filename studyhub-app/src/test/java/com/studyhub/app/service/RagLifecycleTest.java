package com.studyhub.app.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyhub.domain.port.AiGatewayClient;
import com.studyhub.domain.port.AiGatewayClient.RagHit;
import com.studyhub.domain.port.DocumentRepository;
import com.studyhub.domain.port.RagIndexRepository;
import com.studyhub.domain.port.RagIndexRepository.RagTask;
import com.studyhub.domain.port.RagIndexRepository.SyncedRevision;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RagLifecycleTest {

    @Test
    void temporarySyncFailureLeavesTheRevisionPendingForRetry() {
        RagIndexRepository repository = mock(RagIndexRepository.class);
        AiGatewayClient gateway = mock(AiGatewayClient.class);
        RagTask task = new RagTask("doc-public", 3, 0, true, "标题", "后端架构", "正文", "claim-1");
        when(repository.claimDue(10)).thenReturn(List.of(task));
        doThrow(new IllegalStateException("temporary outage")).when(gateway).syncRag(task);
        SimpleMeterRegistry registry = new SimpleMeterRegistry();

        new RagIndexCoordinator(repository, gateway, mock(AsyncTaskService.class),
                mock(DocumentRepository.class), new ObjectMapper(), registry).processPending();

        ArgumentCaptor<Integer> delay = ArgumentCaptor.forClass(Integer.class);
        verify(repository).postpone(eq("doc-public"), eq(3L), eq("claim-1"), delay.capture(), anyString());
        assertTrue(delay.getValue() >= 4 && delay.getValue() <= 6);
        verify(repository, never()).markSynced("doc-public", 3, "claim-1");
        assertEquals(1, registry.get("studyhub.rag.sync.total")
                .tag("outcome", "failure").tag("operation", "sync").counter().count());
        assertEquals(1, registry.get("studyhub.rag.sync.duration")
                .tag("outcome", "failure").tag("operation", "sync").timer().count());
        registry.close();
    }

    @Test
    void exhaustedSyncAttemptsAreCountedAsDeadLetters() {
        RagIndexRepository repository = mock(RagIndexRepository.class);
        AiGatewayClient gateway = mock(AiGatewayClient.class);
        RagTask task = new RagTask("doc-public", 3, 9, true, "标题", "后端架构", "正文", "claim-1");
        when(repository.claimDue(10)).thenReturn(List.of(task));
        doThrow(new IllegalStateException("temporary outage")).when(gateway).syncRag(task);
        SimpleMeterRegistry registry = new SimpleMeterRegistry();

        new RagIndexCoordinator(repository, gateway, mock(AsyncTaskService.class),
                mock(DocumentRepository.class), new ObjectMapper(), registry).processPending();

        assertEquals(1, registry.get("studyhub.rag.sync.dead_letter.total")
                .tag("operation", "sync").counter().count());
        registry.close();
    }

    @Test
    void chatUsesOnlyAcknowledgedCurrentPublicRevisions() {
        RagIndexRepository repository = mock(RagIndexRepository.class);
        AiGatewayClient gateway = mock(AiGatewayClient.class);
        RagRetrievalService service = new RagRetrievalService(gateway, mock(DocumentRepository.class), repository);
        RagHit current = hit("doc-public", 4);
        when(gateway.ragEnabled()).thenReturn(true);
        when(gateway.searchRag("测试", null, null, 12))
                .thenReturn(List.of(hit("doc-public", 3), hit("doc-removed", 5), current));
        when(repository.publicRevisions(List.of("doc-public", "doc-removed")))
                .thenReturn(List.of(new SyncedRevision("doc-public", 4)));

        assertEquals(List.of(current), service.forChat("测试", "ALL"));
    }

    private static RagHit hit(String docId, long revision) {
        return new RagHit(docId, revision, "标题", "后端架构", "章节", "正文摘要", 0.5);
    }
}
