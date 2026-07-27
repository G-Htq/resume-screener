package com.hr.screener.config;

import com.hr.screener.common.IdempotencyInterceptor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebConfig implements WebMvcConfigurer {

    /** 允许的跨域来源，逗号分隔；空=不放开跨域。同源部署（前端在 jar 内）无需配置。 */
    @Value("${cors.allowed-origins:}")
    private String allowedOrigins;

    private final IdempotencyInterceptor idempotencyInterceptor;

    public WebConfig(IdempotencyInterceptor idempotencyInterceptor) {
        this.idempotencyInterceptor = idempotencyInterceptor;
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        if (allowedOrigins == null || allowedOrigins.trim().isEmpty()) {
            return; // 同源部署，无需 CORS
        }
        String[] origins = java.util.Arrays.stream(allowedOrigins.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toArray(String[]::new);
        if (origins.length == 0) {
            return;
        }
        registry.addMapping("/api/**")
                .allowedOrigins(origins)
                .allowedMethods("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")
                .allowedHeaders("Authorization", "Content-Type", "X-Integration-Token",
                        "Idempotency-Key", "If-Match", "X-Trace-Id")
                .exposedHeaders("X-Trace-Id", "Idempotent-Replayed")
                .allowCredentials(true)
                .maxAge(3600);
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // Idempotency-Key 拦截器：仅对带 @Idempotent 注解的方法生效
        registry.addInterceptor(idempotencyInterceptor)
                .addPathPatterns("/api/**");
    }
}
