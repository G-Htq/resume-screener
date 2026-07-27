package com.hr.screener.position;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.stp.StpUtil;
import com.hr.screener.entity.ManpowerPlan;
import com.hr.screener.screening.ScreeningRuleSet;
import com.hr.screener.screening.ScreeningRuleSetService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 岗位、编制、规则版本 REST API。
 *
 * <p>统一前缀 /api/hr，遵循文档第 9 节 API 改造原则。
 * 当前仅做最小可用接口，权限细化在 E09 元数据权限模块落地。
 */
@RestController
@RequestMapping("/api/hr")
@SaCheckLogin
public class PositionManpowerController {

    private final PositionService positionService;
    private final ManpowerService manpowerService;
    private final ScreeningRuleSetService ruleSetService;
    private final JobRequirementMigrationService migrationService;

    public PositionManpowerController(PositionService positionService,
                                      ManpowerService manpowerService,
                                      ScreeningRuleSetService ruleSetService,
                                      JobRequirementMigrationService migrationService) {
        this.positionService = positionService;
        this.manpowerService = manpowerService;
        this.ruleSetService = ruleSetService;
        this.migrationService = migrationService;
    }

    // ==================== 岗位主档 ====================

    @GetMapping("/positions")
    public List<Position> listPositions(@RequestParam(required = false) String jobFamily) {
        return jobFamily == null ? positionService.listActive() : positionService.listByFamily(jobFamily);
    }

    @PostMapping("/positions")
    public Position createPosition(@RequestBody CreatePositionRequest req) {
        return positionService.create(req.positionCode(), req.positionName(),
                req.jobFamily(), req.level(), req.description());
    }

    @PutMapping("/positions/{id}")
    public Position updatePosition(@PathVariable Long id, @RequestBody CreatePositionRequest req) {
        return positionService.update(id, req.positionName(), req.jobFamily(),
                req.level(), req.description());
    }

    @DeleteMapping("/positions/{id}")
    public Position deactivatePosition(@PathVariable Long id) {
        return positionService.deactivate(id);
    }

    @PostMapping("/positions/{positionId}/departments/{departmentId}")
    public PositionAssignment assignPositionToDepartment(@PathVariable Long positionId,
                                                          @PathVariable Long departmentId,
                                                          @RequestParam(required = false) Integer headcountDefault) {
        return positionService.assignToDepartment(positionId, departmentId, headcountDefault);
    }

    @DeleteMapping("/positions/{positionId}/departments/{departmentId}")
    public ResponseEntity<Void> unassignPositionFromDepartment(@PathVariable Long positionId,
                                                                @PathVariable Long departmentId) {
        positionService.unassignFromDepartment(positionId, departmentId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/departments/{departmentId}/positions")
    public List<PositionAssignment> listDepartmentPositions(@PathVariable Long departmentId) {
        return positionService.listAssignmentsByDepartment(departmentId);
    }

    // ==================== 编制计划 ====================

    @PostMapping("/manpower/plans")
    public ManpowerPlan createPlan(@RequestBody CreatePlanRequest req) {
        Long creator = currentUserId();
        return manpowerService.createPlan(req.year(), req.month(), req.periodType(),
                req.departmentId(), req.positionName(), req.headcount(), req.reason(), creator);
    }

    @PostMapping("/manpower/plans/{id}/approve")
    public ManpowerPlan approvePlan(@PathVariable Long id) {
        return manpowerService.approvePlan(id, currentUserId());
    }

    @PostMapping("/manpower/plans/{id}/activate")
    public ManpowerPlan activatePlan(@PathVariable Long id) {
        return manpowerService.activatePlan(id);
    }

    @PostMapping("/manpower/plans/{id}/close")
    public ManpowerPlan closePlan(@PathVariable Long id) {
        return manpowerService.closePlan(id);
    }

    @GetMapping("/manpower/plans/{planId}/lines")
    public List<ManpowerLine> listPlanLines(@PathVariable Long planId) {
        return manpowerService.listLines(planId);
    }

    @PostMapping("/manpower/plans/{planId}/lines")
    public ManpowerLine upsertPlanLine(@PathVariable Long planId, @RequestBody UpsertLineRequest req) {
        return manpowerService.upsertLine(planId, req.departmentId(), req.positionId(),
                req.employmentType(), req.headcount(), req.note());
    }

    @GetMapping("/departments/{departmentId}/manpower/gap")
    public Map<String, Object> departmentGap(@PathVariable Long departmentId) {
        List<ManpowerLine> gapLines = manpowerService.listGapLinesByDepartment(departmentId);
        return Map.of(
                "departmentId", departmentId,
                "totalGap", gapLines.stream().mapToInt(ManpowerLine::getGapCount).sum(),
                "lines", gapLines);
    }

    // ==================== 筛选规则 ====================

    @PostMapping("/screening-rules/drafts")
    public ScreeningRuleSet createRuleDraft(@RequestBody ScreeningRuleSet input) {
        return ruleSetService.createDraft(input);
    }

    @PostMapping("/screening-rules/{id}/publish")
    public ScreeningRuleSet publishRule(@PathVariable Long id) {
        return ruleSetService.publish(id, currentUserId());
    }

    @PostMapping("/screening-rules/{id}/archive")
    public ScreeningRuleSet archiveRule(@PathVariable Long id) {
        return ruleSetService.archive(id);
    }

    @DeleteMapping("/screening-rules/{id}")
    public ResponseEntity<Void> deleteRuleDraft(@PathVariable Long id) {
        ruleSetService.deleteDraft(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/positions/{positionId}/screening-rules")
    public List<ScreeningRuleSet> listPositionRules(@PathVariable Long positionId) {
        return ruleSetService.listByPosition(positionId);
    }

    @GetMapping("/positions/{positionId}/screening-rules/active")
    public ResponseEntity<ScreeningRuleSet> getActiveRule(@PathVariable Long positionId) {
        return ruleSetService.findActivePublishedByPosition(positionId)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.noContent().build());
    }

    // ==================== 旧岗位迁移 ====================

    @PostMapping("/migrate/job-requirements")
    public JobRequirementMigrationService.MigrationReport migrateJobRequirements() {
        return migrationService.migrateAll();
    }

    private Long currentUserId() {
        try {
            return StpUtil.getLoginIdAsLong();
        } catch (Exception e) {
            return null;
        }
    }

    // ===== 请求 DTO =====
    public record CreatePositionRequest(String positionCode, String positionName,
                                        String jobFamily, String level, String description) { }

    public record CreatePlanRequest(Integer year, Integer month, String periodType,
                                    Long departmentId, String positionName,
                                    Integer headcount, String reason) { }

    public record UpsertLineRequest(Long departmentId, Long positionId,
                                    String employmentType, Integer headcount, String note) { }
}
