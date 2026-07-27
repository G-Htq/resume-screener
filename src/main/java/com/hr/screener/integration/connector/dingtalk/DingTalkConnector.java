package com.hr.screener.integration.connector.dingtalk;

import com.hr.screener.integration.connector.ConnectionTestResult;
import com.hr.screener.integration.connector.ExternalConnector;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * 钉钉连接器 —— 真实 API 客户端实现。
 *
 * <p>test() 通过 DingTalkOrgClient 拉取根部门子部门列表，验证：
 * <ul>
 *   <li>配置完整（corpId/agentId/appKey/appSecret 都已填写）</li>
 *   <li>access_token 可成功获取</li>
 *   <li>具备通讯录读取权限</li>
 * </ul>
 * 任一环节失败时返回明确的失败信息，不报告成功。
 */
@Component
public class DingTalkConnector implements ExternalConnector {

    private static final Logger log = LoggerFactory.getLogger(DingTalkConnector.class);

    /** 任务类型，与 ConnectorController.sync 校验一致 */
    public static final String TASK_ORG_SYNC = "ORG_SYNC";
    public static final String TASK_EMPLOYEE_SYNC = "EMPLOYEE_SYNC";
    public static final String TASK_RESIGNATION_CHECK = "RESIGNATION_CHECK";
    public static final String TASK_NOTIFICATION = "NOTIFICATION";

    private final DingTalkConfig config;
    private final DingTalkOrgClient orgClient;

    public DingTalkConnector(DingTalkConfig config, DingTalkOrgClient orgClient) {
        this.config = config;
        this.orgClient = orgClient;
    }

    @Override
    public String type() { return "DINGTALK"; }

    @Override
    public Set<String> capabilities() {
        return Set.of(TASK_ORG_SYNC, TASK_EMPLOYEE_SYNC, TASK_RESIGNATION_CHECK);
    }

    @Override
    public ConnectionTestResult test() {
        if (!config.isConfigured()) {
            return ConnectionTestResult.failure(
                    "请先完整配置钉钉 CorpId、AgentId、AppKey 和 AppSecret",
                    Map.of("configured", false));
        }
        try {
            var departments = orgClient.listAllDepartments();
            return ConnectionTestResult.success(
                    "钉钉连接成功，根部门下共 " + departments.size() + " 个子部门",
                    Map.of(
                            "configured", true,
                            "remoteVerified", true,
                            "departmentCount", departments.size(),
                            "corpId", config.corpId()));
        } catch (DingTalkApiException e) {
            log.warn("钉钉连接测试失败：errorCode={}, message={}", e.getErrorCode(), e.getMessage());
            return ConnectionTestResult.failure(
                    "钉钉连接失败：" + e.getMessage(),
                    Map.of(
                            "configured", true,
                            "remoteVerified", false,
                            "errorCode", e.getErrorCode()));
        } catch (Exception e) {
            log.warn("钉钉连接测试异常", e);
            return ConnectionTestResult.failure(
                    "钉钉连接异常：" + e.getMessage(),
                    Map.of(
                            "configured", true,
                            "remoteVerified", false,
                            "errorCode", "UNKNOWN"));
        }
    }

    @Override
    public Map<String, Object> status() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("configured", config.isConfigured());
        result.put("corpId", config.corpId());
        result.put("agentId", config.agentId());
        result.put("orgSyncEnabled", config.orgSyncEnabled());
        result.put("notificationEnabled", config.notificationEnabled());
        result.put("callbackConfigured", !config.callbackToken().isBlank()
                && !config.callbackAesKey().isBlank());
        // remoteVerified 不在此处探测，避免每次状态查询都调用 API；由 test() 显式触发
        result.put("remoteVerified", false);
        return result;
    }
}
