package com.hr.screener.config;

import com.hr.screener.repository.ResumeRepository;
import com.hr.screener.repository.ScreeningResultRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.*;

/**
 * 主系统集成接口
 *
 * 供主系统（总管理端）调用，管理子模块配置和数据。
 *
 * 认证方式：X-Integration-Token（主系统统一下发的集成令牌）
 *
 * 集成说明：
 * - 主系统通过此接口下发全局配置（LLM Key等）
 * - 主系统通过此接口同步用户信息
 * - 主系统通过此接口拉取子模块统计数据用于统一看板
 * - 子管理员无法访问此接口，仅主系统可调用
 */
@Slf4j
@RestController
@RequestMapping("/api/integration")
public class IntegrationController {

    private final ConfigService configService;
    private final ResumeRepository resumeRepository;
    private final ScreeningResultRepository resultRepository;

    @Value("${integration.token:#{null}}")
    private String integrationToken;

    public IntegrationController(ConfigService configService,
                                  ResumeRepository resumeRepository,
                                  ScreeningResultRepository resultRepository) {
        this.configService = configService;
        this.resumeRepository = resumeRepository;
        this.resultRepository = resultRepository;
    }

    /**
     * 验证集成令牌
     */
    private boolean verifyToken(String token) {
        if (integrationToken == null || integrationToken.isEmpty()) {
            log.warn("集成令牌未配置，拒绝所有集成请求");
            return false;
        }
        return integrationToken.equals(token);
    }

    /**
     * 健康检查
     * GET /api/integration/health
     *
     * 无需认证：仅返回模块名、版本、状态，用于主系统探测存活。
     * 统计数据（totalResumes 等）不在无认证响应中暴露，需走 /stats 接口（需集成令牌）。
     */
    @GetMapping("/health")
    public ResponseEntity<Map<String, Object>> health(
            @RequestHeader(value = "X-Integration-Token", required = false) String token) {

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("status", "ok");
        result.put("module", "resume-screener");
        result.put("version", "1.0.0");
        result.put("timestamp", System.currentTimeMillis());

        return ResponseEntity.ok(result);
    }

    /**
     * 下发全局配置（单条）
     *
     * POST /api/integration/config/global
     * Header: X-Integration-Token: xxx
     * Body:
     * {
     *   "key": "llm.deepseek.api-key",
     *   "value": "sk-xxxxx",
     *   "description": "DeepSeek API密钥"
     * }
     */
    @PostMapping("/config/global")
    public ResponseEntity<Map<String, Object>> setGlobalConfig(
            @RequestHeader(value = "X-Integration-Token", required = false) String token,
            @RequestBody Map<String, String> body) {

        if (!verifyToken(token)) {
            return ResponseEntity.status(401).body(Map.of("success", false, "message", "集成令牌无效"));
        }

        Map<String, Object> result = new HashMap<>();
        String key = body.get("key");
        String value = body.get("value");
        String description = body.get("description");

        if (key == null || value == null) {
            result.put("success", false);
            result.put("message", "key和value不能为空");
            return ResponseEntity.badRequest().body(result);
        }

        boolean success = configService.setGlobalConfig(key, value, description);
        result.put("success", success);
        result.put("message", success ? "全局配置已更新" : "配置更新失败");

        return ResponseEntity.ok(result);
    }

    /**
     * 批量下发全局配置
     *
     * POST /api/integration/config/global/batch
     * Header: X-Integration-Token: xxx
     * Body:
     * {
     *   "llm.deepseek.api-key": "sk-xxxxx",
     *   "llm.qwen.api-key": "sk-yyyyy",
     *   "llm.default.provider": "deepseek"
     * }
     */
    @PostMapping("/config/global/batch")
    public ResponseEntity<Map<String, Object>> setGlobalConfigs(
            @RequestHeader(value = "X-Integration-Token", required = false) String token,
            @RequestBody Map<String, String> configs) {

        if (!verifyToken(token)) {
            return ResponseEntity.status(401).body(Map.of("success", false, "message", "集成令牌无效"));
        }

        configService.setGlobalConfigs(configs);

        Map<String, Object> result = new HashMap<>();
        result.put("success", true);
        result.put("message", "批量设置全局配置完成");
        result.put("count", configs.size());

        return ResponseEntity.ok(result);
    }

