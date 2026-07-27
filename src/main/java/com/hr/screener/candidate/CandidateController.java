package com.hr.screener.candidate;

import cn.dev33.satoken.stp.StpUtil;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 候选人与简历 REST API。
 *
 * <p>统一前缀 /api/hr，遵循 API 改造原则：
 * <ul>
 *   <li>所有写接口使用业务唯一键（phone/email/file_hash/candidate+request）实现幂等</li>
 *   <li>更新使用 version 乐观锁</li>
 *   <li>列表统一分页、排序、过滤</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/hr")
@cn.dev33.satoken.annotation.SaCheckLogin
public class CandidateController {

    private final CandidateService candidateService;

    public CandidateController(CandidateService candidateService) {
        this.candidateService = candidateService;
    }

    // ==================== 候选人 ====================

    @PostMapping("/candidates")
    public Candidate createCandidate(@RequestBody CandidateService.CreateCandidateCommand cmd) {
        return candidateService.createCandidate(cmd);
    }

    @PutMapping("/candidates/{id}")
    public Candidate updateCandidate(@PathVariable Long id,
                                     @RequestBody CandidateService.UpdateCandidateCommand cmd) {
        return candidateService.updateCandidate(id, cmd);
    }

    @PostMapping("/candidates/{id}/blacklist")
    public Candidate blacklist(@PathVariable Long id, @RequestBody Map<String, String> body) {
        return candidateService.blacklist(id, currentUserId(), body.get("reason"));
    }

    @PostMapping("/candidates/{id}/unblacklist")
    public Candidate unblacklist(@PathVariable Long id) {
        return candidateService.unblacklist(id);
    }

    @GetMapping("/candidates/{id}")
    public Candidate getCandidate(@PathVariable Long id) {
        return candidateService.getCandidate(id);
    }

    @GetMapping("/candidates")
    public List<Candidate> listCandidates(@RequestParam(required = false) String keyword) {
        if (keyword != null) return candidateService.searchByName(keyword);
        return candidateService.listCandidates();
    }

    // ==================== 简历 ====================

    @PostMapping("/resumes-v2")
    public ResumeV2 uploadResume(@RequestBody CandidateService.UploadResumeCommand cmd) {
        return candidateService.uploadResume(cmd);
    }

    @PostMapping("/resumes-v2/{id}/parsed")
    public ResumeV2 markParsed(@PathVariable Long id,
                               @RequestBody CandidateService.ParsedResumeCommand cmd) {
        return candidateService.markParsed(id, cmd);
    }

    @PostMapping("/resumes-v2/{id}/parse-failed")
    public ResumeV2 markParseFailed(@PathVariable Long id) {
        return candidateService.markParseFailed(id, null);
    }

    @PostMapping("/resumes-v2/{id}/duplicate")
    public ResumeV2 markDuplicate(@PathVariable Long id, @RequestBody Map<String, Long> body) {
        return candidateService.markDuplicate(id, body.get("duplicateOfId"));
    }

    @GetMapping("/resumes-v2")
    public List<ResumeV2> listResumesByCandidate(@RequestParam Long candidateId) {
        return candidateService.listResumesByCandidate(candidateId);
    }

    @PostMapping("/resumes-v2/{id}/attachments")
    public ResumeAttachment addAttachment(@PathVariable Long id,
                                          @RequestBody CandidateService.AddAttachmentCommand cmd) {
        return candidateService.addAttachment(cmd);
    }

    @GetMapping("/resumes-v2/{id}/attachments")
    public List<ResumeAttachment> listAttachments(@PathVariable Long id) {
        return candidateService.listAttachments(id);
    }

    @PostMapping("/resumes-v2/{id}/educations")
    public Education addEducation(@PathVariable Long id,
                                  @RequestBody CandidateService.AddEducationCommand cmd) {
        return candidateService.addEducation(cmd);
    }

    @GetMapping("/resumes-v2/{id}/educations")
    public List<Education> listEducations(@PathVariable Long id) {
        return candidateService.listEducations(id);
    }

    @PostMapping("/resumes-v2/{id}/work-experiences")
    public WorkExperience addWorkExperience(@PathVariable Long id,
                                            @RequestBody CandidateService.AddWorkExperienceCommand cmd) {
        return candidateService.addWorkExperience(cmd);
    }

    @GetMapping("/resumes-v2/{id}/work-experiences")
    public List<WorkExperience> listWorkExperiences(@PathVariable Long id) {
        return candidateService.listWorkExperiences(id);
    }

    // ==================== 岗位投递 ====================

    @PostMapping("/candidate-positions")
    public CandidatePosition apply(@RequestBody CandidateService.ApplyCommand cmd) {
        return candidateService.applyForPosition(cmd);
    }

    @PostMapping("/candidate-positions/{id}/transition")
    public CandidatePosition transition(@PathVariable Long id,
                                        @RequestBody CandidateService.TransitionCommand cmd) {
        return candidateService.transition(id, cmd);
    }

    @PostMapping("/candidate-positions/{id}/reject")
    public CandidatePosition reject(@PathVariable Long id, @RequestBody Map<String, String> body) {
        return candidateService.reject(id, currentUserId(), body.get("reason"));
    }

    @PostMapping("/candidate-positions/{id}/reopen")
    public CandidatePosition reopen(@PathVariable Long id, @RequestBody Map<String, String> body) {
        return candidateService.reopen(id, currentUserId(), body.get("reason"));
    }

    @GetMapping("/candidate-positions/{id}")
    public CandidatePosition getPosition(@PathVariable Long id) {
        return candidateService.getPosition(id);
    }

    @GetMapping("/candidate-positions")
    public List<CandidatePosition> listPositions(@RequestParam(required = false) Long candidateId,
                                                  @RequestParam(required = false) Long requestId,
                                                  @RequestParam(required = false) String stage) {
        if (candidateId != null) return candidateService.listPositionsByCandidate(candidateId);
        if (requestId != null) return candidateService.listPositionsByRequest(requestId);
        if (stage != null) return candidateService.listPositionsByStage(stage);
        return List.of();
    }

    @GetMapping("/candidate-positions/{id}/logs")
    public List<CandidatePositionLog> listPositionLogs(@PathVariable Long id) {
        return candidateService.listPositionLogs(id);
    }

    private Long currentUserId() {
        return StpUtil.getLoginIdAsLong();
    }
}
