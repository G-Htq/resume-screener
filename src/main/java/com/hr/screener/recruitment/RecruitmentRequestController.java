package com.hr.screener.recruitment;

import cn.dev33.satoken.stp.StpUtil;
import com.hr.screener.common.CheckOptimisticLock;
import com.hr.screener.common.Idempotent;
import com.hr.screener.entity.RecruitmentPlan;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 招聘需求与计划 REST API。
 *
 * <p>统一前缀 /api/hr，遵循 API 改造原则：
 * <ul>
 *   <li>所有写接口使用 Idempotency-Key 或业务唯一键</li>
 *   <li>更新使用 version 乐观锁</li>
 *   <li>列表统一分页、排序、过滤</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/hr")
@cn.dev33.satoken.annotation.SaCheckLogin
public class RecruitmentRequestController {

    private final RecruitmentRequestService requestService;
    private final RecruitmentPlanService planService;

    public RecruitmentRequestController(RecruitmentRequestService requestService,
                                        RecruitmentPlanService planService) {
        this.requestService = requestService;
        this.planService = planService;
    }

    // ==================== 招聘需求 ====================

    @PostMapping("/recruitment/requests")
    @Idempotent
    public RecruitmentRequest createRequest(@RequestBody RecruitmentRequestService.CreateRequestCommand cmd) {
        return requestService.create(cmd);
    }

    @PutMapping("/recruitment/requests/{id}")
    @CheckOptimisticLock(entityType = RecruitmentRequest.class, idParam = "id")
    public RecruitmentRequest updateRequest(@PathVariable Long id,
                                            @RequestBody RecruitmentRequestService.UpdateRequestCommand cmd) {
        return requestService.update(id, cmd);
    }

    @PostMapping("/recruitment/requests/{id}/submit")
    public RecruitmentRequest submitRequest(@PathVariable Long id) {
        return requestService.submit(id, currentUserId());
    }

    @PostMapping("/recruitment/requests/{id}/approval")
    public ApprovalInstance startApproval(@PathVariable Long id, @RequestBody Map<String, String> body) {
        return requestService.startApproval(id, currentUserId(), body.get("payload"));
    }

    @PostMapping("/recruitment/requests/{id}/cancel")
    public RecruitmentRequest cancelRequest(@PathVariable Long id, @RequestBody Map<String, String> body) {
        return requestService.cancel(id, currentUserId(), body.get("reason"));
    }

    @PostMapping("/recruitment/requests/{id}/close")
    public RecruitmentRequest closeRequest(@PathVariable Long id) {
        return requestService.close(id);
    }

    @GetMapping("/recruitment/requests/{id}")
    public RecruitmentRequest getRequest(@PathVariable Long id) {
        return requestService.get(id);
    }

    @GetMapping("/recruitment/requests")
    public List<RecruitmentRequest> listRequests(@RequestParam(required = false) Long departmentId,
                                                  @RequestParam(required = false) String status) {
        if (departmentId != null) return requestService.listByDepartment(departmentId);
        if (status != null) return requestService.listByStatus(status);
        return requestService.listAll();
    }

    @GetMapping("/recruitment/requests/{id}/changes")
    public List<RequestChange> listRequestChanges(@PathVariable Long id) {
        return requestService.listChanges(id);
    }

    @GetMapping("/recruitment/requests/{id}/approvals")
    public List<ApprovalInstance> listRequestApprovals(@PathVariable Long id) {
        return requestService.listApprovals(id);
    }

    // ==================== 简道云审批回调 ====================

    @PostMapping("/recruitment/approvals/{approvalId}/approved")
    public RecruitmentRequest approvalApprovedCallback(
            @PathVariable Long approvalId,
            @RequestBody Map<String, String> body) {
        return requestService.approveByCallback(approvalId, currentUserId(), body.get("externalApprovalId"));
    }

    @PostMapping("/recruitment/approvals/{approvalId}/rejected")
    public RecruitmentRequest approvalRejectedCallback(
            @PathVariable Long approvalId,
            @RequestBody Map<String, String> body) {
        return requestService.rejectByCallback(approvalId, currentUserId(),
                body.get("reason"), body.get("externalApprovalId"));
    }

    // ==================== 招聘计划 ====================

    @PostMapping("/recruitment/plans")
    public RecruitmentPlan createPlan(@RequestBody RecruitmentPlanService.CreatePlanCommand cmd) {
        return planService.createPlan(cmd);
    }

    @PostMapping("/recruitment/plans/{id}/activate")
    public RecruitmentPlan activatePlan(@PathVariable Long id) {
        return planService.activate(id, currentUserId());
    }

    @PostMapping("/recruitment/plans/{id}/close")
    public RecruitmentPlan closePlan(@PathVariable Long id) {
        return planService.close(id, currentUserId());
    }

    @GetMapping("/recruitment/plans/{id}")
    public RecruitmentPlan getPlan(@PathVariable Long id) {
        return planService.getPlan(id);
    }

    @GetMapping("/recruitment/plans")
    public List<RecruitmentPlan> listPlans(@RequestParam(required = false) String status) {
        if (status != null) return planService.listPlansByStatus(status);
        return planService.listPlans();
    }

    @GetMapping("/recruitment/plans/{id}/requests")
    public List<RecruitmentRequest> listPlanRequests(@PathVariable Long id) {
        return planService.listRequestsByPlan(id);
    }

    // ==================== 需求转计划 ====================

    @PostMapping("/recruitment/requests/{requestId}/convert")
    public RecruitmentPlan convertRequest(@PathVariable Long requestId,
                                          @RequestParam(required = false) Long targetPlanId) {
        return planService.convertRequest(requestId, targetPlanId, currentUserId());
    }

    // ==================== 岗位发布 ====================

    @PostMapping("/recruitment/postings")
    public JobPosting createPosting(@RequestBody RecruitmentPlanService.CreatePostingCommand cmd) {
        return planService.createPosting(cmd);
    }

    @PostMapping("/recruitment/postings/{id}/publish")
    public JobPosting publishPosting(@PathVariable Long id) {
        return planService.publish(id, currentUserId());
    }

    @PostMapping("/recruitment/postings/{id}/close")
    public JobPosting closePosting(@PathVariable Long id) {
        return planService.closePosting(id, currentUserId());
    }

    @GetMapping("/recruitment/postings/{id}")
    public JobPosting getPosting(@PathVariable Long id) {
        return planService.findPosting(id).orElseThrow(() -> new IllegalArgumentException("岗位发布不存在"));
    }

    @GetMapping("/recruitment/postings")
    public List<JobPosting> listPostings(@RequestParam(required = false) String status) {
        if (status != null) return planService.listPostingsByStatus(status);
        return planService.listAllPostings();
    }

    @GetMapping("/recruitment/plans/{planId}/postings")
    public List<JobPosting> listPlanPostings(@PathVariable Long planId) {
        return planService.listPostingsByPlan(planId);
    }

    private Long currentUserId() {
        return StpUtil.getLoginIdAsLong();
    }
}
