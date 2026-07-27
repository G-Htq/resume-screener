package com.hr.screener.recruitment;

import com.hr.screener.entity.Department;
import com.hr.screener.entity.RecruitmentPlan;
import com.hr.screener.repository.DepartmentRepository;
import com.hr.screener.repository.RecruitmentPlanRepository;
import com.hr.screener.tenant.TenantContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;

/**
 * 招聘计划服务 — 需求转计划、岗位发布。
 *
 * <p>核心约束：
 * <ul>
 *   <li>需求转计划：一个计划可汇总多个已批准需求，一个需求只能转换为一个计划</li>
 *   <li>计划状态：DRAFT -> ACTIVE -> CLOSED</li>
 *   <li>岗位发布：从计划生成 JobPosting，状态 DRAFT -> PUBLISHED -> CLOSED</li>
 *   <li>幂等性：同需求重复转换会拒绝（已存在 PlanRequestLink）</li>
 *   <li>乐观锁：所有状态转换递增 version</li>
 * </ul>
 */
@Service
public class RecruitmentPlanService {

    private static final Logger log = LoggerFactory.getLogger(RecruitmentPlanService.class);
    private static final DateTimeFormatter PLAN_NO_FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final RecruitmentPlanRepository plans;
    private final RecruitmentRequestRepository requests;
    private final PlanRequestLinkRepository links;
    private final JobPostingRepository postings;
    private final DepartmentRepository departments;
    private final RecruitmentRequestService requestService;

    public RecruitmentPlanService(RecruitmentPlanRepository plans,
                                  RecruitmentRequestRepository requests,
                                  PlanRequestLinkRepository links,
                                  JobPostingRepository postings,
                                  DepartmentRepository departments,
                                  RecruitmentRequestService requestService) {
        this.plans = plans;
        this.requests = requests;
        this.links = links;
        this.postings = postings;
        this.departments = departments;
        this.requestService = requestService;
    }

    // ==================== 计划创建与状态机 ====================

    @Transactional
    public RecruitmentPlan createPlan(CreatePlanCommand cmd) {
        Long tenantId = requireTenant();
        Department dept = departments.findByIdAndTenantId(cmd.departmentId(), tenantId)
                .orElseThrow(() -> new IllegalArgumentException("部门不存在"));
        RecruitmentPlan p = new RecruitmentPlan();
        p.setPlanNo(generatePlanNo(tenantId));
        p.setTitle(cmd.title());
        p.setYear(cmd.year());
        p.setMonth(cmd.month());
        p.setDepartment(dept);
        p.setPositionName(cmd.positionName());
        p.setHeadcount(cmd.headcount() == null ? 1 : cmd.headcount());
        p.setJobDescription(cmd.jobDescription());
        p.setRequirements(cmd.requirements());
        p.setSalaryMin(cmd.salaryMin());
        p.setSalaryMax(cmd.salaryMax());
        p.setUrgency(cmd.urgency() == null ? "NORMAL" : cmd.urgency());
        p.setExpectedDate(cmd.expectedDate());
        p.setStatus("DRAFT");
        p.setLifecycleStatus("ACTIVE");
        p.setVersion(0);
        p.setCreatedBy(cmd.createdBy());
        return plans.save(p);
    }

    @Transactional
    public RecruitmentPlan activate(Long planId, Long activatedBy) {
        Long tenantId = requireTenant();
        RecruitmentPlan p = loadPlan(planId);
        if (!"DRAFT".equals(p.getStatus())) {
            throw new IllegalStateException("只有草拟状态的计划可以启用，当前=" + p.getStatus());
        }
        p.setStatus("ACTIVE");
        p.setApprovedBy(activatedBy);
        p.setApprovedAt(LocalDateTime.now());
        p.setVersion(p.getVersion() + 1);
        return plans.save(p);
    }

    @Transactional
    public RecruitmentPlan close(Long planId, Long closedBy) {
        Long tenantId = requireTenant();
        RecruitmentPlan p = loadPlan(planId);
        if (!"ACTIVE".equals(p.getStatus())) {
            throw new IllegalStateException("只有启用中的计划可以关闭，当前=" + p.getStatus());
        }
        p.setStatus("CLOSED");
        p.setClosedBy(closedBy);
        p.setClosedAt(LocalDateTime.now());
        p.setVersion(p.getVersion() + 1);
        // 关联的所有 PUBLISHED 岗位发布同步关闭
        List<JobPosting> publishedPostings = postings.findByTenantIdAndPlanIdAndStatus(
                tenantId, planId, "PUBLISHED");
        for (JobPosting jp : publishedPostings) {
            jp.setStatus("CLOSED");
            jp.setClosedBy(closedBy);
            jp.setClosedAt(LocalDateTime.now());
            jp.setVersion(jp.getVersion() + 1);
            postings.save(jp);
        }
        return plans.save(p);
    }

