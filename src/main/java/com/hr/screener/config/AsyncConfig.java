package com.hr.screener.config;

import com.hr.screener.tenant.TenantContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;

@Configuration
@EnableAsync
@EnableScheduling
public class AsyncConfig {

    /**
     * 异步任务线程池（用于简道云Webhook异步处理）
     *
     * 集成说明：Webhook要求5秒内响应，AI分析需要10-30秒，
     * 所以收到Webhook后立即返回200，AI分析提交到线程池异步执行。
     *
     * Bean 名显式指定为 "taskExecutor"，被 @Async("taskExecutor") 引用。
     */
    @Bean("taskExecutor")
    public Executor asyncExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(3);
        executor.setMaxPoolSize(10);
        executor.setQueueCapacity(50);
        executor.setThreadNamePrefix("jdy-async-");
        executor.setTaskDecorator(task -> {
            Long tenantId = TenantContext.getTenantId();
            return () -> {
                if (tenantId != null) {
                    TenantContext.setTenantId(tenantId);
                } else {
                    TenantContext.clear();
                }
                try {
                    task.run();
                } finally {
                    TenantContext.clear();
                }
            };
        });
        executor.initialize();
        return executor;
    }
}
