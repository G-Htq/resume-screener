package com.hr.screener.candidate;

import com.hr.screener.tenant.TenantContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * 候选人服务 — 去重、多岗位投递、简历管理、状态机。
 *
 * <p>核心约束：
 * <ul>
 *   <li>去重：手机号或邮箱任一命中视为同一候选人；命中时返回已存在的候选人。</li>
 *   <li>多岗位投递：一个候选人可投递多个岗位；同一需求下仅允许一条记录。</li>
 *   <li>多简历：一个候选人可有多份简历（版本递增）；同 file_hash 视为重复简历。</li>
 *   <li>状态机：每次 stage 转换写入 CandidatePositionLog（append-only）；非法转换被拒绝。</li>
 *   <li>黑名单：候选人被拉黑后不能投递新岗位。</li>
 *   <li>租户隔离：所有查询过滤 tenant_id。</li>
 * </ul>
 */
@Service
public class CandidateService {

    private static final Logger log = LoggerFactory.getLogger(CandidateService.class);
    private static final DateTimeFormatter CODE_FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    /** 允许的状态转换图，键为当前状态，值为可流转的下一状态集合。 */
    private static final java.util.Map<String, Set<String>> TRANSITIONS = java.util.Map.ofEntries(
            java.util.Map.entry("RESUME_RECEIVED", Set.of("PARSING")),
            java.util.Map.entry("PARSING", Set.of("PARSED", "SCREEN_REJECTED")),
            java.util.Map.entry("PARSED", Set.of("SCREENING")),
            java.util.Map.entry("SCREENING", Set.of("SCREENED")),
            java.util.Map.entry("SCREENED", Set.of("MANUAL_REVIEW")),
            java.util.Map.entry("MANUAL_REVIEW", Set.of("SHORTLISTED", "SCREEN_REJECTED")),
            java.util.Map.entry("SHORTLISTED", Set.of("INTERVIEW_PENDING")),
            java.util.Map.entry("INTERVIEW_PENDING", Set.of("INTERVIEW_SCHEDULED", "SCREEN_REJECTED")),
            java.util.Map.entry("INTERVIEW_SCHEDULED", Set.of("INTERVIEW_READY", "INTERVIEW_PENDING")),
            java.util.Map.entry("INTERVIEW_READY", Set.of("INTERVIEWING")),
            java.util.Map.entry("INTERVIEWING", Set.of("EVALUATION_PENDING")),
            java.util.Map.entry("EVALUATION_PENDING", Set.of("INTERVIEW_PASSED", "INTERVIEW_FAILED", "NEXT_INTERVIEW_PENDING")),
            java.util.Map.entry("NEXT_INTERVIEW_PENDING", Set.of("INTERVIEW_SCHEDULED")),
            java.util.Map.entry("INTERVIEW_PASSED", Set.of("OFFER_APPROVING")),
            java.util.Map.entry("OFFER_APPROVING", Set.of("OFFER_APPROVED", "SCREEN_REJECTED")),
            java.util.Map.entry("OFFER_APPROVED", Set.of("OFFER_SENT")),
            java.util.Map.entry("OFFER_SENT", Set.of("OFFER_ACCEPTED", "OFFER_DECLINED", "OFFER_EXPIRED")),
            java.util.Map.entry("OFFER_ACCEPTED", Set.of("ONBOARDING")),
            java.util.Map.entry("ONBOARDING", Set.of("HIRED", "NO_SHOW"))
    );

    private final CandidateRepository candidates;
    private final CandidatePositionRepository positions;
    private final CandidatePositionLogRepository logs;
    private final ResumeV2Repository resumes;
    private final ResumeAttachmentRepository attachments;
    private final EducationRepository educations;
    private final WorkExperienceRepository workExperiences;

