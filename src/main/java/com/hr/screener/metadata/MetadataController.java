package com.hr.screener.metadata;

import cn.dev33.satoken.annotation.SaCheckRole;
import cn.dev33.satoken.annotation.SaMode;
import cn.dev33.satoken.stp.StpUtil;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 字段中心 REST API。
 *
 * <p>前缀：/api/metadata
 *
 * <p>分组：
 * <ul>
 *   <li>字段定义（含版本、选项）</li>
 *   <li>字段权限</li>
 *   <li>字段映射</li>
 *   <li>对象扩展值</li>
 *   <li>动态表单 Schema 加载</li>
 *   <li>变更审计</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/metadata")
public class MetadataController {

    private final FieldDefinitionService definitionService;
    private final FieldPermissionService permissionService;
    private final FieldValueService valueService;
    private final FieldMappingService mappingService;

    public MetadataController(FieldDefinitionService definitionService,
                              FieldPermissionService permissionService,
                              FieldValueService valueService,
                              FieldMappingService mappingService) {
        this.definitionService = definitionService;
        this.permissionService = permissionService;
        this.valueService = valueService;
        this.mappingService = mappingService;
    }

    // ===== 字段定义 =====

    @SaCheckRole(value = {"HR_VIEWER", "HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @GetMapping("/definitions")
    public List<FieldDefinition> listDefinitions(
            @RequestParam(required = false) String objectType,
            @RequestParam(required = false) String status) {
        return definitionService.listDefinitions(objectType, status);
    }

    @SaCheckRole(value = {"HR_VIEWER", "HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @GetMapping("/definitions/{id}")
    public FieldDefinition getDefinition(@PathVariable Long id) {
        return definitionService.getDefinition(id);
    }

    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @PostMapping("/definitions")
    public FieldDefinition createDefinition(@RequestBody CreateDefinitionRequest req) {
        return definitionService.createDefinition(new FieldDefinitionService.CreateDefinitionCommand(
                req.objectType(), req.fieldCode(), req.fieldType(),
                req.isSystem(), req.description(), currentUserId()));
    }

    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @PutMapping("/definitions/{id}")
    public FieldDefinition updateDefinition(@PathVariable Long id, @RequestBody UpdateDefinitionRequest req) {
        return definitionService.updateDefinition(id, new FieldDefinitionService.UpdateDefinitionCommand(
                req.fieldCode(), req.fieldType(), req.description(), currentUserId()));
    }

    @SaCheckRole(value = {"TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @DeleteMapping("/definitions/{id}")
    public ResponseEntity<Void> deleteDefinition(@PathVariable Long id) {
        definitionService.deleteDefinition(id, currentUserId());
        return ResponseEntity.noContent().build();
    }

    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @PostMapping("/definitions/{id}/deprecate")
    public FieldDefinition deprecate(@PathVariable Long id) {
        return definitionService.deprecate(id, currentUserId());
    }

    // ===== 版本 =====

    @SaCheckRole(value = {"HR_VIEWER", "HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @GetMapping("/definitions/{id}/versions")
    public List<FieldVersion> listVersions(@PathVariable Long id) {
        return definitionService.listVersions(id);
    }

    @SaCheckRole(value = {"HR_VIEWER", "HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @GetMapping("/definitions/{id}/versions/current")
    public ResponseEntity<FieldVersion> getCurrentVersion(@PathVariable Long id) {
        return definitionService.getCurrentVersion(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.noContent().build());
    }

    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @PostMapping("/definitions/{id}/versions")
    public FieldVersion publishVersion(@PathVariable Long id, @RequestBody PublishVersionRequest req) {
        return definitionService.publishVersion(id, new FieldDefinitionService.PublishVersionCommand(
                req.displayName(), req.sortOrder(), req.isRequired(),
                req.isDisplayed(), req.isEditable(),
                req.defaultValue(), req.validationRule(),
                req.placeholder(), req.helpText(), currentUserId()));
    }

    // ===== 选项 =====

    @SaCheckRole(value = {"HR_VIEWER", "HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @GetMapping("/definitions/{id}/options")
    public List<FieldOption> listOptions(@PathVariable Long id,
                                         @RequestParam(defaultValue = "false") boolean onlyActive) {
        return definitionService.listOptions(id, onlyActive);
    }

    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @PostMapping("/definitions/{id}/options")
    public FieldOption addOption(@PathVariable Long id, @RequestBody AddOptionRequest req) {
        return definitionService.addOption(id, new FieldDefinitionService.AddOptionCommand(
                req.optionCode(), req.optionLabel(), req.sortOrder(),
                req.isActive(), req.parentOptionId(), currentUserId()));
    }

    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @PostMapping("/options/{optionId}/toggle")
    public FieldOption toggleOption(@PathVariable Long optionId,
                                    @RequestParam boolean active) {
        return definitionService.toggleOption(optionId, active, currentUserId());
    }

    // ===== 权限 =====

    @SaCheckRole(value = {"HR_VIEWER", "HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @GetMapping("/fields/{fieldId}/permissions")
    public List<FieldPermission> listPermissions(@PathVariable Long fieldId) {
        return permissionService.listByField(fieldId);
    }

    @SaCheckRole(value = {"HR_VIEWER", "HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @GetMapping("/permissions/by-role")
    public List<FieldPermission> listByRole(@RequestParam String roleCode) {
        return permissionService.listByRole(roleCode);
    }

    @SaCheckRole(value = {"TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @PostMapping("/fields/{fieldId}/permissions")
    public FieldPermission grantPermission(@PathVariable Long fieldId,
                                           @RequestBody GrantPermissionRequest req) {
        return permissionService.grantPermission(new FieldPermissionService.GrantPermissionCommand(
                fieldId, req.roleCode(), req.dataScope(),
                req.canView(), req.canEdit(), req.maskStrategy(),
                req.priority(), currentUserId()));
    }

    @SaCheckRole(value = {"TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @PutMapping("/permissions/{id}")
    public FieldPermission updatePermission(@PathVariable Long id,
                                            @RequestBody UpdatePermissionRequest req) {
        return permissionService.updatePermission(id, new FieldPermissionService.UpdatePermissionCommand(
                req.canView(), req.canEdit(), req.maskStrategy(),
                req.priority(), currentUserId()));
    }

    @SaCheckRole(value = {"TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @DeleteMapping("/permissions/{id}")
    public ResponseEntity<Void> revokePermission(@PathVariable Long id) {
        permissionService.revokePermission(id, currentUserId());
        return ResponseEntity.noContent().build();
    }

    /**
     * 权限决策查询：用户当前角色 + 数据范围 → 字段权限结果。
     */
    @SaCheckRole(value = {"HR_VIEWER", "HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @PostMapping("/fields/{fieldId}/decide")
    public FieldPermissionService.PermissionDecision decide(
            @PathVariable Long fieldId, @RequestBody DecideRequest req) {
        List<String> roles = req.roleCodes();
        if (roles == null || roles.isEmpty()) {
            roles = StpUtil.getRoleList();
        }
        return permissionService.decide(fieldId, roles, req.wantScope());
    }

    // ===== 映射 =====

    @SaCheckRole(value = {"HR_VIEWER", "HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @GetMapping("/fields/{fieldId}/mappings")
    public List<FieldMapping> listMappingsByField(@PathVariable Long fieldId) {
        return mappingService.listByField(fieldId);
    }

    @SaCheckRole(value = {"HR_VIEWER", "HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @GetMapping("/mappings")
    public List<FieldMapping> listMappingsByConnector(
            @RequestParam String connectorType,
            @RequestParam(required = false) String direction,
            @RequestParam(defaultValue = "false") boolean onlyActive) {
        return mappingService.listByConnector(connectorType, direction, onlyActive);
    }

    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @PostMapping("/mappings")
    public FieldMapping createMapping(@RequestBody CreateMappingRequest req) {
        return mappingService.createMapping(new FieldMappingService.CreateMappingCommand(
                req.fieldId(), req.connectorType(), req.externalField(), req.externalLabel(),
                req.direction(), req.transformer(), req.transformerConfig(),
                req.isActive(), currentUserId()));
    }

    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @PostMapping("/mappings/{id}/toggle")
    public FieldMapping toggleMapping(@PathVariable Long id, @RequestParam boolean active) {
        return mappingService.toggleMapping(id, active, currentUserId());
    }

    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @DeleteMapping("/mappings/{id}")
    public ResponseEntity<Void> deleteMapping(@PathVariable Long id) {
        mappingService.deleteMapping(id, currentUserId());
        return ResponseEntity.noContent().build();
    }

    // ===== 对象扩展值 =====

    @SaCheckRole(value = {"HR_VIEWER", "HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @GetMapping("/values")
    public List<FieldValue> listValues(
            @RequestParam(required = false) String objectType,
            @RequestParam(required = false) Long objectId,
            @RequestParam(required = false) Long fieldId) {
        if (fieldId != null) return valueService.listByField(fieldId);
        if (objectType != null && objectId != null) {
            return valueService.listByObject(objectType, objectId);
        }
        return List.of();
    }

    @SaCheckRole(value = {"HR_VIEWER", "HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @GetMapping("/values/{fieldId}/{objectId}")
    public ResponseEntity<FieldValue> getValue(@PathVariable Long fieldId,
                                               @PathVariable Long objectId) {
        return valueService.getValue(fieldId, objectId)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.noContent().build());
    }

    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @PostMapping("/values")
    public FieldValue setValue(@RequestBody SetValueRequest req) {
        return valueService.setValue(new FieldValueService.SetValueCommand(
                req.fieldId(), req.objectId(), req.rawValue(), currentUserId()));
    }

    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @PostMapping("/values/batch")
    public List<FieldValue> setValues(@RequestBody BatchSetValueRequest req) {
        List<FieldValueService.SetValueCommand> cmds = req.values().stream()
                .map(v -> new FieldValueService.SetValueCommand(
                        v.fieldId(), req.objectId(), v.rawValue(), currentUserId()))
                .toList();
        return valueService.setValues(cmds);
    }

    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @DeleteMapping("/values/{fieldId}/{objectId}")
    public ResponseEntity<Void> deleteValue(@PathVariable Long fieldId,
                                            @PathVariable Long objectId) {
        valueService.deleteValue(fieldId, objectId, currentUserId());
        return ResponseEntity.noContent().build();
    }

    // ===== Schema 加载 =====

    /**
     * 动态表单 Schema：返回该对象类型下所有 PUBLISHED 字段及其当前版本、选项。
     * 前端用此渲染新建/编辑表单。后端必须再次执行所有权限与校验。
     */
    @SaCheckRole(value = {"HR_VIEWER", "HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @GetMapping("/schemas/{objectType}")
    public List<Map<String, Object>> loadSchema(@PathVariable String objectType) {
        List<FieldDefinition> defs = definitionService.listDefinitions(objectType, "PUBLISHED");
        List<String> roles = StpUtil.getRoleList();
        java.util.List<String> safeRoles = roles == null ? java.util.List.of() : roles;
        return defs.stream()
                .map(def -> {
                    FieldPermissionService.PermissionDecision d =
                            permissionService.decide(def.getId(), safeRoles, "ALL");
                    FieldVersion v = definitionService.getCurrentVersion(def.getId()).orElse(null);
                    List<FieldOption> opts = "ENUM".equals(def.getFieldType())
                            ? definitionService.listOptions(def.getId(), true)
                            : List.of();
                    Map<String, Object> m = new java.util.LinkedHashMap<>();
                    m.put("fieldId", def.getId());
                    m.put("fieldCode", def.getFieldCode());
                    m.put("fieldType", def.getFieldType());
                    m.put("isSystem", def.getIsSystem());
                    m.put("version", v == null ? null : v.getVersion());
                    m.put("displayName", v == null ? def.getFieldCode() : v.getDisplayName());
                    m.put("sortOrder", v == null ? 0 : v.getSortOrder());
                    m.put("isRequired", v != null && Boolean.TRUE.equals(v.getIsRequired()));
                    m.put("isDisplayed", v == null || v.getIsDisplayed());
                    m.put("isEditable", v != null && Boolean.TRUE.equals(v.getIsEditable()) && d.canEdit());
                    m.put("defaultValue", v == null ? null : v.getDefaultValue());
                    m.put("placeholder", v == null ? null : v.getPlaceholder());
                    m.put("helpText", v == null ? null : v.getHelpText());
                    m.put("options", opts);
                    m.put("canView", d.canView());
                    m.put("maskStrategy", d.maskStrategy());
                    return m;
                })
                .toList();
    }

    // ===== 变更日志 =====

    @SaCheckRole(value = {"HR_MANAGER", "TENANT_ADMIN", "SUPER_ADMIN"}, mode = SaMode.OR)
    @GetMapping("/change-logs")
    public List<FieldChangeLog> listChangeLogs(
            @RequestParam(required = false) String entityType,
            @RequestParam(required = false) Long entityId,
            @RequestParam(required = false) Long fieldId) {
        return definitionService.listChangeLogs(entityType, entityId, fieldId);
    }

    // ===== 工具 =====

    private Long currentUserId() {
        try {
            return StpUtil.getLoginIdAsLong();
        } catch (Exception e) {
            return null;
        }
    }

    // ===== 请求 DTO =====

    public record CreateDefinitionRequest(
            String objectType, String fieldCode, String fieldType,
            Boolean isSystem, String description) { }

    public record UpdateDefinitionRequest(
            String fieldCode, String fieldType, String description) { }

    public record PublishVersionRequest(
            String displayName, Integer sortOrder, Boolean isRequired,
            Boolean isDisplayed, Boolean isEditable,
            String defaultValue, String validationRule,
            String placeholder, String helpText) { }

    public record AddOptionRequest(
            String optionCode, String optionLabel, Integer sortOrder,
            Boolean isActive, Long parentOptionId) { }

    public record GrantPermissionRequest(
            String roleCode, String dataScope,
            Boolean canView, Boolean canEdit, String maskStrategy,
            Integer priority) { }

    public record UpdatePermissionRequest(
            Boolean canView, Boolean canEdit, String maskStrategy,
            Integer priority) { }

    public record DecideRequest(List<String> roleCodes, String wantScope) { }

    public record CreateMappingRequest(
            Long fieldId, String connectorType, String externalField, String externalLabel,
            String direction, String transformer, String transformerConfig,
            Boolean isActive) { }

    public record SetValueRequest(Long fieldId, Long objectId, Object rawValue) { }

    public record BatchSetValueRequest(
            Long objectId, List<SetValueItem> values) { }

    public record SetValueItem(Long fieldId, Object rawValue) { }
}
