package com.hr.screener.config;

import okhttp3.OkHttpClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.TimeUnit;

/**
 * HTTP 客户端 Bean 配置。
 *
 * <p>钉钉服务端 API 调用需要共享 OkHttpClient，便于统一超时、连接池。
 * 不影响 MultiLlmService/JdyApiClient 内部自建的 OkHttpClient。
 */
@Configuration
public class HttpClientConfig {

    @Bean(name = "dingTalkOkHttpClient")
    public OkHttpClient dingTalkOkHttpClient() {
        return new OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(15, TimeUnit.SECONDS)
                .retryOnConnectionFailure(false)
                .build();
    }
}
