package com.hr.screener.integration.connector.dingtalk;

/**
 * 钉钉 API 调用统一异常。
 *
 * <p>errorCode 取钉钉返回的 errcode（无响应时为本地约定的字符串如 NETWORK/timeout），
 * SyncService 据此决定重试、退避或死信。
 */
public class DingTalkApiException extends RuntimeException {

    private final String errorCode;

    public DingTalkApiException(String errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    public DingTalkApiException(String errorCode, String message, Throwable cause) {
        super(message, cause);
        this.errorCode = errorCode;
    }

    public String getErrorCode() { return errorCode; }
}
