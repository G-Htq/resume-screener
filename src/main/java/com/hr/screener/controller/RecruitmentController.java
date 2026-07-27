package com.hr.screener.controller;

import cn.dev33.satoken.annotation.SaCheckRole;
import com.hr.screener.entity.*;
import com.hr.screener.repository.*;
import com.hr.screener.tenant.TenantContext;
import com.hr.screener.repository.ScreeningResultRepository;
import com.hr.screener.repository.ResumeRepository;
import com.hr.screener.repository.JobRepository;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

/**
 * 招聘配置模块接口
 */
@RestController
@RequestMapping("/api/recruitment")
public class RecruitmentController {

    private final DepartmentRepository departmentRepository;
    private final ManpowerPlanRepository manpowerPlanRepository;
    private final RecruitmentPlanRepository recruitmentPlanRepository;
    private final InterviewRepository interviewRepository;
    private final OfferRepository offerRepository;
    private final ScreeningResultRepository screeningResultRepository;
    private final ResumeRepository resumeRepository;
    private final JobRepository jobRepository;

    public RecruitmentController(DepartmentRepository departmentRepository,
                                  ManpowerPlanRepository manpowerPlanRepository,
                                  RecruitmentPlanRepository recruitmentPlanRepository,
                                  InterviewRepository interviewRepository,
                                  OfferRepository offerRepository,
                                  ScreeningResultRepository screeningResultRepository,
                                  ResumeRepository resumeRepository,
                                  JobRepository jobRepository) {
        this.departmentRepository = departmentRepository;
        this.manpowerPlanRepository = manpowerPlanRepository;
        this.recruitmentPlanRepository = recruitmentPlanRepository;
        this.interviewRepository = interviewRepository;
        this.offerRepository = offerRepository;
        this.screeningResultRepository = screeningResultRepository;
        this.resumeRepository = resumeRepository;
        this.jobRepository = jobRepository;
    }

    // ==================== 部门管理 ====================

    @GetMapping("/departments")
    public List<Department> listDepartments() {
        Long tid = TenantContext.getTenantId();
        return tid != null ? departmentRepository.findByTenantId(tid) : Collections.emptyList();
    }