    public CandidateService(CandidateRepository candidates,
                            CandidatePositionRepository positions,
                            CandidatePositionLogRepository logs,
                            ResumeV2Repository resumes,
                            ResumeAttachmentRepository attachments,
                            EducationRepository educations,
                            WorkExperienceRepository workExperiences) {
        this.candidates = candidates;
        this.positions = positions;
        this.logs = logs;
        this.resumes = resumes;
        this.attachments = attachments;
        this.educations = educations;
        this.workExperiences = workExperiences;
    }

    // ==================== 候选人创建与去重 ====================

    /**
     * 创建候选人，先按手机号/邮箱去重，命中则返回已存在的候选人。
     * 去重优先级：phone_hash > email_hash。
     */
    @Transactional
    public Candidate createCandidate(CreateCandidateCommand cmd) {
        Long tenantId = requireTenant();
        // 去重：手机号优先
        if (cmd.phoneHash() != null && !cmd.phoneHash().isBlank()) {
            Optional<Candidate> existing = candidates.findByTenantIdAndPhoneHash(tenantId, cmd.phoneHash());
            if (existing.isPresent()) {
                log.info("候选人去重命中(phone): tenantId={}, candidateId={}", tenantId, existing.get().getId());
                return existing.get();
            }
        }
        if (cmd.emailHash() != null && !cmd.emailHash().isBlank()) {
            Optional<Candidate> existing = candidates.findByTenantIdAndEmailHash(tenantId, cmd.emailHash());
            if (existing.isPresent()) {
                log.info("候选人去重命中(email): tenantId={}, candidateId={}", tenantId, existing.get().getId());
                return existing.get();
            }
        }
        if (cmd.fullName() == null || cmd.fullName().isBlank()) {
            throw new IllegalArgumentException("候选人姓名不能为空");
        }
        Candidate c = new Candidate();
        c.setCandidateCode(generateCandidateCode(tenantId));
        c.setFullName(cmd.fullName());
        c.setPhoneEncrypted(cmd.phoneEncrypted());
        c.setPhoneHash(cmd.phoneHash());
        c.setEmailEncrypted(cmd.emailEncrypted());
        c.setEmailHash(cmd.emailHash());
        c.setGender(cmd.gender());
        c.setBirthDate(cmd.birthDate());
        c.setSource(cmd.source() == null ? "MANUAL" : cmd.source());
        c.setCurrentIntent(cmd.currentIntent());
        c.setTags(cmd.tags());
        c.setLifecycleStatus("ACTIVE");
        c.setCreatedBy(cmd.createdBy());
        Candidate saved = candidates.save(c);
        log.info("候选人创建: tenantId={}, candidateId={}, code={}",
                tenantId, saved.getId(), saved.getCandidateCode());
        return saved;
    }

    @Transactional
    public Candidate updateCandidate(Long candidateId, UpdateCandidateCommand cmd) {
        Long tenantId = requireTenant();
        Candidate c = loadCandidate(candidateId);
        if (cmd.fullName() != null) c.setFullName(cmd.fullName());
        if (cmd.phoneEncrypted() != null) c.setPhoneEncrypted(cmd.phoneEncrypted());
        if (cmd.phoneHash() != null) c.setPhoneHash(cmd.phoneHash());
        if (cmd.emailEncrypted() != null) c.setEmailEncrypted(cmd.emailEncrypted());
        if (cmd.emailHash() != null) c.setEmailHash(cmd.emailHash());
        if (cmd.gender() != null) c.setGender(cmd.gender());
        if (cmd.birthDate() != null) c.setBirthDate(cmd.birthDate());
        if (cmd.currentIntent() != null) c.setCurrentIntent(cmd.currentIntent());
        if (cmd.tags() != null) c.setTags(cmd.tags());
        return candidates.save(c);
    }

