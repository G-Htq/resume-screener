package com.hr.screener.interview;

import com.hr.screener.entity.Interview;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 面试协同 V2 REST API。
 *
 * <p>路径前缀 /api/hr/interviews，与旧 RecruitmentController 的 /interviews 区分。
 */
@RestController
@RequestMapping("/api/hr/interviews")
public class InterviewV2Controller {

    private final InterviewServiceV2 service;

    public InterviewV2Controller(InterviewServiceV2 service) {
        this.service = service;
    }

    /** 安排面试 */
    @PostMapping
    public ResponseEntity<Interview> schedule(@RequestBody InterviewServiceV2.ScheduleCommand cmd) {
        return ResponseEntity.ok(service.schedule(cmd));
    }

    /** 改期 */
    @PutMapping("/{id}/reschedule")
    public ResponseEntity<Interview> reschedule(@PathVariable Long id,
                                                @RequestBody InterviewServiceV2.RescheduleCommand cmd) {
        return ResponseEntity.ok(service.reschedule(id, cmd));
    }

    /** 取消 */
    @PutMapping("/{id}/cancel")
    public ResponseEntity<Interview> cancel(@PathVariable Long id,
                                            @RequestBody InterviewServiceV2.CancelCommand cmd) {
        return ResponseEntity.ok(service.cancel(id, cmd));
    }

    /** 提交评价 */
    @PostMapping("/{id}/evaluations")
    public ResponseEntity<InterviewEvaluation> submitEvaluation(
            @PathVariable Long id,
            @RequestBody InterviewServiceV2.EvaluationCommand cmd) {
        return ResponseEntity.ok(service.submitEvaluation(id, cmd));
    }

    /** 综合决策 */
    @PostMapping("/{id}/decide")
    public ResponseEntity<?> decide(@PathVariable Long id,
                                    @RequestBody InterviewServiceV2.DecideCommand cmd) {
        return ResponseEntity.ok(service.decide(id, cmd));
    }

    /** 列出参与者 */
    @GetMapping("/{id}/participants")
    public ResponseEntity<List<InterviewParticipant>> listParticipants(@PathVariable Long id) {
        return ResponseEntity.ok(service.listParticipants(id));
    }

    /** 列出评价 */
    @GetMapping("/{id}/evaluations")
    public ResponseEntity<List<InterviewEvaluation>> listEvaluations(@PathVariable Long id) {
        return ResponseEntity.ok(service.listEvaluations(id));
    }

    /** 列出变更日志 */
    @GetMapping("/{id}/change-logs")
    public ResponseEntity<List<InterviewChangeLog>> listChangeLogs(@PathVariable Long id) {
        return ResponseEntity.ok(service.listChangeLogs(id));
    }

    /** 列出 candidate_position 的所有面试 */
    @GetMapping("/by-candidate-position/{cpId}")
    public ResponseEntity<List<Interview>> byCandidatePosition(@PathVariable Long cpId) {
        return ResponseEntity.ok(service.listByCandidatePosition(cpId));
    }

    /** 受控详情页：面试官只能查看自己参与的面试 */
    @GetMapping("/{id}/for-interviewer/{interviewerId}")
    public ResponseEntity<Interview> forInterviewer(@PathVariable Long id,
                                                    @PathVariable Long interviewerId) {
        return service.findForInterviewer(id, interviewerId)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }
}
