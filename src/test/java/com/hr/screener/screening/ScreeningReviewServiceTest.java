package com.hr.screener.screening;

import com.hr.screener.candidate.CandidatePosition;
import com.hr.screener.candidate.CandidatePositionRepository;
import com.hr.screener.candidate.ResumeV2;
import com.hr.screener.candidate.ResumeV2Repository;
import com.hr.screener.position.Position;
import com.hr.screener.position.PositionRepository;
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
 * 人工复核服务测试。
 *
 * <p>覆盖：
 * <ul>
 *   <li>CONFIRM 决策设置 review_status 并清空覆盖字段</li>
 *   <li>OVERRIDE 决策设置 final_score 和 final_recommendation</li>
 *   <li>REJECT 决策推进 candidate_position 到 SCREEN_REJECTED</li>
 *   <li>REJECT 决策幂等：已 REJECTED 的 candidate_position 不重复推进</li>
 *   <li>非法决策抛异常</li>
 *   <li>OVERRIDE 缺少必填字段抛异常</li>
 *   <li>append-only：多次复核保留所有记录</li>
 *   <li>跨租户隔离</li>
 * </ul>
 */
@DataJpaTest(properties = {
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@Import({ScreeningReviewService.class})
class ScreeningReviewServiceTest {

    @Autowired
    private ScreeningReviewService reviewService;

    @Autowired
    private ScreeningReviewRepository reviews;

    @Autowired
    private ScreeningResultV2Repository results;

    @Autowired
    private CandidatePositionRepository candidatePositions;

    @Autowired
    private ResumeV2Repository resumes;

    @Autowired
    private PositionRepository positions;

    private Long resultId;
    private Long candidatePositionId;

    @BeforeEach
    void setup() {
        TenantContext.setTenantId(7L);

        Position p = new Position();
        p.setPositionCode("P-001");
        p.setPositionName("Java 工程师");
        p.setLifecycleStatus("ACTIVE");
        Long positionId = positions.save(p).getId();

        ResumeV2 r = new ResumeV2();
        r.setCandidateId(1L);
        r.setResumeVersion(1);
        r.setParseStatus("PARSED");
        r.setExtractedName("张三");
        resumes.save(r);

        CandidatePosition cp = new CandidatePosition();
        cp.setCandidateId(1L);
        cp.setPositionId(positionId);
        cp.setPositionName("Java 工程师");
        cp.setStage("SCREENED");
        cp.setVersion(0);
        candidatePositionId = candidatePositions.save(cp).getId();

        ScreeningResultV2 result = new ScreeningResultV2();
        result.setResumeV2Id(r.getId());
        result.setPositionId(positionId);
        result.setRuleSetVersion(1);
        result.setTotalScore(70);
        result.setRecommendation("PENDING");
        result.setReviewStatus("AUTO");
        result.setCandidatePositionId(candidatePositionId);
        result.setVersion(0);
        resultId = results.save(result).getId();
    }

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @Test
    void confirm_setsReviewStatusAndClearsOverrideFields() {
        ScreeningResultV2 updated = reviewService.review(
                resultId, 100L, "CONFIRM", null, null, null, "评分合理");

        assertEquals("CONFIRMED", updated.getReviewStatus());
        assertEquals(100L, updated.getReviewedBy());
        assertNotNull(updated.getReviewedAt());
        assertNull(updated.getFinalScore());
        assertNull(updated.getFinalRecommendation());

        List<ScreeningReview> list = reviews.findByTenantIdAndResultV2Id(7L, resultId);
        assertEquals(1, list.size());
        assertEquals("CONFIRM", list.get(0).getDecision());
        assertEquals("评分合理", list.get(0).getComment());
    }

    @Test
    void override_setsFinalScoreAndRecommendation() {
        ScreeningResultV2 updated = reviewService.review(
                resultId, 100L, "OVERRIDE", 95, "STRONG_RECOMMEND",
                "实际经验超过预期", "调整为强推荐");

        assertEquals("OVERRIDDEN", updated.getReviewStatus());
        assertEquals(95, updated.getFinalScore());
        assertEquals("STRONG_RECOMMEND", updated.getFinalRecommendation());

        // effectiveScore 应该返回 final_score
        assertEquals(95, updated.effectiveScore());
        assertEquals("STRONG_RECOMMEND", updated.effectiveRecommendation());
    }

    @Test
    void reject_advancesCandidatePositionToScreenRejected() {
        ScreeningResultV2 updated = reviewService.review(
                resultId, 100L, "REJECT", null, null, null, "工作经验不符");

        assertEquals("REJECTED", updated.getReviewStatus());
        assertEquals("NOT_RECOMMEND", updated.getFinalRecommendation());

        CandidatePosition cp = candidatePositions.findById(candidatePositionId).orElseThrow();
        assertEquals("SCREEN_REJECTED", cp.getStage());
        assertTrue(cp.getIsRejected());
        assertEquals("工作经验不符", cp.getRejectedReason());
        assertNotNull(cp.getRejectedAt());
    }

    @Test
    void reject_idempotentWhenCandidatePositionAlreadyRejected() {
        // 先 REJECT 一次
        reviewService.review(resultId, 100L, "REJECT", null, null, null, "第一次否决");

        CandidatePosition cp = candidatePositions.findById(candidatePositionId).orElseThrow();
        assertEquals("SCREEN_REJECTED", cp.getStage());
        int versionAfterFirstReject = cp.getVersion();

        // 再 REJECT 一次（不应再改 cp，但应新增 review 记录）
        reviewService.review(resultId, 101L, "REJECT", null, null, null, "再次否决");

        CandidatePosition cpAgain = candidatePositions.findById(candidatePositionId).orElseThrow();
        assertEquals("SCREEN_REJECTED", cpAgain.getStage());
        assertEquals(versionAfterFirstReject, cpAgain.getVersion());

        // 复核记录应该有两条
        List<ScreeningReview> allReviews = reviews.findByTenantIdAndResultV2Id(7L, resultId);
        assertEquals(2, allReviews.size());
    }

    @Test
    void reject_withoutCandidatePositionOnlyUpdatesResult() {
        // 新建一个无 candidate_position 的结果
        ScreeningResultV2 r = new ScreeningResultV2();
        r.setResumeV2Id(1L);
        r.setPositionId(1L);
        r.setRuleSetVersion(1);
        r.setTotalScore(50);
        r.setRecommendation("NOT_RECOMMEND");
        r.setReviewStatus("AUTO");
        r.setVersion(0);
        Long rid = results.save(r).getId();

        ScreeningResultV2 updated = reviewService.review(rid, 100L, "REJECT", null, null, null, "否决");
        assertEquals("REJECTED", updated.getReviewStatus());
        // 不抛异常即通过
    }

    @Test
    void invalidDecisionThrows() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> reviewService.review(resultId, 100L, "APPROVE", null, null, null, null));
        assertTrue(ex.getMessage().contains("不支持的决策类型"));
    }

    @Test
    void overrideWithoutScoreThrows() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> reviewService.review(resultId, 100L, "OVERRIDE", null, "RECOMMEND", null, null));
        assertTrue(ex.getMessage().contains("OVERRIDE 决策必须提供 0-100"));
    }

    @Test
    void overrideWithOutOfRangeScoreThrows() {
        assertThrows(IllegalArgumentException.class,
                () -> reviewService.review(resultId, 100L, "OVERRIDE", 150, "RECOMMEND", null, null));
        assertThrows(IllegalArgumentException.class,
                () -> reviewService.review(resultId, 100L, "OVERRIDE", -1, "RECOMMEND", null, null));
    }

    @Test
    void overrideWithoutRecommendationThrows() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> reviewService.review(resultId, 100L, "OVERRIDE", 80, null, null, null));
        assertTrue(ex.getMessage().contains("OVERRIDE 决策必须提供 override_recommendation"));
    }

    @Test
    void multipleReviewsAreAppendOnly() {
        reviewService.review(resultId, 100L, "CONFIRM", null, null, null, "第一次确认");
        reviewService.review(resultId, 101L, "OVERRIDE", 85, "RECOMMEND", "调整", "覆盖");
        reviewService.review(resultId, 102L, "REJECT", null, null, null, "最终否决");

        List<ScreeningReview> all = reviewService.listReviews(resultId);
        assertEquals(3, all.size());
        assertEquals("CONFIRM", all.get(0).getDecision());
        assertEquals("OVERRIDE", all.get(1).getDecision());
        assertEquals("REJECT", all.get(2).getDecision());

        // 最终结果状态应该反映最新决策
        ScreeningResultV2 finalResult = results.findById(resultId).orElseThrow();
        assertEquals("REJECTED", finalResult.getReviewStatus());
    }

    @Test
    void crossTenantAccessReturnsEmptyOrThrows() {
        TenantContext.setTenantId(8L);
        // 跨租户查询复核记录
        List<ScreeningReview> list = reviewService.listReviews(resultId);
        assertTrue(list.isEmpty());
        // 跨租户 review 应抛 IllegalArgumentException（找不到 result）
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> reviewService.review(resultId, 100L, "CONFIRM", null, null, null, "x"));
        assertTrue(ex.getMessage().contains("筛选结果不存在"));
    }

    @Test
    void confirm_afterOverride_clearsOverrideFields() {
        // 先 OVERRIDE
        reviewService.review(resultId, 100L, "OVERRIDE", 95, "STRONG_RECOMMEND", "调整", "覆盖");
        ScreeningResultV2 afterOverride = results.findById(resultId).orElseThrow();
        assertEquals(95, afterOverride.getFinalScore());

        // 再 CONFIRM，应清空 final_score
        ScreeningResultV2 afterConfirm = reviewService.review(
                resultId, 101L, "CONFIRM", null, null, null, "确认原分");
        assertNull(afterConfirm.getFinalScore());
        assertNull(afterConfirm.getFinalRecommendation());
        assertEquals("CONFIRMED", afterConfirm.getReviewStatus());
        // effectiveScore 应回到 total_score
        assertEquals(70, afterConfirm.effectiveScore());
    }
}