    @Transactional
    public Candidate blacklist(Long candidateId, Long operatedBy, String reason) {
        Long tenantId = requireTenant();
        Candidate c = loadCandidate(candidateId);
        if ("BLACKLISTED".equals(c.getLifecycleStatus())) {
            return c; // 幂等
        }
        c.setLifecycleStatus("BLACKLISTED");
        c.setBlacklistReason(reason);
        c.setBlacklistedAt(LocalDateTime.now());
        c.setBlacklistedBy(operatedBy);
        return candidates.save(c);
    }

    @Transactional
    public Candidate unblacklist(Long candidateId) {
        Long tenantId = requireTenant();
        Candidate c = loadCandidate(candidateId);
        if (!"BLACKLISTED".equals(c.getLifecycleStatus())) {
            return c; // 幂等
        }
        c.setLifecycleStatus("ACTIVE");
        c.setBlacklistReason(null);
        c.setBlacklistedAt(null);
        c.setBlacklistedBy(null);
        return candidates.save(c);
    }

    // ==================== 简历管理 ====================

    /**
     * 上传简历：file_hash 命中视为重复，返回已存在的简历。
     * 否则新建 ResumeV2，版本号递增。
     */
    @Transactional
    public ResumeV2 uploadResume(UploadResumeCommand cmd) {
        Long tenantId = requireTenant();
        Candidate c = loadCandidate(cmd.candidateId());
        // file_hash 幂等去重
        if (cmd.fileHash() != null && !cmd.fileHash().isBlank()) {
            Optional<ResumeV2> existing = resumes.findByTenantIdAndFileHash(tenantId, cmd.fileHash());
            if (existing.isPresent()) {
                log.info("简历去重命中(file_hash): tenantId={}, resumeId={}", tenantId, existing.get().getId());
                return existing.get();
            }
        }
        ResumeV2 r = new ResumeV2();
        r.setCandidateId(c.getId());
        r.setResumeVersion((int) resumes.countByTenantIdAndCandidateId(tenantId, c.getId()) + 1);
        r.setFileName(cmd.fileName());
        r.setFilePath(cmd.filePath());
        r.setFileSize(cmd.fileSize());
        r.setFileHash(cmd.fileHash());
        r.setRawText(cmd.rawText());
        r.setParseStatus("PENDING");
        r.setDedupStatus("NEW");
        r.setSource(cmd.source() == null ? "MANUAL_UPLOAD" : cmd.source());
        r.setLegacyResumeId(cmd.legacyResumeId());
        r.setLifecycleStatus("ACTIVE");
        r.setVersion(0);
        r.setCreatedBy(cmd.createdBy());
        ResumeV2 saved = resumes.save(r);
        // 如果是第一份简历，设为主简历
        if (c.getPrimaryResumeId() == null) {
            c.setPrimaryResumeId(saved.getId());
            candidates.save(c);
        }
        log.info("简历上传: tenantId={}, candidateId={}, resumeId={}, version={}",
                tenantId, c.getId(), saved.getId(), saved.getResumeVersion());
        return saved;
    }

    /**
     * 标记简历解析完成，写入提取的结构化字段。
     */
    @Transactional
    public ResumeV2 markParsed(Long resumeId, ParsedResumeCommand cmd) {
        Long tenantId = requireTenant();
        ResumeV2 r = resumes.findByIdAndTenantId(resumeId, tenantId)
                .orElseThrow(() -> new IllegalArgumentException("简历不存在"));
        if (!"PENDING".equals(r.getParseStatus()) && !"PARSING".equals(r.getParseStatus())) {
            throw new IllegalStateException("只有 PENDING/PARSING 状态的简历可以标记解析完成，当前=" + r.getParseStatus());
        }
        r.setParseStatus("PARSED");
        r.setParsedAt(LocalDateTime.now());
        r.setExtractedName(cmd.extractedName());
        r.setExtractedPhone(cmd.extractedPhone());
        r.setExtractedEmail(cmd.extractedEmail());
        r.setExtractedEducation(cmd.extractedEducation());
        r.setExtractedWorkYears(cmd.extractedWorkYears());
        r.setExtractedSkills(cmd.extractedSkills());
        r.setSelfEvaluation(cmd.selfEvaluation());
        r.setVersion(r.getVersion() + 1);
        return resumes.save(r);
    }

