package com.hr.screener.jdy;

import com.hr.screener.config.ConfigService;
import com.hr.screener.tenant.TenantContext;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import okhttp3.OkHttpClient;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class JdyApiClientTest {

    @Test
    void attachmentClientDoesNotFollowRedirects() {
        JdyApiClient client = new JdyApiClient(mock(ConfigService.class));

        OkHttpClient attachmentClient = (OkHttpClient) ReflectionTestUtils
                .getField(client, "attachmentHttpClient");

        assertFalse(attachmentClient.followRedirects());
        assertFalse(attachmentClient.followSslRedirects());
    }

    @Test
    void resolvesHttpsAttachmentReferenceFromApiResponse() throws Exception {
        ConfigService config = mock(ConfigService.class);
        JdyApiClient client = new JdyApiClient(config);
        var response = new com.fasterxml.jackson.databind.ObjectMapper().readTree(
                "{\"data\":{\"url\":\"https://1.1.1.1/resume.txt\",\"name\":\"candidate.txt\"}}");

        JdyApiClient.AttachmentReference reference = client.resolveAttachmentReference(
                response, new com.fasterxml.jackson.databind.ObjectMapper().createObjectNode(), "attachment-field");

        assertEquals("https://1.1.1.1/resume.txt", reference.url());
        assertEquals("candidate.txt", reference.fileName());
    }

    @Test
    void rejectsNonHttpsAttachmentReference() throws Exception {
        ConfigService config = mock(ConfigService.class);
        JdyApiClient client = new JdyApiClient(config);
        var response = new com.fasterxml.jackson.databind.ObjectMapper().readTree(
                "{\"data\":{\"url\":\"http://127.0.0.1/private\",\"name\":\"candidate.txt\"}}");

        assertThrows(IllegalArgumentException.class, () -> client.resolveAttachmentReference(
                response, new com.fasterxml.jackson.databind.ObjectMapper().createObjectNode(), "attachment-field"));
    }

    @Test
    void rejectsSignatureWhenWebhookSecretIsNotConfigured() {
        ConfigService config = mock(ConfigService.class);
        when(config.getString("jdy.webhook-secret", "")).thenReturn("");

        JdyApiClient client = new JdyApiClient(config);

        assertFalse(client.verifySignature("{}", "anything"));
    }

    @Test
    void doesNotAcceptGlobalFallbackSecretForTenantWebhook() throws Exception {
        ConfigService config = mock(ConfigService.class);
        String body = "{}";
        String globalSecret = "global-secret";
        when(config.getString("jdy.webhook-secret", "")).thenReturn(globalSecret);
        TenantContext.setTenantId(7L);
        try {
            JdyApiClient client = new JdyApiClient(config);

            assertFalse(client.verifySignature(body, hmac(body, globalSecret)));
        } finally {
            TenantContext.clear();
        }
    }

    @Test
    void acceptsSignatureMadeWithCurrentTenantsOwnSecret() throws Exception {
        ConfigService config = mock(ConfigService.class);
        String body = "{\"data_id\":\"1\"}";
        String tenantSecret = "tenant-secret";
        when(config.getTenantStringStrict("jdy.webhook-secret", "")).thenReturn(tenantSecret);

        JdyApiClient client = new JdyApiClient(config);

        assertTrue(client.verifySignature(body, hmac(body, tenantSecret)));
    }

    @Test
    void buildsV5CursorListRequestWithoutLegacyPageObject() {
        ConfigService config = mock(ConfigService.class);
        when(config.getString("jdy.app-id", "")).thenReturn("app-1");
        JdyApiClient client = new JdyApiClient(config);

        java.util.Map<String, Object> body = client.buildListFormDataRequest("entry-1", 50, "cursor-9");

        assertEquals("app-1", body.get("app_id"));
        assertEquals("entry-1", body.get("entry_id"));
        assertEquals(50, body.get("limit"));
        assertEquals("cursor-9", body.get("data_id"));
        assertFalse(body.containsKey("page"));
    }

    private String hmac(String body, String secret) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        StringBuilder hex = new StringBuilder();
        for (byte value : mac.doFinal(body.getBytes(StandardCharsets.UTF_8))) {
            hex.append(String.format("%02x", value));
        }
        return hex.toString();
    }
}
