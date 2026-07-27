package com.hr.screener.integration.connector;

import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Component
public class ConnectorRegistry {
    private final Map<String, ExternalConnector> connectors = new LinkedHashMap<>();

    public ConnectorRegistry(List<ExternalConnector> connectors) {
        for (ExternalConnector connector : connectors) {
            this.connectors.put(normalize(connector.type()), connector);
        }
    }

    public List<ExternalConnector> list() {
        return List.copyOf(connectors.values());
    }

    public ExternalConnector require(String type) {
        ExternalConnector connector = connectors.get(normalize(type));
        if (connector == null) throw new IllegalArgumentException("不支持的连接器: " + type);
        return connector;
    }

    private String normalize(String value) {
        if (value == null || value.isBlank()) throw new IllegalArgumentException("连接器类型不能为空");
        return value.trim().toUpperCase(Locale.ROOT);
    }
}
