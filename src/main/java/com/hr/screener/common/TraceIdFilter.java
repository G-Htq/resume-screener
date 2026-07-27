package com.hr.screener.common;

import jakarta.servlet.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.UUID;

/**
 * TraceId 过滤器 — 实现文档第 9 节原则 7："日志、指标和告警可定位到 traceId"。
 *
 * <p>从入站请求头 {@code X-Trace-Id} 透传 traceId；缺失时生成新的 traceId。
 * traceId 写入 SLF4J MDC，便于所有日志（含异常日志）携带；同时回写到响应头
 * {@code X-Trace-Id}，前端和运维可通过该值定位请求。
 *
 * <p>traceId 仅作请求级关联使用，不包含任何业务或敏感信息。
 */
@Component
@Order(0)
public class TraceIdFilter implements Filter {

    public static final String TRACE_ID_HEADER = "X-Trace-Id";
    public static final String MDC_TRACE_ID = "traceId";

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {

        HttpServletRequest httpReq = (HttpServletRequest) request;
        HttpServletResponse httpResp = (HttpServletResponse) response;

        String traceId = httpReq.getHeader(TRACE_ID_HEADER);
        if (traceId == null || traceId.isBlank()) {
            traceId = generateTraceId();
        } else {
            // 防御性裁剪：避免外部传入过长字符串污染日志
            traceId = traceId.trim();
            if (traceId.length() > 64) {
                traceId = traceId.substring(0, 64);
            }
        }

        MDC.put(MDC_TRACE_ID, traceId);
        httpResp.setHeader(TRACE_ID_HEADER, traceId);

        try {
            chain.doFilter(request, response);
        } finally {
            MDC.remove(MDC_TRACE_ID);
        }
    }

    /**
     * 生成 32 位小写 hex traceId；与分布式链路追踪常见格式兼容。
     */
    private String generateTraceId() {
        return UUID.randomUUID().toString().replace("-", "");
    }
}
