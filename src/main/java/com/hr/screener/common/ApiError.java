package com.hr.screener.common;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.slf4j.MDC;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 统一错误响应体 — 实现文档第 9 节原则 7：
 * "错误响应只返回稳定错误码和 traceId，不返回密钥、载荷或堆栈"。
 *
 * <p>响应结构固定为：
 * <pre>
 * {
 *   "code": "VALIDATION_ERROR",
 *   "message": "参数校验失败",
 *   "status": 400,
 *   "traceId": "abc123..."
 * }
 * </pre>
 *
 * <p>{@code message} 使用 {@link ErrorCode#defaultMessage()} 等稳定文案，
 * 不暴露内部异常的getMessage()等可能含敏感细节的内容；如需向客户端传递
 * 可读的校验提示，由 Controller 显式构造并通过 ErrorCode 上下文传递。
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ApiError {

    private final String code;
    private final String message;
    private final int status;
    private final String traceId;
    private final Map<String, Object> details;

    private ApiError(ErrorCode errorCode, String message, Map<String, Object> details) {
        this.code = errorCode.code();
        this.message = message != null ? message : errorCode.defaultMessage();
        this.status = errorCode.httpStatus().value();
        this.traceId = MDC.get("traceId");
        this.details = details;
    }

    public static ApiError of(ErrorCode errorCode) {
        return new ApiError(errorCode, null, null);
    }

    public static ApiError of(ErrorCode errorCode, String message) {
        return new ApiError(errorCode, message, null);
    }

    public static ApiError of(ErrorCode errorCode, String message, Map<String, Object> details) {
        return new ApiError(errorCode, message, details);
    }

    public String getCode() { return code; }
    public String getMessage() { return message; }
    public int getStatus() { return status; }
    public String getTraceId() { return traceId; }
    public Map<String, Object> getDetails() { return details; }

    /**
     * 转换为 Map 输出，字段顺序稳定，便于日志和测试断言。
     */
    public Map<String, Object> toMap() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", code);
        body.put("message", message);
        body.put("status", status);
        body.put("traceId", traceId);
        if (details != null && !details.isEmpty()) {
            body.put("details", details);
        }
        return body;
    }
}
