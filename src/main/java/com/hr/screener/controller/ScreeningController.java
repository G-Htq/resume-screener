package com.hr.screener.controller;

import cn.dev33.satoken.annotation.SaCheckRole;
import com.hr.screener.entity.LifecycleStatus;
import com.hr.screener.entity.Resume;
import com.hr.screener.entity.ScreeningResult;
import com.hr.screener.llm.MultiLlmService;
import com.hr.screener.repository.ResumeRepository;
import com.hr.screener.repository.ScreeningResultRepository;
import com.hr.screener.service.ResumeParseExecutor;
import com.hr.screener.service.ScreeningService;
import com.hr.screener.tenant.TenantContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.*;
/**
 * 简历筛选接口
 */
@Slf4j
@RestController
@RequestMapping("/api")
public class ScreeningController {

    private final ScreeningService screeningService;
    private final ResumeParseExecutor resumeParseExecutor;
    private final MultiLlmService llmService;
    private final ResumeRepository resumeRepository;
    private final ScreeningResultRepository resultRepository;

    public ScreeningController(ScreeningService screeningService,
                                ResumeParseExecutor resumeParseExecutor,
                                MultiLlmService llmService,
                                ResumeRepository resumeRepository,
                                ScreeningResultRepository resultRepository) {
        this.screeningService = screeningService;
        this.resumeParseExecutor = resumeParseExecutor;
        this.llmService = llmService;
        this.resumeRepository = resumeRepository;
        this.resultRepository = resultRepository;
    }

    // ==================== 简历管理 ====================