    @Transactional
    public ResumeV2 markParseFailed(Long resumeId, String reason) {
        Long tenantId = requireTenant();
        ResumeV2 r = resumes.findByIdAndTenantId(resumeId, tenantId)
                .orElseThrow(() -> new IllegalArgumentException("简历不存在"));
        r.setParseStatus("FAILED");
        r.setVersion(r.getVersion() + 1);
        return resumes.save(r);
    }

    /**
     * 标记简历为重复（指向主简历）。
     */
    @Transactional
    public ResumeV2 markDuplicate(Long resumeId, Long duplicateOfId) {
        Long tenantId = requireTenant();
        ResumeV2 r = resumes.findByIdAndTenantId(resumeId, tenantId)
                .orElseThrow(() -> new IllegalArgumentException("简历不存在"));
        r.setDedupStatus("DUPLICATE");
        r.setDuplicateOfId(duplicateOfId);
        r.setVersion(r.getVersion() + 1);
        return resumes.save(r);
    }

    @Transactional
    public ResumeAttachment addAttachment(AddAttachmentCommand cmd) {
        Long tenantId = requireTenant();
        ResumeV2 r = resumes.findByIdAndTenantId(cmd.resumeV2Id(), tenantId)
                .orElseThrow(() -> new IllegalArgumentException("简历不存在"));
        // 同 resume + 同 file_hash 幂等
        if (cmd.fileHash() != null) {
            Optional<ResumeAttachment> existing = attachments.findByTenantIdAndResumeV2IdAndFileHash(
                    tenantId, cmd.resumeV2Id(), cmd.fileHash());
            if (existing.isPresent()) return existing.get();
        }
        ResumeAttachment a = new ResumeAttachment();
        a.setResumeV2Id(r.getId());
        a.setAttachmentType(cmd.attachmentType() == null ? "ORIGINAL" : cmd.attachmentType());
        a.setFileName(cmd.fileName());
        a.setFilePath(cmd.filePath());
        a.setFileSize(cmd.fileSize());
        a.setFileHash(cmd.fileHash());
        a.setMimeType(cmd.mimeType());
        a.setLifecycleStatus("ACTIVE");
        a.setVersion(0);
        a.setCreatedBy(cmd.createdBy());
        return attachments.save(a);
    }

    @Transactional
    public Education addEducation(AddEducationCommand cmd) {
        Long tenantId = requireTenant();
        ResumeV2 r = resumes.findByIdAndTenantId(cmd.resumeV2Id(), tenantId)
                .orElseThrow(() -> new IllegalArgumentException("简历不存在"));
        Education e = new Education();
        e.setResumeV2Id(r.getId());
        e.setSchoolName(cmd.schoolName());
        e.setMajor(cmd.major());
        e.setDegree(cmd.degree());
        e.setStartDate(cmd.startDate());
        e.setEndDate(cmd.endDate());
        e.setIsHighest(cmd.isHighest() != null && cmd.isHighest());
        e.setGpa(cmd.gpa());
        // 自动排序：新加的排到末尾
        List<Education> existing = educations.findByTenantIdAndResumeV2IdOrderBySortOrderAsc(tenantId, r.getId());
        e.setSortOrder(existing.size());
        e.setLifecycleStatus("ACTIVE");
        return educations.save(e);
    }

