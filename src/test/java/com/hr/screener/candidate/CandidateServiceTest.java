package com.hr.screener.candidate;

import com.hr.screener.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 候选人服务测试：去重、多岗位投递、多简历、状态机、黑名单、租户隔离。
 */
@DataJpaTest(properties = {
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@Import(CandidateService.class)
class CandidateServiceTest {

    @Autowired
    private CandidateService candidateService;

    @Autowired
    private CandidateRepository candidates;

    @Autowired
    private CandidatePositionRepository positions;

    @Autowired
    private ResumeV2Repository resumes;

    @Autowired
    private EducationRepository educations;

    @Autowired
    private WorkExperienceRepository workExperiences;

    @Autowired
    private ResumeAttachmentRepository attachments;

    @BeforeEach
    void setup() {
        TenantContext.setTenantId(7L);
    }

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    // ==================== 候选人创建与去重 ====================

    @Test
    void createCandidateWithDefaults() {
        Candidate c = candidateService.createCandidate(newCreateCmd("张三", "13900000001", "zhangsan@example.com"));
        assertEquals("张三", c.getFullName());
        assertEquals("ACTIVE", c.getLifecycleStatus());
        assertEquals("MANUAL", c.getSource());
        assertNotNull(c.getCandidateCode());
        assertTrue(c.getCandidateCode().startsWith("C-"));
    }

    @Test
    void createCandidateRejectsBlankName() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> candidateService.createCandidate(newCreateCmd("  ", null, null)));
        assertTrue(ex.getMessage().contains("姓名不能为空"));
    }

    @Test
    void dedupByPhoneReturnsExistingCandidate() {
        Candidate c1 = candidateService.createCandidate(newCreateCmd("张三", "13900000001", "a@example.com"));
        // 同手机号不同姓名/邮箱
        Candidate c2 = candidateService.createCandidate(newCreateCmd("李四", "13900000001", "b@example.com"));
        assertEquals(c1.getId(), c2.getId());
        // 原信息不变
        assertEquals("张三", c2.getFullName());
        assertEquals("a@example.com", c2.getEmailHash());
    }

    @Test
    void dedupByEmailReturnsExistingCandidate() {
        Candidate c1 = candidateService.createCandidate(newCreateCmd("张三", "13900000001", "shared@example.com"));
        // 同邮箱不同手机号
        Candidate c2 = candidateService.createCandidate(newCreateCmd("李四", "13900000002", "shared@example.com"));
        assertEquals(c1.getId(), c2.getId());
    }

    @Test
    void dedupPhonePriorityOverEmail() {
        // 第一次：phone=P1, email=E1
        Candidate c1 = candidateService.createCandidate(newCreateCmd("张三", "P1", "E1"));
        // 第二次：phone=P1（命中）, email=E2（不命中）—— 应返回 c1，且不会因为 email 不匹配而新建
        Candidate c2 = candidateService.createCandidate(newCreateCmd("李四", "P1", "E2"));
        assertEquals(c1.getId(), c2.getId());
    }

    @Test
    void updateCandidatePreservesId() {
        Candidate c = candidateService.createCandidate(newCreateCmd("张三", "P1", "E1"));
        Candidate updated = candidateService.updateCandidate(c.getId(),
                new CandidateService.UpdateCandidateCommand(
                        "张三丰", null, null, null, null, "M", null, "Java 后端", "[\"高潜\"]"));
        assertEquals(c.getId(), updated.getId());
        assertEquals("张三丰", updated.getFullName());
        assertEquals("M", updated.getGender());
        assertEquals("Java 后端", updated.getCurrentIntent());
    }

    // ==================== 黑名单 ====================

    @Test
    void blacklistPreventsApplication() {
        Candidate c = candidateService.createCandidate(newCreateCmd("张三", "P1", "E1"));
        candidateService.blacklist(c.getId(), 100L, "造假");
        assertEquals("BLACKLISTED", candidateService.getCandidate(c.getId()).getLifecycleStatus());
        assertNotNull(candidateService.getCandidate(c.getId()).getBlacklistedAt());

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> candidateService.applyForPosition(newApplyCmd(c.getId(), 1L, "Java 工程师")));
        assertTrue(ex.getMessage().contains("黑名单候选人"));
    }

    @Test
    void blacklistIsIdempotent() {
        Candidate c = candidateService.createCandidate(newCreateCmd("张三", "P1", "E1"));
        candidateService.blacklist(c.getId(), 100L, "造假");
        Candidate second = candidateService.blacklist(c.getId(), 100L, "造假");
        assertEquals("BLACKLISTED", second.getLifecycleStatus());
    }

    @Test
    void unblacklistRestoresActive() {
        Candidate c = candidateService.createCandidate(newCreateCmd("张三", "P1", "E1"));
        candidateService.blacklist(c.getId(), 100L, "造假");
        Candidate restored = candidateService.unblacklist(c.getId());
        assertEquals("ACTIVE", restored.getLifecycleStatus());
        assertNull(restored.getBlacklistReason());
        // 现在可以投递
        CandidatePosition p = candidateService.applyForPosition(newApplyCmd(c.getId(), 1L, "Java 工程师"));
        assertEquals("RESUME_RECEIVED", p.getStage());
    }

    // ==================== 多简历与去重 ====================

    @Test
    void uploadResumeIncrementsVersion() {
        Candidate c = candidateService.createCandidate(newCreateCmd("张三", "P1", "E1"));
        ResumeV2 r1 = candidateService.uploadResume(newUploadCmd(c.getId(), "hash1"));
        ResumeV2 r2 = candidateService.uploadResume(newUploadCmd(c.getId(), "hash2"));
        assertEquals(1, r1.getResumeVersion());
        assertEquals(2, r2.getResumeVersion());
        // 第一份设为主简历
        assertEquals(r1.getId(), candidateService.getCandidate(c.getId()).getPrimaryResumeId());
    }

    @Test
    void uploadResumeDedupByFileHash() {
        Candidate c = candidateService.createCandidate(newCreateCmd("张三", "P1", "E1"));
        ResumeV2 r1 = candidateService.uploadResume(newUploadCmd(c.getId(), "shared-hash"));
        ResumeV2 r2 = candidateService.uploadResume(newUploadCmd(c.getId(), "shared-hash"));
        assertEquals(r1.getId(), r2.getId());
        assertEquals(1, candidateService.listResumesByCandidate(c.getId()).size());
    }

    @Test
    void uploadResumeRejectsUnknownCandidate() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> candidateService.uploadResume(newUploadCmd(99999L, "hash")));
        assertTrue(ex.getMessage().contains("候选人不存在"));
    }

    @Test
    void markParsedUpdatesExtractedFields() {
        Candidate c = candidateService.createCandidate(newCreateCmd("张三", "P1", "E1"));
        ResumeV2 r = candidateService.uploadResume(newUploadCmd(c.getId(), "hash"));
        ResumeV2 parsed = candidateService.markParsed(r.getId(), new CandidateService.ParsedResumeCommand(
                "张三", "13900000001", "a@example.com", "BACHELOR", 5.0, "Java,Spring", "自我评价"));
        assertEquals("PARSED", parsed.getParseStatus());
        assertNotNull(parsed.getParsedAt());
        assertEquals("张三", parsed.getExtractedName());
        assertEquals("BACHELOR", parsed.getExtractedEducation());
        assertEquals(5.0, parsed.getExtractedWorkYears());
        assertEquals(1, parsed.getVersion());
    }

    @Test
    void markParsedRejectsAlreadyParsed() {
        Candidate c = candidateService.createCandidate(newCreateCmd("张三", "P1", "E1"));
        ResumeV2 r = candidateService.uploadResume(newUploadCmd(c.getId(), "hash"));
        candidateService.markParsed(r.getId(), new CandidateService.ParsedResumeCommand(
                "张三", null, null, null, null, null, null));
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> candidateService.markParsed(r.getId(), new CandidateService.ParsedResumeCommand(
                        "张三", null, null, null, null, null, null)));
        assertTrue(ex.getMessage().contains("只有 PENDING/PARSING"));
    }

    @Test
    void markDuplicateSetsDedupStatus() {
        Candidate c = candidateService.createCandidate(newCreateCmd("张三", "P1", "E1"));
        ResumeV2 r1 = candidateService.uploadResume(newUploadCmd(c.getId(), "hash1"));
        ResumeV2 r2 = candidateService.uploadResume(newUploadCmd(c.getId(), "hash2"));
        ResumeV2 marked = candidateService.markDuplicate(r2.getId(), r1.getId());
        assertEquals("DUPLICATE", marked.getDedupStatus());
        assertEquals(r1.getId(), marked.getDuplicateOfId());
    }

    // ==================== 附件 ====================

    @Test
    void addAttachmentDedupByFileHash() {
        Candidate c = candidateService.createCandidate(newCreateCmd("张三", "P1", "E1"));
        ResumeV2 r = candidateService.uploadResume(newUploadCmd(c.getId(), "hash1"));
        ResumeAttachment a1 = candidateService.addAttachment(new CandidateService.AddAttachmentCommand(
                r.getId(), "ORIGINAL", "resume.pdf", "/tmp/r.pdf", 1024L, "att-hash", "application/pdf", 1L));
        ResumeAttachment a2 = candidateService.addAttachment(new CandidateService.AddAttachmentCommand(
                r.getId(), "ORIGINAL", "resume.pdf", "/tmp/r.pdf", 1024L, "att-hash", "application/pdf", 1L));
        assertEquals(a1.getId(), a2.getId());
        assertEquals(1, candidateService.listAttachments(r.getId()).size());
    }

    @Test
    void addAttachmentAllowsDifferentTypes() {
        Candidate c = candidateService.createCandidate(newCreateCmd("张三", "P1", "E1"));
        ResumeV2 r = candidateService.uploadResume(newUploadCmd(c.getId(), "hash1"));
        candidateService.addAttachment(new CandidateService.AddAttachmentCommand(
                r.getId(), "ORIGINAL", "resume.pdf", "/tmp/r.pdf", 1024L, "h1", "application/pdf", 1L));
        candidateService.addAttachment(new CandidateService.AddAttachmentCommand(
                r.getId(), "CONVERTED", "resume.docx", "/tmp/r.docx", 2048L, "h2",
                "application/vnd.openxmlformats", 1L));
        assertEquals(2, candidateService.listAttachments(r.getId()).size());
    }

    // ==================== 教育与工作经历 ====================

    @Test
    void addEducationAutoSorts() {
        Candidate c = candidateService.createCandidate(newCreateCmd("张三", "P1", "E1"));
        ResumeV2 r = candidateService.uploadResume(newUploadCmd(c.getId(), "hash1"));
        Education e1 = candidateService.addEducation(new CandidateService.AddEducationCommand(
                r.getId(), "清华大学", "计算机", "MASTER", null, null, true, null));
        Education e2 = candidateService.addEducation(new CandidateService.AddEducationCommand(
                r.getId(), "北大", "数学", "BACHELOR", null, null, false, null));
        assertEquals(0, e1.getSortOrder());
        assertEquals(1, e2.getSortOrder());
        List<Education> list = candidateService.listEducations(r.getId());
        assertEquals(2, list.size());
        assertEquals("清华大学", list.get(0).getSchoolName());
    }

    @Test
    void addWorkExperienceComputesDurationMonths() {
        Candidate c = candidateService.createCandidate(newCreateCmd("张三", "P1", "E1"));
        ResumeV2 r = candidateService.uploadResume(newUploadCmd(c.getId(), "hash1"));
        WorkExperience w = candidateService.addWorkExperience(new CandidateService.AddWorkExperienceCommand(
                r.getId(), "阿里巴巴", "Java 工程师", "中间件",
                LocalDate.of(2020, 1, 1), LocalDate.of(2023, 1, 1),
                "负责中间件", false));
        // 2020-01-01 ~ 2023-01-01 = 36 个月
        assertEquals(36, w.getDurationMonths());
        assertFalse(w.getIsCurrent());
    }

    @Test
    void workExperienceCurrentJobUsesTodayAsEnd() {
        // end_date=null 表示至今，duration_months 应 > 0
        assertEquals(36, WorkExperience.calcDurationMonths(
                LocalDate.now().minusYears(3), null));
    }

    @Test
    void calcDurationMonthsHandlesInvertedRange() {
        // end 早于 start 返回 0
        assertEquals(0, WorkExperience.calcDurationMonths(
                LocalDate.of(2023, 1, 1), LocalDate.of(2020, 1, 1)));
    }

    // ==================== 岗位投递 ====================

    @Test
    void applyCreatesPositionWithInitialStage() {
        Candidate c = candidateService.createCandidate(newCreateCmd("张三", "P1", "E1"));
        CandidatePosition p = candidateService.applyForPosition(newApplyCmd(c.getId(), 1L, "Java 工程师"));
        assertEquals("RESUME_RECEIVED", p.getStage());
        assertFalse(p.getIsRejected());
        assertEquals(0, p.getVersion());
        // 初始状态日志
        List<CandidatePositionLog> logs = candidateService.listPositionLogs(p.getId());
        assertEquals(1, logs.size());
        assertNull(logs.get(0).getFromStage());
        assertEquals("RESUME_RECEIVED", logs.get(0).getToStage());
        assertEquals("SUBMIT", logs.get(0).getAction());
    }

    @Test
    void applyRejectsBlankPositionName() {
        Candidate c = candidateService.createCandidate(newCreateCmd("张三", "P1", "E1"));
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> candidateService.applyForPosition(newApplyCmd(c.getId(), 1L, "  ")));
        assertTrue(ex.getMessage().contains("岗位名称不能为空"));
    }

    @Test
    void applyDedupByCandidateAndRequest() {
        Candidate c = candidateService.createCandidate(newCreateCmd("张三", "P1", "E1"));
        CandidatePosition p1 = candidateService.applyForPosition(newApplyCmd(c.getId(), 1L, "Java 工程师"));
        CandidatePosition p2 = candidateService.applyForPosition(newApplyCmd(c.getId(), 1L, "Java 工程师"));
        assertEquals(p1.getId(), p2.getId());
        assertEquals(1, candidateService.listPositionsByCandidate(c.getId()).size());
    }

    @Test
    void candidateCanApplyMultiplePositions() {
        Candidate c = candidateService.createCandidate(newCreateCmd("张三", "P1", "E1"));
        candidateService.applyForPosition(newApplyCmd(c.getId(), 1L, "Java 工程师"));
        candidateService.applyForPosition(newApplyCmd(c.getId(), 2L, "后端架构师"));
        candidateService.applyForPosition(newApplyCmd(c.getId(), 3L, "技术专家"));
        assertEquals(3, candidateService.listPositionsByCandidate(c.getId()).size());
    }

    @Test
    void applyWithoutRequestIdAllowsMultiple() {
        // requestId=null 时不触发唯一性约束
        Candidate c = candidateService.createCandidate(newCreateCmd("张三", "P1", "E1"));
        candidateService.applyForPosition(new CandidateService.ApplyCommand(
                c.getId(), null, null, null, "Java 工程师", null, null, 1L));
        candidateService.applyForPosition(new CandidateService.ApplyCommand(
                c.getId(), null, null, null, "后端架构师", null, null, 1L));
        assertEquals(2, candidateService.listPositionsByCandidate(c.getId()).size());
    }

    // ==================== 状态机 ====================

    @Test
    void transitionFollowsLegalPath() {
        Candidate c = candidateService.createCandidate(newCreateCmd("张三", "P1", "E1"));
        CandidatePosition p = candidateService.applyForPosition(newApplyCmd(c.getId(), 1L, "Java 工程师"));

        candidateService.transition(p.getId(), new CandidateService.TransitionCommand(
                "PARSING", "PARSE", null, 100L));
        candidateService.transition(p.getId(), new CandidateService.TransitionCommand(
                "PARSED", "PARSE_DONE", null, 100L));
        candidateService.transition(p.getId(), new CandidateService.TransitionCommand(
                "SCREENING", "SCREEN", null, 100L));
        candidateService.transition(p.getId(), new CandidateService.TransitionCommand(
                "SCREENED", "SCREEN_DONE", null, 100L));
        candidateService.transition(p.getId(), new CandidateService.TransitionCommand(
                "MANUAL_REVIEW", "REVIEW", null, 100L));
        candidateService.transition(p.getId(), new CandidateService.TransitionCommand(
                "SHORTLISTED", "SHORTLIST", null, 100L));

        CandidatePosition current = candidateService.getPosition(p.getId());
        assertEquals("SHORTLISTED", current.getStage());
        assertEquals(6, current.getVersion());
        // 6 次转换 + 1 初始 = 7 条日志
        assertEquals(7, candidateService.listPositionLogs(p.getId()).size());
    }

    @Test
    void transitionRejectsIllegalPath() {
        Candidate c = candidateService.createCandidate(newCreateCmd("张三", "P1", "E1"));
        CandidatePosition p = candidateService.applyForPosition(newApplyCmd(c.getId(), 1L, "Java 工程师"));

        // RESUME_RECEIVED -> SCREENED 是非法跳跃
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> candidateService.transition(p.getId(), new CandidateService.TransitionCommand(
                        "SCREENED", "SHORTCUT", null, 100L)));
        assertTrue(ex.getMessage().contains("非法状态转换"));
    }

    @Test
    void transitionSameStageIsIdempotent() {
        Candidate c = candidateService.createCandidate(newCreateCmd("张三", "P1", "E1"));
        CandidatePosition p = candidateService.applyForPosition(newApplyCmd(c.getId(), 1L, "Java 工程师"));
        CandidatePosition same = candidateService.transition(p.getId(), new CandidateService.TransitionCommand(
                "RESUME_RECEIVED", "NOOP", null, 100L));
        assertEquals(p.getId(), same.getId());
        assertEquals("RESUME_RECEIVED", same.getStage());
        assertEquals(0, same.getVersion()); // 版本未递增
        // 日志未新增
        assertEquals(1, candidateService.listPositionLogs(p.getId()).size());
    }

    @Test
    void rejectMarksIsRejectedAndReason() {
        Candidate c = candidateService.createCandidate(newCreateCmd("张三", "P1", "E1"));
        CandidatePosition p = candidateService.applyForPosition(newApplyCmd(c.getId(), 1L, "Java 工程师"));
        // 推到 MANUAL_REVIEW
        candidateService.transition(p.getId(), new CandidateService.TransitionCommand(
                "PARSING", "PARSE", null, 100L));
        candidateService.transition(p.getId(), new CandidateService.TransitionCommand(
                "PARSED", "PARSE_DONE", null, 100L));
        candidateService.transition(p.getId(), new CandidateService.TransitionCommand(
                "SCREENING", "SCREEN", null, 100L));
        candidateService.transition(p.getId(), new CandidateService.TransitionCommand(
                "SCREENED", "SCREEN_DONE", null, 100L));
        candidateService.transition(p.getId(), new CandidateService.TransitionCommand(
                "MANUAL_REVIEW", "REVIEW", null, 100L));

        CandidatePosition rejected = candidateService.reject(p.getId(), 100L, "学历不符");
        assertEquals("SCREEN_REJECTED", rejected.getStage());
        assertTrue(rejected.getIsRejected());
        assertEquals("学历不符", rejected.getRejectedReason());
        assertNotNull(rejected.getRejectedAt());
    }

    @Test
    void reopenRestoresToManualReview() {
        Candidate c = candidateService.createCandidate(newCreateCmd("张三", "P1", "E1"));
        CandidatePosition p = candidateService.applyForPosition(newApplyCmd(c.getId(), 1L, "Java 工程师"));
        // 先 reject
        candidateService.transition(p.getId(), new CandidateService.TransitionCommand(
                "PARSING", "PARSE", null, 100L));
        candidateService.transition(p.getId(), new CandidateService.TransitionCommand(
                "SCREEN_REJECTED", "PARSE_REJECT", "解析失败", 100L));
        assertTrue(candidateService.getPosition(p.getId()).getIsRejected());

        CandidatePosition reopened = candidateService.reopen(p.getId(), 100L, "误判");
        assertEquals("MANUAL_REVIEW", reopened.getStage());
        assertFalse(reopened.getIsRejected());
        assertNull(reopened.getRejectedReason());
    }

    @Test
    void reopenRejectsNonRejectedPosition() {
        Candidate c = candidateService.createCandidate(newCreateCmd("张三", "P1", "E1"));
        CandidatePosition p = candidateService.applyForPosition(newApplyCmd(c.getId(), 1L, "Java 工程师"));
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> candidateService.reopen(p.getId(), 100L, "x"));
        assertTrue(ex.getMessage().contains("只有被拒绝的投递可以重开"));
    }

    @Test
    void positionLogsAppendInOrder() throws InterruptedException {
        Candidate c = candidateService.createCandidate(newCreateCmd("张三", "P1", "E1"));
        CandidatePosition p = candidateService.applyForPosition(newApplyCmd(c.getId(), 1L, "Java 工程师"));
        Thread.sleep(10);
        candidateService.transition(p.getId(), new CandidateService.TransitionCommand(
                "PARSING", "PARSE", null, 100L));
        Thread.sleep(10);
        candidateService.transition(p.getId(), new CandidateService.TransitionCommand(
                "PARSED", "PARSE_DONE", null, 100L));

        List<CandidatePositionLog> logs = candidateService.listPositionLogs(p.getId());
        assertEquals(3, logs.size());
        for (int i = 1; i < logs.size(); i++) {
            assertFalse(logs.get(i).getOperatedAt().isBefore(logs.get(i - 1).getOperatedAt()));
        }
    }

    // ==================== 查询与租户隔离 ====================

    @Test
    void searchByNameFuzzyMatches() {
        candidateService.createCandidate(newCreateCmd("张三", "P1", "E1"));
        candidateService.createCandidate(newCreateCmd("张三丰", "P2", "E2"));
        candidateService.createCandidate(newCreateCmd("李四", "P3", "E3"));

        assertEquals(2, candidateService.searchByName("张").size());
        assertEquals(1, candidateService.searchByName("李四").size());
    }

    @Test
    void listPositionsByRequestReturnsMatching() {
        Candidate c1 = candidateService.createCandidate(newCreateCmd("张三", "P1", "E1"));
        Candidate c2 = candidateService.createCandidate(newCreateCmd("李四", "P2", "E2"));
        candidateService.applyForPosition(newApplyCmd(c1.getId(), 100L, "Java"));
        candidateService.applyForPosition(newApplyCmd(c2.getId(), 100L, "Java"));
        candidateService.applyForPosition(newApplyCmd(c2.getId(), 200L, "后端"));

        assertEquals(2, candidateService.listPositionsByRequest(100L).size());
        assertEquals(1, candidateService.listPositionsByRequest(200L).size());
    }

    @Test
    void listPositionsByStageReturnsMatching() {
        Candidate c1 = candidateService.createCandidate(newCreateCmd("张三", "P1", "E1"));
        Candidate c2 = candidateService.createCandidate(newCreateCmd("李四", "P2", "E2"));
        CandidatePosition p1 = candidateService.applyForPosition(newApplyCmd(c1.getId(), 1L, "Java"));
        CandidatePosition p2 = candidateService.applyForPosition(newApplyCmd(c2.getId(), 2L, "后端"));
        // p2 推进到 PARSING
        candidateService.transition(p2.getId(), new CandidateService.TransitionCommand(
                "PARSING", "PARSE", null, 100L));

        assertEquals(1, candidateService.listPositionsByStage("RESUME_RECEIVED").size());
        assertEquals(1, candidateService.listPositionsByStage("PARSING").size());
    }

    @Test
    void crossTenantAccessRejected() {
        Candidate c = candidateService.createCandidate(newCreateCmd("张三", "P1", "E1"));
        TenantContext.setTenantId(8L);
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> candidateService.getCandidate(c.getId()));
        assertTrue(ex.getMessage().contains("候选人不存在"));
    }

    @Test
    void crossTenantDedupDoesNotInterfere() {
        // 租户 7 创建一个候选人
        candidateService.createCandidate(newCreateCmd("张三", "shared-phone", "shared-email"));

        // 切换到租户 8，相同手机号应能新建（不跨租户去重）
        TenantContext.setTenantId(8L);
        Candidate c2 = candidateService.createCandidate(newCreateCmd("张三", "shared-phone", "shared-email"));
        assertNotNull(c2.getId());

        // 切回租户 7 验证仍能命中
        TenantContext.setTenantId(7L);
        Candidate c3 = candidateService.createCandidate(newCreateCmd("王五", "shared-phone", "different-email"));
        // 应命中租户 7 已存在的候选人
        Optional<Candidate> existing = candidates.findByTenantIdAndPhoneHash(7L, "shared-phone");
        assertTrue(existing.isPresent());
        assertEquals(c3.getId(), existing.get().getId());
    }

    // ==================== 辅助方法 ====================

    private CandidateService.CreateCandidateCommand newCreateCmd(String name, String phone, String email) {
        return new CandidateService.CreateCandidateCommand(
                name, "ENC-" + phone, phone, "ENC-" + email, email,
                "M", LocalDate.of(1990, 1, 1), "MANUAL", "Java 后端", "[\"高潜\"]", 1L);
    }

    private CandidateService.UploadResumeCommand newUploadCmd(Long candidateId, String fileHash) {
        return new CandidateService.UploadResumeCommand(
                candidateId, "resume.pdf", "/tmp/r.pdf", 1024L, fileHash,
                "raw text", "MANUAL_UPLOAD", null, 1L);
    }

    private CandidateService.ApplyCommand newApplyCmd(Long candidateId, Long requestId, String positionName) {
        return new CandidateService.ApplyCommand(
                candidateId, requestId, null, null, positionName, null, null, 1L);
    }
}
