package com.hr.screener.service;

import com.hr.screener.entity.Resume;
import com.hr.screener.repository.ResumeRepository;
import com.hr.screener.tenant.TenantContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 简历去重服务（多字段分级匹配）
 *
 * 职责：简历解析完成后，检测是否已有同一候选人的历史简历。
 *
 * 去重规则（四级匹配，从强到弱）：
 * - 一级匹配（精确）：姓名 + 手机号 → DUPLICATE
 * - 二级匹配（强）：姓名 + 邮箱 → DUPLICATE（同人不同手机号）
 * - 三级匹配（中）：姓名 + 院校 + 专业 → PENDING_CONFIRM
 * - 四级匹配（弱）：仅姓名 → PENDING_CONFIRM
 * - 无匹配 → NEW
 *
 * 当检测到重复时，比较两份简历的完整度，标记 betterResumeId 指示保留哪一份。
 * 比较维度：数据完整度 > 上传时间（新优先）> 学历等级
 *
 * 集成说明：本服务在 ScreeningService.doParse() 中解析完成后自动调用。
 * 也可通过简道云对接层调用，用于简道云表单数据的去重检查。
 */
@Slf4j
@Service
public class DeduplicationService {

    private final ResumeRepository resumeRepository;

    public DeduplicationService(ResumeRepository resumeRepository) {
        this.resumeRepository = resumeRepository;
    }

    /**
     * 检测简历去重状态（多字段分级匹配）
     *
     * @param resume 已解析完成的简历（含姓名、手机号、邮箱、院校、专业等）
     * @return 去重结果（含 status / reason / duplicateOfId / betterResumeId）
     */
    public DedupResult checkDedup(Resume resume) {
        DedupResult result = new DedupResult();

        String name = resume.getCandidateName();
        String phone = resume.getPhone();
        String email = resume.getEmail();
        String school = resume.getSchool();
        String major = resume.getMajor();
        Long tenantId = resume.getTenantId() != null ? resume.getTenantId() : TenantContext.getTenantId();

        if (name == null || name.trim().isEmpty()) {
            result.status = "NEW";
            result.reason = "未提取到姓名，跳过去重检查";
            return result;
        }

        if (tenantId == null) {
            result.status = "NEW";
            result.reason = "无租户上下文，跳过去重检查";
            return result;
        }

        String trimmedName = name.trim();

        // ===== 一级匹配（精确）：姓名 + 手机号 → DUPLICATE =====
        if (phone != null && !phone.trim().isEmpty()) {
            List<Resume> exactMatches = resumeRepository
                    .findByTenantIdAndCandidateNameAndPhone(tenantId, trimmedName, phone.trim());

            exactMatches = exactMatches.stream()
                    .filter(r -> !r.getId().equals(resume.getId()))
                    .toList();

            if (!exactMatches.isEmpty()) {
                Resume existing = exactMatches.get(0);
                result.status = "DUPLICATE";
                result.duplicateOfId = existing.getId();
                result.betterResumeId = pickBetterResume(resume, existing);
                result.reason = String.format("姓名'%s' + 手机号'%s'已存在（简历ID: %d）",
                        name, maskPhone(phone), existing.getId());
                log.info("简历去重-一级精确匹配: resumeId={}, 重复={}, better={}",
                        resume.getId(), result.duplicateOfId, result.betterResumeId);
                return result;
            }
        }

        // ===== 二级匹配（强）：姓名 + 邮箱 → DUPLICATE =====
        if (email != null && !email.trim().isEmpty()) {
            List<Resume> emailMatches = resumeRepository
                    .findByTenantIdAndCandidateNameAndEmail(tenantId, trimmedName, email.trim());

            emailMatches = emailMatches.stream()
                    .filter(r -> !r.getId().equals(resume.getId()))
                    .toList();

            if (!emailMatches.isEmpty()) {
                Resume existing = emailMatches.get(0);
                result.status = "DUPLICATE";
                result.duplicateOfId = existing.getId();
                result.betterResumeId = pickBetterResume(resume, existing);
                result.reason = String.format("姓名'%s' + 邮箱'%s'已存在（简历ID: %d，同人不同手机号）",
                        name, maskEmail(email), existing.getId());
                log.info("简历去重-二级强匹配: resumeId={}, 重复={}, better={}",
                        resume.getId(), result.duplicateOfId, result.betterResumeId);
                return result;
            }
        }

        // ===== 三级匹配（中）：姓名 + 院校 + 专业 → PENDING_CONFIRM =====
        if (school != null && !school.trim().isEmpty()
                && major != null && !major.trim().isEmpty()) {
            List<Resume> schoolMatches = resumeRepository
                    .findByTenantIdAndCandidateNameAndSchool(tenantId, trimmedName, school.trim());

            schoolMatches = schoolMatches.stream()
                    .filter(r -> !r.getId().equals(resume.getId()))
                    .filter(r -> major.trim().equalsIgnoreCase(
                            r.getMajor() != null ? r.getMajor().trim() : ""))
                    .toList();

            if (!schoolMatches.isEmpty()) {
                Resume existing = schoolMatches.get(0);
                result.status = "PENDING_CONFIRM";
                result.duplicateOfId = existing.getId();
                result.betterResumeId = pickBetterResume(resume, existing);
                result.reason = String.format("姓名'%s' + 院校'%s' + 专业'%s'匹配（简历ID: %d），请确认是否同一人",
                        name, school, major, existing.getId());
                log.info("简历去重-三级中匹配: resumeId={}, 疑似={}, better={}",
                        resume.getId(), result.duplicateOfId, result.betterResumeId);
                return result;
            }
        }

        // ===== 四级匹配（弱）：仅姓名 → PENDING_CONFIRM =====
        List<Resume> nameMatches = resumeRepository
                .findByTenantIdAndCandidateNameContainingIgnoreCase(tenantId, trimmedName);

        nameMatches = nameMatches.stream()
                .filter(r -> !r.getId().equals(resume.getId()))
                .filter(r -> trimmedName.equalsIgnoreCase(r.getCandidateName()))
                .toList();

        if (!nameMatches.isEmpty()) {
            Resume existing = nameMatches.get(0);
            result.status = "PENDING_CONFIRM";
            result.duplicateOfId = existing.getId();
            result.betterResumeId = pickBetterResume(resume, existing);
            result.reason = String.format("存在同名候选人'%s'（简历ID: %d），请确认是否同一人",
                    name, existing.getId());
            log.info("简历去重-四级弱匹配: resumeId={}, 同名={}, better={}",
                    resume.getId(), result.duplicateOfId, result.betterResumeId);
            return result;
        }

        result.status = "NEW";
        result.reason = "未找到匹配的已有简历";
        log.info("简历去重-新候选人: resumeId={}", resume.getId());
        return result;
    }

