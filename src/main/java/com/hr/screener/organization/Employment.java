package com.hr.screener.organization;

import com.hr.screener.tenant.BaseTenantEntity;
import jakarta.persistence.*;

import java.time.LocalDate;

/**
 * 任职历史档案（append-only）。
 *
 * <p>end_date 为空表示当前在职；离职/转岗后写入新行，旧行 end_date 关闭。
 * 与 hr_employee_department 的区别：后者是当前快照，本表是历史档案。
 */
@Entity
@Table(name = "hr_employment")
public class Employment extends BaseTenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "employee_id", nullable = false)
    private Long employeeId;

    @Column(name = "department_id")
    private Long departmentId;

    @Column(name = "position_name", length = 100)
    private String positionName;

    /** FULL_TIME / PART_TIME / INTERN / OUTSOURCED */
    @Column(name = "employee_type", length = 20)
    private String employeeType = "FULL_TIME";

    @Column(name = "is_primary", nullable = false)
    private boolean primary;

    @Column(name = "start_date")
    private LocalDate startDate;

    @Column(name = "end_date")
    private LocalDate endDate;

    /** 离职/转岗原因 */
    @Column(length = 200)
    private String reason;

    /** ACTIVE / DELETED */
    @Column(name = "lifecycle_status", length = 20, nullable = false)
    private String lifecycleStatus = "ACTIVE";

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getEmployeeId() { return employeeId; }
    public void setEmployeeId(Long employeeId) { this.employeeId = employeeId; }
    public Long getDepartmentId() { return departmentId; }
    public void setDepartmentId(Long departmentId) { this.departmentId = departmentId; }
    public String getPositionName() { return positionName; }
    public void setPositionName(String positionName) { this.positionName = positionName; }
    public String getEmployeeType() { return employeeType; }
    public void setEmployeeType(String employeeType) { this.employeeType = employeeType; }
    public boolean isPrimary() { return primary; }
    public void setPrimary(boolean primary) { this.primary = primary; }
    public LocalDate getStartDate() { return startDate; }
    public void setStartDate(LocalDate startDate) { this.startDate = startDate; }
    public LocalDate getEndDate() { return endDate; }
    public void setEndDate(LocalDate endDate) { this.endDate = endDate; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public String getLifecycleStatus() { return lifecycleStatus; }
    public void setLifecycleStatus(String lifecycleStatus) { this.lifecycleStatus = lifecycleStatus; }
}
