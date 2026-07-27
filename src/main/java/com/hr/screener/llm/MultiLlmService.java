package com.hr.screener.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hr.screener.config.ConfigService;
import lombok.extern.slf4j.Slf4j;
import okhttp3.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.TimeUnit;

/**
 * 多模型LLM服务
 * 支持：DeepSeek、通义千问、文心一言、智谱AI、月之暗面、零一万物
 */
@Slf4j
@Service
public class MultiLlmService {

    private final LlmProviderConfig config;
    private ConfigService configService;
    private final OkHttpClient httpClient;
    private final ObjectMapper mapper;

    public MultiLlmService(LlmProviderConfig config) {
        this(config, null);
    }

    @Autowired
    public MultiLlmService(LlmProviderConfig config, ConfigService configService) {
        this.config = config;
        this.configService = configService;
        this.httpClient = new OkHttpClient.Builder()
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(120, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .build();
        this.mapper = new ObjectMapper();
    }

    /**
     * 获取所有可用的模型提供商
     */
    public List<Map<String, String>> getAvailableProviders() {
        List<Map<String, String>> providers = new ArrayList<>();
        
        addProvider(providers, "deepseek", "DeepSeek", getEffectiveProviderConfig("deepseek"));
        addProvider(providers, "qwen", "通义千问", getEffectiveProviderConfig("qwen"));
        addProvider(providers, "wenxin", "文心一言", getEffectiveProviderConfig("wenxin"));
        addProvider(providers, "zhipu", "智谱AI", getEffectiveProviderConfig("zhipu"));
        addProvider(providers, "moonshot", "月之暗面(Kimi)", getEffectiveProviderConfig("moonshot"));
        addProvider(providers, "yi", "零一万物", getEffectiveProviderConfig("yi"));
        addProvider(providers, "mimo", "mimo", getEffectiveProviderConfig("mimo"));
        
        return providers;
    }

    private void addProvider(List<Map<String, String>> providers, String code, String name, 
                            LlmProviderConfig.ProviderConfig cfg) {
        Map<String, String> provider = new HashMap<>();
        provider.put("code", code);
        provider.put("name", name);
        provider.put("model", cfg.getModel());
        provider.put("available", String.valueOf(isConfigValid(cfg)));
        providers.add(provider);
    }

    private boolean isConfigValid(LlmProviderConfig.ProviderConfig cfg) {
        return cfg.getApiKey() != null 
            && !cfg.getApiKey().isEmpty() 
            && !cfg.getApiKey().equals("sk-placeholder")
            && !cfg.getApiKey().equals("placeholder");
    }

    /**
     * 获取第一个可用的提供商
     */
    public String getFirstAvailableProvider() {
        if (isProviderAvailable("mimo")) return "mimo";
        if (isProviderAvailable("deepseek")) return "deepseek";
        if (isProviderAvailable("qwen")) return "qwen";
        if (isProviderAvailable("zhipu")) return "zhipu";
        if (isProviderAvailable("moonshot")) return "moonshot";
        if (isProviderAvailable("yi")) return "yi";
        if (isProviderAvailable("wenxin")) return "wenxin";
        return null;
    }

    /**
     * 使用默认提供商调用LLM（自动降级到第一个可用提供商）
     */
    public String chat(String systemPrompt, String userMessage) throws IOException {
        String provider = getEffectiveDefaultProvider();
        // 智能降级：如果默认提供商不可用，选择第一个可用的
        if (!isProviderAvailable(provider)) {
            String fallback = getFirstAvailableProvider();
            if (fallback != null) {
                log.warn("默认提供商 {} 不可用，降级到 {}", provider, fallback);
                provider = fallback;
            }
        }
        return chat(provider, systemPrompt, userMessage);
    }

    /**
     * 检查提供商是否可用
     */
    public boolean isProviderAvailable(String provider) {
        if (provider == null) return false;
        return isConfigValid(getEffectiveProviderConfig(provider));
    }

    /**
     * 使用指定提供商调用LLM
     */
    public String chat(String provider, String systemPrompt, String userMessage) throws IOException {
        if (provider == null || provider.isBlank()) throw new IOException("未配置可用的LLM提供商");
        log.info("调用LLM提供商: {}", provider);
        LlmProviderConfig.ProviderConfig effective = getEffectiveProviderConfig(provider);
        switch (provider.toLowerCase()) {
            case "deepseek":
                return chatOpenAICompatible(effective, systemPrompt, userMessage);
            case "qwen":
                return chatOpenAICompatible(effective, systemPrompt, userMessage);
            case "zhipu":
                return chatOpenAICompatible(effective, systemPrompt, userMessage);
            case "moonshot":
                return chatOpenAICompatible(effective, systemPrompt, userMessage);
            case "yi":
                return chatOpenAICompatible(effective, systemPrompt, userMessage);
            case "mimo":
                return chatOpenAICompatible(effective, systemPrompt, userMessage);
            case "wenxin":
                return chatWenxin((LlmProviderConfig.WenxinConfig) effective, systemPrompt, userMessage);
            default:
                throw new IOException("不支持的LLM提供商: " + provider);
        }
    }

    /**
     * 调用OpenAI兼容接口（DeepSeek/通义/智谱/月之暗面/零一万物）
     */
    private String chatOpenAICompatible(LlmProviderConfig.ProviderConfig cfg, 
                                        String systemPrompt, String userMessage) throws IOException {
        if (!isConfigValid(cfg)) {
            throw new IOException("LLM提供商配置无效，请检查API Key");
        }

        var requestBody = mapper.createObjectNode();
        requestBody.put("model", cfg.getModel());
        requestBody.put("temperature", cfg.getTemperature());
        requestBody.put("max_tokens", cfg.getMaxTokens());

        var messages = mapper.createArrayNode();

        var sysMsg = mapper.createObjectNode();
        sysMsg.put("role", "system");
        sysMsg.put("content", systemPrompt);
        messages.add(sysMsg);

        var userMsg = mapper.createObjectNode();
        userMsg.put("role", "user");
        userMsg.put("content", userMessage);
        messages.add(userMsg);

        requestBody.set("messages", messages);

        RequestBody body = RequestBody.create(
            mapper.writeValueAsString(requestBody), 
            MediaType.get("application/json; charset=utf-8")
        );
        
        Request request = new Request.Builder()
                .url(cfg.getApiUrl())
                .addHeader("Authorization", "Bearer " + cfg.getApiKey())
                .addHeader("Content-Type", "application/json")
                .post(body)
                .build();

        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                String errorBody = response.body() != null ? response.body().string() : "无响应";
                throw new IOException("LLM API调用失败: HTTP " + response.code() + " - " + errorBody);
            }
            JsonNode root = mapper.readTree(response.body().string());
            return root.path("choices").get(0).path("message").path("content").asText();
        }
    }

    /**
     * 调用文心一言接口（需要特殊处理）
     */
    private String chatWenxin(LlmProviderConfig.WenxinConfig cfg,
                              String systemPrompt, String userMessage) throws IOException {
        // 文心一言需要先获取access_token
        String accessToken = getWenxinAccessToken(cfg.getApiKey(), cfg.getSecretKey());
        
        String url = cfg.getApiUrl() + "?access_token=" + accessToken;
        
        var requestBody = mapper.createObjectNode();
        requestBody.put("temperature", cfg.getTemperature());
        requestBody.put("max_output_tokens", cfg.getMaxTokens());

        var messages = mapper.createArrayNode();

        var userMsg = mapper.createObjectNode();
        userMsg.put("role", "user");
        userMsg.put("content", systemPrompt + "\n\n" + userMessage);
        messages.add(userMsg);

        requestBody.set("messages", messages);

        RequestBody body = RequestBody.create(
            mapper.writeValueAsString(requestBody),
            MediaType.get("application/json; charset=utf-8")
        );

        Request request = new Request.Builder()
                .url(url)
                .addHeader("Content-Type", "application/json")
                .post(body)
                .build();

        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                String errorBody = response.body() != null ? response.body().string() : "无响应";
                throw new IOException("文心一言API调用失败: HTTP " + response.code() + " - " + errorBody);
            }
            JsonNode root = mapper.readTree(response.body().string());
            return root.path("result").asText();
        }
    }

    /**
     * 获取文心一言access_token
     */
    private String getWenxinAccessToken(String apiKey, String secretKey) throws IOException {
        String url = "https://aip.baidubce.com/oauth/2.0/token"
                + "?grant_type=client_credentials"
                + "&client_id=" + apiKey
                + "&client_secret=" + secretKey;

        Request request = new Request.Builder()
                .url(url)
                .post(RequestBody.create("", MediaType.get("application/json")))
                .build();

        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw new IOException("获取文心一言access_token失败");
            }
            JsonNode root = mapper.readTree(response.body().string());
            return root.path("access_token").asText();
        }
    }

    /**
     * 调用LLM并返回JSON（自动降级到第一个可用提供商）
     */
    public JsonNode chatForJson(String systemPrompt, String userMessage) throws IOException {
        String provider = getEffectiveDefaultProvider();
        if (!isProviderAvailable(provider)) {
            String fallback = getFirstAvailableProvider();
            if (fallback != null) {
                log.warn("默认提供商 {} 不可用，chatForJson降级到 {}", provider, fallback);
                provider = fallback;
            }
        }
        return chatForJson(provider, systemPrompt, userMessage);
    }

    /**
     * 使用指定提供商调用LLM并返回JSON
     */
    public JsonNode chatForJson(String provider, String systemPrompt, String userMessage) throws IOException {
        String response = chat(provider, systemPrompt, userMessage);
        String jsonStr = response.trim();

        // 清理markdown代码块标记
        if (jsonStr.startsWith("```json")) jsonStr = jsonStr.substring(7);
        else if (jsonStr.startsWith("```")) jsonStr = jsonStr.substring(3);
        if (jsonStr.endsWith("```")) jsonStr = jsonStr.substring(0, jsonStr.length() - 3);
        jsonStr = jsonStr.trim();

        try {
            return mapper.readTree(jsonStr);
        } catch (Exception e) {
            log.error("LLM返回JSON解析失败，原始内容:\n{}", response);
            throw new IOException("LLM返回内容不是有效JSON", e);
        }
    }

    public String getEffectiveDefaultProvider() {
        return read("llm.default.provider", config.getDefaultProvider());
    }

    public LlmProviderConfig.ProviderConfig getEffectiveProviderConfig(String provider) {
        LlmProviderConfig.ProviderConfig base = baseProviderConfig(provider);
        if (base == null) return new LlmProviderConfig.ProviderConfig();
        String prefix = "llm." + provider.toLowerCase() + ".";
        LlmProviderConfig.ProviderConfig resolved;
        if (base instanceof LlmProviderConfig.WenxinConfig wenxinBase) {
            LlmProviderConfig.WenxinConfig wenxin = new LlmProviderConfig.WenxinConfig();
            wenxin.setSecretKey(read(prefix + "secret-key", wenxinBase.getSecretKey()));
            resolved = wenxin;
        } else {
            resolved = new LlmProviderConfig.ProviderConfig();
        }
        resolved.setApiKey(read(prefix + "api-key", base.getApiKey()));
        resolved.setApiUrl(read(prefix + "api-url", base.getApiUrl()));
        resolved.setModel(read(prefix + "model", base.getModel()));
        resolved.setTemperature(readDouble(prefix + "temperature", base.getTemperature()));
        resolved.setMaxTokens(readInt(prefix + "max-tokens", base.getMaxTokens()));
        return resolved;
    }

    private LlmProviderConfig.ProviderConfig baseProviderConfig(String provider) {
        if (provider == null) return null;
        return switch (provider.toLowerCase()) {
            case "deepseek" -> config.getDeepseek();
            case "qwen" -> config.getQwen();
            case "wenxin" -> config.getWenxin();
            case "zhipu" -> config.getZhipu();
            case "moonshot" -> config.getMoonshot();
            case "yi" -> config.getYi();
            case "mimo" -> config.getMimo();
            default -> null;
        };
    }

    private String read(String key, String fallback) {
        return configService == null ? fallback : configService.getString(key, fallback);
    }

    private int readInt(String key, int fallback) {
        if (configService == null) return fallback;
        return configService.getInt(key, fallback);
    }

    private double readDouble(String key, double fallback) {
        String value = read(key, String.valueOf(fallback));
        try { return Double.parseDouble(value); }
        catch (NumberFormatException e) { return fallback; }
    }
}