    // ==================== 需求转计划 ====================

    /**
     * 将已批准的需求转换为招聘计划。可选择汇总到现有计划，或新建计划。
     * 转换后需求状态变为 CONVERTED，并写入 PlanRequestLink。
     */
    @Transactional
    public RecruitmentPlan convertRequest(Long requestId, Long targetPlanId, Long convertedBy) {
        Long tenantId = requireTenant();
        RecruitmentRequest r = requests.findByIdAndTenantId(requestId, tenantId)
                .orElseThrow(() -> new IllegalArgumentException("招聘需求不存在"));
        if (!"APPROVED".equals(r.getStatus())) {
            throw new IllegalStateException("只有已批准的需求可以转换为计划，当前=" + r.getStatus());
        }
        if (links.existsByTenantIdAndRequestId(tenantId, requestId)) {
            throw new IllegalStateException("需求已转换为计划，不能重复转换");
        }
        RecruitmentPlan plan;
        if (targetPlanId != null) {
            plan = loadPlan(targetPlanId);
            if (!"DRAFT".equals(plan.getStatus()) && !"ACTIVE".equals(plan.getStatus())) {
                throw new IllegalStateException("只有草拟/启用中的计划可以汇总需求，当前=" + plan.getStatus());
            }
            // 累加 headcount
            plan.setHeadcount(plan.getHeadcount() + r.getHeadcount());
            plan.setVersion(plan.getVersion() + 1);
            plans.save(plan);
        } else {
            // 新建计划
            Department dept = departments.findByIdAndTenantId(r.getDepartmentId(), tenantId)
                    .orElseThrow(() -> new IllegalStateException("需求关联的部门不存在"));
            plan = new RecruitmentPlan();
            plan.setPlanNo(generatePlanNo(tenantId));
            plan.setTitle("需求转换: " + r.getTitle());
            plan.setYear(LocalDateTime.now().getYear());
            plan.setDepartment(dept);
            plan.setPositionName(r.getPositionName());
            plan.setHeadcount(r.getHeadcount());
            plan.setJobDescription(r.getJobDescription());
            plan.setRequirements(r.getRequirements());
            plan.setUrgency(r.getUrgency());
            plan.setExpectedDate(r.getExpectedDate());
            plan.setSalaryMin(r.getSalaryMin());
            plan.setSalaryMax(r.getSalaryMax());
            plan.setStatus("DRAFT");
            plan.setLifecycleStatus("ACTIVE");
            plan.setVersion(0);
            plan.setCreatedBy(convertedBy);
            plans.save(plan);
        }
        // 写入关联
        PlanRequestLink link = new PlanRequestLink();
        link.setPlanId(plan.getId());
        link.setRequestId(requestId);
        link.setConvertedAt(LocalDateTime.now());
        link.setConvertedBy(convertedBy);
        links.save(link);
        // 回写需求状态
        requestService.markConverted(requestId, plan.getId(), convertedBy);
        log.info("需求转计划: tenantId={}, requestId={}, planId={}", tenantId, requestId, plan.getId());
        return plan;
    }

    // ==================== 岗位发布 ====================

    @Transactional
    public JobPosting createPosting(CreatePostingCommand cmd) {
        Long tenantId = requireTenant();
        RecruitmentPlan plan = loadPlan(cmd.planId());
        if (!"ACTIVE".equals(plan.getStatus())) {
            throw new IllegalStateException("只有启用中的计划可以创建岗位发布，当前=" + plan.getStatus());
        }
        Department dept = departments.findByIdAndTenantId(plan.getDepartment().getId(), tenantId)
                .orElseThrow(() -> new IllegalArgumentException("部门不存在"));
        JobPosting jp = new JobPosting();
        jp.setPostingCode(generatePostingCode(tenantId));
        jp.setPlanId(plan.getId());
        jp.setPositionId(cmd.positionId());
        jp.setPositionName(cmd.positionName() == null ? plan.getPositionName() : cmd.positionName());
        jp.setTitle(cmd.title() == null ? plan.getTitle() : cmd.title());
        jp.setDepartmentId(dept.getId());
        jp.setDepartmentName(dept.getDeptName());
        jp.setHeadcount(cmd.headcount() == null ? plan.getHeadcount() : cmd.headcount());
        jp.setJobDescription(cmd.jobDescription() == null ? plan.getJobDescription() : cmd.jobDescription());
        jp.setRequirements(cmd.requirements() == null ? plan.getRequirements() : cmd.requirements());
        jp.setSalaryMin(cmd.salaryMin() == null ? plan.getSalaryMin() : cmd.salaryMin());
        jp.setSalaryMax(cmd.salaryMax() == null ? plan.getSalaryMax() : cmd.salaryMax());
        jp.setLocation(cmd.location());
        jp.setChannel(cmd.channel());
        jp.setStatus("DRAFT");
        jp.setLifecycleStatus("ACTIVE");
        jp.setVersion(0);
        jp.setCreatedBy(cmd.createdBy());
        return postings.save(jp);
    }

