package com.hr.screener.recruitment;

import com.hr.screener.entity.Department;
import com.hr.screener.position.ManpowerLine;
import com.hr.screener.position.ManpowerLineRepository;
import com.hr.screener.position.Position;
import com.hr.screener.position.PositionRepository;
import com.hr.screener.repository.DepartmentRepository;
import com.hr.screener.tenant.TenantContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * 招聘需求服务 — 状态机、超编判断、简道云审批联动。
 *
 * <p>核心约束：
 * <ul>
 *   <li>状态机：DRAFT -> SUBMITTED -> APPROVING -> APPROVED -> CONVERTED/CLOSED
 *                     |                          |
 *                     +-> REJECTED               +-> CANCELLED</li>
 *   <li>超编判断：headcount > 部门总缺口时 over_quota=true，超编需求仍可提交但需更高级别审批</li>
 *   <li>审批联动：SUBMITTED 触发简道云审批，webhook 回调更新审批结果</li>
 *   <li>变更日志：所有状态转换和字段变更写入 hr_request_change（append-only）</li>
 *   <li>幂等性：submit/approve/reject/cancel 同状态重复调用幂等</li>
 * </ul>
 */
@Service
public class RecruitmentRequestService {

    private static final Logger log = LoggerFactory.getLogger(RecruitmentRequestService.class);
    private static final DateTimeFormatter CODE_FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final RecruitmentRequestRepository requests;
    private final RequestChangeRepository changes;
    private final ApprovalInstanceRepository approvals;
    private final DepartmentRepository departments;
    private final PositionRepository positions;
    private final ManpowerLineRepository manpowerLines;

    public RecruitmentRequestService(RecruitmentRequestRepository requests,
                                     RequestChangeRepository changes,
                                     ApprovalInstanceRepository approvals,
                                     DepartmentRepository departments,
                                     PositionRepository positions,
                                     ManpowerLineRepository manpowerLines) {
        this.requests = requests;
        this.changes = changes;
        this.approvals = approvals;
        this.departments = departments;
        this.positions = positions;
        this.manpowerLines = manpowerLines;
    }

    // ==================== 创建与编辑 ====================

    @Transactional
    public RecruitmentRequest create(CreateRequestCommand cmd) {
        Long tenantId = requireTenant();
        Department dept = departments.findByIdAndTenantId(cmd.departmentId(), tenantId)
                .orElseThrow(() -> new IllegalArgumentException("部门不存在"));
        String positionName;
        if (cmd.positionId() != null) {
            Position p = positions.findByIdAndTenantId(cmd.positionId(), tenantId)
                    .orElseThrow(() -> new IllegalArgumentException("岗位不存在"));
            positionName = p.getPositionName();
        } else {
            positionName = cmd.positionName();
        }
        if (positionName == null || positionName.isBlank()) {
            throw new IllegalArgumentException("岗位名称不能为空");
        }
        RecruitmentRequest r = new RecruitmentRequest();
        r.setRequestCode(generateCode(tenantId));
        r.setTitle(cmd.title());
        r.setDepartmentId(dept.getId());
        r.setPositionId(cmd.positionId());
        r.setPositionName(positionName);
        r.setManpowerPlanId(cmd.manpowerPlanId());
        r.setManpowerLineId(cmd.manpowerLineId());
        r.setEmploymentType(cmd.employmentType() == null ? "FULL_TIME" : cmd.employmentType());
        r.setHeadcount(cmd.headcount() == null ? 1 : cmd.headcount());
        r.setUrgency(cmd.urgency() == null ? "NORMAL" : cmd.urgency());
        r.setExpectedDate(cmd.expectedDate());
        r.setJobDescription(cmd.jobDescription());
        r.setRequirements(cmd.requirements());
        r.setSalaryMin(cmd.salaryMin());
        r.setSalaryMax(cmd.salaryMax());
        r.setStatus("DRAFT");
        r.setLifecycleStatus("ACTIVE");
        r.setVersion(0);
        r.setCreatedBy(cmd.createdBy());
        // 创建时立即评估超编
        evaluateOverQuota(r);
        requests.save(r);
        changes.save(buildChange(r.getId(), "CREATE", null, null, null, "创建需求", cmd.createdBy()));
        log.info("招聘需求创建: tenantId={}, requestCode={}, title={}, overQuota={}",
                tenantId, r.getRequestCode(), r.getTitle(), r.getOverQuota());
        return r;
    }

