package com.hr.screener.screening;

import com.hr.screener.tenant.BaseTenantEntity;
import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * 筛选规则版本集。
 *
 * <p>每次发布生成新 version，已发布（PUBLISHED）规则不可修改，只能 ARCHIVED；
 * 同一岗位同版本唯一；position_id 为空表示通用规则。
 *
 * <p>规则字段与 JobRequirement 对齐，便于后续 E05 从 JobRequirement 迁移到 RuleSet。
 * rule_json 保存扩展规则（自定义字段、AI 提示词等），PostgreSQL 用 JSONB，开发期 H2 用 TEXT。
 */
@Entity
@Table(name = "hr_screening_rule_set",
        uniqueConstraints = @UniqueConstraint(
                name = "hr_screening_rule_set_tenant_pos_ver_key",
                columnNames = {"tenant_id", "position_id", "version"}))
public class ScreeningRuleSet extends BaseTenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** nullable: 通用规则 */
    @Column(name = "position_id")
    private Long positionId;

    @Column(nullable = false)
    private Integer version = 1;

    /** DRAFT/PUBLISHED/ARCHIVED */
    @Column(nullable = false, length = 20)
    private String status = "DRAFT";

    // ===== 学历/经验要求 =====
    @Column(name = "min_education", length = 20)
    private String minEducation;

    @Column(name = "preferred_majors", length = 500)
    private String preferredMajors;

    @Column(name = "min_work_years")
    private Integer minWorkYears = 0;

    @Column(name = "max_work_years")
    private Integer maxWorkYears = 99;

    @Column(name = "preferred_fields", length = 500)
    private String preferredFields;

    // ===== 技能/关键词 =====
    @Column(name = "must_have_skills", length = 1000)
    private String mustHaveSkills;

    @Column(name = "nice_to_have_skills", length = 1000)
    private String niceToHaveSkills;

    @Column(length = 1000)
    private String keywords;

    @Column(name = "min_age")
    private Integer minAge = 18;

    @Column(name = "max_age")
    private Integer maxAge = 65;

    // ===== 权重（0-1，四项之和应为 1.0）=====
    @Column(name = "weight_education")
    private Double weightEducation = 0.20;

    @Column(name = "weight_experience")
    private Double weightExperience = 0.30;

    @Column(name = "weight_skills")
    private Double weightSkills = 0.40;

    @Column(name = "weight_other")
    private Double weightOther = 0.10;

    /** 扩展规则 JSON（PostgreSQL: JSONB; H2: TEXT） */
    @Column(name = "rule_json", columnDefinition = "TEXT")
    private String ruleJson;

    @Column(name = "valid_from")
    private LocalDateTime validFrom;

    @Column(name = "valid_to")
    private LocalDateTime validTo;

    @Column(name = "published_by")
    private Long publishedBy;

    @Column(name = "published_at")
    private LocalDateTime publishedAt;

    @Column(name = "created_by")
    private Long createdBy;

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
    public Integer getVersion() { return version; }
    public void setVersion(Integer version) { this.version = version; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getMinEducation() { return minEducation; }
    public void setMinEducation(String minEducation) { this.minEducation = minEducation; }
    public String getPreferredMajors() { return preferredMajors; }
    public void setPreferredMajors(String preferredMajors) { this.preferredMajors = preferredMajors; }
    public Integer getMinWorkYears() { return minWorkYears; }
    public void setMinWorkYears(Integer minWorkYears) { this.minWorkYears = minWorkYears; }
    public Integer getMaxWorkYears() { return maxWorkYears; }
    public void setMaxWorkYears(Integer maxWorkYears) { this.maxWorkYears = maxWorkYears; }
    public String getPreferredFields() { return preferredFields; }
    public void setPreferredFields(String preferredFields) { this.preferredFields = preferredFields; }
    public String getMustHaveSkills() { return mustHaveSkills; }
    public void setMustHaveSkills(String mustHaveSkills) { this.mustHaveSkills = mustHaveSkills; }
    public String getNiceToHaveSkills() { return niceToHaveSkills; }
    public void setNiceToHaveSkills(String niceToHaveSkills) { this.niceToHaveSkills = niceToHaveSkills; }
    public String getKeywords() { return keywords; }
    public void setKeywords(String keywords) { this.keywords = keywords; }
    public Integer getMinAge() { return minAge; }
    public void setMinAge(Integer minAge) { this.minAge = minAge; }
    public Integer getMaxAge() { return maxAge; }
    public void setMaxAge(Integer maxAge) { this.maxAge = maxAge; }
    public Double getWeightEducation() { return weightEducation; }
    public void setWeightEducation(Double weightEducation) { this.weightEducation = weightEducation; }
    public Double getWeightExperience() { return weightExperience; }
    public void setWeightExperience(Double weightExperience) { this.weightExperience = weightExperience; }
    public Double getWeightSkills() { return weightSkills; }
    public void setWeightSkills(Double weightSkills) { this.weightSkills = weightSkills; }
    public Double getWeightOther() { return weightOther; }
    public void setWeightOther(Double weightOther) { this.weightOther = weightOther; }
    public String getRuleJson() { return ruleJson; }
    public void setRuleJson(String ruleJson) { this.ruleJson = ruleJson; }
    public LocalDateTime getValidFrom() { return validFrom; }
    public void setValidFrom(LocalDateTime validFrom) { this.validFrom = validFrom; }
    public LocalDateTime getValidTo() { return validTo; }
    public void setValidTo(LocalDateTime validTo) { this.validTo = validTo; }
    public Long getPublishedBy() { return publishedBy; }
    public void setPublishedBy(Long publishedBy) { this.publishedBy = publishedBy; }
    public LocalDateTime getPublishedAt() { return publishedAt; }
    public void setPublishedAt(LocalDateTime publishedAt) { this.publishedAt = publishedAt; }
    public Long getCreatedBy() { return createdBy; }
    public void setCreatedBy(Long createdBy) { this.createdBy = createdBy; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
}
