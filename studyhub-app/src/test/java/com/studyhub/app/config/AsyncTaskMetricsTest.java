package com.studyhub.app.config;

import com.studyhub.domain.port.AsyncTaskRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AsyncTaskMetricsTest {

    @Test
    void exposesStatusAndBacklogGauges() {
        AsyncTaskRepository repository = mock(AsyncTaskRepository.class);
        when(repository.countByStatus()).thenReturn(Map.of(
                "PENDING", 2,
                "RUNNING", 1,
                "SUCCEEDED", 4
        ));
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        AsyncTaskMetrics metrics = new AsyncTaskMetrics(repository, registry);

        metrics.refresh();

        assertEquals(2, registry.get("studyhub.async.tasks").tag("status", "PENDING").gauge().value());
        assertEquals(1, registry.get("studyhub.async.tasks").tag("status", "RUNNING").gauge().value());
        assertEquals(4, registry.get("studyhub.async.tasks").tag("status", "SUCCEEDED").gauge().value());
        assertEquals(0, registry.get("studyhub.async.tasks").tag("status", "DEAD").gauge().value());
        assertEquals(3, registry.get("studyhub.async.backlog").gauge().value());
        registry.close();
    }
}