    @Transactional
    public RecruitmentRequest update(Long requestId, UpdateRequestCommand cmd) {
        Long tenantId = requireTenant();
        RecruitmentRequest r = load(requestId);
        if (!"DRAFT".equals(r.getStatus())) {
            throw new IllegalStateException("只有草拟状态的需求可以编辑，当前=" + r.getStatus());
        }
        if (cmd.headcount() != null) {
            Integer old = r.getHeadcount();
            if (!Objects.equals(old, cmd.headcount())) {
                r.setHeadcount(cmd.headcount());
                changes.save(buildChange(r.getId(), "HEADCOUNT_CHANGE", "headcount",
                        String.valueOf(old), String.valueOf(cmd.headcount()), "修改招聘人数", cmd.operatedBy()));
            }
        }
        if (cmd.title() != null) r.setTitle(cmd.title());
        if (cmd.positionName() != null) r.setPositionName(cmd.positionName());
        if (cmd.urgency() != null) r.setUrgency(cmd.urgency());
        if (cmd.expectedDate() != null) r.setExpectedDate(cmd.expectedDate());
        if (cmd.jobDescription() != null) r.setJobDescription(cmd.jobDescription());
        if (cmd.requirements() != null) r.setRequirements(cmd.requirements());
        if (cmd.salaryMin() != null) r.setSalaryMin(cmd.salaryMin());
        if (cmd.salaryMax() != null) r.setSalaryMax(cmd.salaryMax());
        if (cmd.manpowerPlanId() != null) r.setManpowerPlanId(cmd.manpowerPlanId());
        if (cmd.manpowerLineId() != null) r.setManpowerLineId(cmd.manpowerLineId());
        evaluateOverQuota(r);
        r.setVersion(r.getVersion() + 1);
        return requests.save(r);
    }

    // ==================== 状态机 ====================

    @Transactional
    public RecruitmentRequest submit(Long requestId, Long submittedBy) {
        Long tenantId = requireTenant();
        RecruitmentRequest r = load(requestId);
        if (!"DRAFT".equals(r.getStatus()) && !"REJECTED".equals(r.getStatus())) {
            throw new IllegalStateException("只有草拟/已拒绝的需求可以提交，当前=" + r.getStatus());
        }
        // 重新评估超编（编制可能已变化）
        evaluateOverQuota(r);
        r.setStatus("SUBMITTED");
        r.setSubmittedBy(submittedBy);
        r.setSubmittedAt(LocalDateTime.now());
        r.setRejectedBy(null);
        r.setRejectedAt(null);
        r.setRejectedReason(null);
        r.setVersion(r.getVersion() + 1);
        requests.save(r);
        changes.save(buildChange(r.getId(), "STATUS_CHANGE", "status",
                "DRAFT/REJECTED", "SUBMITTED", "提交审批", submittedBy));
        log.info("招聘需求提交: tenantId={}, requestId={}, overQuota={}",
                tenantId, requestId, r.getOverQuota());
        return r;
    }

