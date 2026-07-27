package com.hr.screener.audit;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 审计日志查询接口 — 实现文档第 8 节"下载、导出、解密、批量查询、状态纠错和同步重放全部审计"。
 *
 * <p>仅租户管理员可访问（由 Sa-Token 拦截器校验权限）。
 * 审计日志只读，不允许修改或删除。
 */
@RestController
@RequestMapping("/api/hr/audit-logs")
public class AuditLogController {

    private final AuditService auditService;

    public AuditLogController(AuditService auditService) {
        this.auditService = auditService;
    }

    /**
     * 分页查询审计日志。
     *
     * @param operation 操作类型（可选）
     * @param operatorId 操作人 ID（可选）
     * @param page 页码（0 开始）
     * @param size 每页条数
     */
    @GetMapping
    public ResponseEntity<Page<AuditLog>> listLogs(
            @RequestParam(required = false) AuditLog.OperationType operation,
            @RequestParam(required = false) Long operatorId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Pageable pageable = PageRequest.of(page, Math.min(size, 200),
                Sort.by(Sort.Direction.DESC, "createdAt"));
        return ResponseEntity.ok(auditService.listLogs(operation, operatorId, pageable));
    }

    /**
     * 查询某目标对象的操作时间线。
     */
    @GetMapping("/targets/{targetType}/{targetId}")
    public ResponseEntity<List<AuditLog>> listByTarget(
            @PathVariable String targetType,
            @PathVariable Long targetId) {
        return ResponseEntity.ok(auditService.listByTarget(targetType, targetId));
    }

    /**
     * 查询某业务对象的所有操作记录。
     */
    @GetMapping("/business/{businessType}/{businessId}")
    public ResponseEntity<List<AuditLog>> listByBusiness(
            @PathVariable String businessType,
            @PathVariable Long businessId) {
        return ResponseEntity.ok(auditService.listByBusiness(businessType, businessId));
    }

    /**
     * 统计最近时间窗口内某操作的次数（用于异常检测）。
     */
    @GetMapping("/stats/recent")
    public ResponseEntity<Map<String, Long>> countRecent(
            @RequestParam AuditLog.OperationType operation,
            @RequestParam(defaultValue = "3600") long windowSeconds) {
        long count = auditService.countRecentOperations(operation,
                java.time.Duration.ofSeconds(windowSeconds));
        return ResponseEntity.ok(Map.of("count", count));
    }
}
