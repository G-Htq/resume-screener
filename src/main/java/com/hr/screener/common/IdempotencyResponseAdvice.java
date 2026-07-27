package com.hr.screener.common;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 幂等响应缓存 Advice — 与 {@link IdempotencyInterceptor} 配套，
 * 实现文档第 9 节原则 2："所有写接口使用 Idempotency-Key 或业务唯一键"。
 *
 * <p>Controller 方法返回后，捕获响应体并落库到 {@code idempotency_record} 表。
 * 下次相同 {@code Idempotency-Key} 的请求由 {@link IdempotencyInterceptor} 直接返回缓存。
 *
 * <p>仅当请求属性中存在 {@link IdempotencyInterceptor#ATTR_KEY} 时才生效，
 * 避免对未加 {@link Idempotent} 注解的接口产生影响。
 */
@Slf4j
@Component
@RestControllerAdvice
public class IdempotencyResponseAdvice implements ResponseBodyAdvice<Object> {

    private final IdempotencyService idempotencyService;
    private final ObjectMapper objectMapper;

    public IdempotencyResponseAdvice(IdempotencyService idempotencyService, ObjectMapper objectMapper) {
        this.idempotencyService = idempotencyService;
        this.objectMapper = objectMapper;
    }

    @Override
    public boolean supports(MethodParameter returnType, Class<? extends HttpMessageConverter<?>> converterType) {
        return true;
    }

    @Override
    public Object beforeBodyWrite(Object body, MethodParameter returnType, MediaType selectedContentType,
                                    Class<? extends HttpMessageConverter<?>> selectedConverterType,
                                    ServerHttpRequest request, ServerHttpResponse response) {
        if (!(request instanceof ServletServerHttpRequest servletRequest)) {
            return body;
        }
        HttpServletRequest httpReq = servletRequest.getServletRequest();
        IdempotencyInterceptor.IdempotencyContext ctx =
                (IdempotencyInterceptor.IdempotencyContext) httpReq.getAttribute(IdempotencyInterceptor.ATTR_KEY);
        if (ctx == null) {
            return body;
        }

        try {
            int status = response instanceof org.springframework.http.server.ServletServerHttpResponse servletResp
                    ? servletResp.getServletResponse().getStatus()
                    : 200;
            String bodyJson = body == null ? null : objectMapper.writeValueAsString(body);
            String headersJson = captureHeaders(response);

            idempotencyService.saveResponse(
                    ctx.getIdempotencyKey(),
                    ctx.getRequestMethod(),
                    ctx.getRequestPath(),
                    ctx.getRequestHash(),
                    status,
                    bodyJson,
                    headersJson,
                    ctx.getTtlSeconds());
            log.info("Idempotency 落库: key={}, traceId={}, status={}",
                    ctx.getIdempotencyKey(), traceId(), status);
        } catch (Exception e) {
            log.warn("Idempotency 落库失败（不影响业务）: key={}, traceId={}, error={}",
                    ctx.getIdempotencyKey(), traceId(), e.getMessage());
        }
        return body;
    }

    /**
     * 捕获需要持久化的关键响应头（如 Location）。其他头不持久化，避免冗余。
     */
    private String captureHeaders(ServerHttpResponse response) {
        try {
            var headers = response.getHeaders();
            Map<String, String> map = new LinkedHashMap<>();
            if (headers.getLocation() != null) {
                map.put("Location", headers.getLocation().toString());
            }
            return map.isEmpty() ? null : objectMapper.writeValueAsString(map);
        } catch (Exception e) {
            return null;
        }
    }

    private String traceId() {
        return org.slf4j.MDC.get("traceId");
    }
}
