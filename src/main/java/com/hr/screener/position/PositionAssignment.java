package com.hr.screener.position;

import com.hr.screener.tenant.BaseTenantEntity;
import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * 岗位-部门分配关系。
 *
 * <p>表达"研发部拥有 Java 工程师岗位"，可设默认编制数 headcount_default。
 * 同一岗位可分配到多个部门，同一部门可有多个岗位。
 */
@Entity
@Table(name = "hr_position_assignment",
        uniqueConstraints = @UniqueConstraint(
                name = "hr_position_assignment_tenant_pos_dept_key",
                columnNames = {"tenant_id", "position_id", "department_id"}))
public class PositionAssignment extends BaseTenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "position_id", nullable = false)
    private Long positionId;

    @Column(name = "department_id", nullable = false)
    private Long departmentId;

    @Column(name = "headcount_default", nullable = false)
    private Integer headcountDefault = 1;

    @Column(name = "lifecycle_status", nullable = false, length = 20)
    private String lifecycleStatus = "ACTIVE";

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
        this.updatedAt = this.createdAt;
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getPositionId() { return positionId; }
    public void setPositionId(Long positionId) { this.positionId = positionId; }
    public Long getDepartmentId() { return departmentId; }
    public void setDepartmentId(Long departmentId) { this.departmentId = departmentId; }
    public Integer getHeadcountDefault() { return headcountDefault; }
    public void setHeadcountDefault(Integer headcountDefault) { this.headcountDefault = headcountDefault; }
    public String getLifecycleStatus() { return lifecycleStatus; }
    public void setLifecycleStatus(String lifecycleStatus) { this.lifecycleStatus = lifecycleStatus; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
}
