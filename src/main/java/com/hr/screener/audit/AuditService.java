package com.hr.screener.audit;

import cn.dev33.satoken.stp.StpUtil;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hr.screener.tenant.TenantContext;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 操作审计服务 — 实现文档第 8 节"下载、导出、解密、批量查询、状态纠错和同步重放全部审计"。
 *
 * <p>使用方式：
 * <pre>
 * // 下载附件
 * auditService.recordDownload("RESUME_ATTACHMENT", attachmentId, attachment.getFilename(),
 *         Map.of("size", attachment.getSize(), "storageKey", attachment.getStorageKey()));
 *
 * // 解密查看手机号
 * auditService.recordDecrypt("CANDIDATE", candidateId, candidate.getName(),
 *         Map.of("field", "phone", "reason", "HR 主动联系候选人"));
 *
 * // 状态纠错
 * auditService.recordStateCorrection("CANDIDATE_POSITION", cpId, null,
 *         Map.of("from", "INTERVIEW_PASSED", "to", "INTERVIEW_FAILED", "reason", "评分录入错误"));
 * </pre>
 *
 * <p>设计要点：
 * <ul>
 *   <li>独立事务（REQUIRES_NEW）：即使业务事务回滚，审计日志仍保留</li>
 *   <li>异步可选：高并发场景可改为 @Async + 队列缓冲</li>
 *   <li>失败不阻塞：审计写入失败仅记录 ERROR 日志，不抛异常</li>
 *   <li>自动捕获操作人：从 Sa-Token Session 提取 userId / username</li>
 *   <li>自动捕获 IP / UA：从 HttpServletRequest 提取</li>
 *   <li>敏感参数脱敏：调用方需在 params 中移除原值</li>
 * </ul>
 */
@Service
public class AuditService {

    private static final Logger log = LoggerFactory.getLogger(AuditService.class);
    private static final ObjectMapper JSON = new ObjectMapper();

    private final AuditLogRepository auditLogRepository;

    public AuditService(AuditLogRepository auditLogRepository) {
        this.auditLogRepository = auditLogRepository;
    }

    // ==================== 通用记录方法 ====================

