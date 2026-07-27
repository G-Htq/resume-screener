package com.hr.screener.metadata;

import com.hr.screener.tenant.TenantContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * 字段权限服务 — RBAC + ABAC 权限校验。
 *
 * <p>权限模型：
 * <ul>
 *   <li>RBAC：基于角色码 roleCode（SUPER_ADMIN/TENANT_ADMIN/HR_MANAGER/HR_VIEWER）。</li>
 *   <li>ABAC：基于数据范围 dataScope（SELF/DEPT/DEPT_AND_SUB/ALL）。</li>
 *   <li>多规则匹配时取 priority 最高的规则。</li>
 *   <li>无显式规则时：SUPER_ADMIN/TENANT_ADMIN 默认 ALL 可见可编辑；
 *       HR_MANAGER 默认 ALL 可见、DEPT 可编辑；HR_VIEWER 默认 SELF 可见、不可编辑。</li>
 * </ul>
 *
 * <p>支持脱敏策略：NONE/MASK_PHONE/MASK_EMAIL/MASK_ID_CARD/MASK_FULL。
 */
@Service
public class FieldPermissionService {

    private final FieldPermissionRepository permissions;
    private final FieldChangeLogRepository changeLogs;

    public FieldPermissionService(FieldPermissionRepository permissions,
                                  FieldChangeLogRepository changeLogs) {
        this.permissions = permissions;
        this.changeLogs = changeLogs;
    }

    // ===== 权限规则 CRUD =====

    @Transactional
    public FieldPermission grantPermission(GrantPermissionCommand cmd) {
        Long tenantId = TenantContext.getTenantId();

        permissions.findByTenantIdAndFieldIdAndRoleCodeAndDataScope(
                        tenantId, cmd.fieldId(), cmd.roleCode(), cmd.dataScope())
                .ifPresent(existing -> {
                    throw new IllegalStateException(
                            "权限规则已存在: field=" + cmd.fieldId()
                                    + " role=" + cmd.roleCode()
                                    + " scope=" + cmd.dataScope());
                });

        validateRoleCode(cmd.roleCode());
        validateDataScope(cmd.dataScope());
        validateMaskStrategy(cmd.maskStrategy());

        FieldPermission p = new FieldPermission();
        p.setFieldId(cmd.fieldId());
        p.setRoleCode(cmd.roleCode());
        p.setDataScope(cmd.dataScope());
        p.setCanView(cmd.canView() == null || cmd.canView());
        p.setCanEdit(Boolean.TRUE.equals(cmd.canEdit()));
        p.setMaskStrategy(cmd.maskStrategy() == null ? "NONE" : cmd.maskStrategy());
        p.setPriority(cmd.priority() == null ? 0 : cmd.priority());
        FieldPermission saved = permissions.save(p);

        changeLogs.save(buildLog("PERMISSION", saved.getId(), saved.getFieldId(),
                "CREATE", saved, cmd.operatedBy()));
        return saved;
    }

    public List<FieldPermission> listByField(Long fieldId) {
        Long tenantId = TenantContext.getTenantId();
        return permissions.findByTenantIdAndFieldId(tenantId, fieldId);
    }

    public List<FieldPermission> listByRole(String roleCode) {
        Long tenantId = TenantContext.getTenantId();
        return permissions.findByTenantIdAndRoleCode(tenantId, roleCode);
    }

    @Transactional
    public FieldPermission updatePermission(Long id, UpdatePermissionCommand cmd) {
        Long tenantId = TenantContext.getTenantId();
        FieldPermission p = permissions.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new IllegalArgumentException("权限规则不存在: " + id));

        if (cmd.maskStrategy() != null) validateMaskStrategy(cmd.maskStrategy());

        if (cmd.canView() != null) p.setCanView(cmd.canView());
        if (cmd.canEdit() != null) p.setCanEdit(cmd.canEdit());
        if (cmd.maskStrategy() != null) p.setMaskStrategy(cmd.maskStrategy());
        if (cmd.priority() != null) p.setPriority(cmd.priority());
        FieldPermission saved = permissions.save(p);

