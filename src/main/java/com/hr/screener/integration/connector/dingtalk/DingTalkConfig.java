package com.hr.screener.integration.connector.dingtalk;

import com.hr.screener.config.ConfigService;
import com.hr.screener.tenant.TenantContext;
import org.springframework.stereotype.Component;

/**
 * 钉钉配置读取 —— 从 ConfigService 按租户优先级读取，不缓存以避免租户切换过期问题。
 *
 * <p>租户上下文必须存在；构造时通过 ConfigService 自动注入。
 */
@Component
public class DingTalkConfig {

    private final ConfigService config;

    public DingTalkConfig(ConfigService config) {
        this.config = config;
    }

    public String corpId() {
        return read("dingtalk.corp-id");
    }

    public String agentId() {
        return read("dingtalk.agent-id");
    }

    public String appKey() {
        return read("dingtalk.app-key");
    }

    public String appSecret() {
        return read("dingtalk.app-secret");
    }

    public boolean orgSyncEnabled() {
        return config.getBoolean("dingtalk.org-sync.enabled", false);
    }

    public boolean notificationEnabled() {
        return config.getBoolean("dingtalk.notification.enabled", false);
    }

    /** 钉钉回调签名 token，用于事件订阅验签 */
    public String callbackToken() {
        return read("dingtalk.callback-token");
    }

    /** 钉钉回调 AES Key，用于事件订阅解密 */
    public String callbackAesKey() {
        return read("dingtalk.callback-aes-key");
    }

    /** 是否完整配置（4 个核心字段均非空），不验证有效性 */
    public boolean isConfigured() {
        return !corpId().isBlank()
                && !agentId().isBlank()
                && !appKey().isBlank()
                && !appSecret().isBlank();
    }

    /** 当前租户上下文是否就绪（部分后台任务需要） */
    public boolean hasTenantContext() {
        return TenantContext.getTenantId() != null;
    }

    private String read(String key) {
        String value = config.getString(key, "");
        return value == null ? "" : value;
    }
}
