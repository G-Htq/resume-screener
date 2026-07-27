package com.hr.screener.auth;

import cn.dev33.satoken.interceptor.SaInterceptor;
import cn.dev33.satoken.stp.StpUtil;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class SaTokenConfig implements WebMvcConfigurer {
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // 统一校验登录态；SaInterceptor 同时执行 Controller 上的 @SaCheckRole 注解。
        // 旧主系统机器接口和简道云 Webhook 使用各自的独立认证机制。
        registry.addInterceptor(new SaInterceptor(handle -> StpUtil.checkLogin()))
                .addPathPatterns("/api/**")
                .excludePathPatterns(
                    "/api/auth/login",
                    "/api/auth/check",
                    // /api/auth/register 不再放行：M3 修复，改为管理员邀请制（需登录+管理员角色）
                    // 旧主系统机器接口：通过 X-Integration-Token 认证，不走 Sa-Token。
                    // 不可排除整个 /api/integration/**，否则同步任务管理端点会匿名开放。
                    "/api/integration/health",
                    "/api/integration/config/**",
                    "/api/integration/stats",
                    // 简道云Webhook：通过HmacSHA256签名认证
                    "/api/jdy/webhook/**"
                );
    }
}
