package com.studyhub.app.service;

import com.studyhub.app.dto.admin.AdminCircleQuery;
import com.studyhub.app.dto.admin.AdminCircleVO;
import com.studyhub.app.dto.admin.AdminDocumentQuery;
import com.studyhub.app.dto.admin.AdminDocumentVO;
import com.studyhub.app.dto.admin.AdminUserQuery;
import com.studyhub.app.dto.admin.AdminUserVO;
import com.studyhub.app.dto.admin.DashboardVO;
import com.studyhub.app.dto.admin.UpdateAdminCircleRequest;
import com.studyhub.app.dto.admin.UpdateDocumentStatusRequest;
import com.studyhub.app.dto.admin.UpdateUserStatusRequest;
import com.studyhub.app.dto.circle.CreateCircleRequest;
import com.studyhub.app.dto.circle.ReviewJoinRequest;
import com.studyhub.common.api.PageResult;
import com.studyhub.common.auth.AuthenticatedUser;

public interface AdminService {

    DashboardVO dashboard();

    PageResult<AdminUserVO> listUsers(AdminUserQuery query);

    AdminUserVO updateUserStatus(AuthenticatedUser admin, Long userId, UpdateUserStatusRequest request, String clientIp);

    PageResult<AdminDocumentVO> listDocuments(AdminDocumentQuery query);

    AdminDocumentVO updateDocumentStatus(AuthenticatedUser admin, String docId,
                                         UpdateDocumentStatusRequest request, String clientIp);

    PageResult<AdminCircleVO> listCircles(AdminCircleQuery query);

    AdminCircleVO createCircle(AuthenticatedUser admin, CreateCircleRequest request, String clientIp);

    AdminCircleVO updateCircle(AuthenticatedUser admin, String circleId,
                               UpdateAdminCircleRequest request, String clientIp);

    com.studyhub.app.dto.circle.CircleJoinRequestVO reviewJoinRequest(
            AuthenticatedUser admin, String circleId, String requestId, ReviewJoinRequest request, String clientIp);
}