    @Transactional
    public WorkExperience addWorkExperience(AddWorkExperienceCommand cmd) {
        Long tenantId = requireTenant();
        ResumeV2 r = resumes.findByIdAndTenantId(cmd.resumeV2Id(), tenantId)
                .orElseThrow(() -> new IllegalArgumentException("简历不存在"));
        WorkExperience w = new WorkExperience();
        w.setResumeV2Id(r.getId());
        w.setCompanyName(cmd.companyName());
        w.setPositionTitle(cmd.positionTitle());
        w.setDepartment(cmd.department());
        w.setStartDate(cmd.startDate());
        w.setEndDate(cmd.endDate());
        w.setDescription(cmd.description());
        w.setIsCurrent(cmd.isCurrent() != null && cmd.isCurrent());
        // 自动计算工作时长
        w.setDurationMonths(WorkExperience.calcDurationMonths(cmd.startDate(), cmd.endDate()));
        List<WorkExperience> existing = workExperiences.findByTenantIdAndResumeV2IdOrderBySortOrderAsc(tenantId, r.getId());
        w.setSortOrder(existing.size());
        w.setLifecycleStatus("ACTIVE");
        return workExperiences.save(w);
    }

    // ==================== 岗位投递与状态机 ====================

    /**
     * 候选人投递岗位。同候选人同需求仅允许一条记录。
     * 黑名单候选人不能投递。
     */
    @Transactional
    public CandidatePosition applyForPosition(ApplyCommand cmd) {
        Long tenantId = requireTenant();
        Candidate c = loadCandidate(cmd.candidateId());
        if ("BLACKLISTED".equals(c.getLifecycleStatus())) {
            throw new IllegalStateException("黑名单候选人不能投递岗位: " + c.getId());
        }
        // 同候选人同需求唯一性
        if (cmd.requestId() != null) {
            Optional<CandidatePosition> existing = positions.findByTenantIdAndCandidateIdAndRequestId(
                    tenantId, c.getId(), cmd.requestId());
            if (existing.isPresent()) {
                log.info("重复投递命中: tenantId={}, candidateId={}, requestId={}",
                        tenantId, c.getId(), cmd.requestId());
                return existing.get();
            }
        }
        if (cmd.positionName() == null || cmd.positionName().isBlank()) {
            throw new IllegalArgumentException("岗位名称不能为空");
        }
        CandidatePosition p = new CandidatePosition();
        p.setCandidateId(c.getId());
        p.setRequestId(cmd.requestId());
        p.setPostingId(cmd.postingId());
        p.setPositionId(cmd.positionId());
        p.setPositionName(cmd.positionName());
        p.setResumeV2Id(cmd.resumeV2Id());
        p.setLegacyResumeId(cmd.legacyResumeId());
        p.setStage("RESUME_RECEIVED");
        p.setIsRejected(false);
        p.setLifecycleStatus("ACTIVE");
        p.setVersion(0);
        p.setCreatedBy(cmd.createdBy());
        CandidatePosition saved = positions.save(p);
        // 写入初始状态日志
        writeLog(saved.getId(), null, "RESUME_RECEIVED", "SUBMIT", "提交投递", cmd.createdBy());
        log.info("岗位投递: tenantId={}, candidatePositionId={}, candidateId={}, position={}",
                tenantId, saved.getId(), c.getId(), cmd.positionName());
        return saved;
    }

    /**
     * 状态转换。非法转换被拒绝；同状态重复转换幂等。
     */
    @Transactional
    public CandidatePosition transition(Long candidatePositionId, TransitionCommand cmd) {
        Long tenantId = requireTenant();
        CandidatePosition p = loadPosition(candidatePositionId);
        String fromStage = p.getStage();
        String toStage = cmd.toStage();
        if (Objects.equals(fromStage, toStage)) {
            return p; // 幂等
        }
        // 校验转换合法性
        Set<String> allowed = TRANSITIONS.get(fromStage);
        if (allowed == null || !allowed.contains(toStage)) {
            throw new IllegalStateException(
                    "非法状态转换: " + fromStage + " -> " + toStage);
        }
        p.setStage(toStage);
        p.setVersion(p.getVersion() + 1);
        // 拒绝终态
        if ("SCREEN_REJECTED".equals(toStage)) {
            p.setIsRejected(true);
            p.setRejectedReason(cmd.reason());
            p.setRejectedAt(LocalDateTime.now());
        }
        // 入职终态
        if ("HIRED".equals(toStage)) {
            p.setHiredAt(LocalDateTime.now());
        }
        positions.save(p);
        writeLog(p.getId(), fromStage, toStage, cmd.action(), cmd.reason(), cmd.operatedBy());
        log.info("状态转换: tenantId={}, candidatePositionId={}, {} -> {}",
                tenantId, candidatePositionId, fromStage, toStage);
        return p;
    }

