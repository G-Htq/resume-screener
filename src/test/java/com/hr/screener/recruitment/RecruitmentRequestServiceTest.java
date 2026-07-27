package com.hr.screener.recruitment;

import com.hr.screener.entity.Department;
import com.hr.screener.entity.ManpowerPlan;
import com.hr.screener.position.ManpowerLine;
import com.hr.screener.position.ManpowerLineRepository;
import com.hr.screener.position.ManpowerService;
import com.hr.screener.position.Position;
import com.hr.screener.position.PositionRepository;
import com.hr.screener.repository.DepartmentRepository;
import com.hr.screener.repository.ManpowerPlanRepository;
import com.hr.screener.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 招聘需求服务测试：状态机、超编判断、审批联动、变更日志、幂等性、租户隔离。
 */
@DataJpaTest(properties = {
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@Import({RecruitmentRequestService.class, ManpowerService.class})
class RecruitmentRequestServiceTest {

    @Autowired
    private RecruitmentRequestService requestService;

    @Autowired
    private RecruitmentRequestRepository requests;

    @Autowired
    private RequestChangeRepository changes;

    @Autowired
    private ApprovalInstanceRepository approvals;

    @Autowired
    private DepartmentRepository departments;

    @Autowired
    private PositionRepository positions;

    @Autowired
    private ManpowerService manpowerService;

    @Autowired
    private ManpowerPlanRepository plans;

    @Autowired
    private ManpowerLineRepository lines;

    private Long departmentId;
    private Long positionId;

    @BeforeEach
    void setup() {
        TenantContext.setTenantId(7L);
        Department dept = new Department();
        dept.setDeptCode("D001");
        dept.setDeptName("技术研发部");
        dept.setStatus("ACTIVE");
        dept.setLifecycleStatus("ACTIVE");
        departmentId = departments.save(dept).getId();

        Position p = new Position();
        p.setPositionCode("P-001");
        p.setPositionName("Java 工程师");
        p.setJobFamily("TECH");
        p.setLifecycleStatus("ACTIVE");
        positionId = positions.save(p).getId();
    }

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    // ==================== 创建与默认值 ====================

    @Test
    void createDraftRequestWithDefaults() {
        RecruitmentRequest r = requestService.create(newCmd("招聘 Java 后端", 2));
        assertEquals("DRAFT", r.getStatus());
        assertEquals("ACTIVE", r.getLifecycleStatus());
        assertEquals(0, r.getVersion());
        assertEquals(2, r.getHeadcount());
        assertEquals("FULL_TIME", r.getEmploymentType());
        assertEquals("NORMAL", r.getUrgency());
        assertNotNull(r.getRequestCode());
        // 未关联编制 -> 不超编
        assertFalse(r.getOverQuota());
        assertNull(r.getOverQuotaReason());
        // 创建变更日志
        List<RequestChange> log = requestService.listChanges(r.getId());
        assertEquals(1, log.size());
        assertEquals("CREATE", log.get(0).getChangeType());
    }

    @Test
    void createRejectsUnknownDepartment() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> requestService.create(new RecruitmentRequestService.CreateRequestCommand(
                        "标题", 99999L, null, "测试岗位", null, null,
                        null, 1, null, null, null, null, null, null, 1L)));
        assertTrue(ex.getMessage().contains("部门不存在"));
    }

    @Test
    void createResolvesPositionNameFromPositionId() {
        RecruitmentRequest r = requestService.create(new RecruitmentRequestService.CreateRequestCommand(
                "招聘 Java", departmentId, positionId, null, null, null,
                null, 1, null, null, null, null, null, null, 1L));
        assertEquals("Java 工程师", r.getPositionName());
        assertEquals(positionId, r.getPositionId());
    }

    @Test
    void createRejectsBlankPositionName() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> requestService.create(new RecruitmentRequestService.CreateRequestCommand(
                        "招聘 Java", departmentId, null, "  ", null, null,
                        null, 1, null, null, null, null, null, null, 1L)));
        assertTrue(ex.getMessage().contains("岗位名称"));
    }

    // ==================== 状态机 ====================

    @Test
    void submitTransitionsDraftToSubmitted() {
        RecruitmentRequest r = requestService.create(newCmd("招聘", 1));
        RecruitmentRequest submitted = requestService.submit(r.getId(), 100L);
        assertEquals("SUBMITTED", submitted.getStatus());
        assertEquals(100L, submitted.getSubmittedBy());
        assertNotNull(submitted.getSubmittedAt());
        assertEquals(1, submitted.getVersion());
        // 提交清空之前的拒绝信息
        assertNull(submitted.getRejectedBy());
    }

    @Test
    void submitRejectsNonDraftStatus() {
        RecruitmentRequest r = requestService.create(newCmd("招聘", 1));
        requestService.submit(r.getId(), 100L);
        // 已 SUBMITTED 不能再 submit
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> requestService.submit(r.getId(), 100L));
        assertTrue(ex.getMessage().contains("只有草拟/已拒绝"));
    }

    @Test
    void resubmitAllowedAfterRejection() {
        RecruitmentRequest r = requestService.create(newCmd("招聘", 1));
        requestService.submit(r.getId(), 100L);
        ApprovalInstance approval = requestService.startApproval(r.getId(), 100L, "{}");
        requestService.rejectByCallback(approval.getId(), 200L, "岗位冻结", "EXT-1");
        assertEquals("REJECTED", requestService.get(r.getId()).getStatus());
        // REJECTED 可以重新提交
        RecruitmentRequest resubmitted = requestService.submit(r.getId(), 100L);
        assertEquals("SUBMITTED", resubmitted.getStatus());
        assertNull(resubmitted.getRejectedReason());
    }

    @Test
    void startApprovalTransitionsSubmittedToApproving() {
        RecruitmentRequest r = requestService.create(newCmd("招聘", 1));
        requestService.submit(r.getId(), 100L);
        ApprovalInstance approval = requestService.startApproval(r.getId(), 100L, "{\"form\":1}");
        assertEquals("PENDING", approval.getStatus());
        assertEquals("RECRUITMENT_REQUEST", approval.getBusinessType());
        assertEquals(r.getId(), approval.getBusinessId());
        assertEquals("APPROVING", requestService.get(r.getId()).getStatus());
        assertEquals(approval.getId(), requestService.get(r.getId()).getApprovalInstanceId());
    }

    @Test
    void startApprovalRejectsNonSubmitted() {
        RecruitmentRequest r = requestService.create(newCmd("招聘", 1));
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> requestService.startApproval(r.getId(), 100L, "{}"));
        assertTrue(ex.getMessage().contains("只有已提交的需求"));
    }

    @Test
    void approveByCallbackTransitionsApprovingToApproved() {
        RecruitmentRequest r = requestService.create(newCmd("招聘", 1));
        requestService.submit(r.getId(), 100L);
        ApprovalInstance approval = requestService.startApproval(r.getId(), 100L, "{}");
        RecruitmentRequest approved = requestService.approveByCallback(approval.getId(), 200L, "EXT-OK");
        assertEquals("APPROVED", approved.getStatus());
        assertEquals(200L, approved.getApprovedBy());
        assertNotNull(approved.getApprovedAt());
        ApprovalInstance refreshed = approvals.findByIdAndTenantId(approval.getId(), 7L).orElseThrow();
        assertEquals("APPROVED", refreshed.getStatus());
        assertEquals("EXT-OK", refreshed.getExternalApprovalId());
    }

    @Test
    void rejectByCallbackTransitionsApprovingToRejected() {
        RecruitmentRequest r = requestService.create(newCmd("招聘", 1));
        requestService.submit(r.getId(), 100L);
        ApprovalInstance approval = requestService.startApproval(r.getId(), 100L, "{}");
        RecruitmentRequest rejected = requestService.rejectByCallback(
                approval.getId(), 200L, "编制不足", "EXT-NO");
        assertEquals("REJECTED", rejected.getStatus());
        assertEquals("编制不足", rejected.getRejectedReason());
        assertEquals(200L, rejected.getRejectedBy());
    }

    @Test
    void approveCallbackRejectsAlreadyProcessedApproval() {
        RecruitmentRequest r = requestService.create(newCmd("招聘", 1));
        requestService.submit(r.getId(), 100L);
        ApprovalInstance approval = requestService.startApproval(r.getId(), 100L, "{}");
        requestService.approveByCallback(approval.getId(), 200L, null);
        // 同一审批实例重复审批
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> requestService.approveByCallback(approval.getId(), 200L, null));
        assertTrue(ex.getMessage().contains("只有待处理的审批实例"));
    }

    @Test
    void cancelAllowedBeforeConversion() {
        RecruitmentRequest r = requestService.create(newCmd("招聘", 1));
        requestService.submit(r.getId(), 100L);
        RecruitmentRequest cancelled = requestService.cancel(r.getId(), 300L, "业务调整");
        assertEquals("CANCELLED", cancelled.getStatus());
        assertEquals(300L, cancelled.getCancelledBy());
        assertNotNull(cancelled.getCancelledAt());
    }

    @Test
    void cancelRejectsAfterConversion() {
        RecruitmentRequest r = requestService.create(newCmd("招聘", 1));
        forceApprove(r.getId());
        Long requestId = r.getId();
        // 模拟已转换
        RecruitmentRequest converted = requests.findByIdAndTenantId(requestId, 7L).orElseThrow();
        converted.setStatus("CONVERTED");
        converted.setConvertedPlanId(99L);
        requests.save(converted);
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> requestService.cancel(requestId, 300L, "x"));
        assertTrue(ex.getMessage().contains("已转换或已关闭"));
    }

    @Test
    void closeAllowedAfterApproval() {
        RecruitmentRequest r = requestService.create(newCmd("招聘", 1));
        forceApprove(r.getId());
        RecruitmentRequest closed = requestService.close(r.getId());
        assertEquals("CLOSED", closed.getStatus());
        assertNotNull(closed.getClosedAt());
    }

    @Test
    void closeRejectsDraftRequest() {
        RecruitmentRequest r = requestService.create(newCmd("招聘", 1));
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> requestService.close(r.getId()));
        assertTrue(ex.getMessage().contains("只有已批准/已转换的需求"));
    }

    @Test
    void markConvertedTransitionsApprovedToConverted() {
        RecruitmentRequest r = requestService.create(newCmd("招聘", 1));
        forceApprove(r.getId());
        RecruitmentRequest converted = requestService.markConverted(r.getId(), 555L, 100L);
        assertEquals("CONVERTED", converted.getStatus());
        assertEquals(555L, converted.getConvertedPlanId());
    }

    @Test
    void markConvertedRejectsNonApproved() {
        RecruitmentRequest r = requestService.create(newCmd("招聘", 1));
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> requestService.markConverted(r.getId(), 555L, 100L));
        assertTrue(ex.getMessage().contains("只有已批准的需求"));
    }

    // ==================== 编辑与变更日志 ====================

    @Test
    void updateRecordsHeadcountChange() {
        RecruitmentRequest r = requestService.create(newCmd("招聘", 1));
        RecruitmentRequest updated = requestService.update(r.getId(),
                new RecruitmentRequestService.UpdateRequestCommand(
                        null, null, 5, null, null, null, null, null, null, null, null, 100L));
        assertEquals(5, updated.getHeadcount());
        assertEquals(1, updated.getVersion());
        List<RequestChange> log = requestService.listChanges(r.getId());
        // CREATE + HEADCOUNT_CHANGE
        boolean hasHeadcountChange = log.stream()
                .anyMatch(c -> "HEADCOUNT_CHANGE".equals(c.getChangeType())
                        && "1".equals(c.getOldValue()) && "5".equals(c.getNewValue()));
        assertTrue(hasHeadcountChange);
    }

    @Test
    void updateRejectsNonDraftStatus() {
        RecruitmentRequest r = requestService.create(newCmd("招聘", 1));
        requestService.submit(r.getId(), 100L);
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> requestService.update(r.getId(),
                        new RecruitmentRequestService.UpdateRequestCommand(
                                null, null, 5, null, null, null, null, null, null, null, null, 100L)));
        assertTrue(ex.getMessage().contains("只有草拟状态的需求"));
    }

    @Test
    void listChangesAppendsInOrder() throws InterruptedException {
        RecruitmentRequest r = requestService.create(newCmd("招聘", 1));
        requestService.submit(r.getId(), 100L);
        // 等待确保时间戳不同
        Thread.sleep(10);
        ApprovalInstance approval = requestService.startApproval(r.getId(), 100L, "{}");
        requestService.approveByCallback(approval.getId(), 200L, null);

        List<RequestChange> log = requestService.listChanges(r.getId());
        // CREATE -> STATUS_CHANGE(DRAFT->SUBMITTED) -> STATUS_CHANGE(SUBMITTED->APPROVING)
        // -> STATUS_CHANGE(APPROVING->APPROVED)
        assertEquals(4, log.size());
        assertEquals("CREATE", log.get(0).getChangeType());
        // 按时间升序
        for (int i = 1; i < log.size(); i++) {
            assertFalse(log.get(i).getOperatedAt().isBefore(log.get(i - 1).getOperatedAt()));
        }
    }

    // ==================== 超编判断 ====================

    @Test
    void evaluateOverQuotaSkipsWhenNoManpowerAssociation() {
        RecruitmentRequest r = requestService.create(newCmd("招聘", 10));
        assertFalse(r.getOverQuota());
        assertNull(r.getOverQuotaReason());
    }

    @Test
    void evaluateOverQuotaDetectsExceedingLineGap() {
        // 建立编制计划 + 1 个编制行 headcount=3 current=0 gap=3
        ManpowerPlan plan = manpowerService.createPlan(2026, null, "YEAR",
                departmentId, "Java 工程师", 3, null, 1L);
        manpowerService.approvePlan(plan.getId(), 1L);
        manpowerService.activatePlan(plan.getId());
        ManpowerLine line = manpowerService.upsertLine(plan.getId(), departmentId, null,
                "FULL_TIME", 3, null);
        assertEquals(3, line.getGapCount());

        // 申请 5 人 > 缺口 3 -> 超编
        RecruitmentRequest r = requestService.create(new RecruitmentRequestService.CreateRequestCommand(
                "超编招聘", departmentId, null, "Java 工程师", plan.getId(), line.getId(),
                null, 5, null, null, null, null, null, null, 1L));
        assertTrue(r.getOverQuota());
        assertNotNull(r.getOverQuotaReason());
        assertTrue(r.getOverQuotaReason().contains("超编 2 人"));
    }

    @Test
    void evaluateOverQuotaWithinLineGapIsNotOverQuota() {
        ManpowerPlan plan = manpowerService.createPlan(2026, null, "YEAR",
                departmentId, "Java 工程师", 5, null, 1L);
        manpowerService.approvePlan(plan.getId(), 1L);
        manpowerService.activatePlan(plan.getId());
        ManpowerLine line = manpowerService.upsertLine(plan.getId(), departmentId, null,
                "FULL_TIME", 5, null);
        // 申请 5 = 缺口 5 -> 不超编
        RecruitmentRequest r = requestService.create(new RecruitmentRequestService.CreateRequestCommand(
                "满编招聘", departmentId, null, "Java 工程师", plan.getId(), line.getId(),
                null, 5, null, null, null, null, null, null, 1L));
        assertFalse(r.getOverQuota());
        assertNull(r.getOverQuotaReason());
    }

    @Test
    void evaluateOverQuotaAggregatesByDepartmentWhenLineIdNull() {
        // 同部门两个编制行：gap=2 + gap=3 = 5
        ManpowerPlan plan = manpowerService.createPlan(2026, null, "YEAR",
                departmentId, "通用", 5, null, 1L);
        manpowerService.approvePlan(plan.getId(), 1L);
        manpowerService.activatePlan(plan.getId());
        ManpowerLine l1 = manpowerService.upsertLine(plan.getId(), departmentId, positionId,
                "FULL_TIME", 2, null);
        ManpowerLine l2 = manpowerService.upsertLine(plan.getId(), departmentId, null,
                "CONTRACT", 3, null);
        assertEquals(2, l1.getGapCount());
        assertEquals(3, l2.getGapCount());

        // 申请 6 > 部门总缺口 5 -> 超编（按部门聚合，不指定 lineId）
        RecruitmentRequest r = requestService.create(new RecruitmentRequestService.CreateRequestCommand(
                "超编招聘", departmentId, null, "通用", plan.getId(), null,
                null, 6, null, null, null, null, null, null, 1L));
        assertTrue(r.getOverQuota());
        assertTrue(r.getOverQuotaReason().contains("超编 1 人"));
    }

    @Test
    void evaluateOverQuotaReevaluatedOnSubmit() {
        // 创建时编制充足
        ManpowerPlan plan = manpowerService.createPlan(2026, null, "YEAR",
                departmentId, "Java 工程师", 5, null, 1L);
        manpowerService.approvePlan(plan.getId(), 1L);
        manpowerService.activatePlan(plan.getId());
        ManpowerLine line = manpowerService.upsertLine(plan.getId(), departmentId, null,
                "FULL_TIME", 5, null);
        RecruitmentRequest r = requestService.create(new RecruitmentRequestService.CreateRequestCommand(
                "招聘", departmentId, null, "Java 工程师", plan.getId(), line.getId(),
                null, 5, null, null, null, null, null, null, 1L));
        assertFalse(r.getOverQuota());

        // 编制行缩编：headcount 改为 3 -> gap=3
        line.setHeadcount(3);
        line.recalcGap();
        lines.save(line);

        // 提交时重新评估，应变为超编
        RecruitmentRequest submitted = requestService.submit(r.getId(), 100L);
        assertTrue(submitted.getOverQuota());
    }

    // ==================== 查询与租户隔离 ====================

    @Test
    void listByDepartmentFiltersByTenant() {
        requestService.create(newCmd("需求1", 1));
        requestService.create(newCmd("需求2", 1));
        assertEquals(2, requestService.listByDepartment(departmentId).size());

        // 切换租户后看不到
        TenantContext.setTenantId(8L);
        assertTrue(requestService.listByDepartment(departmentId).isEmpty());
    }

    @Test
    void listByStatusReturnsMatchingRequests() {
        RecruitmentRequest r1 = requestService.create(newCmd("需求1", 1));
        requestService.submit(r1.getId(), 100L);
        requestService.create(newCmd("需求2", 1)); // 仍是 DRAFT

        assertEquals(1, requestService.listByStatus("DRAFT").size());
        assertEquals(1, requestService.listByStatus("SUBMITTED").size());
    }

    @Test
    void listApprovalsReturnsAllInstancesForRequest() {
        RecruitmentRequest r = requestService.create(newCmd("招聘", 1));
        requestService.submit(r.getId(), 100L);
        requestService.startApproval(r.getId(), 100L, "{}");
        // 拒绝后再次提交并启动新审批
        ApprovalInstance a1 = requestService.listApprovals(r.getId()).get(0);
        requestService.rejectByCallback(a1.getId(), 200L, "拒绝", null);
        requestService.submit(r.getId(), 100L);
        requestService.startApproval(r.getId(), 100L, "{}");

        List<ApprovalInstance> all = requestService.listApprovals(r.getId());
        assertEquals(2, all.size());
    }

    @Test
    void findApprovalByExternalIdReturnsInstance() {
        RecruitmentRequest r = requestService.create(newCmd("招聘", 1));
        requestService.submit(r.getId(), 100L);
        ApprovalInstance approval = requestService.startApproval(r.getId(), 100L, "{}");
        requestService.approveByCallback(approval.getId(), 200L, "EXT-ABC");

        assertTrue(requestService.findApprovalByExternalId("EXT-ABC").isPresent());
        assertTrue(requestService.findApprovalByExternalId("NOT-EXIST").isEmpty());
    }

    @Test
    void loadRejectsCrossTenantAccess() {
        RecruitmentRequest r = requestService.create(newCmd("招聘", 1));
        TenantContext.setTenantId(8L);
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> requestService.get(r.getId()));
        assertTrue(ex.getMessage().contains("招聘需求不存在"));
    }

    // ==================== 辅助方法 ====================

    private RecruitmentRequestService.CreateRequestCommand newCmd(String title, int headcount) {
        return new RecruitmentRequestService.CreateRequestCommand(
                title, departmentId, null, "Java 工程师", null, null,
                null, headcount, null, LocalDate.now().plusMonths(1),
                "JD", "REQ", new BigDecimal("10000"), new BigDecimal("20000"), 1L);
    }

    /** 跳过审批流程，强制将需求置为 APPROVED 状态用于后续测试。 */
    private void forceApprove(Long requestId) {
        RecruitmentRequest r = requests.findByIdAndTenantId(requestId, 7L).orElseThrow();
        r.setStatus("APPROVED");
        r.setApprovedBy(200L);
        r.setApprovedAt(java.time.LocalDateTime.now());
        r.setVersion(r.getVersion() + 1);
        requests.save(r);
    }
}
