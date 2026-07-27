package com.hr.screener.position;

import com.hr.screener.entity.Department;
import com.hr.screener.entity.ManpowerPlan;
import com.hr.screener.repository.DepartmentRepository;
import com.hr.screener.repository.ManpowerPlanRepository;
import com.hr.screener.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 编制服务测试：状态机、缺口计算、按部门聚合。
 */
@DataJpaTest(properties = {
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@Import(ManpowerService.class)
class ManpowerServiceTest {

    @Autowired
    private ManpowerService manpowerService;

    @Autowired
    private ManpowerPlanRepository plans;

    @Autowired
    private DepartmentRepository departments;

    @Autowired
    private ManpowerLineRepository lines;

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

    @Test
    void planStateMachineRejectsSkippingApproval() {
        ManpowerPlan plan = manpowerService.createPlan(2026, null, "YEAR",
                departmentId, "Java 工程师", 5, "年度编制", 1L);
        assertEquals("DRAFT", plan.getStatus());
        assertEquals(5, plan.getHeadcount());
        assertEquals(0, plan.getCurrentCount());
        assertEquals(5, plan.getGapCount());

        // 草稿不能直接 ACTIVE
        assertThrows(IllegalStateException.class, () -> manpowerService.activatePlan(plan.getId()));

        // APPROVED -> ACTIVE
        manpowerService.approvePlan(plan.getId(), 1L);
        ManpowerPlan active = manpowerService.activatePlan(plan.getId());
        assertEquals("ACTIVE", active.getStatus());

        // ACTIVE 不能再 approve
        assertThrows(IllegalStateException.class, () -> manpowerService.approvePlan(plan.getId(), 1L));

        // ACTIVE -> CLOSED
        assertEquals("CLOSED", manpowerService.closePlan(plan.getId()).getStatus());
    }

    @Test
    void gapCalculationNeverGoesNegative() {
        ManpowerPlan plan = manpowerService.createPlan(2026, null, "YEAR",
                departmentId, "测试", 3, null, 1L);
        manpowerService.approvePlan(plan.getId(), 1L);
        manpowerService.activatePlan(plan.getId());

        // 写入编制行 headcount=2，current=5 -> gap 应为 0（不能负）
        ManpowerLine line = manpowerService.upsertLine(plan.getId(), departmentId, null,
                "FULL_TIME", 2, "超编测试");
        assertEquals(2, line.getHeadcount());
        line.setCurrentCount(5);
        line.recalcGap();
        assertEquals(0, line.getGapCount());
    }

    @Test
    void refreshCurrentCountsUpdatesLinesAndPlanAggregate() {
        ManpowerPlan plan = manpowerService.createPlan(2026, null, "YEAR",
                departmentId, "Java 工程师", 5, null, 1L);
        manpowerService.approvePlan(plan.getId(), 1L);
        manpowerService.activatePlan(plan.getId());

        ManpowerLine line = manpowerService.upsertLine(plan.getId(), departmentId, null,
                "FULL_TIME", 5, "初始编制");
        assertEquals(5, line.getGapCount());

        // 招了 3 人 -> current=3, gap=2
        int updated = manpowerService.refreshCurrentCounts(plan.getId(),
                List.of(new ManpowerService.HeadcountSnapshot(departmentId, null, 3)));
        assertEquals(1, updated);

        ManpowerLine refreshed = lines.findById(line.getId()).orElseThrow();
        assertEquals(3, refreshed.getCurrentCount());
        assertEquals(2, refreshed.getGapCount());

        ManpowerPlan planUpdated = plans.findById(plan.getId()).orElseThrow();
        assertEquals(5, planUpdated.getHeadcount());
        assertEquals(3, planUpdated.getCurrentCount());
        assertEquals(2, planUpdated.getGapCount());
    }

    @Test
    void listGapLinesByDepartmentFiltersZeroGap() {
        ManpowerPlan plan = manpowerService.createPlan(2026, null, "YEAR",
                departmentId, "Java 工程师", 5, null, 1L);
        manpowerService.approvePlan(plan.getId(), 1L);
        manpowerService.activatePlan(plan.getId());

        manpowerService.upsertLine(plan.getId(), departmentId, null,
                "FULL_TIME", 5, "缺口 5");
        // 满编：headcount=2, current=2
        ManpowerLine full = manpowerService.upsertLine(plan.getId(), departmentId, null,
                "CONTRACT", 2, "满编");
        full.setCurrentCount(2);
        full.recalcGap();
        lines.save(full);

        List<ManpowerLine> gaps = manpowerService.listGapLinesByDepartment(departmentId);
        assertEquals(1, gaps.size());
        assertEquals(5, gaps.get(0).getGapCount());
        assertEquals(5, manpowerService.totalGapByDepartment(departmentId));
    }

    @Test
    void upsertLineIsIdempotentOnSameKey() {
        ManpowerPlan plan = manpowerService.createPlan(2026, null, "YEAR",
                departmentId, "Java 工程师", 5, null, 1L);
        manpowerService.approvePlan(plan.getId(), 1L);
        manpowerService.activatePlan(plan.getId());

        ManpowerLine first = manpowerService.upsertLine(plan.getId(), departmentId, null,
                "FULL_TIME", 3, "v1");
        ManpowerLine second = manpowerService.upsertLine(plan.getId(), departmentId, null,
                "FULL_TIME", 5, "v2");
        assertEquals(first.getId(), second.getId());
        assertEquals(5, second.getHeadcount());
        assertEquals(1, lines.findByTenantIdAndPlanId(7L, plan.getId()).size());
    }

    @Test
    void closedPlanRejectsLineUpdates() {
        ManpowerPlan plan = manpowerService.createPlan(2026, null, "YEAR",
                departmentId, "Java 工程师", 5, null, 1L);
        manpowerService.approvePlan(plan.getId(), 1L);
        manpowerService.activatePlan(plan.getId());
        manpowerService.closePlan(plan.getId());

        assertThrows(IllegalStateException.class, () ->
                manpowerService.upsertLine(plan.getId(), departmentId, null, "FULL_TIME", 1, "x"));
    }
}