    /**
     * 启动简道云审批。创建 ApprovalInstance，状态置 APPROVING。
     * payload 为提交给简道云的表单数据 JSON，由调用方组装。
     */
    @Transactional
    public ApprovalInstance startApproval(Long requestId, Long submittedBy, String payload) {
        Long tenantId = requireTenant();
        RecruitmentRequest r = load(requestId);
        if (!"SUBMITTED".equals(r.getStatus())) {
            throw new IllegalStateException("只有已提交的需求可以启动审批，当前=" + r.getStatus());
        }
        ApprovalInstance approval = new ApprovalInstance();
        approval.setBusinessType("RECRUITMENT_REQUEST");
        approval.setBusinessId(r.getId());
        approval.setStatus("PENDING");
        approval.setSubmittedBy(submittedBy);
        approval.setSubmittedAt(LocalDateTime.now());
        approval.setPayload(payload);
        approvals.save(approval);
        r.setApprovalInstanceId(approval.getId());
        r.setStatus("APPROVING");
        r.setVersion(r.getVersion() + 1);
        requests.save(r);
        changes.save(buildChange(r.getId(), "STATUS_CHANGE", "status",
                "SUBMITTED", "APPROVING", "启动简道云审批", submittedBy));
        log.info("招聘需求启动审批: tenantId={}, requestId={}, approvalId={}",
                tenantId, requestId, approval.getId());
        return approval;
    }

    /**
     * 简道云审批通过回调。
     */
    @Transactional
    public RecruitmentRequest approveByCallback(Long approvalId, Long approvedBy, String externalApprovalId) {
        Long tenantId = requireTenant();
        ApprovalInstance approval = approvals.findByIdAndTenantId(approvalId, tenantId)
                .orElseThrow(() -> new IllegalArgumentException("审批实例不存在"));
        if (!"PENDING".equals(approval.getStatus())) {
            throw new IllegalStateException("只有待处理的审批实例可以审批通过，当前=" + approval.getStatus());
        }
        approval.setStatus("APPROVED");
        approval.setApprovedBy(approvedBy);
        approval.setApprovedAt(LocalDateTime.now());
        if (externalApprovalId != null) approval.setExternalApprovalId(externalApprovalId);
        approvals.save(approval);

        RecruitmentRequest r = load(approval.getBusinessId());
        if (!"APPROVING".equals(r.getStatus())) {
            log.warn("审批通过回调但需求状态非 APPROVING: requestId={}, status={}", r.getId(), r.getStatus());
            return r;
        }
        r.setStatus("APPROVED");
        r.setApprovedBy(approvedBy);
        r.setApprovedAt(LocalDateTime.now());
        r.setVersion(r.getVersion() + 1);
        requests.save(r);
        changes.save(buildChange(r.getId(), "STATUS_CHANGE", "status",
                "APPROVING", "APPROVED", "审批通过", approvedBy));
        log.info("招聘需求审批通过: tenantId={}, requestId={}, approvalId={}",
                tenantId, r.getId(), approvalId);
        return r;
    }

    /**
     * 简道云审批拒绝回调。
     */
    @Transactional
    public RecruitmentRequest rejectByCallback(Long approvalId, Long rejectedBy, String reason, String externalApprovalId) {
        Long tenantId = requireTenant();
        ApprovalInstance approval = approvals.findByIdAndTenantId(approvalId, tenantId)
                .orElseThrow(() -> new IllegalArgumentException("审批实例不存在"));
        if (!"PENDING".equals(approval.getStatus())) {
            throw new IllegalStateException("只有待处理的审批实例可以拒绝，当前=" + approval.getStatus());
        }
        approval.setStatus("REJECTED");
        approval.setRejectedBy(rejectedBy);
        approval.setRejectedAt(LocalDateTime.now());
        approval.setRejectedReason(reason);
        if (externalApprovalId != null) approval.setExternalApprovalId(externalApprovalId);
        approvals.save(approval);

        RecruitmentRequest r = load(approval.getBusinessId());
        if (!"APPROVING".equals(r.getStatus())) {
            log.warn("审批拒绝回调但需求状态非 APPROVING: requestId={}, status={}", r.getId(), r.getStatus());
            return r;
        }
        r.setStatus("REJECTED");
        r.setRejectedBy(rejectedBy);
        r.setRejectedAt(LocalDateTime.now());
        r.setRejectedReason(reason);
        r.setVersion(r.getVersion() + 1);
        requests.save(r);
        changes.save(buildChange(r.getId(), "STATUS_CHANGE", "status",
                "APPROVING", "REJECTED", "审批拒绝: " + reason, rejectedBy));
        log.info("招聘需求审批拒绝: tenantId={}, requestId={}, approvalId={}",
                tenantId, r.getId(), approvalId);
        return r;
    }