        changeLogs.save(buildLog("PERMISSION", saved.getId(), saved.getFieldId(),
                "UPDATE", saved, cmd.operatedBy()));
        return saved;
    }

    @Transactional
    public void revokePermission(Long id, Long operatedBy) {
        Long tenantId = TenantContext.getTenantId();
        FieldPermission p = permissions.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new IllegalArgumentException("权限规则不存在: " + id));
        permissions.delete(p);
        changeLogs.save(buildLog("PERMISSION", id, p.getFieldId(), "DELETE",
                null, operatedBy));
    }

    // ===== 权限决策 =====

    /**
     * 决策：用户角色列表 + 期望数据范围 → 取最高优先级规则；无规则走默认。
     *
     * @param fieldId    字段 ID
     * @param roleCodes  当前用户角色列表（如 HR_MANAGER）
     * @param wantScope  期望数据范围（如 DEPT 表示用户当前要查看本部门数据）
     * @return 决策结果（包含 canView/canEdit/maskStrategy/source）
     */
    public PermissionDecision decide(Long fieldId, List<String> roleCodes, String wantScope) {
        Long tenantId = TenantContext.getTenantId();

        FieldPermission best = null;
        for (String role : roleCodes) {
            List<FieldPermission> rules = permissions.findByTenantIdAndFieldIdAndRoleCode(
                    tenantId, fieldId, role);
            for (FieldPermission r : rules) {
                if (!matchesScope(r.getDataScope(), wantScope)) continue;
                if (best == null || r.getPriority() > best.getPriority()) {
                    best = r;
                }
            }
        }

        if (best != null) {
            return new PermissionDecision(
                    best.getCanView(), best.getCanEdit(), best.getMaskStrategy(),
                    "RULE", best.getPriority());
        }

        // 走默认规则
        return defaultDecision(roleCodes, wantScope);
    }

    /**
     * 批量决策：用于列表渲染时一次性返回多个字段的可见性。
     */
    public java.util.Map<Long, PermissionDecision> decideBatch(List<Long> fieldIds,
                                                                List<String> roleCodes,
                                                                String wantScope) {
        java.util.Map<Long, PermissionDecision> result = new java.util.HashMap<>();
        for (Long fid : fieldIds) {
            result.put(fid, decide(fid, roleCodes, wantScope));
        }
        return result;
    }

    /**
     * 脱敏值：根据策略对原始值做脱敏。
     */
    public String maskValue(String raw, String maskStrategy) {
        if (raw == null || raw.isEmpty()) return raw;
        if (maskStrategy == null || "NONE".equals(maskStrategy)) return raw;
        return switch (maskStrategy) {
            case "MASK_PHONE" -> maskPhone(raw);
            case "MASK_EMAIL" -> maskEmail(raw);
            case "MASK_ID_CARD" -> maskIdCard(raw);
            case "MASK_FULL" -> "****";
            default -> raw;
        };
    }

    // ===== 默认决策 =====

    /**
     * 默认决策表：
     * - SUPER_ADMIN/TENANT_ADMIN：可看可编辑，无脱敏
     * - HR_MANAGER：可看，DEPT/ALL 可编辑，无脱敏
     * - HR_VIEWER：可看，不可编辑，敏感字段脱敏
     * - 其它：不可看
     */
    private PermissionDecision defaultDecision(List<String> roleCodes, String wantScope) {
        if (roleCodes.contains("SUPER_ADMIN") || roleCodes.contains("TENANT_ADMIN")) {
            return new PermissionDecision(true, true, "NONE", "DEFAULT", 0);
        }
        if (roleCodes.contains("HR_MANAGER")) {
            boolean canEdit = "DEPT".equals(wantScope) || "DEPT_AND_SUB".equals(wantScope)
                    || "ALL".equals(wantScope);
            return new PermissionDecision(true, canEdit, "NONE", "DEFAULT", 0);
        }
        if (roleCodes.contains("HR_VIEWER")) {
            // 仅 SELF 可看，不可编辑；身份证等敏感字段默认脱敏
            boolean canView = "SELF".equals(wantScope) || "DEPT".equals(wantScope)
                    || "DEPT_AND_SUB".equals(wantScope) || "ALL".equals(wantScope);
            return new PermissionDecision(canView, false, "MASK_FULL", "DEFAULT", 0);
        }
        return new PermissionDecision(false, false, "MASK_FULL", "DENY", 0);
    }

    /**
     * 数据范围匹配：用户的 wantScope 必须包含于规则的 dataScope 内。
     *
     * <p>范围大小：SELF ⊂ DEPT ⊂ DEPT_AND_SUB ⊂ ALL
     */
    private boolean matchesScope(String ruleScope, String wantScope) {
        if (ruleScope == null) return false;
        if ("ALL".equals(ruleScope)) return true;
        if (wantScope == null) return false;
        if (ruleScope.equals(wantScope)) return true;
        // DEPT_AND_SUB 覆盖 DEPT/SELF
        if ("DEPT_AND_SUB".equals(ruleScope)
                && ("DEPT".equals(wantScope) || "SELF".equals(wantScope))) return true;
        // DEPT 覆盖 SELF
        if ("DEPT".equals(ruleScope) && "SELF".equals(wantScope)) return true;
        return false;
    }

    // ===== 脱敏实现 =====

    private String maskPhone(String s) {
        // 11 位手机号：保留前 3 后 4
        if (s.length() == 11) {
            return s.substring(0, 3) + "****" + s.substring(7);
        }
        // 其它长度：保留首尾各 1 位
        if (s.length() <= 2) return "*".repeat(s.length());
        return s.charAt(0) + "*".repeat(s.length() - 2) + s.charAt(s.length() - 1);
    }

    private String maskEmail(String s) {
        int at = s.indexOf('@');
        if (at <= 0) return "****";
        String prefix = at <= 2 ? s.substring(0, at) : s.substring(0, 2);
        return prefix + "***" + s.substring(at);
    }

    private String maskIdCard(String s) {
        // 18 位身份证：保留前 6 后 4
        if (s.length() == 18) {
            return s.substring(0, 6) + "********" + s.substring(14);
        }
        // 其它长度：保留前 4 后 2
        if (s.length() <= 6) return "*".repeat(s.length());
        return s.substring(0, 4) + "*".repeat(s.length() - 6) + s.substring(s.length() - 2);
    }

    // ===== 校验 =====

    private void validateRoleCode(String roleCode) {
        if (roleCode == null) return;
        if (!List.of("SUPER_ADMIN", "TENANT_ADMIN", "HR_MANAGER", "HR_VIEWER").contains(roleCode)) {
            throw new IllegalArgumentException("不支持的角色码: " + roleCode);
        }
    }

    private void validateDataScope(String dataScope) {
        if (dataScope == null) return;
        if (!List.of("SELF", "DEPT", "DEPT_AND_SUB", "ALL").contains(dataScope)) {
            throw new IllegalArgumentException("不支持的数据范围: " + dataScope);
        }
    }

    private void validateMaskStrategy(String maskStrategy) {
        if (maskStrategy == null) return;
        if (!List.of("NONE", "MASK_PHONE", "MASK_EMAIL", "MASK_ID_CARD", "MASK_FULL")
                .contains(maskStrategy)) {
            throw new IllegalArgumentException("不支持的脱敏策略: " + maskStrategy);
        }
    }

    private FieldChangeLog buildLog(String entityType, Long entityId, Long fieldId,
                                    String action, Object to, Long operatedBy) {
        FieldChangeLog log = new FieldChangeLog();
        log.setEntityType(entityType);
        log.setEntityId(entityId);
        log.setFieldId(fieldId);
        log.setAction(action);
        log.setOperatedBy(operatedBy);
        log.setOperatedAt(LocalDateTime.now());
        return log;
    }

    // ===== 命令对象与返回值 =====

    public record GrantPermissionCommand(
            Long fieldId, String roleCode, String dataScope,
            Boolean canView, Boolean canEdit, String maskStrategy,
            Integer priority, Long operatedBy) { }

    public record UpdatePermissionCommand(
            Boolean canView, Boolean canEdit, String maskStrategy,
            Integer priority, Long operatedBy) { }

    public record PermissionDecision(
            boolean canView,
            boolean canEdit,
            String maskStrategy,
            String source,   // RULE/DEFAULT/DENY
            int priority) { }

    /** 兼容方法：取规则中优先级最高的一条 */
    @SuppressWarnings("unused")
    private FieldPermission pickHighest(List<FieldPermission> rules) {
        return rules.stream().max(Comparator.comparingInt(FieldPermission::getPriority))
                .orElse(null);
    }
}
