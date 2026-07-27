package com.hr.screener.organization;

import com.hr.screener.tenant.BaseTenantEntity;
import jakarta.persistence.*;

/**
 * 公司主档 —— 多租户顶层组织，钉钉企业通过 corp_id 关联。
 */
@Entity
@Table(name = "hr_company",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_company_tenant_code",
                columnNames = {"tenant_id", "company_code"}))
public class Company extends BaseTenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "company_code", nullable = false, length = 50)
    private String companyCode;

    @Column(name = "company_name", nullable = false, length = 200)
    private String companyName;

    @Column(name = "parent_id")
    private Long parentId;

    @Column(length = 20)
    private String status = "ACTIVE";

    /** 钉钉企业 corp_id（明文，不敏感，用于多企业关联） */
    @Column(name = "corp_id", length = 100)
    private String corpId;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getCompanyCode() { return companyCode; }
    public void setCompanyCode(String companyCode) { this.companyCode = companyCode; }
    public String getCompanyName() { return companyName; }
    public void setCompanyName(String companyName) { this.companyName = companyName; }
    public Long getParentId() { return parentId; }
    public void setParentId(Long parentId) { this.parentId = parentId; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getCorpId() { return corpId; }
    public void setCorpId(String corpId) { this.corpId = corpId; }
}
