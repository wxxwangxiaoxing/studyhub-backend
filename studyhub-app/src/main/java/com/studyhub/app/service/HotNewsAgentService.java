package com.studyhub.app.service;

import com.studyhub.app.dto.admin.AgentPolicyVO;
import com.studyhub.app.dto.admin.AsyncTaskAcceptedVO;
import com.studyhub.app.dto.admin.SaveAgentPolicyRequest;
import com.studyhub.common.auth.AuthenticatedUser;
import com.studyhub.domain.model.AsyncTask;

import java.util.List;

public interface HotNewsAgentService {
    AgentPolicyVO getPolicy();
    AgentPolicyVO updatePolicy(AuthenticatedUser admin, SaveAgentPolicyRequest request, String clientIp);
    AsyncTaskAcceptedVO startRun(AuthenticatedUser admin, String clientIp, String idempotencyKey);

    /** 系统调度任务：createdBy=0，按数据源与上次同步时间生成稳定幂等键。 */
    AsyncTaskAcceptedVO startAutomaticRun(List<String> sourceKeys, String idempotencyKey);

    void executeTask(AsyncTask task);
}
