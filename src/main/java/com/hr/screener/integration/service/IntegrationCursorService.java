package com.hr.screener.integration.service;

import com.hr.screener.integration.model.IntegrationCursor;
import com.hr.screener.integration.repository.IntegrationCursorRepository;
import com.hr.screener.tenant.TenantContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
public class IntegrationCursorService {

    private final IntegrationCursorRepository cursors;

    public IntegrationCursorService(IntegrationCursorRepository cursors) {
        this.cursors = cursors;
    }

    @Transactional(readOnly = true)
    public String getCursor(String connectorType, String objectType) {
        Long tenantId = requireTenant();
        return cursors.findByTenantIdAndConnectorTypeAndObjectType(
                        tenantId, normalize(connectorType), normalize(objectType))
                .map(IntegrationCursor::getCursorValue)
                .orElse("");
    }

    @Transactional
    public IntegrationCursor saveCursor(String connectorType, String objectType,
                                        String cursorValue, LocalDateTime watermarkAt) {
        Long tenantId = requireTenant();
        if (cursorValue == null || cursorValue.isBlank()) {
            throw new IllegalArgumentException("游标值不能为空");
        }
        if (watermarkAt == null) {
            throw new IllegalArgumentException("水位时间不能为空");
        }
        String connector = normalize(connectorType);
        String object = normalize(objectType);
        IntegrationCursor cursor = cursors
                .findByTenantIdAndConnectorTypeAndObjectType(tenantId, connector, object)
                .orElseGet(IntegrationCursor::new);
        cursor.setConnectorType(connector);
        cursor.setObjectType(object);
        cursor.setCursorValue(cursorValue.trim());
        cursor.setWatermarkAt(watermarkAt);
        return cursors.save(cursor);
    }

    private Long requireTenant() {
        Long tenantId = TenantContext.getTenantId();
        if (tenantId == null) throw new IllegalStateException("缺少租户上下文");
        return tenantId;
    }

    private String normalize(String value) {
        if (value == null || value.isBlank()) throw new IllegalArgumentException("连接器类型和对象类型不能为空");
        return value.trim().toUpperCase();
    }
}
