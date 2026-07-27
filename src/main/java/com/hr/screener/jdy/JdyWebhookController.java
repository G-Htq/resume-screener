package com.hr.screener.jdy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hr.screener.integration.webhook.WebhookInbox;
import com.hr.screener.integration.webhook.WebhookInboxService;
import com.hr.screener.tenant.TenantContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.*;

/**
 * 简道云 Webhook 接收端点 — 实现文档第 9 节原则 5：
 * "外部回调先验签和入 Inbox，再异步执行业务"。
 *
 * <p>集成流程：
 * <ul>
 *   <li>简道云表单配置智能助手 → Webhook 推送 → 此端点接收</li>
 *   <li>验签后将原始事件落库到 {@code webhook_inbox} 表（幂等去重）</li>
 *   <li>立即返回 200（避免 5 秒超时），AI 分析异步执行</li>
 *   <li>异步消费者从 Inbox 拉取 PENDING 事件，调用 {@link JdyAsyncProcessor#processResumeAsync}</li>
 *   <li>处理结果回写 Inbox 状态：SUCCESS / FAILED / DEAD</li>
 * </ul>
 *
 * <p>幂等性：{@code (source=JDY, external_event_id=data_id)} 唯一约束保证
 * 同一事件重复推送时返回已有记录，不重复触发业务处理。
 */
@Slf4j
@RestController
@RequestMapping("/api/jdy")
public class JdyWebhookController {

    private static final long WEBHOOK_REPLAY_WINDOW_MILLIS = 5 * 60 * 1000L;
    private static final String SOURCE = "JDY";

    private final JdyApiClient jdyApiClient;
    private final JdyAsyncProcessor asyncProcessor;
    private final WebhookInboxService inboxService;
    private final ObjectMapper mapper;

    public JdyWebhookController(JdyApiClient jdyApiClient,
                                 JdyAsyncProcessor asyncProcessor,
                                 WebhookInboxService inboxService) {
        this.jdyApiClient = jdyApiClient;
        this.asyncProcessor = asyncProcessor;
        this.inboxService = inboxService;
        this.mapper = new ObjectMapper();
    }

    /**
     * 接收简道云 Webhook 推送
     *
     * POST /api/jdy/webhook/resume
     *
     * 响应要求：5 秒内返回，否则简道云认为推送失败。
     * 处理流程：验签 → 时间戳校验 → app_id 校验 → 事件类型校验 → 落 Inbox → 异步处理
     */
    @PostMapping("/webhook/resume")
    public ResponseEntity<Map<String, Object>> receiveWebhook(
            @RequestBody String body,
            @RequestHeader(value = "X-JDY-Signature", required = false) String signature,
            @RequestHeader(value = "X-Tenant-Id", required = false) Long tenantId) {

        Map<String, Object> result = new HashMap<>();

        // 1. 验签前置
        if (signature == null || signature.isBlank()) {
            log.warn("Webhook 缺少签名头");
            result.put("success", false);
            result.put("message", "签名验证失败");
            return ResponseEntity.status(401).body(result);
        }
        if (tenantId == null || tenantId <= 0) {
            result.put("success", false);
            result.put("message", "缺少有效的 X-Tenant-Id");
            return ResponseEntity.badRequest().body(result);
        }

        TenantContext.setTenantId(tenantId);
        try {
            if (!jdyApiClient.verifySignature(body, signature)) {
                log.warn("Webhook 签名验证失败: tenantId={}", tenantId);
                result.put("success", false);
                result.put("message", "签名验证失败");
                return ResponseEntity.status(401).body(result);
            }

            JsonNode json = mapper.readTree(body);
            String appId = json.path("app_id").asText();
            String dataId = json.path("data_id").asText();
            String entryId = json.path("entry_id").asText();
            String triggerType = json.path("trigger_type").asText();
            long timestamp = json.path("timestamp").asLong(0L);

            if (appId.isBlank() || entryId.isBlank() || dataId.isBlank()) {
                result.put("success", false);
                result.put("message", "缺少 app_id、entry_id 或 data_id");
                return ResponseEntity.badRequest().body(result);
            }

            String configuredAppId = jdyApiClient.getAppId();
            if (configuredAppId == null || configuredAppId.isBlank()
                    || !configuredAppId.equals(appId)) {
                log.warn("Webhook app_id 与租户配置不匹配: tenantId={}", tenantId);
                result.put("success", false);
                result.put("message", "app_id 与租户配置不匹配");
                return ResponseEntity.status(401).body(result);
            }

            long now = System.currentTimeMillis();
            if (timestamp <= 0
                    || timestamp < now - WEBHOOK_REPLAY_WINDOW_MILLIS
                    || timestamp > now + WEBHOOK_REPLAY_WINDOW_MILLIS) {
                log.warn("拒绝过期或无效的简道云 Webhook: tenantId={}, timestamp={}", tenantId, timestamp);
                result.put("success", false);
                result.put("message", "Webhook 时间戳无效或已过期");
                return ResponseEntity.status(401).body(result);
            }

            // 忽略非新增事件（避免回调循环）
            if (!"add_data".equals(triggerType)) {
                log.info("忽略非新增简道云 Webhook: entryId={}, dataId={}, trigger={}",
                        entryId, dataId, triggerType);
                result.put("success", true);
                result.put("message", "事件类型已忽略");
                result.put("dataId", dataId);
                return ResponseEntity.ok(result);
            }

            log.info("收到简道云 Webhook: entryId={}, dataId={}, trigger={}",
                    entryId, dataId, triggerType);

            // 2. 落 Inbox（幂等：同一 dataId 重复推送返回已有记录）
            WebhookInbox inbox = inboxService.ingest(
                    SOURCE, dataId, triggerType, body, signature);
            boolean alreadyProcessed = !"PENDING".equals(inbox.getStatus());

            // 3. 立即返回 200
            result.put("success", true);
            result.put("message", alreadyProcessed ? "事件已处理，幂等命中" : "已接收，附件接入任务已提交");
            result.put("dataId", dataId);
            result.put("inboxId", inbox.getId());

            // 4. 异步处理（仅首次落库时触发，避免重复处理）
            if (!alreadyProcessed) {
                asyncProcessor.processResumeAsync(dataId, entryId, json.path("data"));
            }

            return ResponseEntity.ok(result);

        } catch (Exception e) {
            log.error("Webhook 处理异常: traceId={}", org.slf4j.MDC.get("traceId"), e);
            result.put("success", false);
            result.put("message", "处理异常");
            return ResponseEntity.internalServerError().body(result);
        } finally {
            TenantContext.clear();
        }
    }
}
