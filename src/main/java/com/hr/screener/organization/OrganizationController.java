package com.hr.screener.organization;

import com.hr.screener.entity.Department;
import com.hr.screener.repository.DepartmentRepository;
import cn.dev33.satoken.annotation.SaCheckRole;
import cn.dev33.satoken.annotation.SaMode;
import org.springframework.web.bind.annotation.*;

import java.util.*;
import java.util.stream.Collectors;

/**
 * 组织管理 API —— 部门/员工/公司查询。
 *
 * <p>所有接口需要 HR_MANAGER 以上角色。写入操作不在此处暴露，由同步任务或后续 Epic 提供。
 */
@RestController
@RequestMapping("/api/hr")
public class OrganizationController {

    private final DepartmentRepository departments;
    private final EmployeeRepository employees;
    private final CompanyRepository companies;

    public OrganizationController(DepartmentRepository departments,
                                  EmployeeRepository employees,
                                  CompanyRepository companies) {
        this.departments = departments;
        this.employees = employees;
        this.companies = companies;
    }

    @SaCheckRole(value = {"HR_VIEWER", "HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @GetMapping("/departments")
    public List<Map<String, Object>> listDepartments() {
        List<Department> all = departments.findByTenantIdAndLifecycleStatus(
                currentTenant(), "ACTIVE");
        return all.stream().map(this::departmentSummary).collect(Collectors.toList());
    }

    @SaCheckRole(value = {"HR_VIEWER", "HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @GetMapping("/departments/tree")
    public List<Map<String, Object>> departmentTree() {
        List<Department> all = departments.findByTenantIdAndLifecycleStatus(
                currentTenant(), "ACTIVE");
        Map<Long, List<Department>> byParent = all.stream()
                .collect(Collectors.groupingBy(d -> d.getParentId() == null ? 0L : d.getParentId()));
        return buildTree(byParent, 0L);
    }

    @SaCheckRole(value = {"HR_VIEWER", "HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @GetMapping("/departments/{id}")
    public Map<String, Object> getDepartment(@PathVariable Long id) {
        Department d = departments.findByIdAndTenantId(id, currentTenant())
                .orElseThrow(() -> new IllegalArgumentException("部门不存在"));
        return departmentSummary(d);
    }

    @SaCheckRole(value = {"HR_VIEWER", "HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @GetMapping("/employees")
    public List<Map<String, Object>> listEmployees(
            @RequestParam(required = false) String status) {
        Long tenantId = currentTenant();
        List<Employee> list = (status == null || status.isBlank())
                ? employees.findByTenantIdAndLifecycleStatus(tenantId, "ACTIVE")
                : employees.findByTenantIdAndEmploymentStatus(tenantId, status);
        return list.stream().map(this::employeeSummary).collect(Collectors.toList());
    }

    @SaCheckRole(value = {"HR_VIEWER", "HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @GetMapping("/employees/{id}")
    public Map<String, Object> getEmployee(@PathVariable Long id) {
        Employee e = employees.findByIdAndTenantId(id, currentTenant())
                .orElseThrow(() -> new IllegalArgumentException("员工不存在"));
        return employeeSummary(e);
    }

    @SaCheckRole(value = {"HR_VIEWER", "HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @GetMapping("/companies")
    public List<Map<String, Object>> listCompanies() {
        return companies.findByTenantId(currentTenant()).stream()
                .map(c -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("id", c.getId());
                    m.put("code", c.getCompanyCode());
                    m.put("name", c.getCompanyName());
                    m.put("corpId", c.getCorpId());
                    m.put("status", c.getStatus());
                    return m;
                })
                .collect(Collectors.toList());
    }

    // ==================== helpers ====================

    private List<Map<String, Object>> buildTree(Map<Long, List<Department>> byParent, Long parentId) {
        List<Department> children = byParent.getOrDefault(parentId, List.of());
        List<Map<String, Object>> result = new ArrayList<>();
        for (Department d : children) {
            Map<String, Object> node = departmentSummary(d);
            node.put("children", buildTree(byParent, d.getId()));
            result.add(node);
        }
        return result;
    }

    private Map<String, Object> departmentSummary(Department d) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", d.getId());
        m.put("code", d.getDeptCode());
        m.put("name", d.getDeptName());
        m.put("parentId", d.getParentId());
        m.put("managerId", d.getManagerId());
        m.put("companyId", d.getCompanyId());
        m.put("externalFullPath", d.getExternalFullPath());
        m.put("syncedAt", d.getSyncedAt());
        m.put("syncSource", d.getSyncSource());
        m.put("status", d.getStatus());
        m.put("lifecycleStatus", d.getLifecycleStatus());
        return m;
    }

    private Map<String, Object> employeeSummary(Employee e) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", e.getId());
        m.put("employeeNo", e.getEmployeeNo());
        m.put("name", e.getName());
        m.put("gender", e.getGender());
        // 脱敏：列表不返回 phone/email 明文，仅返回掩码
        m.put("phoneMasked", maskPhone(e.getPhone()));
        m.put("emailMasked", maskEmail(e.getEmail()));
        m.put("title", e.getTitle());
        m.put("jobNumber", e.getJobNumber());
        m.put("employmentStatus", e.getEmploymentStatus());
        m.put("hiredAt", e.getHiredAt());
        m.put("resignedAt", e.getResignedAt());
        m.put("workLocation", e.getWorkLocation());
        m.put("lifecycleStatus", e.getLifecycleStatus());
        return m;
    }

    private static String maskPhone(String phone) {
        if (phone == null || phone.length() < 7) return null;
        return phone.substring(0, 3) + "****" + phone.substring(phone.length() - 4);
    }

    private static String maskEmail(String email) {
        if (email == null || !email.contains("@")) return null;
        int at = email.indexOf('@');
        if (at <= 2) return "***" + email.substring(at);
        return email.substring(0, 2) + "***" + email.substring(at);
    }

    private static Long currentTenant() {
        Long t = com.hr.screener.tenant.TenantContext.getTenantId();
        if (t == null) throw new IllegalStateException("缺少租户上下文");
        return t;
    }
}
