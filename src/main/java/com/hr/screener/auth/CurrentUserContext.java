package com.hr.screener.auth;

import cn.dev33.satoken.stp.StpUtil;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 当前登录操作者的唯一可信来源。业务接口不得从请求体接收审计身份。
 */
@Component
public class CurrentUserContext {

    public Long requireUserId() {
        StpUtil.checkLogin();
        return requireLongSessionValue("userId");
    }

    public Long requireTenantId() {
        StpUtil.checkLogin();
        return requireLongSessionValue("tenantId");
    }

    public Set<String> roles() {
        StpUtil.checkLogin();
        Object value = StpUtil.getSession().get("roles");
        if (value == null || value.toString().isBlank()) {
            return Set.of();
        }
        return Arrays.stream(value.toString().split(","))
                .map(String::trim)
                .filter(role -> !role.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
    }

    private Long requireLongSessionValue(String key) {
        Object value = StpUtil.getSession().get(key);
        if (value instanceof Number number) {
            return number.longValue();
        }
        if (value != null) {
            try {
                return Long.valueOf(value.toString());
            } catch (NumberFormatException ignored) {
                // 统一在下方按无效会话处理。
            }
        }
        throw new IllegalStateException("登录会话缺少有效的 " + key);
    }
}