    @PostMapping("/departments")
    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = cn.dev33.satoken.annotation.SaMode.OR)
    public Department createDepartment(@RequestBody Department dept) {
        return departmentRepository.save(dept);
    }

    // ==================== 人力编制规划 ====================

    @GetMapping("/manpower-plans")
    public List<ManpowerPlan> listManpowerPlans(
            @RequestParam(required = false) Integer year,
            @RequestParam(required = false) Integer month) {
        Long tid = TenantContext.getTenantId();
        if (year != null && month != null) {
            return manpowerPlanRepository.findByTenantIdAndYearAndMonth(tid, year, month);
        } else if (year != null) {
            return manpowerPlanRepository.findByTenantIdAndYear(tid, year);
        }
        return manpowerPlanRepository.findByTenantId(tid);
    }

    @PostMapping("/manpower-plans")
    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = cn.dev33.satoken.annotation.SaMode.OR)
    public ManpowerPlan createManpowerPlan(@RequestBody Map<String, Object> body) {
        ManpowerPlan plan = new ManpowerPlan();
        applyManpowerPlan(plan, body);
        return manpowerPlanRepository.save(plan);
    }

    @PutMapping("/manpower-plans/{id}")
    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = cn.dev33.satoken.annotation.SaMode.OR)
    public ResponseEntity<ManpowerPlan> updateManpowerPlan(@PathVariable Long id,
                                                            @RequestBody Map<String, Object> body) {
        Long tid = TenantContext.getTenantId();
        if (tid == null) return ResponseEntity.status(401).build();
        return manpowerPlanRepository.findByIdAndTenantId(id, tid)
                .map(plan -> {
                    applyManpowerPlan(plan, body);
                    return ResponseEntity.ok(manpowerPlanRepository.save(plan));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @PutMapping("/manpower-plans/{id}/approve")
    @SaCheckRole(value = {"TENANT_ADMIN", "SUPER_ADMIN"}, mode = cn.dev33.satoken.annotation.SaMode.OR)
    public ResponseEntity<ManpowerPlan> approveManpowerPlan(@PathVariable Long id) {
        Long tid = TenantContext.getTenantId();
        if (tid == null) return ResponseEntity.status(401).build();
        return manpowerPlanRepository.findByIdAndTenantId(id, tid)
                .map(plan -> {
                    plan.setStatus("APPROVED");
                    plan.setApprovedAt(LocalDateTime.now());
                    return ResponseEntity.ok(manpowerPlanRepository.save(plan));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    // ==================== 招聘计划 ====================

    @GetMapping("/plans")
    public List<RecruitmentPlan> listRecruitmentPlans(
            @RequestParam(required = false) Integer year,
            @RequestParam(required = false) String status) {
        Long tid = TenantContext.getTenantId();
        if (year != null) {
            return recruitmentPlanRepository.findByTenantIdAndYear(tid, year);
        } else if (status != null) {
            return recruitmentPlanRepository.findByTenantIdAndStatus(tid, status);
        }
        return recruitmentPlanRepository.findByTenantId(tid);
    }

    @PostMapping("/plans")
    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = cn.dev33.satoken.annotation.SaMode.OR)
    public RecruitmentPlan createRecruitmentPlan(@RequestBody Map<String, Object> body) {
        RecruitmentPlan plan = new RecruitmentPlan();
        applyRecruitmentPlan(plan, body);
        // 自动生成计划编号
        if (plan.getPlanNo() == null || plan.getPlanNo().isEmpty()) {
            plan.setPlanNo("RP" + System.currentTimeMillis());
        }
        if (plan.getHeadcount() == null) plan.setHeadcount(1);
        return recruitmentPlanRepository.save(plan);
    }

    @PutMapping("/plans/{id}")
    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = cn.dev33.satoken.annotation.SaMode.OR)
    public ResponseEntity<RecruitmentPlan> updateRecruitmentPlan(@PathVariable Long id,
                                                                  @RequestBody Map<String, Object> body) {
        Long tid = TenantContext.getTenantId();
        if (tid == null) return ResponseEntity.status(401).build();
        return recruitmentPlanRepository.findByIdAndTenantId(id, tid)
                .map(plan -> {
                    applyRecruitmentPlan(plan, body);
                    return ResponseEntity.ok(recruitmentPlanRepository.save(plan));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @PutMapping("/plans/{id}/approve")
    @SaCheckRole(value = {"TENANT_ADMIN", "SUPER_ADMIN"}, mode = cn.dev33.satoken.annotation.SaMode.OR)
    public ResponseEntity<RecruitmentPlan> approveRecruitmentPlan(@PathVariable Long id) {
        Long tid = TenantContext.getTenantId();
        if (tid == null) return ResponseEntity.status(401).build();
        return recruitmentPlanRepository.findByIdAndTenantId(id, tid)
                .map(plan -> {
                    plan.setStatus("APPROVED");
                    plan.setApprovedAt(LocalDateTime.now());
                    return ResponseEntity.ok(recruitmentPlanRepository.save(plan));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    // ==================== 面试管理 ====================

    @GetMapping("/interviews")
    public List<Interview> listInterviews(
            @RequestParam(required = false) Long planId,
            @RequestParam(required = false) String status) {
        Long tid = TenantContext.getTenantId();
        if (planId != null) {
            return interviewRepository.findByTenantIdAndPlanId(tid, planId);
        } else if (status != null) {
            return interviewRepository.findByTenantIdAndStatus(tid, status);
        }
        return interviewRepository.findByTenantId(tid);
    }

    @PostMapping("/interviews")
    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = cn.dev33.satoken.annotation.SaMode.OR)
    public Interview createInterview(@RequestBody Map<String, Object> body) {
        Interview interview = new Interview();
        applyInterview(interview, body);
        return interviewRepository.save(interview);
    }

    @PutMapping("/interviews/{id}")
    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = cn.dev33.satoken.annotation.SaMode.OR)
    public ResponseEntity<Interview> updateInterview(@PathVariable Long id,
                                                      @RequestBody Map<String, Object> body) {
        Long tid = TenantContext.getTenantId();
        if (tid == null) return ResponseEntity.status(401).build();
        return interviewRepository.findByIdAndTenantId(id, tid)
                .map(interview -> {
                    applyInterview(interview, body);
                    return ResponseEntity.ok(interviewRepository.save(interview));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @PutMapping("/interviews/{id}/result")
    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = cn.dev33.satoken.annotation.SaMode.OR)
    public ResponseEntity<Interview> updateInterviewResult(
            @PathVariable Long id,
            @RequestBody Map<String, Object> result) {
        Long tid = TenantContext.getTenantId();
        if (tid == null) return ResponseEntity.status(401).build();
        return interviewRepository.findByIdAndTenantId(id, tid)
                .map(interview -> {
                    interview.setResult((String) result.get("result"));
                    interview.setScore((Integer) result.get("score"));
                    interview.setComments((String) result.get("comments"));
                    interview.setStatus("COMPLETED");
                    return ResponseEntity.ok(interviewRepository.save(interview));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    // ==================== Offer管理 ====================

    @GetMapping("/offers")
    public List<Offer> listOffers(@RequestParam(required = false) String status) {
        Long tid = TenantContext.getTenantId();
        if (status != null) {
            return offerRepository.findByTenantIdAndOfferStatus(tid, status);
        }
        return offerRepository.findByTenantId(tid);
    }

    @PostMapping("/offers")
    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = cn.dev33.satoken.annotation.SaMode.OR)
    public Offer createOffer(@RequestBody Map<String, Object> body) {
        Offer offer = new Offer();
        applyOffer(offer, body);
        return offerRepository.save(offer);
    }

    @PutMapping("/offers/{id}")
    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = cn.dev33.satoken.annotation.SaMode.OR)
    public ResponseEntity<Offer> updateOffer(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        Long tid = TenantContext.getTenantId();
        if (tid == null) return ResponseEntity.status(401).build();
        return offerRepository.findByIdAndTenantId(id, tid)
                .map(offer -> {
                    applyOffer(offer, body);
                    return ResponseEntity.ok(offerRepository.save(offer));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @PutMapping("/offers/{id}/send")
    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = cn.dev33.satoken.annotation.SaMode.OR)
    public ResponseEntity<Offer> sendOffer(@PathVariable Long id) {
        Long tid = TenantContext.getTenantId();
        if (tid == null) return ResponseEntity.status(401).build();
        return offerRepository.findByIdAndTenantId(id, tid)
                .map(offer -> {
                    offer.setOfferStatus("SENT");
                    offer.setSentAt(LocalDateTime.now());
                    return ResponseEntity.ok(offerRepository.save(offer));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @PutMapping("/offers/{id}/confirm")
    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = cn.dev33.satoken.annotation.SaMode.OR)
    public ResponseEntity<Offer> confirmOffer(@PathVariable Long id) {
        Long tid = TenantContext.getTenantId();
        if (tid == null) return ResponseEntity.status(401).build();
        return offerRepository.findByIdAndTenantId(id, tid)
                .map(offer -> {
                    offer.setOfferStatus("CONFIRMED");
                    offer.setConfirmedAt(LocalDateTime.now());
                    return ResponseEntity.ok(offerRepository.save(offer));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    @PutMapping("/offers/{id}/reject")
    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = cn.dev33.satoken.annotation.SaMode.OR)
    public ResponseEntity<Offer> rejectOffer(@PathVariable Long id, @RequestBody Map<String, String> body) {
        Long tid = TenantContext.getTenantId();
        if (tid == null) return ResponseEntity.status(401).build();
        return offerRepository.findByIdAndTenantId(id, tid)
                .map(offer -> {
                    offer.setOfferStatus("REJECTED");
                    offer.setRejectedAt(LocalDateTime.now());
                    offer.setRejectReason(body.get("reason"));
                    return ResponseEntity.ok(offerRepository.save(offer));
                })
                .orElse(ResponseEntity.notFound().build());
    }

    // ==================== 筛选结果联动面试/Offer ====================

    /** 从筛选结果直接安排面试 */
    @PostMapping("/interviews/from-result/{resultId}")
    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = cn.dev33.satoken.annotation.SaMode.OR)
    public Interview createInterviewFromResult(@PathVariable Long resultId, @RequestBody Map<String, Object> body) {
        Long tid = TenantContext.getTenantId();
        if (tid == null) throw new RuntimeException("无法获取租户信息");
        ScreeningResult result = screeningResultRepository.findByIdAndTenantId(resultId, tid)
                .orElseThrow(() -> new RuntimeException("筛选结果不存在"));

        Resume resume = result.getResume();
        JobRequirement job = result.getJob();

        Interview interview = new Interview();
        interview.setResume(resume);
        interview.setCandidateName(resume.getCandidateName());
        interview.setPhone(resume.getPhone());
        interview.setEmail(resume.getEmail());
        interview.setInterviewRound("一面");
        interview.setStatus("SCHEDULED");

        // 岗位信息写入备注，便于面试官参考
        StringBuilder remark = new StringBuilder();
        if (job != null) {
            remark.append("应聘岗位: ").append(job.getJobName());
            if (job.getDepartment() != null) remark.append("（").append(job.getDepartment()).append("）");
            remark.append("; 筛选评分: ").append(result.getTotalScore());
            remark.append("; 推荐: ").append(result.getRecommendation());
        }
        if (body.get("remark") != null) {
            remark.append("; 备注: ").append(body.get("remark"));
        }
        interview.setComments(remark.toString());

        // 可选字段
        if (body.get("interviewTime") != null) {
            interview.setInterviewTime(LocalDateTime.parse(body.get("interviewTime").toString()));
        }
        if (body.get("location") != null) {
            interview.setLocation((String) body.get("location"));
        }
        if (body.get("interviewerName") != null) {
            interview.setInterviewerName((String) body.get("interviewerName"));
        }

        return interviewRepository.save(interview);
    }

    /** 从面试结果直接发起Offer */
    @PostMapping("/offers/from-interview/{interviewId}")
    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = cn.dev33.satoken.annotation.SaMode.OR)
    public Offer createOfferFromInterview(@PathVariable Long interviewId, @RequestBody Map<String, Object> body) {
        Long tid = TenantContext.getTenantId();
        if (tid == null) throw new RuntimeException("无法获取租户信息");
        Interview interview = interviewRepository.findByIdAndTenantId(interviewId, tid)
                .orElseThrow(() -> new RuntimeException("面试记录不存在"));

        Offer offer = new Offer();
        offer.setInterview(interview);
        offer.setCandidateName(interview.getCandidateName());

        // 岗位/部门信息从面试备注或简历关联岗位提取
        Resume resume = interview.getResume();
        if (interview.getPlan() != null && interview.getPlan().getPositionName() != null) {
            offer.setPositionName(interview.getPlan().getPositionName());
            offer.setDepartment(interview.getPlan().getDepartment());
        } else if (resume != null && resume.getIntentPosition() != null && !resume.getIntentPosition().isEmpty()) {
            offer.setPositionName(resume.getIntentPosition());
        } else if (resume != null) {
            offer.setPositionName("待定岗位");
        } else {
            offer.setPositionName("待定岗位");
        }

        // 可选字段
        if (body.get("salaryOffer") != null) {
            offer.setSalaryOffer(new BigDecimal(body.get("salaryOffer").toString()));
        }
        if (body.get("entryDate") != null) {
            offer.setEntryDate(toLocalDate(body.get("entryDate")));
        }
        if (body.get("benefits") != null) {
            offer.setBenefits((String) body.get("benefits"));
        }
        if (body.get("departmentId") != null) {
            departmentRepository.findById(Long.valueOf(body.get("departmentId").toString()))
                    .ifPresent(offer::setDepartment);
        }
        if (body.get("remark") != null && offer.getBenefits() == null) {
            offer.setBenefits((String) body.get("remark"));
        }
        offer.setOfferStatus("PENDING");

        return offerRepository.save(offer);
    }

    // ==================== 招聘统计 ====================

    @GetMapping("/stats")
    public Map<String, Object> getRecruitmentStats() {
        Long tid = TenantContext.getTenantId();
        
        Map<String, Object> stats = new LinkedHashMap<>();
        
        // 招聘计划统计
        List<RecruitmentPlan> plans = recruitmentPlanRepository.findByTenantId(tid);
        stats.put("totalPlans", plans.size());
        stats.put("approvedPlans", plans.stream().filter(p -> "APPROVED".equals(p.getStatus())).count());
        stats.put("pendingPlans", plans.stream().filter(p -> "DRAFT".equals(p.getStatus())).count());
        
        // 面试统计
        List<Interview> interviews = interviewRepository.findByTenantId(tid);
        stats.put("totalInterviews", interviews.size());
        stats.put("completedInterviews", interviews.stream().filter(i -> "COMPLETED".equals(i.getStatus())).count());
        stats.put("passedInterviews", interviews.stream().filter(i -> "PASS".equals(i.getResult())).count());
        
        // Offer统计
        List<Offer> offers = offerRepository.findByTenantId(tid);
        stats.put("totalOffers", offers.size());
        stats.put("sentOffers", offers.stream().filter(o -> "SENT".equals(o.getOfferStatus())).count());
        stats.put("confirmedOffers", offers.stream().filter(o -> "CONFIRMED".equals(o.getOfferStatus())).count());
        stats.put("rejectedOffers", offers.stream().filter(o -> "REJECTED".equals(o.getOfferStatus())).count());
        
        return stats;
    }

    // ==================== M18 辅助方法 ====================

    private void applyManpowerPlan(ManpowerPlan plan, Map<String, Object> body) {
        if (body.containsKey("year")) plan.setYear(toInt(body.get("year")));
        if (body.containsKey("month")) plan.setMonth(toInt(body.get("month")));
        if (body.containsKey("departmentId")) plan.setDepartment(resolveDept(body.get("departmentId")));
        if (body.containsKey("positionName")) plan.setPositionName(asString(body.get("positionName")));
        if (body.containsKey("headcount")) plan.setHeadcount(toInt(body.get("headcount")));
        if (body.containsKey("currentCount")) plan.setCurrentCount(toInt(body.get("currentCount")));
        if (body.containsKey("reason")) plan.setReason(asString(body.get("reason")));
        if (plan.getHeadcount() == null) plan.setHeadcount(0);
        if (plan.getCurrentCount() == null) plan.setCurrentCount(0);
        plan.setGapCount(plan.getHeadcount() - plan.getCurrentCount());
    }

    private void applyRecruitmentPlan(RecruitmentPlan plan, Map<String, Object> body) {
        if (body.containsKey("title")) plan.setTitle(asString(body.get("title")));
        if (body.containsKey("year")) plan.setYear(toInt(body.get("year")));
        if (body.containsKey("month")) plan.setMonth(toInt(body.get("month")));
        if (body.containsKey("departmentId")) plan.setDepartment(resolveDept(body.get("departmentId")));
        if (body.containsKey("positionName")) plan.setPositionName(asString(body.get("positionName")));
        if (body.containsKey("headcount")) plan.setHeadcount(toInt(body.get("headcount")));
        if (body.containsKey("jobDescription")) plan.setJobDescription(asString(body.get("jobDescription")));
        if (body.containsKey("requirements")) plan.setRequirements(asString(body.get("requirements")));
        if (body.containsKey("channel")) plan.setChannel(asString(body.get("channel")));
        if (body.containsKey("urgency")) plan.setUrgency(asString(body.get("urgency")));
        if (body.containsKey("expectedDate")) plan.setExpectedDate(toLocalDate(body.get("expectedDate")));
        if (body.containsKey("salaryMin")) plan.setSalaryMin(toBigDecimal(body.get("salaryMin")));
        if (body.containsKey("salaryMax")) plan.setSalaryMax(toBigDecimal(body.get("salaryMax")));
        if (plan.getUrgency() == null) plan.setUrgency("NORMAL");
        if (plan.getHeadcount() == null) plan.setHeadcount(1);
    }

    private void applyInterview(Interview interview, Map<String, Object> body) {
        if (body.containsKey("candidateName")) interview.setCandidateName(asString(body.get("candidateName")));
        if (body.containsKey("phone")) interview.setPhone(asString(body.get("phone")));
        if (body.containsKey("email")) interview.setEmail(asString(body.get("email")));
        if (body.containsKey("interviewRound")) interview.setInterviewRound(asString(body.get("interviewRound")));
        if (body.containsKey("interviewerName")) interview.setInterviewerName(asString(body.get("interviewerName")));
        if (body.containsKey("location")) interview.setLocation(asString(body.get("location")));
        if (body.containsKey("comments")) interview.setComments(asString(body.get("comments")));
        if (body.containsKey("remark")) interview.setComments(asString(body.get("remark")));
        if (body.containsKey("interviewTime")) interview.setInterviewTime(toLocalDateTime(body.get("interviewTime")));
        Long tid = TenantContext.getTenantId();
        Long resumeId = toLong(body.get("resumeId"));
        if (resumeId != null && tid != null) resumeRepository.findByIdAndTenantId(resumeId, tid).ifPresent(interview::setResume);
        Long planId = toLong(body.get("planId"));
        if (planId != null && tid != null) recruitmentPlanRepository.findByIdAndTenantId(planId, tid).ifPresent(interview::setPlan);
        if (interview.getStatus() == null) interview.setStatus("SCHEDULED");
    }

    private void applyOffer(Offer offer, Map<String, Object> body) {
        if (body.containsKey("candidateName")) offer.setCandidateName(asString(body.get("candidateName")));
        if (body.containsKey("positionName")) offer.setPositionName(asString(body.get("positionName")));
        if (body.containsKey("salaryOffer")) offer.setSalaryOffer(toBigDecimal(body.get("salaryOffer")));
        if (body.containsKey("benefits")) offer.setBenefits(asString(body.get("benefits")));
        if (body.containsKey("remark")) offer.setBenefits(asString(body.get("remark")));
        if (body.containsKey("entryDate")) offer.setEntryDate(toLocalDate(body.get("entryDate")));
        if (body.containsKey("departmentId")) offer.setDepartment(resolveDept(body.get("departmentId")));
        if (offer.getOfferStatus() == null) offer.setOfferStatus("PENDING");
    }

    /** 把前端传入的 departmentId 解析为 Department 关联（带租户校验） */
    private Department resolveDept(Object deptIdObj) {
        if (deptIdObj == null) return null;
        Long deptId;
        try {
            deptId = Long.valueOf(deptIdObj.toString());
        } catch (NumberFormatException e) {
            return null;
        }
        Long tid = TenantContext.getTenantId();
        if (tid == null) return null;
        return departmentRepository.findByIdAndTenantId(deptId, tid).orElse(null);
    }

    private static String asString(Object value) {
        return value == null ? null : value.toString();
    }

    private static Long toLong(Object value) {
        if (value == null || value.toString().isBlank()) return null;
        try { return Long.valueOf(value.toString()); }
        catch (NumberFormatException e) { return null; }
    }

    private static BigDecimal toBigDecimal(Object value) {
        if (value == null || value.toString().isBlank()) return null;
        try { return new BigDecimal(value.toString()); }
        catch (NumberFormatException e) { return null; }
    }

    private static LocalDate toLocalDate(Object value) {
        if (value == null || value.toString().isBlank()) return null;
        String text = value.toString();
        return LocalDate.parse(text.length() >= 10 ? text.substring(0, 10) : text);
    }

    private static LocalDateTime toLocalDateTime(Object value) {
        if (value == null || value.toString().isBlank()) return null;
        String text = value.toString();
        if (text.endsWith("Z")) return java.time.Instant.parse(text)
                .atZone(java.time.ZoneId.systemDefault()).toLocalDateTime();
        return LocalDateTime.parse(text);
    }

    /** 安全转 Integer，null/空返回 null */
    private static Integer toInt(Object o) {
        if (o == null) return null;
        String s = o.toString().trim();
        if (s.isEmpty()) return null;
        try {
            return Integer.valueOf(s);
        } catch (NumberFormatException e) {
            // 兼容浮点 JSON 数字（如 2024.0）
            try {
                return (int) Double.parseDouble(s);
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
    }
}
