package com.hr.screener.integration.connector.dingtalk;

import com.hr.screener.entity.SysUser;
import com.hr.screener.integration.model.ExternalRecordMapping;
import com.hr.screener.integration.service.ExternalRecordMappingService;
import com.hr.screener.organization.Employee;
import com.hr.screener.organization.EmployeeRepository;
import com.hr.screener.organization.Employment;
import com.hr.screener.organization.EmploymentRepository;
import com.hr.screener.repository.SysUserRepository;
import com.hr.screener.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@DataJpaTest(properties = {
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@Import(DingTalkResignationHandler.class)
class DingTalkResignationHandlerTest {

    @Autowired
    private DingTalkResignationHandler handler;

    @Autowired
    private EmployeeRepository employees;

    @Autowired
    private EmploymentRepository employments;

    @Autowired
    private SysUserRepository sysUsers;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockBean
    private ExternalRecordMappingService mappings;

    @BeforeEach
    void setupTenant() {
        // sys_user.tenant_id 外键引用 sys_tenant.id；SysTenant 用 @GeneratedValue(IDENTITY)，
        // 通过 Repository save 时 setId 会被忽略，改用原生 SQL 强制 id=7 与测试用例对齐
        jdbcTemplate.execute(
                "INSERT INTO sys_tenant (id, tenant_code, tenant_name, status, created_at, updated_at) "
                + "VALUES (7, 'TEST', '测试租户', 'ACTIVE', NOW(), NOW())");
    }

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @Test
    void marksEmployeeResignedAndClosesEmploymentAndDisablesSysUser() {
        TenantContext.setTenantId(7L);
        Employee emp = new Employee();
        emp.setName("张三");
        emp.setEmployeeNo("EMP001");
        emp.setDingtalkUserId("dt-zhangsan");
        emp.setEmploymentStatus("ON_JOB");
        emp.setLifecycleStatus("ACTIVE");
        emp = employees.save(emp);

        Employment job = new Employment();
        job.setEmployeeId(emp.getId());
        job.setPrimary(true);
        job.setStartDate(LocalDate.of(2020, 1, 1));
        job.setLifecycleStatus("ACTIVE");
        employments.save(job);

        SysUser user = new SysUser();
        user.setTenantId(7L);
        user.setUsername("EMP001");
        user.setPasswordHash("hash");
        user.setRealName("张三");
        user.setStatus("ACTIVE");
        sysUsers.save(user);

        ExternalRecordMapping mapping = new ExternalRecordMapping();
        mapping.setTenantId(7L);
        mapping.setConnectorType("DINGTALK");
        mapping.setObjectType("EMPLOYEE");
        mapping.setExternalId("dt-zhangsan");
        mapping.setLocalType("EMPLOYEE");
        mapping.setLocalId(emp.getId());
        when(mappings.find(eq("DINGTALK"), eq("EMPLOYEE"), eq("dt-zhangsan")))
                .thenReturn(Optional.of(mapping));

        DingTalkResignationHandler.Result result =
                handler.handle("dt-zhangsan", LocalDate.of(2026, 7, 25));

        assertTrue(result.changed());
        assertEquals(emp.getId(), result.employeeId());
        assertEquals(user.getId(), result.disabledSysUserId());

        Employee updated = employees.findById(emp.getId()).orElseThrow();
        assertEquals("RESIGNED", updated.getEmploymentStatus());
        assertEquals(LocalDate.of(2026, 7, 25), updated.getResignedAt());

        Employment closed = employments.findFirstByTenantIdAndEmployeeIdAndEndDateIsNullOrderByStartDateDesc(
                7L, emp.getId()).orElse(null);
        assertNull(closed, "active employment should be closed");

        SysUser disabled = sysUsers.findById(user.getId()).orElseThrow();
        assertEquals("DISABLED", disabled.getStatus());
    }

    @Test
    void isIdempotentWhenEmployeeAlreadyResigned() {
        TenantContext.setTenantId(7L);
        Employee emp = new Employee();
        emp.setName("李四");
        emp.setEmployeeNo("EMP002");
        emp.setDingtalkUserId("dt-lisi");
        emp.setEmploymentStatus("RESIGNED");
        emp.setResignedAt(LocalDate.of(2026, 7, 1));
        emp.setLifecycleStatus("ACTIVE");
        emp = employees.save(emp);

        ExternalRecordMapping mapping = new ExternalRecordMapping();
        mapping.setTenantId(7L);
        mapping.setConnectorType("DINGTALK");
        mapping.setObjectType("EMPLOYEE");
        mapping.setExternalId("dt-lisi");
        mapping.setLocalType("EMPLOYEE");
        mapping.setLocalId(emp.getId());
        when(mappings.find(eq("DINGTALK"), eq("EMPLOYEE"), eq("dt-lisi")))
                .thenReturn(Optional.of(mapping));

        DingTalkResignationHandler.Result result =
                handler.handle("dt-lisi", LocalDate.of(2026, 7, 1));

        assertFalse(result.changed(), "重复调用不应再次标记 changed");
        assertEquals(emp.getId(), result.employeeId());
    }

    @Test
    void returnsNotFoundWhenNoLocalEmployeeMatches() {
        TenantContext.setTenantId(7L);
        when(mappings.find(anyString(), anyString(), eq("dt-ghost")))
                .thenReturn(Optional.empty());

        DingTalkResignationHandler.Result result = handler.handle("dt-ghost", LocalDate.now());

        assertFalse(result.changed());
        assertNull(result.employeeId());
        assertEquals("员工未找到", result.message());
    }
}
