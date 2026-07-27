package com.hr.screener.screening;

import com.hr.screener.candidate.ResumeV2;
import com.hr.screener.candidate.ResumeV2Repository;
import com.hr.screener.tenant.TenantContext;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 智能筛选 V2 REST API。
 *
 * <p>路径前缀 /api/hr/screening-v2，区分于旧 /api/screen。
 */
@RestController
@RequestMapping("/api/hr/screening-v2")
public class ScreeningV2Controller {

    private final ScreeningServiceV2 screeningService;
    private final ScreeningReviewService reviewService;
    private final ResumeV2Repository resumes;

    public ScreeningV2Controller(ScreeningServiceV2 screeningService,
                                 ScreeningReviewService reviewService,
                                 ResumeV2Repository resumes) {
        this.screeningService = screeningService;
        this.reviewService = reviewService;
        this.resumes = resumes;
    }

    /** 单简历 × 单岗位筛选 */
    @PostMapping("/screen")
    public ResponseEntity<ScreeningResultV2> screen(@RequestParam Long resumeV2Id,
                                                    @RequestParam Long positionId,
                                                    @RequestParam(required = false) String provider) {
        return ResponseEntity.ok(screeningService.screen(resumeV2Id, positionId, provider));
    }

    /** 候选人岗位维度筛选（推进 stage） */
    @PostMapping("/screen/candidate-position/{cpId}")
    public ResponseEntity<ScreeningResultV2> screenForCandidatePosition(
            @PathVariable Long cpId,
            @RequestParam(required = false) String provider) {
        return ResponseEntity.ok(screeningService.screenForCandidatePosition(cpId, provider));
    }

    /** 短名单 */
    @GetMapping("/shortlist/{positionId}")
    public ResponseEntity<List<ScreeningResultV2>> shortlist(@PathVariable Long positionId) {
        return ResponseEntity.ok(screeningService.listShortlist(positionId));
    }

    /** 按简历列结果 */
    @GetMapping("/by-resume/{resumeV2Id}")
    public ResponseEntity<List<ScreeningResultV2>> byResume(@PathVariable Long resumeV2Id) {
        return ResponseEntity.ok(screeningService.listByResume(resumeV2Id));
    }

    /** 按岗位列结果 */
    @GetMapping("/by-position/{positionId}")
    public ResponseEntity<List<ScreeningResultV2>> byPosition(@PathVariable Long positionId) {
        return ResponseEntity.ok(screeningService.listByPosition(positionId));
    }

    /** 单条结果 */
    @GetMapping("/{id}")
    public ResponseEntity<ScreeningResultV2> get(@PathVariable Long id) {
        return screeningService.findById(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    /** 人工复核 */
    @PostMapping("/{id}/review")
    public ResponseEntity<ScreeningResultV2> review(@PathVariable Long id,
                                                    @RequestBody ReviewRequest req) {
        ScreeningResultV2 updated = reviewService.review(
                id, req.reviewerId, req.decision,
                req.overrideTotalScore, req.overrideRecommendation,
                req.overrideEvidence, req.comment);
        return ResponseEntity.ok(updated);
    }

    /** 列出复核记录 */
    @GetMapping("/{id}/reviews")
    public ResponseEntity<List<ScreeningReview>> listReviews(@PathVariable Long id) {
        return ResponseEntity.ok(reviewService.listReviews(id));
    }

    public static class ReviewRequest {
        public Long reviewerId;
        public String decision;
        public Integer overrideTotalScore;
        public String overrideRecommendation;
        public String overrideEvidence;
        public String comment;
    }
}