    /**
     * 查询所有全局配置
     *
     * GET /api/integration/config/global
     * Header: X-Integration-Token: xxx
     */
    @GetMapping("/config/global")
    public ResponseEntity<?> getGlobalConfigs(
            @RequestHeader(value = "X-Integration-Token", required = false) String token) {

        if (!verifyToken(token)) {
            return ResponseEntity.status(401).body(Map.of("success", false, "message", "集成令牌无效"));
        }

        List<ConfigEntity> configs = configService.getGlobalConfigs();
        List<Map<String, Object>> result = new ArrayList<>();

        for (ConfigEntity config : configs) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("key", config.getConfigKey());
            item.put("value", configService.maskSensitive(
                    config.getConfigValue(), config.isSecret()));
            item.put("secret", config.isSecret());
            item.put("description", config.getDescription());
            item.put("updatedAt", config.getUpdatedAt());
            result.add(item);
        }

        return ResponseEntity.ok(result);
    }

    /**
     * 查询某租户的配置（主系统管理端查看子租户配置用）
     *
     * GET /api/integration/config/tenant/{tenantId}
     * Header: X-Integration-Token: xxx
     */
    @GetMapping("/config/tenant/{tenantId}")
    public ResponseEntity<?> getTenantConfigs(
            @RequestHeader(value = "X-Integration-Token", required = false) String token,
            @PathVariable Long tenantId) {

        if (!verifyToken(token)) {
            return ResponseEntity.status(401).body(Map.of("success", false, "message", "集成令牌无效"));
        }

        List<ConfigEntity> configs = configService.getTenantConfigs(tenantId);
        List<Map<String, Object>> result = new ArrayList<>();

        for (ConfigEntity config : configs) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("key", config.getConfigKey());
            item.put("value", configService.maskSensitive(
                    config.getConfigValue(), config.isSecret()));
            item.put("secret", config.isSecret());
            item.put("description", config.getDescription());
            item.put("updatedAt", config.getUpdatedAt());
            result.add(item);
        }

        return ResponseEntity.ok(result);
    }

    /**
     * 获取子模块统计数据（供主系统统一看板展示）
     *
     * GET /api/integration/stats
     * Header: X-Integration-Token: xxx
     */
    @GetMapping("/stats")
    public ResponseEntity<?> getStats(
            @RequestHeader(value = "X-Integration-Token", required = false) String token) {

        if (!verifyToken(token)) {
            return ResponseEntity.status(401).body(Map.of("success", false, "message", "集成令牌无效"));
        }

        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("module", "resume-screener");
        stats.put("totalResumes", resumeRepository.count());
        stats.put("totalScreenings", resultRepository.count());

        // 推荐等级分布
        long strongRecommend = resultRepository.findAll().stream()
                .filter(r -> "强烈推荐".equals(r.getRecommendation())).count();
        long recommend = resultRepository.findAll().stream()
                .filter(r -> "推荐".equals(r.getRecommendation())).count();
        long pending = resultRepository.findAll().stream()
                .filter(r -> "待定".equals(r.getRecommendation())).count();
        long notRecommend = resultRepository.findAll().stream()
                .filter(r -> "不推荐".equals(r.getRecommendation())).count();

        stats.put("strongRecommend", strongRecommend);
        stats.put("recommend", recommend);
        stats.put("pending", pending);
        stats.put("notRecommend", notRecommend);
        stats.put("timestamp", System.currentTimeMillis());

        return ResponseEntity.ok(stats);
    }
}
