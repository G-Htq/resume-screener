package com.hr.screener.integration.connector.dingtalk;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 钉钉 AccessToken 管理器。
 *
 * <p>按 corpId 维度缓存 access_token，提前 5 分钟刷新。
 * 钉钉 access_token 默认有效期 7200 秒，缓存按 7140 秒计。
 * 同一 corp 的并发刷新通过 lock 串行化，避免雪崩。
 */
@Component
public class DingTalkAccessTokenManager {

    private static final Logger log = LoggerFactory.getLogger(DingTalkAccessTokenManager.class);
    private static final String TOKEN_URL = "https://oapi.dingtalk.com/gettoken?appkey=%s&appsecret=%s";
    private static final long EARLY_REFRESH_SECONDS = 300L;

    private final OkHttpClient http;
    private final ObjectMapper mapper;
    private final DingTalkConfig config;

    /** 按 corpId 缓存 token，避免多租户同企业共用时互相覆盖 */
    private final Map<String, TokenCache> cache = new ConcurrentHashMap<>();
    private final Map<String, ReentrantLock> locks = new ConcurrentHashMap<>();

    public DingTalkAccessTokenManager(@Qualifier("dingTalkOkHttpClient") OkHttpClient http,
                                      ObjectMapper mapper,
                                      DingTalkConfig config) {
        this.http = http;
        this.mapper = mapper;
        this.config = config;
    }

    /**
     * 获取当前租户钉钉企业的 access_token，过期或未缓存时自动刷新。
     *
     * @throws DingTalkApiException 未配置或钉钉返回错误
     */
    public String getToken() {
        if (!config.isConfigured()) {
            throw new DingTalkApiException("NOT_CONFIGURED",
                    "钉钉配置不完整：请先配置 corp-id、agent-id、app-key、app-secret");
        }
        String corpId = config.corpId();
        TokenCache cached = cache.get(corpId);
        long now = System.currentTimeMillis();
        if (cached != null && cached.expiresAt - EARLY_REFRESH_SECONDS * 1000L > now) {
            return cached.token;
        }
        ReentrantLock lock = locks.computeIfAbsent(corpId, k -> new ReentrantLock());
        lock.lock();
        try {
            cached = cache.get(corpId);
            if (cached != null && cached.expiresAt - EARLY_REFRESH_SECONDS * 1000L > now) {
                return cached.token;
            }
            return refreshLocked(corpId);
        } finally {
            lock.unlock();
        }
    }

    private String refreshLocked(String corpId) {
        String url = String.format(TOKEN_URL, config.appKey(), config.appSecret());
        Request request = new Request.Builder().url(url).get().build();
        try (Response response = http.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw new DingTalkApiException("HTTP_" + response.code(),
                        "获取钉钉 access_token 失败：HTTP " + response.code());
            }
            JsonNode body = mapper.readTree(response.body().string());
            int errcode = body.path("errcode").asInt();
            if (errcode != 0) {
                throw new DingTalkApiException("ERR_" + errcode,
                        "获取钉钉 access_token 失败：" + body.path("errmsg").asText(""));
            }
            String token = body.path("access_token").asText();
            long expiresIn = body.path("expires_in").asLong(7200L);
            long expiresAt = System.currentTimeMillis() + expiresIn * 1000L;
            cache.put(corpId, new TokenCache(token, expiresAt));
            log.info("钉钉 access_token 已刷新，corpId={}, 有效期={}秒", corpId, expiresIn);
            return token;
        } catch (DingTalkApiException e) {
            throw e;
        } catch (IOException e) {
            throw new DingTalkApiException("NETWORK",
                    "获取钉钉 access_token 网络异常：" + e.getMessage(), e);
        }
    }

    /** 主动失效缓存（钉钉返回 token 失效时调用） */
    public void invalidate(String corpId) {
        if (corpId == null) {
            corpId = config.corpId();
        }
        if (corpId != null) {
            cache.remove(corpId);
        }
    }

    /** 失效当前租户上下文对应的 token 缓存 */
    public void invalidateCurrent() {
        invalidate(config.corpId());
    }

    private record TokenCache(String token, long expiresAt) { }
}
