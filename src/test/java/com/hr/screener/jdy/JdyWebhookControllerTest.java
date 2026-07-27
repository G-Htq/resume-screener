package com.hr.screener.jdy;

import com.hr.screener.integration.webhook.WebhookInbox;
import com.hr.screener.integration.webhook.WebhookInboxService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.concurrent.atomic.AtomicReference;

import com.hr.screener.tenant.TenantContext;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class JdyWebhookControllerTest {

    private JdyApiClient client;
    private JdyAsyncProcessor processor;
    private WebhookInboxService inboxService;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        client = mock(JdyApiClient.class);
        processor = mock(JdyAsyncProcessor.class);
        inboxService = mock(WebhookInboxService.class);
        when(client.getAppId()).thenReturn("app-1");

        // 默认返回新落库的 Inbox（status=PENDING），表示首次入库
        WebhookInbox stubInbox = new WebhookInbox();
        stubInbox.setId(1L);
        stubInbox.setStatus("PENDING");
        when(inboxService.ingest(anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(stubInbox);

        JdyWebhookController controller = new JdyWebhookController(client, processor, inboxService);
        mvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test
    void rejectsWebhookWithoutSignature() throws Exception {
        mvc.perform(post("/api/jdy/webhook/resume")
                        .contentType("application/json")
                        .content(validBody()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false));

        verify(processor, never()).processResumeAsync(any(), any(), any());
    }

    @Test
    void rejectsWebhookWithInvalidSignature() throws Exception {
        when(client.verifySignature(any(), any())).thenReturn(false);

        mvc.perform(post("/api/jdy/webhook/resume")
                        .header("X-Tenant-Id", "7")
                        .header("X-JDY-Signature", "invalid")
                        .contentType("application/json")
                        .content(validBody()))
                .andExpect(status().isUnauthorized());

        verify(processor, never()).processResumeAsync(any(), any(), any());
    }

    @Test
    void rejectsSignedWebhookWithoutRequiredIdentifiers() throws Exception {
        when(client.verifySignature(any(), any())).thenReturn(true);

        mvc.perform(post("/api/jdy/webhook/resume")
                        .header("X-Tenant-Id", "7")
                        .header("X-JDY-Signature", "valid")
                        .contentType("application/json")
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));

        verify(processor, never()).processResumeAsync(any(), any(), any());
    }

    @Test
    void routesVerifiedWebhookThroughTenantContextAndClearsItAfterwards() throws Exception {
        when(client.verifySignature(any(), any())).thenReturn(true);
        AtomicReference<Long> tenantSeenByProcessor = new AtomicReference<>();
        org.mockito.Mockito.doAnswer(invocation -> {
            tenantSeenByProcessor.set(TenantContext.getTenantId());
            return null;
        }).when(processor).processResumeAsync(any(), any(), any());

        mvc.perform(post("/api/jdy/webhook/resume")
                        .header("X-Tenant-Id", "7")
                        .header("X-JDY-Signature", "valid")
                        .contentType("application/json")
                        .content(validBody()))
                .andExpect(status().isOk());

        org.junit.jupiter.api.Assertions.assertEquals(7L, tenantSeenByProcessor.get());
        org.junit.jupiter.api.Assertions.assertNull(TenantContext.getTenantId());
    }

    @Test
    void rejectsSignedWebhookOutsideReplayWindow() throws Exception {
        when(client.verifySignature(any(), any())).thenReturn(true);
        String staleBody = "{\"app_id\":\"app-1\",\"data_id\":\"data-1\","
                + "\"entry_id\":\"entry-1\",\"trigger_type\":\"add_data\","
                + "\"timestamp\":1,\"data\":{}}";

        mvc.perform(post("/api/jdy/webhook/resume")
                        .header("X-Tenant-Id", "7")
                        .header("X-JDY-Signature", "valid")
                        .contentType("application/json")
                        .content(staleBody))
                .andExpect(status().isUnauthorized());

        verify(processor, never()).processResumeAsync(any(), any(), any());
    }

    @Test
    void rejectsWebhookForDifferentConfiguredApp() throws Exception {
        when(client.verifySignature(any(), any())).thenReturn(true);
        String body = "{\"app_id\":\"other-app\",\"data_id\":\"data-1\","
                + "\"entry_id\":\"entry-1\",\"trigger_type\":\"add_data\","
                + "\"timestamp\":" + System.currentTimeMillis() + ",\"data\":{}}";

        mvc.perform(post("/api/jdy/webhook/resume")
                        .header("X-Tenant-Id", "7")
                        .header("X-JDY-Signature", "valid")
                        .contentType("application/json")
                        .content(body))
                .andExpect(status().isUnauthorized());

        verify(processor, never()).processResumeAsync(any(), any(), any());
    }

    @Test
    void acknowledgesButDoesNotProcessUpdateWebhook() throws Exception {
        when(client.verifySignature(any(), any())).thenReturn(true);
        String body = "{\"app_id\":\"app-1\",\"data_id\":\"data-1\"," 
                + "\"entry_id\":\"entry-1\",\"trigger_type\":\"update_data\"," 
                + "\"timestamp\":" + System.currentTimeMillis() + ",\"data\":{}}";

        mvc.perform(post("/api/jdy/webhook/resume")
                        .header("X-Tenant-Id", "7")
                        .header("X-JDY-Signature", "valid")
                        .contentType("application/json")
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("事件类型已忽略"));

        verify(processor, never()).processResumeAsync(any(), any(), any());
    }

    private String validBody() {
        return "{\"app_id\":\"app-1\",\"data_id\":\"data-1\",\"entry_id\":\"entry-1\","
                + "\"trigger_type\":\"add_data\",\"timestamp\":" + System.currentTimeMillis() + ",\"data\":{}}";
    }
}
