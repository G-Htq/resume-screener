package com.hr.screener.integration.connector;

import java.util.Map;

public record ConnectionTestResult(boolean success, String message, Map<String, Object> details) {
    public static ConnectionTestResult success(String message, Map<String, Object> details) {
        return new ConnectionTestResult(true, message, details == null ? Map.of() : details);
    }

    public static ConnectionTestResult failure(String message, Map<String, Object> details) {
        return new ConnectionTestResult(false, message, details == null ? Map.of() : details);
    }
}