    /**
     * 上传简历（支持批量）
     *
     * 上传后立即返回 PARSING 状态，解析在后台线程池并行进行。
     * 前端轮询 /api/resumes 或 /api/resumes/{id} 查看 status 变化（PARSING → PARSED/FAILED）。
     */
    @PostMapping("/resumes/upload")
    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = cn.dev33.satoken.annotation.SaMode.OR)
    public ResponseEntity<List<Map<String, Object>>> uploadResumes(
            @RequestParam("files") MultipartFile[] files,
            @RequestParam(value = "provider", required = false) String provider) {

        if (files == null || files.length == 0) {
            return ResponseEntity.badRequest().body(List.of(Map.of("error", "请选择要上传的文件")));
        }

        List<Map<String, Object>> results = new ArrayList<>();
        for (MultipartFile file : files) {
            try {
                // 同步：保存文件 + 创建 PARSING 记录（快速）
                Resume resume = screeningService.uploadAndParse(file, provider);
                // 异步：提交到线程池解析（不阻塞响应）
                resumeParseExecutor.parseAsync(resume.getId(), resume.getFilePath(), resume.getFileName(), provider);
                results.add(Map.of(
                    "id", resume.getId(),
                    "fileName", resume.getFileName(),
                    "status", resume.getStatus(),
                    "candidateName", resume.getCandidateName() != null ? resume.getCandidateName() : ""
                ));
            } catch (IllegalArgumentException e) {
                results.add(Map.of(
                    "fileName", file.getOriginalFilename() != null ? file.getOriginalFilename() : "unknown",
                    "status", "FAILED",
                    "error", e.getMessage()
                ));
            } catch (Exception e) {
                log.error("上传简历失败: {}", file.getOriginalFilename(), e);
                results.add(Map.of(
                    "fileName", file.getOriginalFilename() != null ? file.getOriginalFilename() : "unknown",
                    "status", "FAILED",
                    "error", "上传失败，请稍后重试"
                ));
            }
        }
        return ResponseEntity.ok(results);
    }

    /**
     * 查询当前租户的所有简历（支持多条件过滤）
     *
     * 过滤参数（均可选）：
     * - education: 按学历精确匹配
     * - major: 按专业模糊匹配（contains）
     * - status: 按解析状态过滤（PARSING/PARSED/FAILED）
     * - dedupStatus: 按去重状态过滤（NEW/DUPLICATE/PENDING_CONFIRM）
     * - candidateName: 按候选人姓名模糊匹配（contains）
     * - minWorkYears: 最低工作年限
     */
    @GetMapping("/resumes")
    public List<Resume> listResumes(
            @RequestParam(required = false) String education,
            @RequestParam(required = false) String major,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String dedupStatus,
            @RequestParam(required = false) String candidateName,
            @RequestParam(required = false) Double minWorkYears) {

        Long tid = TenantContext.getTenantId();
        if (tid == null) {
            return Collections.emptyList();
        }

        // 所有过滤参数都为空时走简单查询（兼容旧行为）
        if (isBlank(education) && isBlank(major) && isBlank(status)
                && isBlank(dedupStatus) && isBlank(candidateName) && minWorkYears == null) {
            return resumeRepository.findByTenantIdOrderByCreatedAtDesc(tid);
        }

        return resumeRepository.findByFilters(tid,
                isBlank(education) ? null : education,
                isBlank(major) ? null : major,
                isBlank(status) ? null : status,
                isBlank(dedupStatus) ? null : dedupStatus,
                isBlank(candidateName) ? null : candidateName,
                minWorkYears);
    }

    private boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }

    /** 查询单个简历 */
    @GetMapping("/resumes/{id}")
    public ResponseEntity<Resume> getResume(@PathVariable Long id) {
        Long tid = TenantContext.getTenantId();
        if (tid == null) return ResponseEntity.status(401).build();
        return resumeRepository.findByIdAndTenantId(id, tid)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    /** 删除简历（软删除：标记 lifecycleStatus=DELETED，保留文件和筛选结果） */
    @DeleteMapping("/resumes/{id}")
    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = cn.dev33.satoken.annotation.SaMode.OR)
    public ResponseEntity<Void> deleteResume(@PathVariable Long id,
                                              @RequestParam(required = false) String reason) {
        Long tid = TenantContext.getTenantId();
        if (tid == null) return ResponseEntity.status(401).build();
        return resumeRepository.findByIdAndTenantId(id, tid).map(resume -> {
            resume.setLifecycleStatus(LifecycleStatus.DELETED);
            resume.setDeletedAt(LocalDateTime.now());
            if (reason != null) resume.setDeleteReason(reason);
            resumeRepository.save(resume);
            return ResponseEntity.noContent().<Void>build();
        }).orElse(ResponseEntity.notFound().build());
    }

    // ==================== 回收站 ====================

    /** 回收站列表 */
    @GetMapping("/resumes/trash")
    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = cn.dev33.satoken.annotation.SaMode.OR)
    public List<Resume> listTrash() {
        Long tid = TenantContext.getTenantId();
        if (tid == null) return Collections.emptyList();
        return resumeRepository.findTrashByTenantId(tid);
    }

    /** 回收站恢复 */
    @PostMapping("/resumes/{id}/restore")
    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = cn.dev33.satoken.annotation.SaMode.OR)
    public ResponseEntity<Void> restoreResume(@PathVariable Long id) {
        Long tid = TenantContext.getTenantId();
        if (tid == null) return ResponseEntity.status(401).build();
        Optional<Resume> opt = resumeRepository.findByIdAndTenantIdIncludingDeleted(id, tid);
        if (opt.isEmpty()) return ResponseEntity.notFound().build();
        Resume resume = opt.get();
        if (resume.getLifecycleStatus() != LifecycleStatus.DELETED) {
            return ResponseEntity.badRequest().build();
        }
        resume.setLifecycleStatus(LifecycleStatus.ACTIVE);
        resume.setDeletedAt(null);
        resume.setDeletedBy(null);
        resume.setDeleteReason(null);
        resumeRepository.save(resume);
        return ResponseEntity.noContent().build();
    }

    /** 永久删除（仅 SUPER_ADMIN，删除文件+筛选结果+硬删除） */
    @DeleteMapping("/resumes/{id}/purge")
    @SaCheckRole("SUPER_ADMIN")
    public ResponseEntity<Void> purgeResume(@PathVariable Long id) {
        Long tid = TenantContext.getTenantId();
        if (tid == null) return ResponseEntity.status(401).build();
        Optional<Resume> opt = resumeRepository.findByIdAndTenantIdIncludingDeleted(id, tid);
        if (opt.isEmpty()) return ResponseEntity.notFound().build();
        Resume resume = opt.get();
        // 删除筛选结果
        resultRepository.deleteByResumeId(id);
        // 删除磁盘文件
        String filePath = resume.getFilePath();
        if (filePath != null) {
            try {
                java.nio.file.Files.deleteIfExists(java.nio.file.Paths.get(filePath));
            } catch (Exception e) {
                log.warn("永久删除时清理文件失败: {}", filePath, e);
            }
        }
        resumeRepository.deleteById(id);
        return ResponseEntity.noContent().build();
    }

    // ==================== 筛选操作 ====================

    /** 一键全量筛选：所有简历 × 所有岗位 */
    @PostMapping("/screen/all")
    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = cn.dev33.satoken.annotation.SaMode.OR)
    public Map<String, Object> screenAll(
            @RequestParam(value = "provider", required = false) String provider) throws Exception {
        List<ScreeningResult> results = screeningService.screenAll(provider);
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("total", results.size());
        res.put("strongRecommend", results.stream().filter(r -> "强烈推荐".equals(r.getRecommendation())).count());
        res.put("recommend", results.stream().filter(r -> "推荐".equals(r.getRecommendation())).count());
        res.put("pending", results.stream().filter(r -> "待定".equals(r.getRecommendation())).count());
        res.put("notRecommend", results.stream().filter(r -> "不推荐".equals(r.getRecommendation())).count());
        res.put("results", results);
        return res;
    }

    /** 筛选一份简历 vs 所有启用岗位 */
    @PostMapping("/screen/{resumeId}/all-jobs")
    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = cn.dev33.satoken.annotation.SaMode.OR)
    public List<ScreeningResult> screenOneResume(
            @PathVariable Long resumeId,
            @RequestParam(value = "provider", required = false) String provider) throws Exception {
        return screeningService.screenResumeAgainstAllJobs(resumeId, provider);
    }

    /** 筛选所有简历 vs 指定岗位 */
    @PostMapping("/screen/job/{jobId}/all-resumes")
    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = cn.dev33.satoken.annotation.SaMode.OR)
    public List<ScreeningResult> screenAllForJob(
            @PathVariable Long jobId,
            @RequestParam(value = "provider", required = false) String provider) throws Exception {
        return screeningService.screenAllResumesForJob(jobId, provider);
    }

    /** 筛选单份简历 vs 单个岗位 */
    @PostMapping("/screen/{resumeId}/{jobId}")
    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = cn.dev33.satoken.annotation.SaMode.OR)
    public ScreeningResult screenOne(
            @PathVariable Long resumeId,
            @PathVariable Long jobId,
            @RequestParam(value = "provider", required = false) String provider) throws Exception {
        return screeningService.screenResume(resumeId, jobId, provider);
    }

    // ==================== 筛选结果查询 ====================

    /** 查询当前租户的筛选结果（按得分降序） */
    @GetMapping("/results")
    public List<ScreeningResult> listResults() {
        Long tid = TenantContext.getTenantId();
        if (tid == null) return Collections.emptyList();
        return resultRepository.findByTenantIdOrderByTotalScoreDesc(tid);
    }

    @GetMapping("/results/resume/{resumeId}")
    public List<ScreeningResult> getResultsByResume(@PathVariable Long resumeId) {
        Long tid = TenantContext.getTenantId();
        if (tid == null) return Collections.emptyList();
        return resultRepository.findByResumeIdAndTenantId(resumeId, tid);
    }

    @GetMapping("/results/job/{jobId}")
    public List<ScreeningResult> getResultsByJob(@PathVariable Long jobId) {
        Long tid = TenantContext.getTenantId();
        if (tid == null) return Collections.emptyList();
        return resultRepository.findByJobIdAndTenantId(jobId, tid);
    }

    /** 获取当前租户的统计数据 */
    @GetMapping("/stats")
    public Map<String, Object> getStats() {
        Long tid = TenantContext.getTenantId();
        if (tid == null) {
            Map<String, Object> empty = new LinkedHashMap<>();
            empty.put("totalResumes", 0);
            empty.put("parsedResumes", 0);
            empty.put("totalScreenings", 0);
            empty.put("strongRecommend", 0);
            empty.put("recommend", 0);
            empty.put("pending", 0);
            empty.put("notRecommend", 0);
            empty.put("avgKeywordScore", 0);
            return empty;
        }
        List<ScreeningResult> all = resultRepository.findByTenantId(tid);
        List<Resume> resumes = resumeRepository.findByTenantId(tid);

        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("totalResumes", resumes.size());
        stats.put("parsedResumes", resumes.stream().filter(r -> "PARSED".equals(r.getStatus())).count());
        stats.put("totalScreenings", all.size());
        stats.put("strongRecommend", all.stream().filter(r -> "强烈推荐".equals(r.getRecommendation())).count());
        stats.put("recommend", all.stream().filter(r -> "推荐".equals(r.getRecommendation())).count());
        stats.put("pending", all.stream().filter(r -> "待定".equals(r.getRecommendation())).count());
        stats.put("notRecommend", all.stream().filter(r -> "不推荐".equals(r.getRecommendation())).count());

        // 关键词匹配统计
        stats.put("avgKeywordScore", all.isEmpty() ? 0
                : (int) all.stream().filter(r -> r.getKeywordScore() > 0)
                        .mapToInt(ScreeningResult::getKeywordScore).average().orElse(0));

        return stats;
    }

    /**
     * 导出筛选结果为CSV（HR可下载，方便截图给杨星验收）
     *
     * GET /api/results/export
     */
    @GetMapping("/results/export")
    public ResponseEntity<byte[]> exportResults() {
        Long tid = TenantContext.getTenantId();
        List<ScreeningResult> results = tid != null
                ? resultRepository.findByTenantIdOrderByTotalScoreDesc(tid)
                : Collections.emptyList();

        StringBuilder csv = new StringBuilder();
        // BOM头，确保Excel正确识别UTF-8
        csv.append("﻿");
        // 表头
        csv.append("序号,候选人,岗位,AI匹配度,关键词匹配度,关键词命中,推荐等级,匹配技能,缺失技能,总结,筛选时间\n");

        int idx = 1;
        for (ScreeningResult r : results) {
            csv.append(idx++).append(",");
            csv.append(safeCsv(r.getResume() != null ? r.getResume().getCandidateName() : "")).append(",");
            csv.append(safeCsv(r.getJob() != null ? r.getJob().getJobName() : "")).append(",");
            csv.append(r.getTotalScore()).append(",");
            csv.append(r.getKeywordScore()).append(",");
            csv.append(safeCsv(r.getKeywordMatch())).append(",");
            csv.append(safeCsv(r.getRecommendation())).append(",");
            csv.append(safeCsv(r.getMatchedSkills())).append(",");
            csv.append(safeCsv(r.getMissingSkills())).append(",");
            csv.append(safeCsv(r.getSummary())).append(",");
            csv.append(r.getScreenedAt() != null ? r.getScreenedAt().toString() : "").append("\n");
        }

        byte[] bytes = csv.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);

        return ResponseEntity.ok()
                .header("Content-Type", "text/csv; charset=UTF-8")
                .header("Content-Disposition", "attachment; filename=screening_results.csv")
                .body(bytes);
    }

    private String safeCsv(String value) {
        if (value == null) return "";
        // CSV转义：包含逗号、引号、换行的字段用双引号包裹
        if (value.contains(",") || value.contains("\"") || value.contains("\n")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }
}
