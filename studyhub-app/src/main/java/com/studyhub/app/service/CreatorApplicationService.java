package com.studyhub.app.service;

import com.studyhub.app.dto.growth.ApplyCreatorRequest;
import com.studyhub.app.dto.growth.CreatorApplicationVO;
import com.studyhub.app.dto.growth.CreatorStatusVO;
import com.studyhub.app.dto.growth.ReviewCreatorApplicationRequest;
import com.studyhub.common.auth.AuthenticatedUser;

import java.util.List;

public interface CreatorApplicationService {

    CreatorStatusVO getMyCreatorStatus(AuthenticatedUser principal);

    CreatorApplicationVO applyForCreator(AuthenticatedUser principal, ApplyCreatorRequest request);

    CreatorStatusVO autoUpgradeIfEligible(AuthenticatedUser principal);

    List<CreatorApplicationVO> listApplications(String status);

    CreatorApplicationVO reviewApplication(AuthenticatedUser admin, Long applicationId,
                                           ReviewCreatorApplicationRequest request, String clientIp);
}
