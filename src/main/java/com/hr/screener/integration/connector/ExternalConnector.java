package com.hr.screener.integration.connector;

import java.util.Map;
import java.util.Set;

public interface ExternalConnector {
    String type();
    Set<String> capabilities();
    ConnectionTestResult test();
    Map<String, Object> status();
}