    /**
     * 记录操作审计日志（核心方法）。
     *
     * @param operation   操作类型
     * @param success     是否成功
     * @param targetType  目标对象类型（如 RESUME / CANDIDATE / OFFER）
     * @param targetId    目标对象 ID
     * @param targetDesc  目标描述（如文件名/姓名）
     * @param params      操作参数（已脱敏的 Map，会序列化为 JSON）
     * @param errorMessage 失败时的错误信息
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(AuditLog.OperationType operation,
                       boolean success,
                       String targetType,
                       Long targetId,
                       String targetDesc,
                       Map<String, Object> params,
                       String errorMessage) {
        try {
            AuditLog entry = new AuditLog();
            entry.setOperation(operation);
            entry.setResult(success ? "SUCCESS" : "FAILURE");
            entry.setTargetType(targetType);
            entry.setTargetId(targetId);
            entry.setTargetDesc(truncate(targetDesc, 500));
            entry.setParams(toJson(params));
            entry.setErrorMessage(truncate(errorMessage, 1000));

            // 自动填充操作人信息
            fillOperator(entry);

            // 自动填充请求信息
            fillRequestInfo(entry);

            auditLogRepository.save(entry);

            if (log.isDebugEnabled()) {
                log.debug("审计记录: op={}, success={}, target={}/{}, operator={}",
                        operation, success, targetType, targetId, entry.getOperatorName());
            }
        } catch (Exception e) {
            // 审计失败不能阻塞业务
            log.error("审计日志写入失败: op={}, target={}/{}, err={}",
                    operation, targetType, targetId, e.getMessage(), e);
        }
    }

    // ==================== 便捷方法：按操作类型 ====================

    /** 记录附件下载 */
    public void recordDownload(String targetType, Long targetId, String filename,
                               Map<String, Object> extraParams) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("filename", filename);
        if (extraParams != null) params.putAll(extraParams);
        record(AuditLog.OperationType.DOWNLOAD, true, targetType, targetId, filename, params, null);
    }

    /** 记录附件下载失败 */
    public void recordDownloadFailure(String targetType, Long targetId, String filename, String error) {
        record(AuditLog.OperationType.DOWNLOAD, false, targetType, targetId, filename,
                Map.of("filename", filename), error);
    }

    /** 记录数据导出 */
    public void recordExport(String exportType, Long businessId, String desc,
                             Map<String, Object> extraParams) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("exportType", exportType);
        if (extraParams != null) params.putAll(extraParams);
        record(AuditLog.OperationType.EXPORT, true, exportType, businessId, desc, params, null);
    }

    /** 记录敏感数据解密查看 */
    public void recordDecrypt(String targetType, Long targetId, String targetDesc,
                              String field, String reason) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("field", field);
        params.put("reason", reason);
        record(AuditLog.OperationType.DECRYPT, true, targetType, targetId, targetDesc, params, null);
    }

    /** 记录批量查询 */
    public void recordBatchQuery(String queryType, long resultCount,
                                 Map<String, Object> filters) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("queryType", queryType);
        params.put("resultCount", resultCount);
        if (filters != null) params.put("filters", filters);
        record(AuditLog.OperationType.BATCH_QUERY, true, queryType, null, null, params, null);
    }

    /** 记录状态纠错 */
    public void recordStateCorrection(String targetType, Long targetId, String targetDesc,
                                      String fromState, String toState, String reason) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("from", fromState);
        params.put("to", toState);
        params.put("reason", reason);
        record(AuditLog.OperationType.STATE_CORRECTION, true, targetType, targetId, targetDesc, params, null);
    }

    /** 记录同步重放 */
    public void recordSyncReplay(String connector, String externalId, String eventType,
                                 boolean success, String errorMessage) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("connector", connector);
        params.put("externalId", externalId);
        params.put("eventType", eventType);
        record(AuditLog.OperationType.SYNC_REPLAY, success, "INTEGRATION_EVENT", null,
                connector + ":" + externalId, params, errorMessage);
    }

    /** 记录密钥读取 */
    public void recordSecretAccess(String secretKey, String purpose) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("secretKey", secretKey);
        params.put("purpose", purpose);
        // targetId 使用 hashCode 避免泄露原值
        record(AuditLog.OperationType.SECRET_ACCESS, true, "SECRET", null, secretKey, params, null);
    }

    /** 记录密钥写入/轮换 */
    public void recordSecretUpdate(String secretKey, boolean success, String operator) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("secretKey", secretKey);
        params.put("operator", operator);
        record(AuditLog.OperationType.SECRET_UPDATE, success, "SECRET", null, secretKey, params, null);
    }

    /** 记录登录 */
    public void recordLogin(Long userId, String username, boolean success, String errorMessage) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("username", username);
        record(AuditLog.OperationType.LOGIN, success, "USER", userId, username, params, errorMessage);
    }

    /** 记录登出 */
    public void recordLogout(Long userId, String username) {
        record(AuditLog.OperationType.LOGOUT, true, "USER", userId, username, null, null);
    }

    /** 记录数据范围变更（如离职撤权） */
    public void recordDataRangeChange(String targetType, Long targetId, String targetDesc,
                                      String changeType, Map<String, Object> extraParams) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("changeType", changeType);
        if (extraParams != null) params.putAll(extraParams);
        record(AuditLog.OperationType.DATA_RANGE_CHANGE, true, targetType, targetId, targetDesc, params, null);
    }

    // ==================== 查询方法（审计展示用） ====================

    /**
     * 分页查询审计日志（管理员视图）。
     */
    @Transactional(readOnly = true)
    public org.springframework.data.domain.Page<AuditLog> listLogs(
            AuditLog.OperationType operation, Long operatorId,
            org.springframework.data.domain.Pageable pageable) {
        Long tenantId = TenantContext.getTenantId();
        if (tenantId == null) {
            throw new IllegalStateException("TenantContext not set");
        }
        if (operation != null) {
            return auditLogRepository.findByTenantIdAndOperationOrderByCreatedAtDesc(tenantId, operation, pageable);
        }
        if (operatorId != null) {
            return auditLogRepository.findByTenantIdAndOperatorIdOrderByCreatedAtDesc(tenantId, operatorId, pageable);
        }
        return auditLogRepository.findByTenantIdOrderByCreatedAtDesc(tenantId, pageable);
    }

    /**
     * 查询某目标对象的所有操作记录（时间线视图）。
     */
    @Transactional(readOnly = true)
    public java.util.List<AuditLog> listByTarget(String targetType, Long targetId) {
        Long tenantId = TenantContext.getTenantId();
        if (tenantId == null) return java.util.List.of();
        return auditLogRepository.findByTenantIdAndTargetTypeAndTargetIdOrderByCreatedAtDesc(
                tenantId, targetType, targetId);
    }

    /**
     * 查询某业务对象的所有操作记录。
     */
    @Transactional(readOnly = true)
    public java.util.List<AuditLog> listByBusiness(String businessType, Long businessId) {
        Long tenantId = TenantContext.getTenantId();
        if (tenantId == null) return java.util.List.of();
        return auditLogRepository.findByTenantIdAndBusinessTypeAndBusinessIdOrderByCreatedAtDesc(
                tenantId, businessType, businessId);
    }

    /**
     * 统计某操作在指定时间窗口内的次数（用于异常检测，如短时间内大量下载/解密）。
     */
    @Transactional(readOnly = true)
    public long countRecentOperations(AuditLog.OperationType operation, java.time.Duration window) {
        Long tenantId = TenantContext.getTenantId();
        if (tenantId == null) return 0;
        return auditLogRepository.countByTenantIdAndOperationAndCreatedAtAfter(
                tenantId, operation, java.time.LocalDateTime.now().minus(window));
    }

    // ==================== 私有辅助 ====================

    private void fillOperator(AuditLog entry) {
        try {
            if (StpUtil.isLogin()) {
                Object userId = StpUtil.getSession().get("userId");
                Object username = StpUtil.getSession().get("username");
                if (userId instanceof Long) entry.setOperatorId((Long) userId);
                else if (userId instanceof Number) entry.setOperatorId(((Number) userId).longValue());
                if (username instanceof String) entry.setOperatorName((String) username);
            }
        } catch (Exception e) {
            log.debug("无法获取操作人信息: {}", e.getMessage());
        }
    }

    private void fillRequestInfo(AuditLog entry) {
        try {
            ServletRequestAttributes attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
            if (attrs != null) {
                HttpServletRequest request = attrs.getRequest();
                entry.setOperatorIp(extractClientIp(request));
                String ua = request.getHeader("User-Agent");
                if (ua != null) entry.setUserAgent(truncate(ua, 500));
            }
        } catch (Exception e) {
            log.debug("无法获取请求信息: {}", e.getMessage());
        }
        // 追踪 ID（如有 MDC）
        try {
            entry.setTraceId(org.slf4j.MDC.get("traceId"));
        } catch (Exception ignored) { }
    }

    private static String extractClientIp(HttpServletRequest request) {
        String ip = request.getHeader("X-Forwarded-For");
        if (ip == null || ip.isEmpty() || "unknown".equalsIgnoreCase(ip)) {
            ip = request.getHeader("X-Real-IP");
        }
        if (ip == null || ip.isEmpty() || "unknown".equalsIgnoreCase(ip)) {
            ip = request.getRemoteAddr();
        }
        // 多级代理时取第一个
        if (ip != null && ip.contains(",")) {
            ip = ip.split(",")[0].trim();
        }
        return ip;
    }

    private static String truncate(String s, int maxLen) {
        if (s == null) return null;
        return s.length() <= maxLen ? s : s.substring(0, maxLen);
    }

    private static String toJson(Map<String, Object> params) {
        if (params == null || params.isEmpty()) return null;
        try {
            return JSON.writeValueAsString(params);
        } catch (JsonProcessingException e) {
            return params.toString();
        }
    }
}
