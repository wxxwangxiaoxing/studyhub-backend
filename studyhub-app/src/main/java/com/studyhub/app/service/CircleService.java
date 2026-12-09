package com.studyhub.app.service;

import com.studyhub.app.dto.circle.CircleJoinRequestVO;
import com.studyhub.app.dto.circle.CircleQueryRequest;
import com.studyhub.app.dto.circle.CircleVO;
import com.studyhub.app.dto.circle.CreateCircleRequest;
import com.studyhub.app.dto.circle.JoinRequestBody;
import com.studyhub.app.dto.circle.ReviewJoinRequest;
import com.studyhub.app.dto.circle.UpdateCirclePolicyRequest;
import com.studyhub.common.api.PageResult;
import com.studyhub.common.auth.AuthenticatedUser;

import java.util.List;

/**
 * 学习圈子与入圈审批服务接口。
 */
public interface CircleService {

    /**
     * 分页查询启用圈子，并补充当前用户的入圈和申请状态。
     *
     * @param query 分类、推荐、仅查看已加入圈子等筛选条件及分页参数
     * @param currentUser 当前用户，游客传 {@code null}
     * @return 圈子分页结果
     */
    PageResult<CircleVO> listCircles(CircleQueryRequest query, AuthenticatedUser currentUser);

    /**
     * 按 ID 查询圈子详情，归档圈子也可以查看。
     *
     * @param circleId 圈子 ID
     * @param currentUser 当前用户，游客传 {@code null}
     * @return 圈子详情
     */
    CircleVO getCircleDetail(String circleId, AuthenticatedUser currentUser);

    /**
     * 创建启用圈子，并在同一事务中将创建者登记为圈主。
     *
     * @param principal 创建者身份
     * @param request 圈子信息与准入策略
     * @return 已创建圈子的详情
     */
    CircleVO createCircle(AuthenticatedUser principal, CreateCircleRequest request);

    /**
     * 直接加入启用的公开圈子。重复加入公开圈子时保持原有成员关系。
     *
     * @param userId 当前用户 ID
     * @param circleId 圈子 ID
     */
    void joinCircle(Long userId, String circleId);

    /**
     * 移除当前用户的成员关系。圈主不能退出。
     *
     * @param userId 当前用户 ID
     * @param circleId 圈子 ID
     */
    void leaveCircle(Long userId, String circleId);

    /**
     * 向启用的审批制圈子提交待审批申请，并通知圈主。
     *
     * @param userId 申请人 ID
     * @param circleId 圈子 ID
     * @param body 申请说明，可以省略
     * @return 新建的待审批申请
     */
    CircleJoinRequestVO submitJoinRequest(Long userId, String circleId, JoinRequestBody body);

    /**
     * 撤回当前用户在指定圈子的待审批申请。
     *
     * @param userId 申请人 ID
     * @param circleId 圈子 ID
     */
    void cancelJoinRequest(Long userId, String circleId);

    /**
     * 查询指定圈子的入圈申请。仅该圈圈主或平台管理员可调用。
     *
     * @param principal 操作者身份
     * @param circleId 圈子 ID
     * @param status 申请状态名称，空值或未识别的名称表示查询所有状态
     * @return 匹配条件的申请列表
     */
    List<CircleJoinRequestVO> listJoinRequests(AuthenticatedUser principal, String circleId, String status);

    /**
     * 处理指定圈子的待审批申请。通过时登记成员，并将结果通知申请人。
     *
     * @param principal 该圈圈主或平台管理员
     * @param circleId 圈子 ID
     * @param reqId 申请 ID
     * @param request 审批结果与可选备注
     * @return 审批后的申请
     */
    CircleJoinRequestVO reviewJoinRequest(AuthenticatedUser principal, String circleId, String reqId, ReviewJoinRequest request);

    /**
     * 修改圈子的准入策略，已有申请继续沿用各自的审批状态。
     *
     * @param principal 该圈圈主或平台管理员
     * @param circleId 圈子 ID
     * @param request 新准入策略
     * @return 更新后的圈子详情
     */
    CircleVO updatePolicy(AuthenticatedUser principal, String circleId, UpdateCirclePolicyRequest request);
}
