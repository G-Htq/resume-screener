package com.hr.screener.position;

import com.hr.screener.tenant.BaseTenantEntity;
import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * 统一岗位主档。
 *
 * <p>一个 Position 是"全公司共享的职务定义"，不绑定部门；
 * 部门通过 {@link PositionAssignment} 关联到岗位。
 *
 * <p>position_code 发布后不可修改；停用只能改 lifecycle_status，不能删除。
 */
@Entity
@Table(name = "hr_position",
        uniqueConstraints = @UniqueConstraint(
                name = "hr_position_tenant_code_key",
                columnNames = {"tenant_id", "position_code"}))
public class Position extends BaseTenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "position_code", nullable = false, length = 50)
    private String positionCode;

    @Column(name = "position_name", nullable = false, length = 100)
    private String positionName;

    /** TECH/SALES/MANAGEMENT/ADMIN/MEDICAL/FINANCE/OTHER */
    @Column(name = "job_family", length = 20)
    private String jobFamily;

    /** P1/P2/.../M1/M2/... */
    @Column(length = 20)
    private String level;

    @Column(length = 1000)
    private String description;

    /** ACTIVE/DELETED */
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

    // Getters & Setters
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getPositionCode() { return positionCode; }
    public void setPositionCode(String positionCode) { this.positionCode = positionCode; }
    public String getPositionName() { return positionName; }
    public void setPositionName(String positionName) { this.positionName = positionName; }
    public String getJobFamily() { return jobFamily; }
    public void setJobFamily(String jobFamily) { this.jobFamily = jobFamily; }
    public String getLevel() { return level; }
    public void setLevel(String level) { this.level = level; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public String getLifecycleStatus() { return lifecycleStatus; }
    public void setLifecycleStatus(String lifecycleStatus) { this.lifecycleStatus = lifecycleStatus; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
}
