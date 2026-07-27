package com.hr.screener.integration.connector.dingtalk;

import cn.dev33.satoken.stp.StpUtil;
import com.hr.screener.entity.SysUser;
import com.hr.screener.integration.service.ExternalRecordMappingService;
import com.hr.screener.organization.Employee;
import com.hr.screener.organization.EmployeeRepository;
import com.hr.screener.organization.Employment;
import com.hr.screener.organization.EmploymentRepository;
import com.hr.screener.repository.SysUserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * 钉钉离职事件处理 —— 文档第 8 节"钉钉离职事件立即禁用本地账号、撤销会话、转交待办和回收数据范围"。
 *
 * <p>处理流程：
 * <ol>
 *   <li>通过 external_record_mapping 找到本地员工</li>
 *   <li>标记 hr_employee.employment_status = RESIGNED，resigned_at = 离职日期</li>
 *   <li>关闭 hr_employment.end_date（append-only 表，不删除）</li>
 *   <li>匹配 sys_user（按 phone/email/employee_no），status = DISABLED</li>
 *   <li>调用 StpUtil.logout 强制下线</li>
 *   <li>写日志（审计表由 E09 元数据权限 Epic 统一建）</li>
 * </ol>
 */
@Service
public class DingTalkResignationHandler {

    private static final Logger log = LoggerFactory.getLogger(DingTalkResignationHandler.class);
    public static final String CONNECTOR = "DINGTALK";
    public static final String OBJECT_EMPLOYEE = "EMPLOYEE";

    private final EmployeeRepository employees;
    private final EmploymentRepository employments;
    private final SysUserRepository sysUsers;
    private final ExternalRecordMappingService mappings;

    public DingTalkResignationHandler(EmployeeRepository employees,
                                      EmploymentRepository employments,
                                      SysUserRepository sysUsers,
                                      ExternalRecordMappingService mappings) {
        this.employees = employees;
        this.employments = employments;
        this.sysUsers = sysUsers;
        this.mappings = mappings;
    }

    /**
     * 处理一个离职事件。幂等：重复调用不会重复关闭任职。
     *
     * @return 处理结果（员工ID/是否更新/匹配到的sys_user.id）
     */
    @Transactional
    public Result handle(String dingtalkUserId, LocalDate resignDate) {
        Optional<Employee> opt = findByDingTalkUserId(dingtalkUserId);
        if (opt.isEmpty()) {
            log.warn("钉钉离职事件未匹配到本地员工：userid={}", dingtalkUserId);
            return new Result(null, false, null, "员工未找到");
        }
        Employee emp = opt.get();
        boolean changed = false;

        if (!"RESIGNED".equals(emp.getEmploymentStatus())) {
            emp.setEmploymentStatus("RESIGNED");
            if (resignDate != null) {
                emp.setResignedAt(resignDate);
            }
            employees.save(emp);
            changed = true;
        }

        // 关闭所有未关闭任职
        List<Employment> active = employments.findByTenantIdAndEmployeeIdAndEndDateIsNull(
                emp.getTenantId(), emp.getId());
        LocalDate closeDate = resignDate != null ? resignDate : LocalDate.now();
        for (Employment e : active) {
            e.setEndDate(closeDate);
            e.setReason("DINGTALK_RESIGNED");
            employments.save(e);
        }

        // 匹配并禁用 sys_user
        Long disabledUserId = null;
        Optional<SysUser> sysUserOpt = matchSysUser(emp);
        if (sysUserOpt.isPresent()) {
            SysUser sysUser = sysUserOpt.get();
            if (!"DISABLED".equals(sysUser.getStatus())) {
                sysUser.setStatus("DISABLED");
                sysUsers.save(sysUser);
                disabledUserId = sysUser.getId();
                // 撤销 Sa-Token 会话
                try {
                    StpUtil.logout(sysUser.getId());
                } catch (Exception e) {
                    log.warn("撤销 Sa-Token 会话失败：sysUserId={}", sysUser.getId(), e);
                }
                log.info("钉钉离职处理：已禁用 sys_user 并撤销会话，sysUserId={}, employeeId={}, userid={}",
                        sysUser.getId(), emp.getId(), dingtalkUserId);
            }
        }

        if (changed) {
            log.info("钉钉离职处理完成：employeeId={}, userid={}, resignDate={}",
                    emp.getId(), dingtalkUserId, resignDate);
        }
        return new Result(emp.getId(), changed, disabledUserId, "OK");
    }

    private Optional<Employee> findByDingTalkUserId(String dingtalkUserId) {
        // 优先通过 mapping 查询（同步任务建立的权威映射）
        return mappings.find(CONNECTOR, OBJECT_EMPLOYEE, dingtalkUserId)
                .map(m -> employees.findByIdAndTenantId(m.getLocalId(), m.getTenantId()))
                .orElseGet(() -> {
                    // fallback：直接查 dingtalk_user_id 字段（手动创建的员工）
                    return employees.findByTenantIdAndDingtalkUserId(
                            currentTenant(), dingtalkUserId);
                });
    }

    private Optional<SysUser> matchSysUser(Employee emp) {
        Long tenantId = emp.getTenantId();
        if (tenantId == null) return Optional.empty();
        List<SysUser> tenantUsers = sysUsers.findByTenantId(tenantId);
        // 1. 按 phone 精确匹配（明文，仅 sys_user.phone 是明文，hr_employee.phone 已加密）
        //    跳过：本地员工 phone 是加密的，无法直接比较。改为按 username=工号匹配。
        // 2. 按 username = employee_no 匹配
        if (emp.getEmployeeNo() != null && !emp.getEmployeeNo().isBlank()) {
            for (SysUser u : tenantUsers) {
                if (emp.getEmployeeNo().equals(u.getUsername())) {
                    return Optional.of(u);
                }
            }
        }
        // 3. 按 real_name = name 模糊匹配（最后兜底，可能多个同名）
        if (emp.getName() != null) {
            for (SysUser u : tenantUsers) {
                if (emp.getName().equals(u.getRealName())) {
                    return Optional.of(u);
                }
            }
        }
        return Optional.empty();
    }

    private Long currentTenant() {
        return com.hr.screener.tenant.TenantContext.getTenantId();
    }

    public record Result(Long employeeId, boolean changed, Long disabledSysUserId, String message) { }
}
