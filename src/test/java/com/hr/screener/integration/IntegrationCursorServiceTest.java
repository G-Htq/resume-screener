package com.hr.screener.integration;

import com.hr.screener.integration.model.IntegrationCursor;
import com.hr.screener.integration.repository.IntegrationCursorRepository;
import com.hr.screener.integration.service.IntegrationCursorService;
import com.hr.screener.tenant.TenantContext;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DataJpaTest(properties = {
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@Import(IntegrationCursorService.class)
class IntegrationCursorServiceTest {

    @Autowired
    private IntegrationCursorService service;

    @Autowired
    private IntegrationCursorRepository cursors;

    @Autowired
    private EntityManager entityManager;

    @AfterEach
    void clearTenantContext() {
        TenantContext.clear();
    }

    @Test
    void cursorIsCreatedReadUpdatedAndIsolatedByTenant() {
        LocalDateTime firstWatermark = LocalDateTime.of(2026, 7, 24, 10, 0);
        TenantContext.setTenantId(7L);
        IntegrationCursor created = service.saveCursor(" jiandaoyun ", " resume ", " data-1 ", firstWatermark);
        entityManager.flush();
        entityManager.clear();

        assertEquals(7L, created.getTenantId());
        assertEquals("data-1", service.getCursor("JIANDAOYUN", "RESUME"));

        TenantContext.setTenantId(8L);
        assertEquals("", service.getCursor("JIANDAOYUN", "RESUME"));
        service.saveCursor("JIANDAOYUN", "RESUME", "data-other", firstWatermark.plusMinutes(1));
        entityManager.flush();
        entityManager.clear();

        TenantContext.setTenantId(7L);
        IntegrationCursor updated = service.saveCursor(
                "JIANDAOYUN", "RESUME", "data-2", firstWatermark.plusMinutes(2));
        entityManager.flush();
        entityManager.clear();

        assertEquals(created.getId(), updated.getId());
        assertEquals(1L, cursors.findByTenantIdAndConnectorTypeAndObjectType(
                7L, "JIANDAOYUN", "RESUME").orElseThrow().getVersion());
        assertEquals("data-2", service.getCursor("JIANDAOYUN", "RESUME"));

        TenantContext.setTenantId(8L);
        assertEquals("data-other", service.getCursor("JIANDAOYUN", "RESUME"));
    }
}
