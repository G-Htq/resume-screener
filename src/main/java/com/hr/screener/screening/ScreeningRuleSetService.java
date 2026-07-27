package com.hr.screener.screening;

import com.hr.screener.position.PositionRepository;
import com.hr.screener.tenant.TenantContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * 筛选规则版本发布服务。
 *
 * <p>核心约束：
 * <ul>
 *   <li>同一岗位（或通用规则）每次发布生成新 version，version 单调递增</li>
 *   <li>已发布（PUBLISHED）规则不可修改，只能 ARCHIVED；新建草稿只能基于已发布规则复制</li>
 *   <li>同岗位同时只能有一个 PUBLISHED 规则；新版本发布时旧版本自动 ARCHIVED</li>
 *   <li>权重四项之和必须为 1.0（误差 0.001 内）</li>
 * </ul>
 */
@Service
public class ScreeningRuleSetService {

    private static final double WEIGHT_SUM_TOLERANCE = 0.001;

    private final ScreeningRuleSetRepository ruleSets;
    private final PositionRepository positions;

    public ScreeningRuleSetService(ScreeningRuleSetRepository ruleSets,
                                   PositionRepository positions) {
        this.ruleSets = ruleSets;
        this.positions = positions;
    }

    /**
     * 创建草稿规则。若同岗位已有 PUBLISHED 规则，新草稿 version = maxVersion + 1；
     * 否则 version = 1。
     */
    @Transactional
    public ScreeningRuleSet createDraft(ScreeningRuleSet input) {
        Long tenantId = requireTenant();
        validateWeights(input);
        if (input.getPositionId() != null) {
            positions.findByIdAndTenantId(input.getPositionId(), tenantId)
                    .orElseThrow(() -> new IllegalArgumentException("岗位不存在"));
        }
        Integer maxVersion = input.getPositionId() == null
                ? ruleSets.findMaxVersionForGeneric(tenantId)
                : ruleSets.findMaxVersionByTenantAndPosition(tenantId, input.getPositionId());
        int nextVersion = (maxVersion == null ? 0 : maxVersion) + 1;
        input.setVersion(nextVersion);
        input.setStatus("DRAFT");
        return ruleSets.save(input);
    }

    /**
     * 发布草稿规则。同岗位旧 PUBLISHED 自动 ARCHIVED。
     */
    @Transactional
    public ScreeningRuleSet publish(Long ruleSetId, Long publishedBy) {
        Long tenantId = requireTenant();
        ScreeningRuleSet rule = ruleSets.findByIdAndTenantId(ruleSetId, tenantId)
                .orElseThrow(() -> new IllegalArgumentException("规则不存在"));
        if (!"DRAFT".equals(rule.getStatus())) {
            throw new IllegalStateException("只有草拟状态的规则可以发布，当前=" + rule.getStatus());
        }
        validateWeights(rule);
        // 归档同岗位已发布规则
        List<ScreeningRuleSet> published = rule.getPositionId() == null
                ? ruleSets.findByTenantIdAndPositionIdIsNullAndStatusOrderByVersionDesc(tenantId, "PUBLISHED")
                : ruleSets.findByTenantIdAndPositionIdAndStatusOrderByVersionDesc(
                        tenantId, rule.getPositionId(), "PUBLISHED");
        for (ScreeningRuleSet old : published) {
            old.setStatus("ARCHIVED");
            old.setValidTo(LocalDateTime.now());
            ruleSets.save(old);
        }
        rule.setStatus("PUBLISHED");
        rule.setPublishedBy(publishedBy);
        rule.setPublishedAt(LocalDateTime.now());
        rule.setValidFrom(LocalDateTime.now());
        return ruleSets.save(rule);
    }

    @Transactional
    public ScreeningRuleSet archive(Long ruleSetId) {
        Long tenantId = requireTenant();
        ScreeningRuleSet rule = ruleSets.findByIdAndTenantId(ruleSetId, tenantId)
                .orElseThrow(() -> new IllegalArgumentException("规则不存在"));
        if ("ARCHIVED".equals(rule.getStatus())) {
            return rule; // 幂等
        }
        if (!"PUBLISHED".equals(rule.getStatus())) {
            throw new IllegalStateException("只有已发布的规则可以归档，当前=" + rule.getStatus());
        }
        rule.setStatus("ARCHIVED");
        rule.setValidTo(LocalDateTime.now());
        return ruleSets.save(rule);
    }

    /**
     * 删除草稿。已发布或已归档的规则不能删除。
     */
    @Transactional
    public void deleteDraft(Long ruleSetId) {
        Long tenantId = requireTenant();
        ScreeningRuleSet rule = ruleSets.findByIdAndTenantId(ruleSetId, tenantId)
                .orElseThrow(() -> new IllegalArgumentException("规则不存在"));
        if (!"DRAFT".equals(rule.getStatus())) {
            throw new IllegalStateException("只有草拟状态的规则可以删除，当前=" + rule.getStatus());
        }
        ruleSets.delete(rule);
    }

    @Transactional(readOnly = true)
    public Optional<ScreeningRuleSet> findActivePublishedByPosition(Long positionId) {
        Long tenantId = requireTenant();
        return ruleSets.findActivePublishedByPosition(tenantId, positionId);
    }

    @Transactional(readOnly = true)
    public List<ScreeningRuleSet> listByPosition(Long positionId) {
        Long tenantId = requireTenant();
        return ruleSets.findByTenantIdAndPositionIdOrderByVersionDesc(tenantId, positionId);
    }

    @Transactional(readOnly = true)
    public List<ScreeningRuleSet> listGeneric() {
        Long tenantId = requireTenant();
        return ruleSets.findByTenantIdAndPositionIdIsNullAndStatusOrderByVersionDesc(
                tenantId, "PUBLISHED");
    }

    private void validateWeights(ScreeningRuleSet rule) {
        double sum = nz(rule.getWeightEducation()) + nz(rule.getWeightExperience())
                + nz(rule.getWeightSkills()) + nz(rule.getWeightOther());
        if (Math.abs(sum - 1.0) > WEIGHT_SUM_TOLERANCE) {
            throw new IllegalArgumentException("权重之和必须为 1.0，当前=" + sum);
        }
    }

    private static double nz(Double v) {
        return v == null ? 0.0 : v;
    }

    private Long requireTenant() {
        Long tenantId = TenantContext.getTenantId();
        if (tenantId == null) throw new IllegalStateException("缺少租户上下文");
        return tenantId;
    }
}