    @Transactional
    public JobPosting publish(Long postingId, Long publishedBy) {
        Long tenantId = requireTenant();
        JobPosting jp = loadPosting(postingId);
        if (!"DRAFT".equals(jp.getStatus())) {
            throw new IllegalStateException("只有草拟状态的岗位发布可以发布，当前=" + jp.getStatus());
        }
        jp.setStatus("PUBLISHED");
        jp.setPublishedBy(publishedBy);
        jp.setPublishedAt(LocalDateTime.now());
        jp.setVersion(jp.getVersion() + 1);
        return postings.save(jp);
    }

    @Transactional
    public JobPosting closePosting(Long postingId, Long closedBy) {
        Long tenantId = requireTenant();
        JobPosting jp = loadPosting(postingId);
        if (!"PUBLISHED".equals(jp.getStatus())) {
            throw new IllegalStateException("只有已发布的岗位可以关闭，当前=" + jp.getStatus());
        }
        jp.setStatus("CLOSED");
        jp.setClosedBy(closedBy);
        jp.setClosedAt(LocalDateTime.now());
        jp.setVersion(jp.getVersion() + 1);
        return postings.save(jp);
    }

    // ==================== 查询 ====================

    @Transactional(readOnly = true)
    public RecruitmentPlan getPlan(Long planId) {
        return loadPlan(planId);
    }

    @Transactional(readOnly = true)
    public List<RecruitmentPlan> listPlans() {
        return plans.findByTenantId(requireTenant());
    }

    @Transactional(readOnly = true)
    public List<RecruitmentPlan> listPlansByStatus(String status) {
        return plans.findByTenantIdAndStatus(requireTenant(), status);
    }

    @Transactional(readOnly = true)
    public List<RecruitmentRequest> listRequestsByPlan(Long planId) {
        Long tenantId = requireTenant();
        return links.findByTenantIdAndPlanId(tenantId, planId).stream()
                .map(PlanRequestLink::getRequestId)
                .map(rid -> requests.findByIdAndTenantId(rid, tenantId).orElse(null))
                .filter(java.util.Objects::nonNull)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<JobPosting> listPostingsByPlan(Long planId) {
        return postings.findByTenantIdAndPlanId(requireTenant(), planId);
    }

    @Transactional(readOnly = true)
    public Optional<JobPosting> findPosting(Long postingId) {
        return postings.findByIdAndTenantId(postingId, requireTenant());
    }

    @Transactional(readOnly = true)
    public List<JobPosting> listPostingsByStatus(String status) {
        return postings.findByTenantIdAndStatus(requireTenant(), status);
    }

    @Transactional(readOnly = true)
    public List<JobPosting> listAllPostings() {
        return postings.findByTenantId(requireTenant());
    }

    // ==================== 内部工具 ====================

    private RecruitmentPlan loadPlan(Long planId) {
        return plans.findByIdAndTenantId(planId, requireTenant())
                .orElseThrow(() -> new IllegalArgumentException("招聘计划不存在"));
    }

    private JobPosting loadPosting(Long postingId) {
        return postings.findByIdAndTenantId(postingId, requireTenant())
                .orElseThrow(() -> new IllegalArgumentException("岗位发布不存在"));
    }

    private String generatePlanNo(Long tenantId) {
        return "PLN-" + LocalDateTime.now().format(PLAN_NO_FMT) + "-" + (int) (Math.random() * 1000);
    }

    private String generatePostingCode(Long tenantId) {
        return "JOB-" + LocalDateTime.now().format(PLAN_NO_FMT) + "-" + (int) (Math.random() * 1000);
    }

    private Long requireTenant() {
        Long tenantId = TenantContext.getTenantId();
        if (tenantId == null) throw new IllegalStateException("缺少租户上下文");
        return tenantId;
    }

    // ==================== 命令对象 ====================

    public record CreatePlanCommand(
            String title,
            Integer year,
            Integer month,
            Long departmentId,
            String positionName,
            Integer headcount,
            String jobDescription,
            String requirements,
            java.math.BigDecimal salaryMin,
            java.math.BigDecimal salaryMax,
            String urgency,
            java.time.LocalDate expectedDate,
            Long createdBy) { }

    public record CreatePostingCommand(
            Long planId,
            Long positionId,
            String positionName,
            String title,
            Integer headcount,
            String jobDescription,
            String requirements,
            java.math.BigDecimal salaryMin,
            java.math.BigDecimal salaryMax,
            String location,
            String channel,
            Long createdBy) { }
}
