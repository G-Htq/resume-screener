package com.hr.screener.common;

import org.springframework.http.HttpStatus;

/**
 * 稳定错误码枚举 — 实现文档第 9 节"错误响应只返回稳定错误码和 traceId"。
 *
 * <p>设计原则：
 * <ul>
 *   <li>错误码字符串稳定不变，前端可据此做分支处理</li>
 *   <li>不包含堆栈、密钥、载荷等敏感信息</li>
 *   <li>HTTP 状态码与错误码对应关系固定</li>
 * </ul>
 */
public enum ErrorCode {

    // ==================== 客户端错误 4xx ====================

    // 通用
    VALIDATION_ERROR("VALIDATION_ERROR", HttpStatus.BAD_REQUEST, "参数校验失败"),
    INVALID_ARGUMENT("INVALID_ARGUMENT", HttpStatus.BAD_REQUEST, "参数错误"),
    RESOURCE_NOT_FOUND("RESOURCE_NOT_FOUND", HttpStatus.NOT_FOUND, "资源不存在"),
    CONFLICT("CONFLICT", HttpStatus.CONFLICT, "资源冲突"),
    PRECONDITION_FAILED("PRECONDITION_FAILED", HttpStatus.PRECONDITION_FAILED, "前置条件不满足"),
    TOO_MANY_REQUESTS("TOO_MANY_REQUESTS", HttpStatus.TOO_MANY_REQUESTS, "请求过于频繁"),
    PAYLOAD_TOO_LARGE("PAYLOAD_TOO_LARGE", HttpStatus.PAYLOAD_TOO_LARGE, "上传文件大小超限"),

    // 认证授权
    UNAUTHORIZED("UNAUTHORIZED", HttpStatus.UNAUTHORIZED, "登录已失效，请重新登录"),
    FORBIDDEN("FORBIDDEN", HttpStatus.FORBIDDEN, "无权执行此操作"),

    // 幂等性
    IDEMPOTENCY_KEY_REQUIRED("IDEMPOTENCY_KEY_REQUIRED", HttpStatus.BAD_REQUEST, "缺少 Idempotency-Key 头"),
    IDEMPOTENCY_KEY_CONFLICT("IDEMPOTENCY_KEY_CONFLICT", HttpStatus.CONFLICT, "Idempotency-Key 冲突"),

    // 业务规则
    BUSINESS_RULE_VIOLATION("BUSINESS_RULE_VIOLATION", HttpStatus.BAD_REQUEST, "业务规则不允许"),
    STATE_TRANSITION_NOT_ALLOWED("STATE_TRANSITION_NOT_ALLOWED", HttpStatus.CONFLICT, "状态转换不允许"),
    OPTIMISTIC_LOCK_CONFLICT("OPTIMISTIC_LOCK_CONFLICT", HttpStatus.CONFLICT, "资源已被其他操作修改，请刷新后重试"),

    // ==================== 服务端错误 5xx ====================

    INTERNAL_ERROR("INTERNAL_ERROR", HttpStatus.INTERNAL_SERVER_ERROR, "系统内部错误，请稍后重试"),
    SERVICE_UNAVAILABLE("SERVICE_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE, "服务暂不可用"),
    EXTERNAL_SERVICE_ERROR("EXTERNAL_SERVICE_ERROR", HttpStatus.BAD_GATEWAY, "外部服务调用失败");

    private final String code;
    private final HttpStatus httpStatus;
    private final String defaultMessage;

    ErrorCode(String code, HttpStatus httpStatus, String defaultMessage) {
        this.code = code;
        this.httpStatus = httpStatus;
        this.defaultMessage = defaultMessage;
    }

    public String code() {
        return code;
    }

    public HttpStatus httpStatus() {
        return httpStatus;
    }

    public String defaultMessage() {
        return defaultMessage;
    }
}
