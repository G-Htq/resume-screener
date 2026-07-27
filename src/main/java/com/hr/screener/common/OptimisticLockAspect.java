package com.hr.screener.common;

import jakarta.persistence.EntityManager;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * 乐观锁校验切面 — 与 {@link CheckOptimisticLock} 配套使用，实现文档第 9 节原则 3：
 * "更新使用 version/If-Match 乐观锁"。
 *
 * <p>处理流程：
 * <ol>
 *   <li>从请求头 {@code If-Match} 解析期望的 version；缺失则跳过校验（向后兼容）。</li>
 *   <li>根据 {@link CheckOptimisticLock#idParam()} 名称从方法参数中定位实体 ID。</li>
 *   <li>通过 {@link EntityManager#find(Class, Object)} 加载实体，反射读取 version 字段。</li>
 *   <li>比对 expectedVersion 与 actualVersion；不一致抛 {@link OptimisticLockingFailureException}，
 *       由 {@link GlobalExceptionHandler} 统一返回 409 + traceId。</li>
 * </ol>
 *
 * <p>If-Match 头支持以下格式：
 * <ul>
 *   <li>{@code 1} — 纯数字</li>
 *   <li>{@code "1"} — 引号包裹的数字（弱校验器语法）</li>
 *   <li>{@code W/"1"} — 弱校验器</li>
 * </ul>
 */
@Slf4j
@Aspect
@Component
public class OptimisticLockAspect {

    private final EntityManager entityManager;
    private final ConcurrentMap<Class<?>, Field> versionFieldCache = new ConcurrentHashMap<>();

    public OptimisticLockAspect(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Around("@annotation(checkOptimisticLock)")
    public Object checkVersion(ProceedingJoinPoint joinPoint, CheckOptimisticLock checkOptimisticLock) throws Throwable {
        HttpServletRequest request = currentRequest();
        if (request == null) {
            return joinPoint.proceed();
        }

        String ifMatchHeader = request.getHeader("If-Match");
        if (ifMatchHeader == null || ifMatchHeader.isBlank()) {
            // 缺少 If-Match 时跳过校验，保持向后兼容
            return joinPoint.proceed();
        }

        Integer expectedVersion = parseIfMatchVersion(ifMatchHeader);
        if (expectedVersion == null) {
            log.warn("If-Match 头格式无法解析: {}, traceId={}", ifMatchHeader, traceId());
            throw new OptimisticLockingFailureException("If-Match 头格式无效");
        }

        Object entityId = resolveEntityId(joinPoint, checkOptimisticLock.idParam());
        if (entityId == null) {
            log.warn("无法从方法参数中解析实体 ID: param={}, traceId={}",
                    checkOptimisticLock.idParam(), traceId());
            return joinPoint.proceed();
        }

        Object entity = entityManager.find(checkOptimisticLock.entityType(), convertId(entityId));
        if (entity == null) {
            // 实体不存在由 service 层抛出 NoSuchElementException，这里放行
            return joinPoint.proceed();
        }

        Integer actualVersion = readVersion(entity, checkOptimisticLock.entityType());
        if (actualVersion == null) {
            log.warn("实体 {} 无 version 字段: traceId={}", checkOptimisticLock.entityType().getSimpleName(), traceId());
            return joinPoint.proceed();
        }

        if (!expectedVersion.equals(actualVersion)) {
            log.warn("乐观锁冲突: entityType={}, entityId={}, expected={}, actual={}, traceId={}",
                    checkOptimisticLock.entityType().getSimpleName(), entityId,
                    expectedVersion, actualVersion, traceId());
            throw new OptimisticLockingFailureException(
                    "资源已被其他操作修改，请刷新后重试");
        }

        return joinPoint.proceed();
    }

    // ==================== 内部工具 ====================

    private HttpServletRequest currentRequest() {
        ServletRequestAttributes attrs =
                (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        return attrs == null ? null : attrs.getRequest();
    }

    /**
     * 解析 If-Match 头中的版本号。支持：
     * <ul>
     *   <li>{@code 1}</li>
     *   <li>{@code "1"}（带引号）</li>
     *   <li>{@code W/"1"}（弱校验器）</li>
     * </ul>
     */
    private Integer parseIfMatchVersion(String header) {
        if (header == null) return null;
        String trimmed = header.trim();
        // 移除弱校验器前缀
        if (trimmed.startsWith("W/")) trimmed = trimmed.substring(2);
        // 移除引号
        if (trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
            trimmed = trimmed.substring(1, trimmed.length() - 1);
        }
        trimmed = trimmed.trim();
        try {
            return Integer.parseInt(trimmed);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * 从方法参数中按参数名查找实体 ID。Spring 会把 {@code @PathVariable("id")} 映射到
     * 方法签名中对应的参数；这里通过反射读取 {@code @PathVariable} 注解的 value 来匹配。
     */
    private Object resolveEntityId(ProceedingJoinPoint joinPoint, String paramName) {
        MethodSignature signature = (MethodSignature) joinPoint.getSignature();
        Method method = signature.getMethod();
        Parameter[] parameters = method.getParameters();
        Object[] args = joinPoint.getArgs();

        // 优先匹配 @PathVariable("id")
        for (int i = 0; i < parameters.length; i++) {
            PathVariable pathVariable = parameters[i].getAnnotation(PathVariable.class);
            if (pathVariable != null) {
                String name = pathVariable.value().isEmpty() ? pathVariable.name() : pathVariable.value();
                if (name.isEmpty()) name = parameters[i].getName();
                if (paramName.equals(name)) {
                    return args[i];
                }
            }
        }

        // 退化：按参数名匹配（编译时需保留参数名，-parameters）
        for (int i = 0; i < parameters.length; i++) {
            if (paramName.equals(parameters[i].getName())) {
                return args[i];
            }
        }

        // 最后退化：取第一个 Long 类型参数
        for (int i = 0; i < parameters.length; i++) {
            if (args[i] instanceof Long) {
                return args[i];
            }
        }
        return null;
    }

    private Object convertId(Object rawId) {
        if (rawId instanceof Long) return rawId;
        if (rawId instanceof Number) return ((Number) rawId).longValue();
        if (rawId instanceof String) {
            try {
                return Long.parseLong((String) rawId);
            } catch (NumberFormatException e) {
                return rawId;
            }
        }
        return rawId;
    }

    private Integer readVersion(Object entity, Class<?> entityType) {
        Field field = versionFieldCache.computeIfAbsent(entityType, type -> {
            Class<?> current = type;
            while (current != null && current != Object.class) {
                try {
                    Field f = current.getDeclaredField("version");
                    f.setAccessible(true);
                    return f;
                } catch (NoSuchFieldException ignored) {
                    current = current.getSuperclass();
                }
            }
            return null;
        });
        if (field == null) return null;
        try {
            Object value = field.get(entity);
            return value instanceof Integer ? (Integer) value : null;
        } catch (IllegalAccessException e) {
            log.warn("无法访问 version 字段: {}", e.getMessage());
            return null;
        }
    }

    private String traceId() {
        return org.slf4j.MDC.get("traceId");
    }
}