    /**
     * 比较两份简历，返回更优的那一份的 ID
     *
     * 比较维度（优先级从高到低）：
     * 1. 数据完整度（非空字段越多越好）
     * 2. 上传时间（新上传的优先）
     * 3. 学历等级（高学历优先）
     *
     * @param current  当前正在去重检查的简历
     * @param existing 已存在的简历
     * @return 更优简历的 ID
     */
    private Long pickBetterResume(Resume current, Resume existing) {
        int currentScore = completenessScore(current);
        int existingScore = completenessScore(existing);

        if (currentScore != existingScore) {
            return currentScore > existingScore ? current.getId() : existing.getId();
        }

        // 完整度相同 → 比较上传时间（新的优先）
        LocalDateTime currentCreated = current.getCreatedAt();
        LocalDateTime existingCreated = existing.getCreatedAt();
        if (currentCreated != null && existingCreated != null) {
            return currentCreated.isAfter(existingCreated) ? current.getId() : existing.getId();
        }
        if (currentCreated != null) return current.getId();
        if (existingCreated != null) return existing.getId();

        // 时间也没有 → 比较学历等级
        int currentEduRank = eduRank(current.getEducation());
        int existingEduRank = eduRank(existing.getEducation());
        return currentEduRank >= existingEduRank ? current.getId() : existing.getId();
    }

    /**
     * 计算简历数据完整度得分（非空字段数）
     */
    private int completenessScore(Resume r) {
        int score = 0;
        if (isPresent(r.getCandidateName())) score++;
        if (isPresent(r.getPhone())) score++;
        if (isPresent(r.getEmail())) score++;
        if (isPresent(r.getGender())) score++;
        if (r.getAge() > 0) score++;
        if (isPresent(r.getEducation())) score++;
        if (isPresent(r.getSchool())) score++;
        if (isPresent(r.getMajor())) score++;
        if (r.getWorkYears() > 0) score++;
        if (isPresent(r.getSkills())) score++;
        if (isPresent(r.getWorkExperiences())) score++;
        if (isPresent(r.getSelfEvaluation())) score++;
        if (isPresent(r.getRawText())) score++;
        return score;
    }

    /**
     * 学历等级排序值（越高越好）
     */
    private int eduRank(String education) {
        if (education == null) return 0;
        return switch (education.trim()) {
            case "博士" -> 5;
            case "硕士" -> 4;
            case "本科" -> 3;
            case "大专" -> 2;
            case "高中" -> 1;
            default -> 0;
        };
    }

    private boolean isPresent(String s) {
        return s != null && !s.trim().isEmpty() && !"[]".equals(s.trim());
    }

    /**
     * 手机号脱敏（日志中不显示完整手机号）
     */
    private String maskPhone(String phone) {
        if (phone == null || phone.length() < 7) return "****";
        return phone.substring(0, 3) + "****" + phone.substring(phone.length() - 4);
    }

    /**
     * 邮箱脱敏
     */
    private String maskEmail(String email) {
        if (email == null || !email.contains("@")) return "****";
        int at = email.indexOf("@");
        if (at <= 1) return "****" + email.substring(at);
        return email.substring(0, 1) + "***" + email.substring(at);
    }

    /**
     * 去重结果
     */
    public static class DedupResult {
        /** NEW / DUPLICATE / PENDING_CONFIRM */
        public String status;
        /** 去重原因说明 */
        public String reason;
        /** 重复的源简历ID（如果检测到重复） */
        public Long duplicateOfId;
        /** 更优简历的ID（指示保留哪一份，便于 HR 合并/清理） */
        public Long betterResumeId;
    }
}