    @Transactional
    public CandidatePosition reject(Long candidatePositionId, Long operatedBy, String reason) {
        return transition(candidatePositionId, new TransitionCommand(
                "SCREEN_REJECTED", "REJECT", reason, operatedBy));
    }

    @Transactional
    public CandidatePosition reopen(Long candidatePositionId, Long operatedBy, String reason) {
        Long tenantId = requireTenant();
        CandidatePosition p = loadPosition(candidatePositionId);
        if (!Boolean.TRUE.equals(p.getIsRejected())) {
            throw new IllegalStateException("只有被拒绝的投递可以重开");
        }
        p.setStage("MANUAL_REVIEW");
        p.setIsRejected(false);
        p.setRejectedReason(null);
        p.setRejectedAt(null);
        p.setVersion(p.getVersion() + 1);
        positions.save(p);
        writeLog(p.getId(), "SCREEN_REJECTED", "MANUAL_REVIEW", "REOPEN", reason, operatedBy);
        return p;
    }

    // ==================== 查询 ====================

    @Transactional(readOnly = true)
    public Candidate getCandidate(Long candidateId) {
        return loadCandidate(candidateId);
    }

    @Transactional(readOnly = true)
    public List<Candidate> listCandidates() {
        return candidates.findByTenantIdAndLifecycleStatus(requireTenant(), "ACTIVE");
    }

    @Transactional(readOnly = true)
    public List<Candidate> searchByName(String keyword) {
        return candidates.findByTenantIdAndFullNameContainingAndLifecycleStatus(
                requireTenant(), keyword, "ACTIVE");
    }

    @Transactional(readOnly = true)
    public List<CandidatePosition> listPositionsByCandidate(Long candidateId) {
        Long tenantId = requireTenant();
        if (!candidates.existsByTenantIdAndCandidateCode(tenantId,
                candidates.findByIdAndTenantId(candidateId, tenantId)
                        .map(Candidate::getCandidateCode).orElse(""))) {
            throw new IllegalArgumentException("候选人不存在");
        }
        return positions.findByTenantIdAndCandidateId(tenantId, candidateId);
    }

    @Transactional(readOnly = true)
    public List<CandidatePosition> listPositionsByRequest(Long requestId) {
        return positions.findByTenantIdAndRequestId(requireTenant(), requestId);
    }

    @Transactional(readOnly = true)
    public List<ResumeV2> listResumesByCandidate(Long candidateId) {
        return resumes.findByTenantIdAndCandidateId(requireTenant(), candidateId);
    }

    @Transactional(readOnly = true)
    public List<ResumeAttachment> listAttachments(Long resumeV2Id) {
        return attachments.findByTenantIdAndResumeV2Id(requireTenant(), resumeV2Id);
    }

    @Transactional(readOnly = true)
    public List<Education> listEducations(Long resumeV2Id) {
        return educations.findByTenantIdAndResumeV2IdOrderBySortOrderAsc(requireTenant(), resumeV2Id);
    }

    @Transactional(readOnly = true)
    public List<WorkExperience> listWorkExperiences(Long resumeV2Id) {
        return workExperiences.findByTenantIdAndResumeV2IdOrderBySortOrderAsc(requireTenant(), resumeV2Id);
    }

