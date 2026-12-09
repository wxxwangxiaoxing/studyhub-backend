package com.studyhub.app.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.studyhub.domain.model.SysAuditLog;
import com.studyhub.domain.port.AuditLogRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class AuditLogRecorderTest {

    @Test
    void sensitiveAuditValuesAreRedactedAndDetailIsBounded() {
        AuditLogRepository repository = mock(AuditLogRepository.class);
        AuditLogRecorder recorder = new AuditLogRecorder(repository, new ObjectMapper());

        recorder.record(1L, "TEST", "target",
                Map.of("password", "password-value", "name", "keep"),
                Map.of("token", "token-value", "nested", Map.of("apiKey", "api-key-value")),
                "Authorization: Bearer bearer-value; " + "x".repeat(800),
                "127.0.0.1");

        ArgumentCaptor<SysAuditLog> captor = ArgumentCaptor.forClass(SysAuditLog.class);
        verify(repository).insert(captor.capture());
        String detail = captor.getValue().getDetail();
        assertTrue(detail.length() <= 500);
        assertFalse(detail.contains("password-value"));
        assertFalse(detail.contains("token-value"));
        assertFalse(detail.contains("api-key-value"));
        assertFalse(detail.contains("bearer-value"));
        assertTrue(detail.contains("***"));
        assertTrue(detail.contains("keep"));
    }
}
