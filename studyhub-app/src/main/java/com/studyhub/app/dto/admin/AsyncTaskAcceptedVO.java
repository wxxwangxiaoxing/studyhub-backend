package com.studyhub.app.dto.admin;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class AsyncTaskAcceptedVO {

    private String jobId;
    private String statusUrl;

    public static AsyncTaskAcceptedVO of(String jobId) {
        return new AsyncTaskAcceptedVO(jobId, "/api/v1/admin/ai/tasks/" + jobId);
    }

    public static AsyncTaskAcceptedVO of(String jobId, String statusUrl) {
        return new AsyncTaskAcceptedVO(jobId, statusUrl);
    }
}
