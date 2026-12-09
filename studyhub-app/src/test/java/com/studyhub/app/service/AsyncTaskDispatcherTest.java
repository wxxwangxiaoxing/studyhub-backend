package com.studyhub.app.service;

import com.studyhub.domain.model.AsyncTask;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AsyncTaskDispatcherTest {

    @Mock private AsyncTaskService asyncTaskService;
    @Mock private RagIndexCoordinator ragIndexCoordinator;
    @Mock private HotNewsAgentService hotNewsAgentService;
    @Mock private AiSummaryService aiSummaryService;

    @Test
    void dispatchesAiSummaryTask() {
        AsyncTask task = AsyncTask.builder().id("job-summary").type("AI_SUMMARY").status("RUNNING").build();
        when(asyncTaskService.claimDue(10)).thenReturn(List.of(task));
        AsyncTaskDispatcher dispatcher = new AsyncTaskDispatcher(asyncTaskService, ragIndexCoordinator,
                hotNewsAgentService, aiSummaryService);

        dispatcher.dispatchDue();

        verify(aiSummaryService).executeTask(task);
    }
}
