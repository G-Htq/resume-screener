package com.hr.screener.integration.connector.jdy;

import com.hr.screener.config.ConfigService;
import com.hr.screener.integration.connector.ConnectionTestResult;
import com.hr.screener.integration.connector.ExternalConnector;
import com.hr.screener.jdy.JdyApiClient;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

@Component
public class JdyConnector implements ExternalConnector {
    private final ConfigService config;
    private final JdyApiClient client;

    public JdyConnector(ConfigService config, JdyApiClient client) {
        this.config = config;
        this.client = client;
    }

    @Override
    public String type() { return "JIANDAOYUN"; }

    @Override
    public Set<String> capabilities() {
        return Set.of("PULL_RESUME");
    }

    @Override
    public ConnectionTestResult test() {
        String appId = config.getString("jdy.app-id", "");
        String appSecret = config.getString("jdy.app-secret", "");
        String entryId = config.getString("jdy.form.resume.entry-id", "");
        if (appId.isBlank() || appSecret.isBlank() || entryId.isBlank()) {
            return ConnectionTestResult.failure("请先完整配置简道云 AppId、AppSecret 和简历表单 EntryId", Map.of());
        }
        Instant started = Instant.now();
        try {
            client.listFormData(entryId, 1, 1);
            return ConnectionTestResult.success("简道云连接和简历表单读取验证成功", Map.of(
                    "appId", appId,
                    "entryId", entryId,
                    "latencyMs", Duration.between(started, Instant.now()).toMillis(),
                    "verifiedPermissions", Set.of("FORM_DATA_READ")
            ));
        } catch (Exception e) {
            return ConnectionTestResult.failure("简道云连接验证失败: " + safeMessage(e), Map.of(
                    "entryId", entryId,
                    "latencyMs", Duration.between(started, Instant.now()).toMillis()
            ));
        }
    }

    @Override
    public Map<String, Object> status() {
        String appId = config.getString("jdy.app-id", "");
        String secret = config.getString("jdy.app-secret", "");
        String entryId = config.getString("jdy.form.resume.entry-id", "");
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("configured", !appId.isBlank() && !secret.isBlank() && !entryId.isBlank());
        result.put("appId", appId);
        result.put("resumeEntryId", entryId);
        result.put("webhookConfigured", !config.getString("jdy.webhook-secret", "").isBlank());
        result.put("pullEnabled", config.getBoolean("jdy.pull.enabled", false));
        result.put("pullIntervalSeconds", config.getInt("jdy.pull.interval-seconds", 300));
        return result;
    }

    private String safeMessage(Exception error) {
        String message = error.getMessage();
        if (message == null || message.isBlank()) return error.getClass().getSimpleName();
        return message.length() > 300 ? message.substring(0, 300) : message;
    }
}
