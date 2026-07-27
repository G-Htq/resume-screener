package com.hr.screener.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.mock;

class ConfigServiceAllowedKeysTest {

    @Test
    void unusedJdyPullSettingsAreNotTenantConfigurable() {
        ConfigService service = new ConfigService(mock(ConfigRepository.class));

        assertFalse(service.isTenantAllowed("jdy.pull.overlap-seconds"));
        assertFalse(service.isTenantAllowed("jdy.pull.auto-parse"));
        assertFalse(service.isTenantAllowed("jdy.pull.auto-screen"));
    }
}
