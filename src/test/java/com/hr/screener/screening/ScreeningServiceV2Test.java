package com.hr.screener.screening;

import com.hr.screener.candidate.CandidatePosition;
import com.hr.screener.candidate.CandidatePositionRepository;
import com.hr.screener.candidate.ResumeV2;
import com.hr.screener.candidate.ResumeV2Repository;
import com.hr.screener.llm.MultiLlmService;
import com.hr.screener.position.Position;
import com.hr.screener.position.PositionRepository;
import com.hr.screener.security.SensitiveDataSanitizer;
import com.hr.screener.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 智能筛选 V2 服务测试。
 *
 * <p>覆盖：
 * <ul>
 *   <li>分项评分与加权总分计算</li>
 *   <li>推荐等级分类边界</li>
 *   <li>证据/风险 JSON 解析</li>
 *   <li>关键词匹配</li>
 *   <li>规则集解析（岗位规则 -> 通用规则 -> null）</li>
 *   <li>幂等：同 rule_set_version 重复筛选不重复调 LLM</li>
 *   <li>规则版本变化产生新记录</li>
 *   <li>状态机推进 SCREENING -> SCREENED</li>
 *   <li>SHORTLIST 阈值过滤</li>
 *   <li>跨租户隔离</li>
 * </ul>
 */
