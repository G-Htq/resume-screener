package com.hr.screener.entity;

import com.hr.screener.tenant.BaseTenantEntity;
import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * 部门实体
 *
 * <p>历史字段（deptCode/deptName/parentId/managerId/status）保留，V11 追加：
 * company_id（公司归属）、external_full_path/external_parent_id/external_status（钉钉外部状态）、
 * synced_at/sync_source（同步状态）、lifecycle_status（生命周期）。
 */
@Entity
@Table(name = "hr_department")
public class Department extends BaseTenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 50)
    private String deptCode;

    @Column(nullable = false, length = 100)
    private String deptName;

    private Long parentId;

    private Long managerId;

    @Column(length = 20)
    private String status = "ACTIVE";

    // ===== V11 扩展列 =====
    @Column(name = "company_id")
    private Long companyId;

    /** 钉钉完整部门路径，例如 "集团/技术研发部/后端组" */
    @Column(name = "external_full_path", length = 500)
    private String externalFullPath;

    /** 钉钉父部门ID（外部ID字符串） */
    @Column(name = "external_parent_id", length = 100)
    private String externalParentId;

    /** 钉钉原始状态，例如 "ACTIVE"/"DISABLED" */
    @Column(name = "external_status", length = 20)
    private String externalStatus;

    /** 最后一次外部同步时间 */
    @Column(name = "synced_at")
    private LocalDateTime syncedAt;

    /** 同步来源：DINGTALK/MANUAL/SYSTEM */
    @Column(name = "sync_source", length = 20)
    private String syncSource;

    /** 生命周期状态：ACTIVE/DELETED */
    @Column(name = "lifecycle_status", length = 20)
    private String lifecycleStatus = "ACTIVE";

    // Getters and Setters
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getDeptCode() { return deptCode; }
    public void setDeptCode(String deptCode) { this.deptCode = deptCode; }
    public String getDeptName() { return deptName; }
    public void setDeptName(String deptName) { this.deptName = deptName; }
    public Long getParentId() { return parentId; }
    public void setParentId(Long parentId) { this.parentId = parentId; }
    public Long getManagerId() { return managerId; }
    public void setManagerId(Long managerId) { this.managerId = managerId; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public Long getCompanyId() { return companyId; }
    public void setCompanyId(Long companyId) { this.companyId = companyId; }
    public String getExternalFullPath() { return externalFullPath; }
    public void setExternalFullPath(String externalFullPath) { this.externalFullPath = externalFullPath; }
    public String getExternalParentId() { return externalParentId; }
    public void setExternalParentId(String externalParentId) { this.externalParentId = externalParentId; }
    public String getExternalStatus() { return externalStatus; }
    public void setExternalStatus(String externalStatus) { this.externalStatus = externalStatus; }
    public LocalDateTime getSyncedAt() { return syncedAt; }
    public void setSyncedAt(LocalDateTime syncedAt) { this.syncedAt = syncedAt; }
    public String getSyncSource() { return syncSource; }
    public void setSyncSource(String syncSource) { this.syncSource = syncSource; }
    public String getLifecycleStatus() { return lifecycleStatus; }
    public void setLifecycleStatus(String lifecycleStatus) { this.lifecycleStatus = lifecycleStatus; }
}