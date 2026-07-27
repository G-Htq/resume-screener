package com.hr.screener.position;

import com.hr.screener.entity.JobRequirement;
import com.hr.screener.repository.JobRepository;
import com.hr.screener.screening.ScreeningRuleSet;
import com.hr.screener.screening.ScreeningRuleSetRepository;
import com.hr.screener.screening.ScreeningRuleSetService;
import com.hr.screener.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 旧岗位（JobRequirement）迁移到 Position + ScreeningRuleSet 测试。
 *
 * <p>核心约束：
 * <ul>
 *   <li>按 jobName 去重生成 Position，position_code = "MIG_" + jobName 哈希前 8 位</li>
 *   <li>同 jobName 多条 JobRequirement 只创建一个 Position，但每条生成一份规则草稿</li>
 *   <li>重复执行 migrateAll 是幂等的：已有 Position 复用，不重复创建</li>
 *   <li>jobName 为空或空白的记录被跳过</li>
 * </ul>
 */
@DataJpaTest(properties = {
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@Import({JobRequirementMigrationService.class, PositionService.class, ScreeningRuleSetService.class})
class JobRequirementMigrationServiceTest {

    @Autowired
    private JobRequirementMigrationService migrationService;

    @Autowired
    private JobRepository jobs;

    @Autowired
    private PositionRepository positions;

    @Autowired
    private ScreeningRuleSetRepository ruleSets;

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @BeforeEach
    void setup() {
        TenantContext.setTenantId(7L);
    }

    @Test
    void migrateAllCreatesPositionAndRuleSetForSingleJob() {
        JobRequirement job = newJob("Java 工程师", "TECH", "本科", 3, "Java,Spring");
        jobs.save(job);

        JobRequirementMigrationService.MigrationReport report = migrationService.migrateAll();

        assertEquals(1, report.totalJobs());
        assertEquals(1, report.positionCreated());
        assertEquals(0, report.positionReused());
        assertEquals(1, report.ruleSetCreated());
        assertEquals(0, report.skipped());

        List<Position> allPositions = positions.findByTenantIdAndLifecycleStatusOrderByPositionCodeAsc(7L, "ACTIVE");
        assertEquals(1, allPositions.size());
        Position p = allPositions.get(0);
        assertEquals("Java 工程师", p.getPositionName());
        assertEquals("TECH", p.getJobFamily());
        assertTrue(p.getPositionCode().startsWith("MIG_"));

        List<ScreeningRuleSet> rules = ruleSets.findByTenantIdAndPositionIdOrderByVersionDesc(7L, p.getId());
        assertEquals(1, rules.size());
        ScreeningRuleSet rule = rules.get(0);
        assertEquals("DRAFT", rule.getStatus());
        assertEquals(1, rule.getVersion());
        assertEquals("本科", rule.getMinEducation());
        assertEquals(3, rule.getMinWorkYears());
        assertEquals("Java,Spring", rule.getMustHaveSkills());
    }

    @Test
    void migrateAllDeduplicatesPositionsByJobName() {
        // 同名岗位两条 JobRequirement
        JobRequirement job1 = newJob("Java 工程师", "TECH", "本科", 3, "Java");
        JobRequirement job2 = newJob("Java 工程师", "TECH", "硕士", 5, "Java,Spring");
        jobs.save(job1);
        jobs.save(job2);

        JobRequirementMigrationService.MigrationReport report = migrationService.migrateAll();

        assertEquals(2, report.totalJobs());
        assertEquals(1, report.positionCreated());
        // 同次迁移内同名岗位从内存缓存命中，不计入 positionReused（仅跨次迁移从 DB 命中才计入）
        assertEquals(0, report.positionReused());
        assertEquals(2, report.ruleSetCreated()); // 每条各生成一份草稿规则

        List<Position> allPositions = positions.findByTenantIdAndLifecycleStatusOrderByPositionCodeAsc(7L, "ACTIVE");
        assertEquals(1, allPositions.size());
    }

    @Test
    void migrateAllIsIdempotentOnSecondRun() {
        JobRequirement job1 = newJob("Java 工程师", "TECH", "本科", 3, "Java");
        JobRequirement job2 = newJob("前端工程师", "TECH", "本科", 2, "Vue");
        jobs.save(job1);
        jobs.save(job2);

        JobRequirementMigrationService.MigrationReport firstRun = migrationService.migrateAll();
        assertEquals(2, firstRun.totalJobs());
        assertEquals(2, firstRun.positionCreated());
        assertEquals(2, firstRun.ruleSetCreated());

        // 第二次迁移：所有 Position 都已存在，全部复用；但规则仍会生成新的 v2 草稿
        JobRequirementMigrationService.MigrationReport secondRun = migrationService.migrateAll();
        assertEquals(2, secondRun.totalJobs());
        assertEquals(0, secondRun.positionCreated());
        assertEquals(2, secondRun.positionReused());
        assertEquals(2, secondRun.ruleSetCreated());
    }

    @Test
    void migrateAllSkipsBlankJobNames() {
        // JobRequirement.jobName 为 nullable=false，无法保存 null，只测试空字符串和空白
        JobRequirement blankName = newJob("", "TECH", "本科", 3, "Java");
        JobRequirement whitespace = newJob("   ", "TECH", "本科", 3, "Java");
        JobRequirement valid = newJob("Java 工程师", "TECH", "本科", 3, "Java");
        jobs.save(blankName);
        jobs.save(whitespace);
        jobs.save(valid);

        JobRequirementMigrationService.MigrationReport report = migrationService.migrateAll();

        assertEquals(3, report.totalJobs());
        assertEquals(2, report.skipped());
        assertEquals(1, report.positionCreated());
        assertEquals(1, report.ruleSetCreated());
    }

    @Test
    void migrateAllMapsJobTypeToJobFamily() {
        JobRequirement tech = newJob("Java 工程师", "TECH", "本科", 3, "Java");
        JobRequirement sales = newJob("销售经理", "SALES", "大专", 1, "客户管理");
        JobRequirement unknown = newJob("神秘岗位", "UNKNOWN_TYPE", "本科", 1, "x");
        jobs.save(tech);
        jobs.save(sales);
        jobs.save(unknown);

        migrationService.migrateAll();

        List<Position> allPositions = positions.findByTenantIdAndLifecycleStatusOrderByPositionCodeAsc(7L, "ACTIVE");
        assertEquals(3, allPositions.size());

        Position techPos = allPositions.stream().filter(p -> p.getPositionName().equals("Java 工程师")).findFirst().orElseThrow();
        Position salesPos = allPositions.stream().filter(p -> p.getPositionName().equals("销售经理")).findFirst().orElseThrow();
        Position unknownPos = allPositions.stream().filter(p -> p.getPositionName().equals("神秘岗位")).findFirst().orElseThrow();

        assertEquals("TECH", techPos.getJobFamily());
        assertEquals("SALES", salesPos.getJobFamily());
        assertEquals("OTHER", unknownPos.getJobFamily()); // 未知类型映射为 OTHER
    }

    @Test
    void migrateAllCopiesAllRequirementFieldsToRuleSet() {
        JobRequirement job = new JobRequirement();
        job.setJobName("测试工程师");
        job.setJobType("TECH");
        job.setMinEducation("硕士");
        job.setPreferredMajors("计算机,软件工程");
        job.setMinWorkYears(5);
        job.setMaxWorkYears(15);
        job.setPreferredFields("互联网,金融");
        job.setMustHaveSkills("Java,Python");
        job.setNiceToHaveSkills("Kubernetes,Docker");
        job.setKeywords("自动化测试");
        job.setMinAge(25);
        job.setMaxAge(40);
        job.setWeightEducation(0.25);
        job.setWeightExperience(0.35);
        job.setWeightSkills(0.30);
        job.setWeightOther(0.10);
        job.setRemarks("关键岗位");
        jobs.save(job);

        migrationService.migrateAll();

        Position p = positions.findByTenantIdAndLifecycleStatusOrderByPositionCodeAsc(7L, "ACTIVE")
                .stream().findFirst().orElseThrow();
        List<ScreeningRuleSet> rules = ruleSets.findByTenantIdAndPositionIdOrderByVersionDesc(7L, p.getId());
        assertEquals(1, rules.size());

        ScreeningRuleSet rule = rules.get(0);
        assertEquals("硕士", rule.getMinEducation());
        assertEquals("计算机,软件工程", rule.getPreferredMajors());
        assertEquals(5, rule.getMinWorkYears());
        assertEquals(15, rule.getMaxWorkYears());
        assertEquals("互联网,金融", rule.getPreferredFields());
        assertEquals("Java,Python", rule.getMustHaveSkills());
        assertEquals("Kubernetes,Docker", rule.getNiceToHaveSkills());
        assertEquals("自动化测试", rule.getKeywords());
        assertEquals(25, rule.getMinAge());
        assertEquals(40, rule.getMaxAge());
        assertEquals(0.25, rule.getWeightEducation(), 0.0001);
        assertEquals(0.35, rule.getWeightExperience(), 0.0001);
        assertEquals(0.30, rule.getWeightSkills(), 0.0001);
        assertEquals(0.10, rule.getWeightOther(), 0.0001);
    }

    @Test
    void migrateAllGeneratesStablePositionCodeForSameJobName() {
        JobRequirement job1 = newJob("Java 工程师", "TECH", "本科", 3, "Java");
        jobs.save(job1);
        migrationService.migrateAll();

        String codeFirstRun = positions.findByTenantIdAndLifecycleStatusOrderByPositionCodeAsc(7L, "ACTIVE")
                .get(0).getPositionCode();

        // 第二次迁移同岗位应复用同一 Position（同一 code）
        JobRequirement job2 = newJob("Java 工程师", "TECH", "硕士", 5, "Java,Spring");
        jobs.save(job2);
        migrationService.migrateAll();

        List<Position> allPositions = positions.findByTenantIdAndLifecycleStatusOrderByPositionCodeAsc(7L, "ACTIVE");
        assertEquals(1, allPositions.size());
        assertEquals(codeFirstRun, allPositions.get(0).getPositionCode());
    }

    @Test
    void migrateAllWithNoJobsReturnsEmptyReport() {
        JobRequirementMigrationService.MigrationReport report = migrationService.migrateAll();
        assertEquals(0, report.totalJobs());
        assertEquals(0, report.positionCreated());
        assertEquals(0, report.positionReused());
        assertEquals(0, report.ruleSetCreated());
        assertEquals(0, report.skipped());
    }

    @Test
    void migrateAllRejectsMissingTenantContext() {
        TenantContext.clear();
        assertThrows(IllegalStateException.class, () -> migrationService.migrateAll());
    }

    @Test
    void migrateAllScopesJobsByTenantId() {
        // 租户 7 的岗位
        JobRequirement job1 = newJob("Java 工程师", "TECH", "本科", 3, "Java");
        jobs.save(job1);

        // 租户 99 的岗位
        TenantContext.setTenantId(99L);
        JobRequirement job2 = newJob("其他租户岗位", "TECH", "本科", 3, "Java");
        jobs.save(job2);
        TenantContext.setTenantId(7L);

        JobRequirementMigrationService.MigrationReport report = migrationService.migrateAll();
        assertEquals(1, report.totalJobs()); // 只看到租户 7 的岗位
        assertEquals(1, report.positionCreated());

        // 租户 99 下的 Position 不应出现在租户 7 的查询中
        List<Position> tenant7Positions = positions.findByTenantIdAndLifecycleStatusOrderByPositionCodeAsc(7L, "ACTIVE");
        assertEquals(1, tenant7Positions.size());
        assertEquals("Java 工程师", tenant7Positions.get(0).getPositionName());
    }

    @Test
    void migratedRuleSetsAreIndependentlyVersionedPerPosition() {
        // 第一次迁移 job1，生成 v1
        JobRequirement job1 = newJob("Java 工程师", "TECH", "本科", 3, "Java");
        jobs.save(job1);
        migrationService.migrateAll();

        // 第二次迁移：migrateAll 处理所有 jobs（含 job1 和新增的 job2），生成 v2 和 v3
        JobRequirement job2 = newJob("Java 工程师", "TECH", "硕士", 5, "Java,Spring");
        jobs.save(job2);
        migrationService.migrateAll();

        Position p = positions.findByTenantIdAndLifecycleStatusOrderByPositionCodeAsc(7L, "ACTIVE")
                .stream().findFirst().orElseThrow();
        List<ScreeningRuleSet> rules = ruleSets.findByTenantIdAndPositionIdOrderByVersionDesc(7L, p.getId());
        // 三次 createDraft 调用：v1（第一次 job1）、v2/v3（第二次 job1+job2）
        assertEquals(3, rules.size());
        assertEquals(3, rules.get(0).getVersion());
        assertEquals(2, rules.get(1).getVersion());
        assertEquals(1, rules.get(2).getVersion());
    }

    private JobRequirement newJob(String name, String type, String edu, int years, String skills) {
        JobRequirement j = new JobRequirement();
        j.setJobName(name);
        j.setJobType(type);
        j.setMinEducation(edu);
        j.setMinWorkYears(years);
        j.setMaxWorkYears(years + 5);
        j.setMustHaveSkills(skills);
        // 权重默认值为 0.2/0.3/0.4/0.1，和为 1.0，符合校验
        return j;
    }
}
