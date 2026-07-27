package com.hr.screener.common;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 标记 Controller 方法需要乐观锁校验 — 实现文档第 9 节原则 3：
 * "更新使用 version/If-Match 乐观锁"。
 *
 * <p>被注解的方法在执行前由 {@link OptimisticLockAspect} 拦截：
 * <ul>
 *   <li>从 HTTP 请求头 {@code If-Match} 解析期望的 version（如 "1" 或 {@code W/"1"}）；</li>
 *   <li>按 {@link #idParam()} 名称从方法参数中取实体 ID；</li>
 *   <li>通过 {@link jakarta.persistence.EntityManager#find(Class, Object)} 加载实体；</li>
 *   <li>校验实体 version 与 If-Match 一致；不一致抛
 *       {@link org.springframework.dao.OptimisticLockingFailureException}，
 *       由 {@link GlobalExceptionHandler} 返回 409。</li>
 * </ul>
 *
 * <p>请求头 {@code If-Match} 缺失时跳过校验（向后兼容）；如需强制要求，
 * 在文档说明该接口必须提供 If-Match。
 *
 * <p>使用示例：
 * <pre>
 * &#64;PutMapping("/recruitment/requests/{id}")
 * &#64;CheckOptimisticLock(entityType = RecruitmentRequest.class, idParam = "id")
 * public RecruitmentRequest updateRequest(&#64;PathVariable Long id, ...) { ... }
 * </pre>
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface CheckOptimisticLock {

    /**
     * 实体类型，必须为 JPA 实体且包含名为 {@code version} 的 Integer 字段。
     */
    Class<?> entityType();

    /**
     * 方法参数中代表实体主键的参数名（对应 {@code @PathVariable("id")} 等的名称）。
     */
    String idParam() default "id";
}
