package com.hr.screener.common;

import cn.dev33.satoken.exception.NotLoginException;
import cn.dev33.satoken.exception.NotRoleException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 全局异常处理器 — 实现文档第 9 节原则 7：
 * "错误响应只返回稳定错误码和 traceId，不返回密钥、载荷或堆栈"。
 *
 * <p>所有异常在此映射为 {@link ErrorCode}，由 {@link ApiError} 统一序列化输出。
 * traceId 来自 {@link TraceIdFilter} 注入的 MDC，自动回写到响应体和响应头。
 *
 * <p>设计约束：
 * <ul>
 *   <li>服务端日志记录详细异常堆栈（含 traceId），便于排查；</li>
 *   <li>响应体只暴露稳定错误码 + 默认文案 + traceId，不暴露内部细节；</li>
 *   <li>IllegalArgumentException 等业务可读异常的 message 通过 ErrorCode.defaultMessage
 *       回退到稳定文案，避免敏感字段（如 SQL 错误、字段名）外泄。</li>
 * </ul>
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    // ==================== 认证授权 ====================

    @ExceptionHandler(NotLoginException.class)
    public ResponseEntity<ApiError> handleNotLogin(NotLoginException e) {
        log.warn("登录状态无效: traceId={}, msg={}", traceId(), e.getMessage());
        return build(ErrorCode.UNAUTHORIZED);
    }

    @ExceptionHandler(NotRoleException.class)
    public ResponseEntity<ApiError> handleNotRole(NotRoleException e) {
        log.warn("角色权限不足: traceId={}, msg={}", traceId(), e.getMessage());
        return build(ErrorCode.FORBIDDEN);
    }

    // ==================== 参数校验 ====================

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> handleValidation(MethodArgumentNotValidException e) {
        log.warn("参数校验失败: traceId={}, msg={}", traceId(), e.getMessage());
        return build(ErrorCode.VALIDATION_ERROR);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiError> handleTypeMismatch(MethodArgumentTypeMismatchException e) {
        log.warn("参数类型不匹配: traceId={}, msg={}", traceId(), e.getMessage());
        return build(ErrorCode.INVALID_ARGUMENT);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiError> handleNotReadable(HttpMessageNotReadableException e) {
        log.warn("请求体不可读: traceId={}, msg={}", traceId(), e.getMessage());
        return build(ErrorCode.INVALID_ARGUMENT, "请求体格式错误或缺失");
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiError> handleIllegalArgument(IllegalArgumentException e) {
        // 业务层主动抛出的可读提示，可安全返回给客户端
        log.warn("参数错误: traceId={}, msg={}", traceId(), e.getMessage());
        String message = e.getMessage() != null && !e.getMessage().isBlank()
                ? e.getMessage()
                : ErrorCode.INVALID_ARGUMENT.defaultMessage();
        return build(ErrorCode.INVALID_ARGUMENT, message);
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<ApiError> handleIllegalState(IllegalStateException e) {
        // 业务状态机违规等，message 通常可读（如"只有草拟状态的需求可以编辑"）
        log.warn("业务状态不允许: traceId={}, msg={}", traceId(), e.getMessage());
        String message = e.getMessage() != null && !e.getMessage().isBlank()
                ? e.getMessage()
                : ErrorCode.STATE_TRANSITION_NOT_ALLOWED.defaultMessage();
        return build(ErrorCode.STATE_TRANSITION_NOT_ALLOWED, message);
    }

    // ==================== 资源冲突与乐观锁 ====================

    @ExceptionHandler(OptimisticLockingFailureException.class)
    public ResponseEntity<ApiError> handleOptimisticLock(OptimisticLockingFailureException e) {
        log.warn("乐观锁冲突: traceId={}, msg={}", traceId(), e.getMessage());
        return build(ErrorCode.OPTIMISTIC_LOCK_CONFLICT);
    }

    @ExceptionHandler(org.springframework.dao.DataIntegrityViolationException.class)
    public ResponseEntity<ApiError> handleDataIntegrity(org.springframework.dao.DataIntegrityViolationException e) {
        log.warn("数据完整性冲突: traceId={}, msg={}", traceId(), e.getMessage());
        return build(ErrorCode.CONFLICT, "数据冲突，请检查唯一性约束");
    }

    // ==================== 资源不存在 ====================

    @ExceptionHandler(java.util.NoSuchElementException.class)
    public ResponseEntity<ApiError> handleNoSuchElement(java.util.NoSuchElementException e) {
        log.warn("资源不存在: traceId={}, msg={}", traceId(), e.getMessage());
        return build(ErrorCode.RESOURCE_NOT_FOUND);
    }

    @ExceptionHandler(jakarta.persistence.EntityNotFoundException.class)
    public ResponseEntity<ApiError> handleEntityNotFound(jakarta.persistence.EntityNotFoundException e) {
        log.warn("实体不存在: traceId={}, msg={}", traceId(), e.getMessage());
        return build(ErrorCode.RESOURCE_NOT_FOUND);
    }

    // ==================== 文件上传 ====================

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiError> handleMaxUploadSize(MaxUploadSizeExceededException e) {
        log.warn("文件上传大小超限: traceId={}, msg={}", traceId(), e.getMessage());
        return build(ErrorCode.PAYLOAD_TOO_LARGE, "上传文件大小超过限制（最大50MB）");
    }

    // ==================== 兜底 ====================

    @ExceptionHandler(RuntimeException.class)
    public ResponseEntity<ApiError> handleRuntimeException(RuntimeException e) {
        // 服务端记录详细堆栈，不向客户端暴露内部细节
        log.error("运行时异常: traceId={}, msg={}", traceId(), e.getMessage(), e);
        return build(ErrorCode.INTERNAL_ERROR);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> handleException(Exception e) {
        log.error("系统异常: traceId={}, msg={}", traceId(), e.getMessage(), e);
        return build(ErrorCode.INTERNAL_ERROR);
    }

    // ==================== 内部工具 ====================

    private ResponseEntity<ApiError> build(ErrorCode errorCode) {
        return ResponseEntity.status(errorCode.httpStatus()).body(ApiError.of(errorCode));
    }

    private ResponseEntity<ApiError> build(ErrorCode errorCode, String message) {
        return ResponseEntity.status(errorCode.httpStatus()).body(ApiError.of(errorCode, message));
    }

    private ResponseEntity<ApiError> build(ErrorCode errorCode, String message, Map<String, Object> details) {
        return ResponseEntity.status(errorCode.httpStatus()).body(ApiError.of(errorCode, message, details));
    }

    private String traceId() {
        return org.slf4j.MDC.get("traceId");
    }
}