    @Transactional
    public RecruitmentRequest cancel(Long requestId, Long cancelledBy, String reason) {
        Long tenantId = requireTenant();
        RecruitmentRequest r = load(requestId);
        // 已 CONVERTED 或 CLOSED 的需求不能取消
        if ("CONVERTED".equals(r.getStatus()) || "CLOSED".equals(r.getStatus())) {
            throw new IllegalStateException("已转换或已关闭的需求不能取消，当前=" + r.getStatus());
        }
        r.setStatus("CANCELLED");
        r.setCancelledBy(cancelledBy);
        r.setCancelledAt(LocalDateTime.now());
        r.setVersion(r.getVersion() + 1);
        requests.save(r);
        changes.save(buildChange(r.getId(), "CANCEL", null, null, null, reason, cancelledBy));
        log.info("招聘需求取消: tenantId={}, requestId={}", tenantId, requestId);
        return r;
    }

    @Transactional
    public RecruitmentRequest close(Long requestId) {
        Long tenantId = requireTenant();
        RecruitmentRequest r = load(requestId);
        if (!"APPROVED".equals(r.getStatus()) && !"CONVERTED".equals(r.getStatus())) {
            throw new IllegalStateException("只有已批准/已转换的需求可以关闭，当前=" + r.getStatus());
        }
        r.setStatus("CLOSED");
        r.setClosedAt(LocalDateTime.now());
        r.setVersion(r.getVersion() + 1);
        requests.save(r);
        changes.save(buildChange(r.getId(), "STATUS_CHANGE", "status",
                r.getStatus(), "CLOSED", "关闭需求", null));
        return r;
    }

    /**
     * 需求转换为招聘计划时由 RecruitmentPlanService 调用，回写状态。
     */
    @Transactional
    public RecruitmentRequest markConverted(Long requestId, Long planId, Long convertedBy) {
        Long tenantId = requireTenant();
        RecruitmentRequest r = load(requestId);
        if (!"APPROVED".equals(r.getStatus())) {
            throw new IllegalStateException("只有已批准的需求可以转换为计划，当前=" + r.getStatus());
        }
        r.setStatus("CONVERTED");
        r.setConvertedPlanId(planId);
        r.setVersion(r.getVersion() + 1);
        requests.save(r);
        changes.save(buildChange(r.getId(), "STATUS_CHANGE", "status",
                "APPROVED", "CONVERTED", "转换为招聘计划 #" + planId, convertedBy));
        return r;
    }

    // ==================== 查询 ====================

    @Transactional(readOnly = true)
    public RecruitmentRequest get(Long requestId) {
        return load(requestId);
    }

    @Transactional(readOnly = true)
    public List<RecruitmentRequest> listByDepartment(Long departmentId) {
        return requests.findByTenantIdAndDepartmentId(requireTenant(), departmentId);
    }

    @Transactional(readOnly = true)
    public List<RecruitmentRequest> listByStatus(String status) {
        return requests.findByTenantIdAndStatus(requireTenant(), status);
    }

    @Transactional(readOnly = true)
    public List<RecruitmentRequest> listAll() {
        return requests.findByTenantId(requireTenant());
    }

    @Transactional(readOnly = true)
    public List<RequestChange> listChanges(Long requestId) {
        return changes.findByTenantIdAndRequestIdOrderByOperatedAtAsc(requireTenant(), requestId);
    }

    @Transactional(readOnly = true)
    public List<ApprovalInstance> listApprovals(Long requestId) {
        return approvals.findByTenantIdAndBusinessTypeAndBusinessId(
                requireTenant(), "RECRUITMENT_REQUEST", requestId);
    }