@DataJpaTest(properties = {
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@Import({ScreeningServiceV2.class, SensitiveDataSanitizer.class})
@ActiveProfiles("test")
class ScreeningServiceV2Test {

    @Autowired
    private ScreeningServiceV2 screeningService;

    @Autowired
    private ScreeningResultV2Repository results;

    @Autowired
    private ScreeningRuleSetRepository ruleSets;

    @Autowired
    private ResumeV2Repository resumes;

    @Autowired
    private CandidatePositionRepository candidatePositions;

    @Autowired
    private SensitiveDataSanitizer sanitizer;

    @Autowired
    private PositionRepository positions;

    @MockBean
    private MultiLlmService multiLlmService;

    private Long positionId;
    private Long resumeV2Id;
    private ScreeningRuleSet publishedRule;

    @BeforeEach
    void setup() {
        TenantContext.setTenantId(7L);
        Position p = new Position();
        p.setPositionCode("P-001");
        p.setPositionName("Java 工程师");
        p.setJobFamily("TECH");
        p.setLifecycleStatus("ACTIVE");
        positionId = positions.save(p).getId();

        ResumeV2 r = new ResumeV2();
        r.setCandidateId(1L);
        r.setResumeVersion(1);
        r.setFileName("resume.pdf");
        r.setParseStatus("PARSED");
        r.setExtractedName("张三");
        r.setExtractedEducation("本科");
        r.setExtractedWorkYears(5.0);
        r.setExtractedSkills("Java,Spring,MySQL");
        r.setSelfEvaluation("5 年后端开发经验");
        r.setRawText("张三，本科，5 年 Java 后端开发经验，熟练 Spring 和 MySQL。");
        resumeV2Id = resumes.save(r).getId();

        // 发布一条岗位规则
        ScreeningRuleSet draft = new ScreeningRuleSet();
        draft.setPositionId(positionId);
        draft.setMinEducation("本科");
        draft.setMinWorkYears(3);
        draft.setMaxWorkYears(10);
        draft.setMustHaveSkills("Java,Spring");
        draft.setNiceToHaveSkills("MySQL,Redis");
        draft.setKeywords("Java,后端");
        draft.setWeightEducation(0.2);
        draft.setWeightExperience(0.3);
        draft.setWeightSkills(0.4);
        draft.setWeightOther(0.1);
        draft.setStatus("PUBLISHED");
        draft.setVersion(1);
        publishedRule = ruleSets.save(draft);
    }

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    // ===== applyLlmResult 单元测试（不调 LLM） =====

    @Test
    void applyLlmResult_calculatesWeightedTotalScore() {
        String llmJson = """
                {
                  "education_score": 80,
                  "experience_score": 70,
                  "skills_score": 90,
                  "other_score": 60,
                  "matched_skills": "Java,Spring",
                  "missing_skills": "Redis",
                  "highlights": "5年经验",
                  "concerns": "学历本科",
                  "summary": "匹配良好",
                  "evidence": [{"dimension":"education","fact":"本科","score":80}],
                  "risks": [{"level":"LOW","desc":"无管理经验"}]
                }
                """;
        ResumeV2 r = resumes.findById(resumeV2Id).orElseThrow();
        ScreeningResultV2 result = screeningService.applyLlmResult(
                7L, resumeV2Id, positionId, publishedRule.getId(), 1,
                "mimo", "hash-123", llmJson, r, publishedRule);

        assertEquals(80, result.getEducationScore());
        assertEquals(70, result.getExperienceScore());
        assertEquals(90, result.getSkillsScore());
        assertEquals(60, result.getOtherScore());
        // total = 80*0.2 + 70*0.3 + 90*0.4 + 60*0.1 = 16 + 21 + 36 + 6 = 79
        assertEquals(79, result.getTotalScore());
        assertEquals("RECOMMEND", result.getRecommendation());
        assertEquals("mimo", result.getLlmProvider());
        assertEquals("hash-123", result.getLlmRequestHash());
        assertEquals(llmJson, result.getRawLlmResponse());
        assertEquals("AUTO", result.getReviewStatus());
        assertNotNull(result.getEvidence());
        assertNotNull(result.getRisks());
    }

    @Test
    void classifyRecommendation_boundaryValues() {
        assertEquals("STRONG_RECOMMEND", screeningService.classifyRecommendation(90));
        assertEquals("STRONG_RECOMMEND", screeningService.classifyRecommendation(100));
        assertEquals("RECOMMEND", screeningService.classifyRecommendation(75));
        assertEquals("RECOMMEND", screeningService.classifyRecommendation(89));
        assertEquals("PENDING", screeningService.classifyRecommendation(60));
        assertEquals("PENDING", screeningService.classifyRecommendation(74));
        assertEquals("NOT_RECOMMEND", screeningService.classifyRecommendation(59));
        assertEquals("NOT_RECOMMEND", screeningService.classifyRecommendation(0));
    }

    @Test
    void applyLlmResult_clampsScoresOutOfRange() {
        String llmJson = """
                {"education_score":150,"experience_score":-10,"skills_score":200,"other_score":50}
                """;
        ResumeV2 r = resumes.findById(resumeV2Id).orElseThrow();
        ScreeningResultV2 result = screeningService.applyLlmResult(
                7L, resumeV2Id, positionId, publishedRule.getId(), 1,
                "mimo", "h", llmJson, r, publishedRule);
        assertEquals(100, result.getEducationScore());
        assertEquals(0, result.getExperienceScore());
        assertEquals(100, result.getSkillsScore());
        assertEquals(50, result.getOtherScore());
    }

    @Test
    void applyLlmResult_invalidJsonReturnsZeros() {
        ResumeV2 r = resumes.findById(resumeV2Id).orElseThrow();
        ScreeningResultV2 result = screeningService.applyLlmResult(
                7L, resumeV2Id, positionId, publishedRule.getId(), 1,
                "mimo", "h", "not-a-json", r, publishedRule);
        assertEquals(0, result.getEducationScore());
        assertEquals(0, result.getTotalScore());
        assertEquals("NOT_RECOMMEND", result.getRecommendation());
    }

    @Test
    void applyLlmResult_nullRuleSetUsesDefaultWeights() {
        String llmJson = """
                {"education_score":100,"experience_score":100,"skills_score":100,"other_score":100}
                """;
        ResumeV2 r = resumes.findById(resumeV2Id).orElseThrow();
        ScreeningResultV2 result = screeningService.applyLlmResult(
                7L, resumeV2Id, positionId, null, null,
                "mimo", "h", llmJson, r, null);
        // 默认权重 0.2/0.3/0.4/0.1 -> 100
        assertEquals(100, result.getTotalScore());
        assertNull(result.getRuleSetId());
        assertNull(result.getRuleSetVersion());
    }

    @Test
    void matchKeywords_hitsAndMisses() {
        ResumeV2 r = resumes.findById(resumeV2Id).orElseThrow();
        ScreeningServiceV2.KeywordMatch km = screeningService.matchKeywords(r, publishedRule);
        // mustHave: Java,Spring, keywords: Java,后端 -> 合集 {Java,Spring,后端}
        // resume.skills=Java,Spring,MySQL -> 命中 Java,Spring；raw_text 含"后端"
        assertTrue(km.matchDetail.contains("Java✓"));
        assertTrue(km.matchDetail.contains("Spring✓"));
        assertTrue(km.matchDetail.contains("后端✓"));
        assertTrue(km.score > 0);
    }

    @Test
    void matchKeywords_nullRuleSetReturnsZero() {
        ResumeV2 r = resumes.findById(resumeV2Id).orElseThrow();
        ScreeningServiceV2.KeywordMatch km = screeningService.matchKeywords(r, null);
        assertEquals(0, km.score);
    }

    // ===== resolveRuleSet 测试 =====

    @Test
    void resolveRuleSet_prefersPositionSpecificRule() {
        ScreeningRuleSet resolved = screeningService.resolveRuleSet(7L, positionId);
        assertNotNull(resolved);
        assertEquals(publishedRule.getId(), resolved.getId());
    }

    @Test
    void resolveRuleSet_fallsBackToGenericWhenNoPositionRule() {
        // 新岗位没有规则
        Position p2 = new Position();
        p2.setPositionCode("P-002");
        p2.setPositionName("产品经理");
        p2.setLifecycleStatus("ACTIVE");
        Long p2Id = positions.save(p2).getId();

        // 通用规则
        ScreeningRuleSet generic = new ScreeningRuleSet();
        generic.setPositionId(null);
        generic.setVersion(1);
        generic.setStatus("PUBLISHED");
        generic.setWeightEducation(0.2);
        generic.setWeightExperience(0.3);
        generic.setWeightSkills(0.4);
        generic.setWeightOther(0.1);
        ruleSets.save(generic);

        ScreeningRuleSet resolved = screeningService.resolveRuleSet(7L, p2Id);
        assertNotNull(resolved);
        assertNull(resolved.getPositionId());
    }

    @Test
    void resolveRuleSet_returnsNullWhenNoRulesAtAll() {
        Position p2 = new Position();
        p2.setPositionCode("P-003");
        p2.setPositionName("设计师");
        p2.setLifecycleStatus("ACTIVE");
        Long p2Id = positions.save(p2).getId();

        ScreeningRuleSet resolved = screeningService.resolveRuleSet(7L, p2Id);
        assertNull(resolved);
    }

    // ===== screen 主流程测试（通过子类覆写 callLlm） =====

    @Test
    void screen_idempotentSameRuleVersionReturnsExisting() {
        ScreeningServiceV2 testSvc = screeningServiceWithLlm("""
                {"education_score":80,"experience_score":70,"skills_score":90,"other_score":60}
                """);

        ScreeningResultV2 r1 = testSvc.screen(resumeV2Id, positionId, "mimo");
        ScreeningResultV2 r2 = testSvc.screen(resumeV2Id, positionId, "mimo");
        assertEquals(r1.getId(), r2.getId());
        assertEquals(1, results.count());
    }

    @Test
    void screen_newRecordWhenRuleVersionChanges() {
        ScreeningServiceV2 testSvc = screeningServiceWithLlm("""
                {"education_score":80,"experience_score":70,"skills_score":90,"other_score":60}
                """);

        // 第一次筛选，rule_set_version=1
        ScreeningResultV2 r1 = testSvc.screen(resumeV2Id, positionId, "mimo");
        assertEquals(1, r1.getRuleSetVersion());

        // 发布新版本规则
        ScreeningRuleSet v2 = new ScreeningRuleSet();
        v2.setPositionId(positionId);
        v2.setVersion(2);
        v2.setStatus("PUBLISHED");
        v2.setWeightEducation(0.2);
        v2.setWeightExperience(0.3);
        v2.setWeightSkills(0.4);
        v2.setWeightOther(0.1);
        v2.setMustHaveSkills("Java");
        ruleSets.save(v2);
        // 旧版本归档
        publishedRule.setStatus("ARCHIVED");
        ruleSets.save(publishedRule);

        ScreeningResultV2 r2 = testSvc.screen(resumeV2Id, positionId, "mimo");
        assertNotEquals(r1.getId(), r2.getId());
        assertEquals(2, r2.getRuleSetVersion());
        assertEquals(2, results.count());
    }

    @Test
    void screen_rejectsUnparsedResume() {
        ResumeV2 r = new ResumeV2();
        r.setCandidateId(99L);
        r.setResumeVersion(1);
        r.setParseStatus("PENDING");
        Long id = resumes.save(r).getId();

        ScreeningServiceV2 testSvc = screeningServiceWithLlm("{}");
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> testSvc.screen(id, positionId, "mimo"));
        assertTrue(ex.getMessage().contains("简历未解析完成"));
    }

    @Test
    void screen_rejectsMissingResume() {
        ScreeningServiceV2 testSvc = screeningServiceWithLlm("{}");
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> testSvc.screen(99999L, positionId, "mimo"));
        assertTrue(ex.getMessage().contains("简历不存在"));
    }

    @Test
    void screenForCandidatePosition_advancesStageFromScreeningToScreened() {
        // 准备 candidate_position
        CandidatePosition cp = new CandidatePosition();
        cp.setCandidateId(1L);
        cp.setPositionId(positionId);
        cp.setPositionName("Java 工程师");
        cp.setResumeV2Id(resumeV2Id);
        cp.setStage("SCREENING");
        cp.setVersion(0);
        Long cpId = candidatePositions.save(cp).getId();

        ScreeningServiceV2 testSvc = screeningServiceWithLlm("""
                {"education_score":85,"experience_score":80,"skills_score":90,"other_score":70}
                """);
        ScreeningResultV2 result = testSvc.screenForCandidatePosition(cpId, "mimo");
        assertEquals(cpId, result.getCandidatePositionId());

        CandidatePosition updated = candidatePositions.findById(cpId).orElseThrow();
        assertEquals("SCREENED", updated.getStage());
    }

    @Test
    void screenForCandidatePosition_doesNotAdvanceStageIfNotScreening() {
        CandidatePosition cp = new CandidatePosition();
        cp.setCandidateId(1L);
        cp.setPositionId(positionId);
        cp.setPositionName("Java 工程师");
        cp.setResumeV2Id(resumeV2Id);
        cp.setStage("SCREENED");  // 已经是 SCREENED
        cp.setVersion(0);
        Long cpId = candidatePositions.save(cp).getId();

        ScreeningServiceV2 testSvc = screeningServiceWithLlm("""
                {"education_score":85,"experience_score":80,"skills_score":90,"other_score":70}
                """);
        testSvc.screenForCandidatePosition(cpId, "mimo");

        CandidatePosition updated = candidatePositions.findById(cpId).orElseThrow();
        assertEquals("SCREENED", updated.getStage());
    }

    @Test
    void listShortlist_returnsOnlyScoresAboveThreshold() {
        // 写两条结果：一条 80 分，一条 50 分（使用不同 rule_set_version 避免唯一约束冲突）
        saveResultWithVersion(80, "RECOMMEND", 1);
        saveResultWithVersion(50, "NOT_RECOMMEND", 2);

        List<ScreeningResultV2> list = screeningService.listShortlist(positionId);
        assertEquals(1, list.size());
        assertTrue(list.stream().allMatch(r -> r.getTotalScore() >= 75));
    }

    @Test
    void listByResume_returnsAllResultsForResume() {
        saveResult(80, "RECOMMEND");
        // 模拟不同 position 的另一条结果
        ScreeningResultV2 r2 = new ScreeningResultV2();
        r2.setResumeV2Id(resumeV2Id);
        r2.setPositionId(999L);
        r2.setRuleSetVersion(1);
        r2.setTotalScore(70);
        r2.setRecommendation("PENDING");
        results.save(r2);

        List<ScreeningResultV2> list = screeningService.listByResume(resumeV2Id);
        assertEquals(2, list.size());
    }

    @Test
    void crossTenantIsolation_resultsFilteredByTenant() {
        // 当前租户 7 写一条
        saveResult(80, "RECOMMEND");

        // 切换到租户 8
        TenantContext.setTenantId(8L);
        List<ScreeningResultV2> list = screeningService.listByResume(resumeV2Id);
        assertTrue(list.isEmpty());
    }

    @Test
    void effectiveScore_returnsFinalScoreWhenOverridden() {
        ScreeningResultV2 r = saveResult(70, "PENDING");
        r.setReviewStatus("OVERRIDDEN");
        r.setFinalScore(95);
        results.save(r);

        ScreeningResultV2 reloaded = results.findById(r.getId()).orElseThrow();
        assertEquals(95, reloaded.effectiveScore());
    }

    @Test
    void effectiveScore_returnsTotalScoreWhenAuto() {
        ScreeningResultV2 r = saveResult(70, "PENDING");
        assertEquals(70, r.effectiveScore());
    }

    @Test
    void productionServiceDelegatesLlmCallToMultiLlmService() throws Exception {
        var response = new com.fasterxml.jackson.databind.ObjectMapper()
                .readTree("{\"totalScore\":88}");
        when(multiLlmService.chatForJson("deepseek", "system", "user"))
                .thenReturn(response);

        String actual = screeningService.callLlm("deepseek", "system", "user");

        assertEquals(response.toString(), actual);
        verify(multiLlmService).chatForJson("deepseek", "system", "user");
    }

    @Test
    void productionServiceUsesConfiguredDefaultProviderWhenProviderIsBlank() throws Exception {
        var response = new com.fasterxml.jackson.databind.ObjectMapper()
                .readTree("{\"totalScore\":86}");
        when(multiLlmService.chatForJson("system", "user")).thenReturn(response);

        String actual = screeningService.callLlm(" ", "system", "user");

        assertEquals(response.toString(), actual);
        verify(multiLlmService).chatForJson("system", "user");
    }

    // ===== 辅助方法 =====

    private ScreeningResultV2 saveResult(int totalScore, String recommendation) {
        return saveResultWithVersion(totalScore, recommendation, 1);
    }

    private ScreeningResultV2 saveResultWithVersion(int totalScore, String recommendation, int ruleSetVersion) {
        ScreeningResultV2 r = new ScreeningResultV2();
        r.setResumeV2Id(resumeV2Id);
        r.setPositionId(positionId);
        r.setRuleSetId(publishedRule.getId());
        r.setRuleSetVersion(ruleSetVersion);
        r.setTotalScore(totalScore);
        r.setRecommendation(recommendation);
        r.setReviewStatus("AUTO");
        r.setVersion(0);
        return results.save(r);
    }

    /**
     * 构造一个覆写 callLlm 的子类实例（避免真实 LLM 调用）。
     * 注意：测试用子类不通过 Spring 注入，直接 new 出来并复用相同的 repositories。
     */
    private ScreeningServiceV2 screeningServiceWithLlm(String llmResponse) {
        return new ScreeningServiceV2(results, ruleSets, resumes, candidatePositions, sanitizer) {
            @Override
            protected String callLlm(String provider, String systemPrompt, String userPrompt) {
                return llmResponse;
            }
        };
    }
}
