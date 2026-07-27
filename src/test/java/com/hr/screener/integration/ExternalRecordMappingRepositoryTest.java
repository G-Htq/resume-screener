package com.hr.screener.integration;

import com.hr.screener.integration.model.ExternalRecordMapping;
import com.hr.screener.integration.repository.ExternalRecordMappingRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DataJpaTest(properties = {
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
class ExternalRecordMappingRepositoryTest {

    @Autowired
    private ExternalRecordMappingRepository mappings;

    @Test
    void externalIdentityIsIsolatedByTenantAndConnector() {
        ExternalRecordMapping first = mapping(1L, "JIANDAOYUN", "RESUME", "data-1", 101L);
        ExternalRecordMapping second = mapping(2L, "JIANDAOYUN", "RESUME", "data-1", 202L);
        mappings.saveAndFlush(first);
        mappings.saveAndFlush(second);

        assertEquals(101L, mappings.findByTenantIdAndConnectorTypeAndObjectTypeAndExternalId(
                1L, "JIANDAOYUN", "RESUME", "data-1").orElseThrow().getLocalId());
        assertEquals(202L, mappings.findByTenantIdAndConnectorTypeAndObjectTypeAndExternalId(
                2L, "JIANDAOYUN", "RESUME", "data-1").orElseThrow().getLocalId());
        assertTrue(mappings.findByTenantIdAndConnectorTypeAndObjectTypeAndExternalId(
                3L, "JIANDAOYUN", "RESUME", "data-1").isEmpty());
    }

    private ExternalRecordMapping mapping(long tenantId, String connectorType,
                                          String objectType, String externalId, long localId) {
        ExternalRecordMapping mapping = new ExternalRecordMapping();
        mapping.setTenantId(tenantId);
        mapping.setConnectorType(connectorType);
        mapping.setObjectType(objectType);
        mapping.setExternalId(externalId);
        mapping.setLocalType("RESUME");
        mapping.setLocalId(localId);
        mapping.setExternalVersion("v1");
        return mapping;
    }
}