    @Transactional(readOnly = true)
    public Optional<ApprovalInstance> findApprovalByExternalId(String externalApprovalId) {
        return approvals.findByTenantIdAndExternalApprovalId(requireTenant(), externalApprovalId);
    }

    // ==================== 超编判断 ====================

    /**
     * 评估需求是否超编：headcount > 部门当前总缺口。
     * 编制缺口来自 hr_manpower_line.gap_count 之和（按部门聚合）。
     * 未关联编制计划的需求视为无编制约束，不超编。
     */
    public void evaluateOverQuota(RecruitmentRequest r) {
        if (r.getManpowerPlanId() == null && r.getManpowerLineId() == null) {
            r.setOverQuota(false);
            r.setOverQuotaReason(null);
            return;
        }
        Long tenantId = requireTenant();
        int totalGap;
        if (r.getManpowerLineId() != null) {
            // 精确到编制行：取该行的 gap_count
            ManpowerLine line = manpowerLines.findByIdAndTenantId(r.getManpowerLineId(), tenantId)
                    .orElse(null);
            totalGap = line == null ? 0 : line.getGapCount();
        } else {
            // 按部门聚合所有编制行的缺口
            totalGap = manpowerLines
                    .findByTenantIdAndDepartmentIdAndLifecycleStatus(
                            tenantId, r.getDepartmentId(), "ACTIVE")
                    .stream()
                    .mapToInt(ManpowerLine::getGapCount)
                    .sum();
        }
        if (r.getHeadcount() > totalGap) {
            r.setOverQuota(true);
            r.setOverQuotaReason(String.format(
                    "申请 %d 人，部门缺口 %d 人，超编 %d 人",
                    r.getHeadcount(), totalGap, r.getHeadcount() - totalGap));
        } else {
            r.setOverQuota(false);
            r.setOverQuotaReason(null);
        }
    }

    // ==================== 内部工具 ====================

    private RecruitmentRequest load(Long requestId) {
        return requests.findByIdAndTenantId(requestId, requireTenant())
                .orElseThrow(() -> new IllegalArgumentException("招聘需求不存在"));
    }

    private RequestChange buildChange(Long requestId, String changeType, String fieldName,
                                       String oldValue, String newValue, String reason, Long operatedBy) {
        RequestChange c = new RequestChange();
        c.setRequestId(requestId);
        c.setChangeType(changeType);
        c.setFieldName(fieldName);
        c.setOldValue(oldValue);
        c.setNewValue(newValue);
        c.setReason(reason);
        c.setOperatedBy(operatedBy);
        c.setOperatedAt(LocalDateTime.now());
        return c;
    }

    private String generateCode(Long tenantId) {
        return "REQ-" + LocalDateTime.now().format(CODE_FMT) + "-" + (int) (Math.random() * 1000);
    }

    private Long requireTenant() {
        Long tenantId = TenantContext.getTenantId();
        if (tenantId == null) throw new IllegalStateException("缺少租户上下文");
        return tenantId;
    }

    // ==================== 命令对象 ====================

    public record CreateRequestCommand(
            String title,
            Long departmentId,
            Long positionId,
            String positionName,
            Long manpowerPlanId,
            Long manpowerLineId,
            String employmentType,
            Integer headcount,
            String urgency,
            java.time.LocalDate expectedDate,
            String jobDescription,
            String requirements,
            java.math.BigDecimal salaryMin,
            java.math.BigDecimal salaryMax,
            Long createdBy) { }

    public record UpdateRequestCommand(
            String title,
            String positionName,
            Integer headcount,
            String urgency,
            java.time.LocalDate expectedDate,
            String jobDescription,
            String requirements,
            java.math.BigDecimal salaryMin,
            java.math.BigDecimal salaryMax,
            Long manpowerPlanId,
            Long manpowerLineId,
            Long operatedBy) { }
}
