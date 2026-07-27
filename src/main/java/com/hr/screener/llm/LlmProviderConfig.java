package com.hr.screener.llm;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * LLM多模型配置
 */
@Data
@Component
@ConfigurationProperties(prefix = "llm")
public class LlmProviderConfig {
    
    /** 默认提供商 */
    private String defaultProvider = "deepseek";
    
    /** DeepSeek配置 */
    private ProviderConfig deepseek = new ProviderConfig();
    
    /** 通义千问配置 */
    private ProviderConfig qwen = new ProviderConfig();
    
    /** 文心一言配置 */
    private WenxinConfig wenxin = new WenxinConfig();
    
    /** 智谱AI配置 */
    private ProviderConfig zhipu = new ProviderConfig();
    
    /** 月之暗面配置 */
    private ProviderConfig moonshot = new ProviderConfig();
    
    /** 零一万物配置 */
    private ProviderConfig yi = new ProviderConfig();
    
    /** mimo配置 */
    private ProviderConfig mimo = new ProviderConfig();
    
    @Data
    public static class ProviderConfig {
        private String apiUrl;
        private String apiKey;
        private String model;
        private double temperature = 0.1;
        private int maxTokens = 4096;
    }
    
    @Data
    public static class WenxinConfig extends ProviderConfig {
        private String secretKey;
    }
}