    @Transactional(readOnly = true)
    public List<CandidatePositionLog> listPositionLogs(Long candidatePositionId) {
        return logs.findByTenantIdAndCandidatePositionIdOrderByOperatedAtAsc(
                requireTenant(), candidatePositionId);
    }

    @Transactional(readOnly = true)
    public List<CandidatePosition> listPositionsByStage(String stage) {
        return positions.findByTenantIdAndStage(requireTenant(), stage);
    }

    @Transactional(readOnly = true)
    public CandidatePosition getPosition(Long positionId) {
        return loadPosition(positionId);
    }

    // ==================== 内部工具 ====================

    private Candidate loadCandidate(Long candidateId) {
        return candidates.findByIdAndTenantId(candidateId, requireTenant())
                .orElseThrow(() -> new IllegalArgumentException("候选人不存在"));
    }

    private CandidatePosition loadPosition(Long positionId) {
        return positions.findByIdAndTenantId(positionId, requireTenant())
                .orElseThrow(() -> new IllegalArgumentException("候选人岗位投递不存在"));
    }

    private void writeLog(Long positionId, String from, String to, String action, String reason, Long operatedBy) {
        CandidatePositionLog logEntry = new CandidatePositionLog();
        logEntry.setCandidatePositionId(positionId);
        logEntry.setFromStage(from);
        logEntry.setToStage(to);
        logEntry.setAction(action);
        logEntry.setReason(reason);
        logEntry.setOperatedBy(operatedBy);
        logEntry.setOperatedAt(LocalDateTime.now());
        logs.save(logEntry);
    }

    private String generateCandidateCode(Long tenantId) {
        return "C-" + LocalDateTime.now().format(CODE_FMT) + "-" + (int) (Math.random() * 1000);
    }

    private Long requireTenant() {
        Long tenantId = TenantContext.getTenantId();
        if (tenantId == null) throw new IllegalStateException("缺少租户上下文");
        return tenantId;
    }

    // ==================== 命令对象 ====================

    public record CreateCandidateCommand(
            String fullName,
            String phoneEncrypted,
            String phoneHash,
            String emailEncrypted,
            String emailHash,
            String gender,
            java.time.LocalDate birthDate,
            String source,
            String currentIntent,
            String tags,
            Long createdBy) { }

    public record UpdateCandidateCommand(
            String fullName,
            String phoneEncrypted,
            String phoneHash,
            String emailEncrypted,
            String emailHash,
            String gender,
            java.time.LocalDate birthDate,
            String currentIntent,
            String tags) { }

    public record UploadResumeCommand(
            Long candidateId,
            String fileName,
            String filePath,
            Long fileSize,
            String fileHash,
            String rawText,
            String source,
            Long legacyResumeId,
            Long createdBy) { }

    public record ParsedResumeCommand(
            String extractedName,
            String extractedPhone,
            String extractedEmail,
            String extractedEducation,
            Double extractedWorkYears,
            String extractedSkills,
            String selfEvaluation) { }

    public record AddAttachmentCommand(
            Long resumeV2Id,
            String attachmentType,
            String fileName,
            String filePath,
            Long fileSize,
            String fileHash,
            String mimeType,
            Long createdBy) { }

    public record AddEducationCommand(
            Long resumeV2Id,
            String schoolName,
            String major,
            String degree,
            java.time.LocalDate startDate,
            java.time.LocalDate endDate,
            Boolean isHighest,
            String gpa) { }

    public record AddWorkExperienceCommand(
            Long resumeV2Id,
            String companyName,
            String positionTitle,
            String department,
            java.time.LocalDate startDate,
            java.time.LocalDate endDate,
            String description,
            Boolean isCurrent) { }

    public record ApplyCommand(
            Long candidateId,
            Long requestId,
            Long postingId,
            Long positionId,
            String positionName,
            Long resumeV2Id,
            Long legacyResumeId,
            Long createdBy) { }

    public record TransitionCommand(
            String toStage,
            String action,
            String reason,
            Long operatedBy) { }
}
