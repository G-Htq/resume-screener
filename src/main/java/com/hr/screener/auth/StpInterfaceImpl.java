package com.hr.screener.auth;

import cn.dev33.satoken.exception.NotLoginException;
import cn.dev33.satoken.stp.StpInterface;
import cn.dev33.satoken.stp.StpUtil;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Sa-Token 角色解析器（H5 修复）
 *
 * 登录时 AuthController 已把角色码以逗号分隔写入 session 的 "roles" 键
 * （如 "SUPER_ADMIN,HR_MANAGER"）。这里供 @SaCheckRole 注解查询当前用户角色。
 *
 * 角色：SUPER_ADMIN > TENANT_ADMIN > HR_MANAGER > HR_VIEWER
 */
@Component
@Primary
public class StpInterfaceImpl implements StpInterface {

    @Override
    public List<String> getRoleList(Object loginId, String loginType) {
        try {
            Object roles = StpUtil.getSessionByLoginId(loginId).get("roles");
            if (roles == null) {
                return Collections.emptyList();
            }
            String[] arr = roles.toString().split(",");
            List<String> list = new ArrayList<>(arr.length);
            for (String r : arr) {
                String t = r.trim();
                if (!t.isEmpty()) {
                    list.add(t);
                }
            }
            return list;
        } catch (NotLoginException e) {
            return Collections.emptyList();
        }
    }

    @Override
    public List<String> getPermissionList(Object loginId, String loginType) {
        // 本系统按角色控制，不细粒度到权限点；返回空即可
        return Collections.emptyList();
    }

    /** 便捷方法：当前登录用户是否拥有任一指定角色 */
    public static boolean hasAnyRole(String... roleCodes) {
        List<String> roles = StpUtil.getRoleList();
        if (roles == null || roles.isEmpty()) return false;
        for (String code : roleCodes) {
            if (roles.contains(code)) return true;
        }
        return false;
    }

    // 抑制未使用导入告警
    @SuppressWarnings("unused")
    private static final List<String> ALL_ROLES = Arrays.asList(
            "SUPER_ADMIN", "TENANT_ADMIN", "HR_MANAGER", "HR_VIEWER");
}
