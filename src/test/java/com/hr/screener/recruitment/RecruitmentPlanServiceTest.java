package com.hr.screener.recruitment;

import com.hr.screener.entity.Department;
import com.hr.screener.entity.RecruitmentPlan;
import com.hr.screener.repository.DepartmentRepository;
import com.hr.screener.repository.RecruitmentPlanRepository;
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
 * 招聘计划服务测试：需求转计划、计划状态机、岗位发布、幂等性、租户隔离。
 */
@DataJpaTest(properties = {
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@Import({RecruitmentPlanService.class, RecruitmentRequestService.class})
class RecruitmentPlanServiceTest {

    @Autowired
    private RecruitmentPlanService planService;

    @Autowired
    private RecruitmentRequestService requestService;

    @Autowired
    private RecruitmentPlanRepository plans;

    @Autowired
    private RecruitmentRequestRepository requests;

    @Autowired
    private PlanRequestLinkRepository links;

    @Autowired
    private JobPostingRepository postings;

    @Autowired
    private DepartmentRepository departments;

    private Long departmentId;

    @BeforeEach
    void setup() {
        TenantContext.setTenantId(7L);
        Department dept = new Department();
        dept.setDeptCode("D001");
        dept.setDeptName("技术研发部");
        dept.setStatus("ACTIVE");
        dept.setLifecycleStatus("ACTIVE");
        departmentId = departments.save(dept).getId();
    }

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    // ==================== 计划创建与状态机 ====================

    @Test
    void createPlanAssignsDefaults() {
        RecruitmentPlan p = planService.createPlan(newPlanCmd("2026 年度计划", 3));
        assertEquals("DRAFT", p.getStatus());
        assertEquals("ACTIVE", p.getLifecycleStatus());
        assertEquals(0, p.getVersion());
        assertEquals(3, p.getHeadcount());
        assertEquals(2026, p.getYear());
        assertNotNull(p.getPlanNo());
        assertTrue(p.getPlanNo().startsWith("PLN-"));
    }

    @Test
    void activateTransitionsDraftToActive() {
        RecruitmentPlan p = planService.createPlan(newPlanCmd("计划", 1));
        RecruitmentPlan active = planService.activate(p.getId(), 100L);
        assertEquals("ACTIVE", active.getStatus());
        assertEquals(100L, active.getApprovedBy());
        assertNotNull(active.getApprovedAt());
        assertEquals(1, active.getVersion());
    }

    @Test
    void activateRejectsNonDraft() {
        RecruitmentPlan p = planService.createPlan(newPlanCmd("计划", 1));
        planService.activate(p.getId(), 100L);
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> planService.activate(p.getId(), 100L));
        assertTrue(ex.getMessage().contains("只有草拟状态的计划"));
    }

    @Test
    void closeTransitionsActiveToClosed() {
        RecruitmentPlan p = planService.createPlan(newPlanCmd("计划", 1));
        planService.activate(p.getId(), 100L);
        RecruitmentPlan closed = planService.close(p.getId(), 200L);
        assertEquals("CLOSED", closed.getStatus());
        assertEquals(200L, closed.getClosedBy());
        assertNotNull(closed.getClosedAt());
    }

    @Test
    void closeRejectsDraftPlan() {
        RecruitmentPlan p = planService.createPlan(newPlanCmd("计划", 1));
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> planService.close(p.getId(), 200L));
        assertTrue(ex.getMessage().contains("只有启用中的计划"));
    }

    @Test
    void closeCascadesToPublishedPostings() {
        RecruitmentPlan p = planService.createPlan(newPlanCmd("计划", 1));
        planService.activate(p.getId(), 100L);
        JobPosting jp = planService.createPosting(newPostingCmd(p.getId()));
        planService.publish(jp.getId(), 100L);

        planService.close(p.getId(), 200L);

        JobPosting refreshed = postings.findByIdAndTenantId(jp.getId(), 7L).orElseThrow();
        assertEquals("CLOSED", refreshed.getStatus());
        assertNotNull(refreshed.getClosedAt());
    }

    // ==================== 需求转计划 ====================

    @Test
    void convertRequestCreatesNewPlanFromApprovedRequest() {
        RecruitmentRequest r = createApprovedRequest("需求1", 3);

        RecruitmentPlan plan = planService.convertRequest(r.getId(), null, 100L);

        assertEquals("DRAFT", plan.getStatus());
        assertEquals(3, plan.getHeadcount());
        assertEquals(r.getPositionName(), plan.getPositionName());
        assertEquals("需求转换: 需求1", plan.getTitle());
        // 需求状态回写
        RecruitmentRequest refreshed = requests.findByIdAndTenantId(r.getId(), 7L).orElseThrow();
        assertEquals("CONVERTED", refreshed.getStatus());
        assertEquals(plan.getId(), refreshed.getConvertedPlanId());
        // PlanRequestLink 写入
        assertTrue(links.existsByTenantIdAndRequestId(7L, r.getId()));
        assertEquals(1, links.findByTenantIdAndPlanId(7L, plan.getId()).size());
    }

    @Test
    void convertRequestAggregatesIntoExistingDraftPlan() {
        RecruitmentRequest r1 = createApprovedRequest("需求1", 2);
        RecruitmentPlan target = planService.createPlan(newPlanCmd("汇总计划", 5));

        RecruitmentPlan plan = planService.convertRequest(r1.getId(), target.getId(), 100L);

        assertEquals(target.getId(), plan.getId());
        assertEquals(7, plan.getHeadcount()); // 5 + 2
        assertEquals(1, plan.getVersion());
        // 需求仍被标记为 CONVERTED
        assertEquals("CONVERTED", requests.findByIdAndTenantId(r1.getId(), 7L).orElseThrow().getStatus());
    }

    @Test
    void convertRequestAggregatesIntoActivePlan() {
        RecruitmentRequest r1 = createApprovedRequest("需求1", 2);
        RecruitmentPlan target = planService.createPlan(newPlanCmd("汇总计划", 5));
        planService.activate(target.getId(), 100L);

        RecruitmentPlan plan = planService.convertRequest(r1.getId(), target.getId(), 100L);
        assertEquals(7, plan.getHeadcount());
        assertEquals("ACTIVE", plan.getStatus());
    }

    @Test
    void convertRequestRejectsNonApprovedRequest() {
        RecruitmentRequest r = requestService.create(new RecruitmentRequestService.CreateRequestCommand(
                "需求", departmentId, null, "Java 工程师", null, null,
                null, 1, null, null, null, null, null, null, 1L));
        // DRAFT 状态
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> planService.convertRequest(r.getId(), null, 100L));
        assertTrue(ex.getMessage().contains("只有已批准的需求"));
    }

    @Test
    void convertRequestRejectsDoubleConversion() {
        RecruitmentRequest r = createApprovedRequest("需求1", 2);
        planService.convertRequest(r.getId(), null, 100L);
        // 重复转换：需求已被标记为 CONVERTED，状态检查优先拒绝
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> planService.convertRequest(r.getId(), null, 100L));
        assertTrue(ex.getMessage().contains("只有已批准的需求"));
        // 即使将状态强制改回 APPROVED，link 唯一性约束仍会拒绝
        RecruitmentRequest forced = requests.findByIdAndTenantId(r.getId(), 7L).orElseThrow();
        forced.setStatus("APPROVED");
        requests.save(forced);
        IllegalStateException ex2 = assertThrows(IllegalStateException.class,
                () -> planService.convertRequest(r.getId(), null, 100L));
        assertTrue(ex2.getMessage().contains("不能重复转换"));
    }

    @Test
    void convertRequestRejectsClosedTargetPlan() {
        RecruitmentRequest r = createApprovedRequest("需求1", 2);
        RecruitmentPlan target = planService.createPlan(newPlanCmd("已关闭计划", 5));
        planService.activate(target.getId(), 100L);
        planService.close(target.getId(), 200L);

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> planService.convertRequest(r.getId(), target.getId(), 100L));
        assertTrue(ex.getMessage().contains("只有草拟/启用中的计划"));
    }

    @Test
    void multipleRequestsAggregateIntoSamePlan() {
        RecruitmentRequest r1 = createApprovedRequest("需求1", 2);
        RecruitmentRequest r2 = createApprovedRequest("需求2", 3);

        RecruitmentPlan plan1 = planService.convertRequest(r1.getId(), null, 100L);
        RecruitmentPlan plan2 = planService.convertRequest(r2.getId(), plan1.getId(), 100L);

        assertEquals(plan1.getId(), plan2.getId());
        assertEquals(5, plan2.getHeadcount());
        assertEquals(2, links.findByTenantIdAndPlanId(7L, plan1.getId()).size());
        assertEquals(2, planService.listRequestsByPlan(plan1.getId()).size());
    }

    // ==================== 岗位发布 ====================

    @Test
    void createPostingRequiresActivePlan() {
        RecruitmentPlan p = planService.createPlan(newPlanCmd("计划", 2));
        // DRAFT 状态不能创建发布
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> planService.createPosting(newPostingCmd(p.getId())));
        assertTrue(ex.getMessage().contains("只有启用中的计划"));
    }

    @Test
    void createPostingInheritsFromPlan() {
        RecruitmentPlan p = planService.createPlan(newPlanCmd("计划", 2));
        planService.activate(p.getId(), 100L);

        JobPosting jp = planService.createPosting(new RecruitmentPlanService.CreatePostingCommand(
                p.getId(), null, null, null, null, null, null, null, null,
                "北京", "BOSS直聘", 100L));

        assertEquals("DRAFT", jp.getStatus());
        assertEquals("ACTIVE", jp.getLifecycleStatus());
        assertEquals(0, jp.getVersion());
        assertEquals(2, jp.getHeadcount());
        assertEquals(p.getPositionName(), jp.getPositionName());
        assertEquals(p.getTitle(), jp.getTitle());
        assertEquals("北京", jp.getLocation());
        assertEquals("BOSS直聘", jp.getChannel());
        assertEquals(departmentId, jp.getDepartmentId());
        assertEquals("技术研发部", jp.getDepartmentName());
        assertNotNull(jp.getPostingCode());
        assertTrue(jp.getPostingCode().startsWith("JOB-"));
    }

    @Test
    void publishTransitionsDraftToPublished() {
        RecruitmentPlan p = planService.createPlan(newPlanCmd("计划", 2));
        planService.activate(p.getId(), 100L);
        JobPosting jp = planService.createPosting(newPostingCmd(p.getId()));

        JobPosting published = planService.publish(jp.getId(), 100L);

        assertEquals("PUBLISHED", published.getStatus());
        assertEquals(100L, published.getPublishedBy());
        assertNotNull(published.getPublishedAt());
        assertEquals(1, published.getVersion());
    }

    @Test
    void publishRejectsNonDraftPosting() {
        RecruitmentPlan p = planService.createPlan(newPlanCmd("计划", 2));
        planService.activate(p.getId(), 100L);
        JobPosting jp = planService.createPosting(newPostingCmd(p.getId()));
        planService.publish(jp.getId(), 100L);
        // 已发布不能再发布
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> planService.publish(jp.getId(), 100L));
        assertTrue(ex.getMessage().contains("只有草拟状态的岗位发布"));
    }

    @Test
    void closePostingTransitionsPublishedToClosed() {
        RecruitmentPlan p = planService.createPlan(newPlanCmd("计划", 2));
        planService.activate(p.getId(), 100L);
        JobPosting jp = planService.createPosting(newPostingCmd(p.getId()));
        planService.publish(jp.getId(), 100L);

        JobPosting closed = planService.closePosting(jp.getId(), 200L);
        assertEquals("CLOSED", closed.getStatus());
        assertEquals(200L, closed.getClosedBy());
        assertNotNull(closed.getClosedAt());
    }

    @Test
    void closePostingRejectsDraftPosting() {
        RecruitmentPlan p = planService.createPlan(newPlanCmd("计划", 2));
        planService.activate(p.getId(), 100L);
        JobPosting jp = planService.createPosting(newPostingCmd(p.getId()));
        // DRAFT 状态不能直接关闭
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> planService.closePosting(jp.getId(), 200L));
        assertTrue(ex.getMessage().contains("只有已发布的岗位"));
    }

    // ==================== 查询与租户隔离 ====================

    @Test
    void listPlansFiltersByTenant() {
        planService.createPlan(newPlanCmd("计划1", 1));
        planService.createPlan(newPlanCmd("计划2", 2));
        assertEquals(2, planService.listPlans().size());

        TenantContext.setTenantId(8L);
        assertTrue(planService.listPlans().isEmpty());
    }

    @Test
    void listPlansByStatusReturnsMatching() {
        RecruitmentPlan p1 = planService.createPlan(newPlanCmd("计划1", 1));
        planService.createPlan(newPlanCmd("计划2", 2));
        planService.activate(p1.getId(), 100L);

        assertEquals(1, planService.listPlansByStatus("DRAFT").size());
        assertEquals(1, planService.listPlansByStatus("ACTIVE").size());
    }

    @Test
    void listPostingsByPlanAndStatusFiltersCorrectly() {
        RecruitmentPlan p = planService.createPlan(newPlanCmd("计划", 5));
        planService.activate(p.getId(), 100L);
        JobPosting jp1 = planService.createPosting(newPostingCmd(p.getId()));
        JobPosting jp2 = planService.createPosting(newPostingCmd(p.getId()));
        planService.publish(jp1.getId(), 100L);

        assertEquals(2, planService.listPostingsByPlan(p.getId()).size());
        assertEquals(1, planService.listPostingsByStatus("PUBLISHED").size());
        assertEquals(1, planService.listPostingsByStatus("DRAFT").size());
    }

    @Test
    void listAllPostingsReturnsAll() {
        RecruitmentPlan p = planService.createPlan(newPlanCmd("计划", 5));
        planService.activate(p.getId(), 100L);
        planService.createPosting(newPostingCmd(p.getId()));
        planService.createPosting(newPostingCmd(p.getId()));
        assertEquals(2, planService.listAllPostings().size());
    }

    @Test
    void loadPlanRejectsCrossTenant() {
        RecruitmentPlan p = planService.createPlan(newPlanCmd("计划", 1));
        TenantContext.setTenantId(8L);
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> planService.getPlan(p.getId()));
        assertTrue(ex.getMessage().contains("招聘计划不存在"));
    }

    @Test
    void listRequestsByPlanReturnsEmptyWhenNoLinks() {
        RecruitmentPlan p = planService.createPlan(newPlanCmd("计划", 1));
        assertTrue(planService.listRequestsByPlan(p.getId()).isEmpty());
    }

    // ==================== 辅助方法 ====================

    private RecruitmentPlanService.CreatePlanCommand newPlanCmd(String title, int headcount) {
        return new RecruitmentPlanService.CreatePlanCommand(
                title, 2026, null, departmentId, "Java 工程师", headcount,
                "JD", "REQ", new BigDecimal("10000"), new BigDecimal("20000"),
                "NORMAL", LocalDate.now().plusMonths(1), 1L);
    }

    private RecruitmentPlanService.CreatePostingCommand newPostingCmd(Long planId) {
        return new RecruitmentPlanService.CreatePostingCommand(
                planId, null, null, null, null, null, null, null, null,
                null, null, 100L);
    }

    /** 创建一个 APPROVED 状态的需求用于转换测试。 */
    private RecruitmentRequest createApprovedRequest(String title, int headcount) {
        RecruitmentRequest r = requestService.create(new RecruitmentRequestService.CreateRequestCommand(
                title, departmentId, null, "Java 工程师", null, null,
                null, headcount, null, null, null, null, null, null, 1L));
        r.setStatus("APPROVED");
        r.setApprovedBy(200L);
        r.setApprovedAt(java.time.LocalDateTime.now());
        r.setVersion(r.getVersion() + 1);
        return requests.save(r);
    }
}
