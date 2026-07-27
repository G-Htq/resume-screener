package com.hr.screener.common;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 标记 Controller 方法需要 Idempotency-Key 幂等保护 — 实现文档第 9 节原则 2：
 * "所有写接口使用 Idempotency-Key 或业务唯一键"。
 *
 * <p>被注解的方法由 {@link IdempotencyInterceptor} 拦截：
 * <ul>
 *   <li>从请求头 {@code Idempotency-Key} 取客户端生成的 UUID；</li>
 *   <li>查询 {@code idempotency_record} 表，命中则直接返回首次响应；</li>
 *   <li>未命中则执行业务方法，捕获响应后落库，TTL 由 {@link #ttlSeconds()} 控制。</li>
 * </ul>
 *
 * <p>请求头 {@code Idempotency-Key} 缺失时，默认拒绝（400 + IDEMPOTENCY_KEY_REQUIRED）；
 * 如需宽松模式（不强制要求），将 {@link #required()} 设为 false。
 *
 * <p>使用示例：
 * <pre>
 * &#64;PostMapping("/recruitment/requests")
 * &#64;Idempotent
 * public RecruitmentRequest createRequest(&#64;RequestBody CreateRequestCommand cmd) { ... }
 * </pre>
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface Idempotent {

    /**
     * 是否强制要求请求头 Idempotency-Key。默认 true。
     * 设为 false 时，缺失 Idempotency-Key 的请求直接放行，不做幂等保护。
     */
    boolean required() default true;

    /**
     * 幂等记录 TTL（秒）。默认 24 小时。
     */
    long ttlSeconds() default 24 * 60 * 60;
}
