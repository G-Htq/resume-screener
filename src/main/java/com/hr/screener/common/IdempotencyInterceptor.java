package com.hr.screener.common;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Idempotency-Key 幂等拦截器 — 与 {@link Idempotent} 注解配套，实现文档第 9 节原则 2。
 *
 * <p>处理流程：
 * <ol>
 *   <li>检测目标方法是否有 {@link Idempotent} 注解；无注解直接放行。</li>
 *   <li>从请求头 {@code Idempotency-Key} 取客户端 UUID；缺失时按 {@link Idempotent#required()}
 *       决定拒绝（409 + IDEMPOTENCY_KEY_REQUIRED）或放行。</li>
 *   <li>查询 {@code idempotency_record} 表，命中则直接写回首次响应，请求终止。</li>
 *   <li>未命中则放行，由 {@link IdempotencyResponseAdvice} 在响应返回后捕获并落库。</li>
 * </ol>
 *
 * <p>响应缓存通过 {@link IdempotencyResponseAdvice}（ResponseBodyAdvice）实现，
 * 在 Controller 方法返回后捕获响应体并落库。
 */
@Slf4j
@Component
public class IdempotencyInterceptor implements HandlerInterceptor {

    public static final String HEADER_NAME = "Idempotency-Key";
    public static final String ATTR_KEY = "IdempotencyContext";

    private final IdempotencyService idempotencyService;
    private final ObjectMapper objectMapper;

    public IdempotencyInterceptor(IdempotencyService idempotencyService, ObjectMapper objectMapper) {
        this.idempotencyService = idempotencyService;
        this.objectMapper = objectMapper;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        if (!(handler instanceof HandlerMethod handlerMethod)) {
            return true;
        }
        Idempotent annotation = handlerMethod.getMethodAnnotation(Idempotent.class);
        if (annotation == null) {
            annotation = handlerMethod.getBeanType().getAnnotation(Idempotent.class);
        }
        if (annotation == null) {
            return true;
        }

        String idempotencyKey = request.getHeader(HEADER_NAME);
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            if (annotation.required()) {
                log.warn("Idempotency-Key 缺失: method={}, path={}, traceId={}",
                        request.getMethod(), request.getRequestURI(), traceId());
                writeError(response, ErrorCode.IDEMPOTENCY_KEY_REQUIRED);
                return false;
            }
            return true;
        }

        // 透传 context，ResponseAdvice 用其落库
        IdempotencyContext ctx = new IdempotencyContext(
                idempotencyKey,
                annotation.ttlSeconds(),
                request.getMethod(),
                request.getRequestURI(),
                hashRequest(request));
        request.setAttribute(ATTR_KEY, ctx);

        // 查询已存在记录
        var existing = idempotencyService.findExisting(idempotencyKey);
        if (existing.isPresent()) {
            log.info("Idempotency 命中: key={}, traceId={}, status={}",
                    idempotencyKey, traceId(), existing.get().getResponseStatus());
            writeCachedResponse(response, existing.get());
            return false;
        }
        return true;
    }

    /**
     * 返回首次缓存的响应：状态码、响应体、Location 等关键响应头。
     */
    private void writeCachedResponse(HttpServletResponse response, IdempotencyRecord record) throws Exception {
        if (record.getResponseStatus() != null) {
            response.setStatus(record.getResponseStatus());
        }
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        if (record.getResponseHeaders() != null && !record.getResponseHeaders().isBlank()) {
            Map<?, ?> headers = objectMapper.readValue(record.getResponseHeaders(), Map.class);
            headers.forEach((k, v) -> {
                if (k != null && v != null) response.setHeader(k.toString(), v.toString());
            });
        }
        response.setHeader("Idempotent-Replayed", "true");
        if (record.getResponseBody() != null) {
            response.getWriter().write(record.getResponseBody());
        }
    }

    private void writeError(HttpServletResponse response, ErrorCode errorCode) throws Exception {
        response.setStatus(errorCode.httpStatus().value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        ApiError apiError = ApiError.of(errorCode);
        response.getWriter().write(objectMapper.writeValueAsString(apiError));
    }

    /**
     * 计算请求体 SHA-256 摘要的前 16 位 hex（用于检测 key 被复用到不同请求）。
     * 这里暂用请求 URI + 方法 + 关键查询参数的拼接做摘要，避免读取 body（InputStream 只能读一次）。
     * 完整请求体摘要由 ResponseAdvice 在 Controller 处理前包装请求时实现（暂未启用）。
     */
    private String hashRequest(HttpServletRequest request) {
        try {
            StringBuilder sb = new StringBuilder();
            sb.append(request.getMethod()).append('|');
            sb.append(request.getRequestURI());
            Enumeration<String> paramNames = request.getParameterNames();
            while (paramNames.hasMoreElements()) {
                String name = paramNames.nextElement();
                sb.append('|').append(name).append('=').append(request.getParameter(name));
            }
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(sb.toString().getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : digest) {
                hex.append(String.format("%02x", b));
                if (hex.length() >= 32) break;
            }
            return hex.substring(0, 32);
        } catch (Exception e) {
            return null;
        }
    }

    private String traceId() {
        return org.slf4j.MDC.get("traceId");
    }

    /**
     * 在请求范围内透传的幂等上下文，供 ResponseAdvice 使用。
     */
    public static class IdempotencyContext {
        private final String idempotencyKey;
        private final long ttlSeconds;
        private final String requestMethod;
        private final String requestPath;
        private final String requestHash;

        public IdempotencyContext(String idempotencyKey, long ttlSeconds,
                                    String requestMethod, String requestPath, String requestHash) {
            this.idempotencyKey = idempotencyKey;
            this.ttlSeconds = ttlSeconds;
            this.requestMethod = requestMethod;
            this.requestPath = requestPath;
            this.requestHash = requestHash;
        }

        public String getIdempotencyKey() { return idempotencyKey; }
        public long getTtlSeconds() { return ttlSeconds; }
        public String getRequestMethod() { return requestMethod; }
        public String getRequestPath() { return requestPath; }
        public String getRequestHash() { return requestHash; }
    }
}
