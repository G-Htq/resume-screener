package com.hr.screener.controller;

import cn.dev33.satoken.annotation.SaCheckRole;
import com.hr.screener.entity.JobRequirement;
import com.hr.screener.repository.JobRepository;
import com.hr.screener.service.JobTypeStrategyService;
import com.hr.screener.tenant.TenantContext;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 岗位需求 CRUD 接口（多租户隔离）
 */
@RestController
@RequestMapping("/api/jobs")
public class JobController {

    private final JobRepository jobRepository;
    private final JobTypeStrategyService jobTypeStrategyService;

    public JobController(JobRepository jobRepository, JobTypeStrategyService jobTypeStrategyService) {
        this.jobRepository = jobRepository;
        this.jobTypeStrategyService = jobTypeStrategyService;
    }

    /** 获取所有岗位类型（供前端下拉选择） */
    @GetMapping("/types")
    public List<Map<String, String>> getJobTypes() {
        return jobTypeStrategyService.getAllJobTypes();
    }

    /**
     * 查询当前租户的所有岗位（支持多条件过滤）
     *
     * 过滤参数（均可选）：
     * - keyword: 按岗位名称模糊搜索（兼容旧参数）
     * - department: 按部门精确匹配
     * - active: 按启用状态过滤（true/false）
     * - jobType: 按岗位类型精确匹配（TECH/SALES/MANAGEMENT/...）
     * - minEducation: 按最低学历要求精确匹配
     * - keywords: 搜索关键词字段（contains）
     */
    @GetMapping
    public List<JobRequirement> listAll(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String department,
            @RequestParam(required = false) Boolean active,
            @RequestParam(required = false) String jobType,
            @RequestParam(required = false) String minEducation,
            @RequestParam(required = false) String keywords) {

        Long tid = TenantContext.getTenantId();
        if (tid == null) return Collections.emptyList();

        // 旧的 keyword 参数仅按岗位名称搜索（向后兼容）
        if (keyword != null && !keyword.isBlank()) {
            return jobRepository.findByTenantIdAndJobNameContainingIgnoreCase(tid, keyword);
        }

        // 没有任何过滤参数 → 返回全部
        if (isBlank(department) && active == null && isBlank(jobType)
                && isBlank(minEducation) && isBlank(keywords)) {
            return jobRepository.findByTenantId(tid);
        }

        return jobRepository.findByFilters(tid,
                isBlank(department) ? null : department,
                active,
                isBlank(jobType) ? null : jobType,
                isBlank(minEducation) ? null : minEducation,
                isBlank(keywords) ? null : keywords);
    }

    private boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }

    /** 查询当前租户启用的岗位 */
    @GetMapping("/active")
    public List<JobRequirement> listActive() {
        Long tid = TenantContext.getTenantId();
        if (tid == null) return Collections.emptyList();
        return jobRepository.findByTenantIdAndActiveTrue(tid);
    }

    /** 查询单个岗位（带租户校验） */
    @GetMapping("/{id}")
    public ResponseEntity<JobRequirement> getById(@PathVariable Long id) {
        Long tid = TenantContext.getTenantId();
        if (tid == null) return ResponseEntity.status(401).build();
        return jobRepository.findByIdAndTenantId(id, tid)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    /** 创建岗位（自动绑定当前租户） */
    @PostMapping
    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = cn.dev33.satoken.annotation.SaMode.OR)
    public JobRequirement create(@RequestBody JobRequirement job) {
        job.setId(null);
        job.setTenantId(TenantContext.getTenantId());
        return jobRepository.save(job);
    }

    /** 更新岗位（包括权重调整、岗位类型、关键词） */
    @PutMapping("/{id}")
    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = cn.dev33.satoken.annotation.SaMode.OR)
    public ResponseEntity<JobRequirement> update(@PathVariable Long id, @RequestBody JobRequirement updated) {
        Long tid = TenantContext.getTenantId();
        if (tid == null) return ResponseEntity.status(401).build();
        Optional<JobRequirement> opt = jobRepository.findByIdAndTenantId(id, tid);
        if (opt.isEmpty()) return ResponseEntity.notFound().build();
        JobRequirement existing = opt.get();

        existing.setJobName(updated.getJobName());
        existing.setJobType(updated.getJobType());
        existing.setDepartment(updated.getDepartment());
        existing.setMinEducation(updated.getMinEducation());
        existing.setPreferredMajors(updated.getPreferredMajors());
        existing.setMinWorkYears(updated.getMinWorkYears());
        existing.setMaxWorkYears(updated.getMaxWorkYears());
        existing.setPreferredFields(updated.getPreferredFields());
        existing.setMustHaveSkills(updated.getMustHaveSkills());
        existing.setNiceToHaveSkills(updated.getNiceToHaveSkills());
        existing.setKeywords(updated.getKeywords());
        existing.setMinAge(updated.getMinAge());
        existing.setMaxAge(updated.getMaxAge());
        existing.setLocation(updated.getLocation());
        existing.setRemarks(updated.getRemarks());
        // 权重
        existing.setWeightEducation(updated.getWeightEducation());
        existing.setWeightExperience(updated.getWeightExperience());
        existing.setWeightSkills(updated.getWeightSkills());
        existing.setWeightOther(updated.getWeightOther());
        existing.setActive(updated.isActive());
        existing.setHeadcount(updated.getHeadcount());
        existing.setUrgency(updated.getUrgency());
        return ResponseEntity.ok(jobRepository.save(existing));
    }

    /** 快速调整权重（PATCH 接口，只改权重字段） */
    @PatchMapping("/{id}/weights")
    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = cn.dev33.satoken.annotation.SaMode.OR)
    public ResponseEntity<JobRequirement> updateWeights(@PathVariable Long id,
                                                         @RequestBody Map<String, Double> weights) {
        Long tid = TenantContext.getTenantId();
        if (tid == null) return ResponseEntity.status(401).build();
        return jobRepository.findByIdAndTenantId(id, tid).map(job -> {
            if (weights.containsKey("weightEducation")) job.setWeightEducation(weights.get("weightEducation"));
            if (weights.containsKey("weightExperience")) job.setWeightExperience(weights.get("weightExperience"));
            if (weights.containsKey("weightSkills"))    job.setWeightSkills(weights.get("weightSkills"));
            if (weights.containsKey("weightOther"))     job.setWeightOther(weights.get("weightOther"));
            return ResponseEntity.ok(jobRepository.save(job));
        }).orElse(ResponseEntity.notFound().build());
    }

    /** 删除岗位（带租户校验） */
    @DeleteMapping("/{id}")
    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = cn.dev33.satoken.annotation.SaMode.OR)
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        Long tid = TenantContext.getTenantId();
        if (tid == null) return ResponseEntity.status(401).build();
        Optional<JobRequirement> opt = jobRepository.findByIdAndTenantId(id, tid);
        if (opt.isPresent()) {
            jobRepository.deleteById(id);
            return ResponseEntity.noContent().build();
        }
        return ResponseEntity.notFound().build();
    }

    /** 启用/停用岗位（带租户校验） */
    @PatchMapping("/{id}/toggle")
    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = cn.dev33.satoken.annotation.SaMode.OR)
    public ResponseEntity<JobRequirement> toggleActive(@PathVariable Long id) {
        Long tid = TenantContext.getTenantId();
        if (tid == null) return ResponseEntity.status(401).build();
        return jobRepository.findByIdAndTenantId(id, tid).map(job -> {
            job.setActive(!job.isActive());
            return ResponseEntity.ok(jobRepository.save(job));
        }).orElse(ResponseEntity.notFound().build());
    }
}
