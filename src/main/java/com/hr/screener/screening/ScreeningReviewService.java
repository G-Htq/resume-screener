package com.hr.screener.screening;

import com.hr.screener.candidate.CandidatePosition;
import com.hr.screener.candidate.CandidatePositionRepository;
import com.hr.screener.tenant.TenantContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 人工复核服务 — append-only 复核记录 + 更新结果复核状态。
 *
 * <p>决策类型：
 * <ul>
 *   <li>CONFIRM — 确认机器评分，review_status -> CONFIRMED</li>
 *   <li>OVERRIDE — 覆盖机器评分，review_status -> OVERRIDDEN，final_score/final_recommendation 生效</li>
 *   <li>REJECT — 否决机器评分，review_status -> REJECTED，candidate_position 推进到 SCREEN_REJECTED</li>
 * </ul>
 *
 * <p>每次复核追加一条 hr_screening_review 记录，并对 result 做对应状态更新。
 */
@Service
public class ScreeningReviewService {

    private static final List<String> VALID_DECISIONS = List.of("CONFIRM", "OVERRIDE", "REJECT");

    private final ScreeningReviewRepository reviews;
    private final ScreeningResultV2Repository results;
    private final CandidatePositionRepository candidatePositions;

    public ScreeningReviewService(ScreeningReviewRepository reviews,
                                  ScreeningResultV2Repository results,
                                  CandidatePositionRepository candidatePositions) {
        this.reviews = reviews;
        this.results = results;
        this.candidatePositions = candidatePositions;
    }

    /**
     * 执行复核。返回更新后的 ScreeningResultV2。
     */
    @Transactional
    public ScreeningResultV2 review(Long resultV2Id,
                                    Long reviewerId,
                                    String decision,
                                    Integer overrideTotalScore,
                                    String overrideRecommendation,
                                    String overrideEvidence,
                                    String comment) {
        Long tenantId = requireTenant();
        validateDecision(decision, overrideTotalScore, overrideRecommendation);

        ScreeningResultV2 result = results.findByIdAndTenantId(resultV2Id, tenantId)
                .orElseThrow(() -> new IllegalArgumentException("筛选结果不存在: " + resultV2Id));

        LocalDateTime now = LocalDateTime.now();

        // 1. 追加复核记录（append-only）
        ScreeningReview review = new ScreeningReview();
        review.setResultV2Id(resultV2Id);
        review.setReviewerId(reviewerId);
        review.setDecision(decision);
        review.setOverrideTotalScore(overrideTotalScore);
        review.setOverrideRecommendation(overrideRecommendation);
        review.setOverrideEvidence(overrideEvidence);
        review.setComment(comment);
        reviews.save(review);

        // 2. 更新结果状态
        result.setReviewedBy(reviewerId);
        result.setReviewedAt(now);
        result.setVersion(result.getVersion() + 1);

        switch (decision) {
            case "CONFIRM":
                result.setReviewStatus("CONFIRMED");
                // 清空之前的覆盖字段（防止历史覆盖残留）
                result.setFinalScore(null);
                result.setFinalRecommendation(null);
                break;
            case "OVERRIDE":
                result.setReviewStatus("OVERRIDDEN");
                result.setFinalScore(overrideTotalScore);
                result.setFinalRecommendation(overrideRecommendation);
                break;
            case "REJECT":
                result.setReviewStatus("REJECTED");
                result.setFinalScore(null);
                result.setFinalRecommendation("NOT_RECOMMEND");
                break;
            default:
                throw new IllegalStateException("未支持的决策: " + decision);
        }
        results.save(result);

        // 3. REJECT 时推进 candidate_position.stage -> SCREEN_REJECTED
        if ("REJECT".equals(decision) && result.getCandidatePositionId() != null) {
            candidatePositions.findByIdAndTenantId(result.getCandidatePositionId(), tenantId)
                    .ifPresent(cp -> {
                        if (!"SCREEN_REJECTED".equals(cp.getStage())) {
                            cp.setStage("SCREEN_REJECTED");
                            cp.setIsRejected(true);
                            cp.setRejectedReason(comment);
                            cp.setRejectedAt(now);
                            cp.setVersion(cp.getVersion() + 1);
                            candidatePositions.save(cp);
                        }
                    });
        }

        return result;
    }

    @Transactional(readOnly = true)
    public List<ScreeningReview> listReviews(Long resultV2Id) {
        Long tenantId = requireTenant();
        return reviews.findByTenantIdAndResultV2Id(tenantId, resultV2Id);
    }

    private void validateDecision(String decision, Integer overrideTotalScore, String overrideRecommendation) {
        if (!VALID_DECISIONS.contains(decision)) {
            throw new IllegalArgumentException("不支持的决策类型: " + decision + "，合法值: " + VALID_DECISIONS);
        }
        if ("OVERRIDE".equals(decision)) {
            if (overrideTotalScore == null || overrideTotalScore < 0 || overrideTotalScore > 100) {
                throw new IllegalArgumentException("OVERRIDE 决策必须提供 0-100 的 override_total_score");
            }
            if (overrideRecommendation == null || overrideRecommendation.isBlank()) {
                throw new IllegalArgumentException("OVERRIDE 决策必须提供 override_recommendation");
            }
        }
    }

    private Long requireTenant() {
        Long tenantId = TenantContext.getTenantId();
        if (tenantId == null) throw new IllegalStateException("缺少租户上下文");
        return tenantId;
    }
}
