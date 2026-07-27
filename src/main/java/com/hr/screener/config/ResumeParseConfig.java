package com.hr.screener.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;

/**
 * 简历解析专用线程池配置
 *
 * 集成说明：
 * - 核心线程数通过 app.parse-concurrency 配置（默认 3），管理端可按 LLM 配额调整
 * - 队列容量 100，防止突发上传压垮 LLM 服务
 * - 拒绝策略 CallerRuns：队列满时由调用线程执行，起到背压作用（避免丢任务）
 *
 * 线程池名为 "resumeParseTaskExecutor"，被 @Async("resumeParseTaskExecutor") 引用。
 * 也供 CompletableFuture.supplyAsync 等显式使用。
 */
@Configuration
public class ResumeParseConfig {

    /**
     * 简历解析 + 全量筛选共用的线程池
     */
    @Bean("resumeParseTaskExecutor")
    public Executor resumeParseTaskExecutor(
            @Value("${app.parse-concurrency:3}") int parseConcurrency) {

        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(parseConcurrency);
        executor.setMaxPoolSize(parseConcurrency);
        executor.setQueueCapacity(100);
        executor.setThreadNamePrefix("resume-parse-");
        // 队列满时由调用方线程执行，避免丢任务（上传场景宁可慢一点也不要丢）
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.initialize();
        return executor;
    }

    /**
     * 单次全量筛选的并行度限制器（仅作为容量参考，实际并行由 CompletableFuture 控制）
     * 与 resumeParseExecutor 共用线程池，避免管理过多线程池。
     * 筛选场景如需独立限流，可在 application.properties 配置 app.screen-concurrency，
     * 由 ScreeningService 读取后用于构建信号量。
     */
    @Bean("screenConcurrency")
    public Integer screenConcurrency(
            @Value("${app.screen-concurrency:2}") int screenConcurrency) {
        return screenConcurrency;
    }
}
