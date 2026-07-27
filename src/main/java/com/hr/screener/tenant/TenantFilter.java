package com.hr.screener.tenant;

import cn.dev33.satoken.stp.StpUtil;
import jakarta.servlet.*;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * 租户隔离过滤器 — 从 Sa-Token 会话中提取 tenantId 注入 TenantContext
 *
 * 注意：此过滤器不负责鉴权，仅负责提取 tenantId。认证由 SaInterceptor 统一处理
 * （未登录请求会被 SaInterceptor 拦截返回 401）。
 * 但本过滤器仍对未登录请求放行 doFilter，因为：
 *   1. 公共路径已在 isPublicPath 中排除；
 *   2. 非公共路径若未登录，TenantContext 不设置 tenantId，请求继续到 SaInterceptor
 *      时会被 checkLogin() 拦截返回 401；
 *   3. 若已登录但 tenantId 为 null（防御性，正常不应发生），请求仍会到达 Controller，
 *      因此所有 Controller 必须对 null tenantId 做防御，不得有 findAll() 之类的全表回退。
 */
@Component
@Order(1)
public class TenantFilter implements Filter {

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {

        HttpServletRequest httpReq = (HttpServletRequest) request;

        // 放行登录、注册、H2控制台等公共路径
        String path = httpReq.getRequestURI();
        if (isPublicPath(path)) {
            chain.doFilter(request, response);
            return;
        }

        try {
            if (StpUtil.isLogin()) {
                Object tidObj = StpUtil.getSession().get("tenantId");
                if (tidObj != null) {
                    TenantContext.setTenantId(Long.valueOf(tidObj.toString()));
                }
            }
            chain.doFilter(request, response);
        } finally {
            TenantContext.clear();
        }
    }

    private boolean isPublicPath(String path) {
        return path.startsWith("/api/auth")
            || path.startsWith("/h2-console")
            || path.equals("/")
            || path.startsWith("/index.html")
            || path.startsWith("/favicon")
            || path.endsWith(".js")
            || path.endsWith(".css")
            || path.endsWith(".png")
            || path.endsWith(".ico");
    }
}
