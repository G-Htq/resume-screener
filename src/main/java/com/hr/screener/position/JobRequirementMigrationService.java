package com.hr.screener.position;

import com.hr.screener.entity.JobRequirement;
import com.hr.screener.repository.JobRepository;
import com.hr.screener.screening.ScreeningRuleSet;
import com.hr.screener.screening.ScreeningRuleSetService;
import com.hr.screener.tenant.TenantContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 旧岗位（JobRequirement）迁移到新模型 Position + ScreeningRuleSet。
 *
 * <p>策略：
 * <ul>
 *   <li>按 (tenantId, jobName) 去重生成 Position，position_code = "MIG_" + jobName 哈希前 8 位</li>
 *   <li>每个 JobRequirement 的学历/经验/技能/权重迁移为对应 Position 的 v1 草稿规则</li>
 *   <li>迁移完成后 JobRequirement.active 保持不变，由人工切换读路径</li>
 *   <li>支持重复执行：同 jobName 第二次迁移复用已有 Position</li>
 * </ul>
 */
@Service
public class JobRequirementMigrationService {

    private static final Logger log = LoggerFactory.getLogger(JobRequirementMigrationService.class);

    private final JobRepository jobs;
    private final PositionRepository positions;
    private final PositionService positionService;
    private final ScreeningRuleSetService ruleSetService;

    public JobRequirementMigrationService(JobRepository jobs,
                                          PositionRepository positions,
                                          PositionService positionService,
                                          ScreeningRuleSetService ruleSetService) {
        this.jobs = jobs;
        this.positions = positions;
        this.positionService = positionService;
        this.ruleSetService = ruleSetService;
    }

    @Transactional
    public MigrationReport migrateAll() {
        Long tenantId = requireTenant();
        List<JobRequirement> all = jobs.findByTenantId(tenantId);
        int positionCreated = 0;
        int positionReused = 0;
        int ruleSetCreated = 0;
        int skipped = 0;
        Map<String, Long> nameToPositionId = new HashMap<>();
        for (JobRequirement job : all) {
            if (job.getJobName() == null || job.getJobName().isBlank()) {
                skipped++;
                continue;
            }
            String key = job.getJobName().trim();
            Long positionId = nameToPositionId.get(key);
            if (positionId == null) {
                // 查找或创建 Position
                String code = generateCode(key);
                Optional<Position> existing = positions.findByTenantIdAndPositionCode(tenantId, code);
                if (existing.isPresent()) {
                    positionId = existing.get().getId();
                    positionReused++;
                } else {
                    Position created = positionService.create(code, key, mapJobType(job.getJobType()),
                            null, job.getRemarks());
                    positionId = created.getId();
                    positionCreated++;
                }
                nameToPositionId.put(key, positionId);
            }
            // 生成 v1 草稿规则
            ScreeningRuleSet rule = buildRuleFromJob(positionId, job);
            ruleSetService.createDraft(rule);
            ruleSetCreated++;
        }
        log.info("JobRequirement 迁移完成：tenantId={}, jobs={}, positionCreated={}, positionReused={}, ruleSetCreated={}, skipped={}",
                tenantId, all.size(), positionCreated, positionReused, ruleSetCreated, skipped);
        return new MigrationReport(all.size(), positionCreated, positionReused, ruleSetCreated, skipped);
    }

    private ScreeningRuleSet buildRuleFromJob(Long positionId, JobRequirement job) {
        ScreeningRuleSet rule = new ScreeningRuleSet();
        rule.setPositionId(positionId);
        rule.setMinEducation(job.getMinEducation());
        rule.setPreferredMajors(job.getPreferredMajors());
        rule.setMinWorkYears(job.getMinWorkYears());
        rule.setMaxWorkYears(job.getMaxWorkYears());
        rule.setPreferredFields(job.getPreferredFields());
        rule.setMustHaveSkills(job.getMustHaveSkills());
        rule.setNiceToHaveSkills(job.getNiceToHaveSkills());
        rule.setKeywords(job.getKeywords());
        rule.setMinAge(job.getMinAge());
        rule.setMaxAge(job.getMaxAge());
        rule.setWeightEducation(job.getWeightEducation());
        rule.setWeightExperience(job.getWeightExperience());
        rule.setWeightSkills(job.getWeightSkills());
        rule.setWeightOther(job.getWeightOther());
        rule.setCreatedBy(job.getManpowerPlanId() == null ? null : 0L);
        return rule;
    }

    private String mapJobType(String jobType) {
        if (jobType == null) return "OTHER";
        return switch (jobType) {
            case "TECH" -> "TECH";
            case "SALES" -> "SALES";
            case "MANAGEMENT" -> "MANAGEMENT";
            case "ADMIN" -> "ADMIN";
            case "MEDICAL" -> "MEDICAL";
            case "FINANCE" -> "FINANCE";
            default -> "OTHER";
        };
    }

    /** 生成稳定编码：MIG_ + jobName 的 SHA-256 前 8 位（16 进制） */
    private String generateCode(String jobName) {
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            byte[] bytes = md.digest(jobName.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder("MIG_");
            for (int i = 0; i < 4; i++) sb.append(String.format("%02x", bytes[i]));
            return sb.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            return "MIG_" + Math.abs(jobName.hashCode());
        }
    }

    private Long requireTenant() {
        Long tenantId = TenantContext.getTenantId();
        if (tenantId == null) throw new IllegalStateException("缺少租户上下文");
        return tenantId;
    }

    public record MigrationReport(int totalJobs, int positionCreated, int positionReused,
                                   int ruleSetCreated, int skipped) { }
}
