package com.hr.screener.audit;

import com.hr.screener.tenant.BaseTenantEntity;
import jakarta.persistence.*;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 操作审计日志实体 — 实现文档第 8 节"下载、导出、解密、批量查询、状态纠错和同步重放全部审计"。
 *
 * <p>覆盖操作类型：
 * <ul>
 *   <li>DOWNLOAD：附件下载</li>
 *   <li>EXPORT：数据导出（Excel/CSV/PDF 等）</li>
 *   <li>DECRYPT：敏感数据解密查看（明文展示手机/邮箱/证件号等）</li>
 *   <li>BATCH_QUERY：批量查询（候选人列表、简历列表等）</li>
 *   <li>STATE_CORRECTION：状态纠错（人工修正候选人岗位阶段等）</li>
 *   <li>SYNC_REPLAY：集成同步重放（钉钉/简道云事件重放）</li>
 *   <li>SECRET_ACCESS：密钥读取（敏感密钥解密使用）</li>
 *   <li>SECRET_UPDATE：密钥写入/轮换</li>
 *   <li>LOGIN / LOGOUT：登录登出</li>
 *   <li>DATA_RANGE_CHANGE：数据范围变更（离职撤权等）</li>
 * </ul>
 *
 * <p>设计原则：
 * <ul>
 *   <li>append-only：审计日志只增不改不删</li>
 *   <li>租户隔离：通过 BaseTenantEntity 自动注入 tenant_id</li>
 *   <li>失败也要审计：业务失败时同样记录，便于追查</li>
 *   <li>不留敏感原值：参数中如含密钥/密码，需调用方脱敏后再传入</li>
 * </ul>
 */
@Entity
@Table(name = "audit_log", indexes = {
        @Index(name = "idx_audit_tenant_op", columnList = "tenant_id,operation"),
        @Index(name = "idx_audit_tenant_user", columnList = "tenant_id,operator_id"),
        @Index(name = "idx_audit_target", columnList = "tenant_id,target_type,target_id"),
        @Index(name = "idx_audit_created", columnList = "createdAt")
})
public class AuditLog extends BaseTenantEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 操作类型 */
    @Column(nullable = false, length = 32)
    @Enumerated(EnumType.STRING)
    private OperationType operation;

    /** 操作结果：SUCCESS / FAILURE */
    @Column(nullable = false, length = 16)
    private String result;

    /** 操作人 ID（sys_user.id） */
    @Column(name = "operator_id")
    private Long operatorId;

    /** 操作人用户名（冗余存储，便于审计时直接展示） */
    @Column(name = "operator_name", length = 100)
    private String operatorName;

    /** 操作人 IP */
    @Column(name = "operator_ip", length = 64)
    private String operatorIp;

    /** 目标对象类型（如 RESUME / CANDIDATE / OFFER / SECRET 等） */
    @Column(name = "target_type", length = 50)
    private String targetType;

    /** 目标对象 ID */
    @Column(name = "target_id")
    private Long targetId;

    /** 目标对象描述（如文件名、候选人姓名等，便于审计展示） */
    @Column(name = "target_desc", length = 500)
    private String targetDesc;

    /** 业务 ID（如 candidatePositionId / resumeV2Id 等，便于关联查询） */
    @Column(name = "business_id")
    private Long businessId;

    /** 业务类型（如 CANDIDATE_POSITION / SCREENING_RESULT 等） */
    @Column(name = "business_type", length = 50)
    private String businessType;

    /**
     * 操作参数（JSON 字符串，已脱敏）。
     * 例如下载附件：{"attachmentId":123,"filename":"resume.pdf","size":102400}
     * 调用方负责移除敏感原值后再传入。
     */
    @Column(columnDefinition = "TEXT")
    private String params;

    /** 错误信息（失败时填写，截断 1000 字符） */
    @Column(name = "error_message", length = 1000)
    private String errorMessage;

    /** 请求追踪 ID（MDC 中的 traceId） */
    @Column(name = "trace_id", length = 64)
    private String traceId;

    /** 用户代理 */
    @Column(name = "user_agent", length = 500)
    private String userAgent;

    // ==================== 构造器 ====================

    public AuditLog() {}

    public AuditLog(OperationType operation, String result, Long operatorId, String operatorName) {
        this.operation = operation;
        this.result = result;
        this.operatorId = operatorId;
        this.operatorName = operatorName;
    }

    // ==================== 操作类型枚举 ====================

    public enum OperationType {
        /** 附件下载 */
        DOWNLOAD,
        /** 数据导出 */
        EXPORT,
        /** 敏感数据解密查看 */
        DECRYPT,
        /** 批量查询 */
        BATCH_QUERY,
        /** 状态纠错 */
        STATE_CORRECTION,
        /** 同步重放 */
        SYNC_REPLAY,
        /** 密钥读取 */
        SECRET_ACCESS,
        /** 密钥写入/轮换 */
        SECRET_UPDATE,
        /** 登录 */
        LOGIN,
        /** 登出 */
        LOGOUT,
        /** 数据范围变更（离职撤权等） */
        DATA_RANGE_CHANGE,
        /** 其他敏感操作 */
        OTHER
    }

    // ==================== Getters / Setters ====================

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public OperationType getOperation() { return operation; }
    public void setOperation(OperationType operation) { this.operation = operation; }

    public String getResult() { return result; }
    public void setResult(String result) { this.result = result; }

    public Long getOperatorId() { return operatorId; }
    public void setOperatorId(Long operatorId) { this.operatorId = operatorId; }

    public String getOperatorName() { return operatorName; }
    public void setOperatorName(String operatorName) { this.operatorName = operatorName; }

    public String getOperatorIp() { return operatorIp; }
    public void setOperatorIp(String operatorIp) { this.operatorIp = operatorIp; }

    public String getTargetType() { return targetType; }
    public void setTargetType(String targetType) { this.targetType = targetType; }

    public Long getTargetId() { return targetId; }
    public void setTargetId(Long targetId) { this.targetId = targetId; }

    public String getTargetDesc() { return targetDesc; }
    public void setTargetDesc(String targetDesc) { this.targetDesc = targetDesc; }

    public Long getBusinessId() { return businessId; }
    public void setBusinessId(Long businessId) { this.businessId = businessId; }

    public String getBusinessType() { return businessType; }
    public void setBusinessType(String businessType) { this.businessType = businessType; }

    public String getParams() { return params; }
    public void setParams(String params) { this.params = params; }

    public String getErrorMessage() { return errorMessage; }
    public void setErrorMessage(String errorMessage) { this.errorMessage = errorMessage; }

    public String getTraceId() { return traceId; }
    public void setTraceId(String traceId) { this.traceId = traceId; }

    public String getUserAgent() { return userAgent; }
    public void setUserAgent(String userAgent) { this.userAgent = userAgent; }
}
