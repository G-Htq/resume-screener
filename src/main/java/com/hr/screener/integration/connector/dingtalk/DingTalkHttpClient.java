package com.hr.screener.integration.connector.dingtalk;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.Map;

/**
 * 钉钉通用 HTTP 客户端 —— 封装 oapi.dingtalk.com 调用。
 *
 * <p>统一处理：
 * <ul>
 *   <li>POST JSON 请求构造</li>
 *   <li>access_token URL 拼接</li>
 *   <li>响应 errcode 转 DingTalkApiException</li>
 *   <li>超时与网络异常归一为 NETWORK 错误码</li>
 * </ul>
 */
@Component
public class DingTalkHttpClient {

    private static final Logger log = LoggerFactory.getLogger(DingTalkHttpClient.class);
    private static final MediaType JSON = MediaType.get("application/json; charset=utf-8");
    private static final String OAPI_BASE = "https://oapi.dingtalk.com";

    private final OkHttpClient http;
    private final ObjectMapper mapper;
    private final DingTalkAccessTokenManager tokenManager;

    public DingTalkHttpClient(@Qualifier("dingTalkOkHttpClient") OkHttpClient http,
                              ObjectMapper mapper,
                              DingTalkAccessTokenManager tokenManager) {
        this.http = http;
        this.mapper = mapper;
        this.tokenManager = tokenManager;
    }

    /**
     * 调用 /topapi/** 接口（POST JSON，access_token 在 query）。
     * 钉钉 token 失效（errcode=40001）时自动刷新一次重试。
     */
    public JsonNode topApi(String path, Map<String, Object> body) {
        String token = tokenManager.getToken();
        JsonNode resp = callOnce(path, token, body);
        int errcode = resp.path("errcode").asInt();
        if (errcode == 40001 || errcode == 40014 || errcode == 41001) {
            log.warn("钉钉 token 失效，errcode={}，刷新后重试一次", errcode);
            tokenManager.invalidateCurrent();
            token = tokenManager.getToken();
            resp = callOnce(path, token, body);
        }
        return ensureOk(resp, path);
    }

    private JsonNode callOnce(String path, String token, Map<String, Object> body) {
        String url = OAPI_BASE + path + (path.contains("?") ? "&" : "?") + "access_token=" + token;
        try {
            String payload = body == null || body.isEmpty() ? "{}" : mapper.writeValueAsString(body);
            Request request = new Request.Builder()
                    .url(url)
                    .post(RequestBody.create(payload, JSON))
                    .build();
            try (Response response = http.newCall(request).execute()) {
                if (!response.isSuccessful()) {
                    throw new DingTalkApiException("HTTP_" + response.code(),
                            "钉钉接口 " + path + " HTTP 失败：" + response.code());
                }
                return mapper.readTree(response.body().string());
            }
        } catch (DingTalkApiException e) {
            throw e;
        } catch (IOException e) {
            throw new DingTalkApiException("NETWORK",
                    "钉钉接口 " + path + " 网络异常：" + e.getMessage(), e);
        }
    }

    private JsonNode ensureOk(JsonNode resp, String path) {
        int errcode = resp.path("errcode").asInt();
        if (errcode == 0) {
            return resp;
        }
        String errmsg = resp.path("errmsg").asText("");
        log.warn("钉钉接口 {} 返回错误：errcode={}, errmsg={}", path, errcode, errmsg);
        throw new DingTalkApiException("ERR_" + errcode,
                "钉钉接口 " + path + " 调用失败：" + errmsg);
    }
}
