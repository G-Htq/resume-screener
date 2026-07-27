package com.hr.screener.metadata;

import com.hr.screener.tenant.TenantContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * 字段中心 — 字段定义、版本、选项的统一服务。
 *
 * <p>核心规则：
 * <ul>
 *   <li>字段编码发布后不可修改（PUBLISHED 状态锁 fieldCode）。</li>
 *   <li>被权限/映射/已赋值引用的字段禁止物理删除，只能停用（DEPRECATED）。</li>
 *   <li>发布字段时生成新版本（version+1）并写入审计日志。</li>
 *   <li>跨租户隔离：所有查询走 tenantId。</li>
 * </ul>
 */
@Service
public class FieldDefinitionService {

    private final FieldDefinitionRepository definitions;
    private final FieldVersionRepository versions;
    private final FieldOptionRepository options;
    private final FieldPermissionRepository permissions;
    private final FieldMappingRepository mappings;
    private final FieldValueRepository values;
    private final FieldChangeLogRepository changeLogs;

    public FieldDefinitionService(FieldDefinitionRepository definitions,
                                  FieldVersionRepository versions,
                                  FieldOptionRepository options,
                                  FieldPermissionRepository permissions,
                                  FieldMappingRepository mappings,
                                  FieldValueRepository values,
                                  FieldChangeLogRepository changeLogs) {
        this.definitions = definitions;
        this.versions = versions;
        this.options = options;
        this.permissions = permissions;
        this.mappings = mappings;
        this.values = values;
        this.changeLogs = changeLogs;
    }

    // ===== 字段定义 CRUD =====

    @Transactional
    public FieldDefinition createDefinition(CreateDefinitionCommand cmd) {
        Long tenantId = TenantContext.getTenantId();
        // 编码唯一性
        definitions.findByTenantIdAndObjectTypeAndFieldCode(tenantId, cmd.objectType(), cmd.fieldCode())
                .ifPresent(existing -> {
                    throw new IllegalStateException("字段编码已存在: " + cmd.fieldCode());
                });

        FieldDefinition def = new FieldDefinition();
        def.setObjectType(cmd.objectType());
        def.setFieldCode(cmd.fieldCode());
        def.setFieldType(cmd.fieldType());
        def.setIsSystem(Boolean.TRUE.equals(cmd.isSystem()));
        def.setStatus("DRAFT");
        def.setDescription(cmd.description());
        def.setCreatedBy(cmd.operatedBy());
        FieldDefinition saved = definitions.save(def);

        changeLogs.save(buildLog("DEFINITION", saved.getId(), null, "CREATE",
                saved, cmd.operatedBy()));
        return saved;
    }

    public FieldDefinition getDefinition(Long id) {
        Long tenantId = TenantContext.getTenantId();
        return definitions.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new IllegalArgumentException("字段定义不存在: " + id));
    }

    public List<FieldDefinition> listDefinitions(String objectType, String status) {
        Long tenantId = TenantContext.getTenantId();
        if (objectType != null && status != null) {
            return definitions.findByTenantIdAndObjectTypeAndStatus(tenantId, objectType, status);
        }
        if (objectType != null) {
            return definitions.findByTenantIdAndObjectType(tenantId, objectType);
        }
        if (status != null) {
            return definitions.findByTenantIdAndStatus(tenantId, status);
        }
        return definitions.findByTenantId(tenantId);
    }

    @Transactional
    public FieldDefinition updateDefinition(Long id, UpdateDefinitionCommand cmd) {
        Long tenantId = TenantContext.getTenantId();
        FieldDefinition def = definitions.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new IllegalArgumentException("字段定义不存在: " + id));

        // 关键规则：发布后字段编码不可修改
        if ("PUBLISHED".equals(def.getStatus()) && cmd.fieldCode() != null
                && !cmd.fieldCode().equals(def.getFieldCode())) {
            throw new IllegalStateException("字段编码发布后不可修改");
        }
        // DEPRECATED 字段禁止再修改编码与类型
        if ("DEPRECATED".equals(def.getStatus()) && cmd.fieldCode() != null
                && !cmd.fieldCode().equals(def.getFieldCode())) {
            throw new IllegalStateException("字段已停用，不可修改编码");
        }

        FieldDefinition from = snapshot(def);

        if (cmd.fieldCode() != null) def.setFieldCode(cmd.fieldCode());
        if (cmd.fieldType() != null) def.setFieldType(cmd.fieldType());
        if (cmd.description() != null) def.setDescription(cmd.description());
        FieldDefinition saved = definitions.save(def);

        changeLogs.save(buildLog("DEFINITION", saved.getId(), from, "UPDATE",
                saved, cmd.operatedBy()));
        return saved;
    }

    // ===== 版本发布 =====

    /**
     * 发布字段定义：生成新版本（version+1），并把字段状态从 DRAFT/DEPRECATED 切回 PUBLISHED。
     * 已发布版本的 published_at/published_by 会被设置。
     */
    @Transactional
    public FieldVersion publishVersion(Long fieldId, PublishVersionCommand cmd) {
        Long tenantId = TenantContext.getTenantId();
        FieldDefinition def = definitions.findByIdAndTenantId(fieldId, tenantId)
                .orElseThrow(() -> new IllegalArgumentException("字段定义不存在: " + fieldId));

        // 计算新版本号
        Integer latestVersionNo = versions
                .findTopByTenantIdAndFieldIdOrderByVersionDesc(tenantId, fieldId)
                .map(FieldVersion::getVersion)
                .orElse(0);
        int newVersionNo = latestVersionNo + 1;

        FieldDefinition fromDef = snapshot(def);

        FieldVersion v = new FieldVersion();
        v.setFieldId(fieldId);
        v.setVersion(newVersionNo);
        // 上一版本 id（最近一次已发布版本；若没有则取最近一条草稿版本）
        FieldVersion prev = versions
                .findTopByTenantIdAndFieldIdAndPublishedAtIsNotNullOrderByVersionDesc(tenantId, fieldId)
                .orElse(versions.findTopByTenantIdAndFieldIdOrderByVersionDesc(tenantId, fieldId).orElse(null));
        if (prev != null) {
            v.setPrevVersionId(prev.getId());
        }
        v.setDisplayName(cmd.displayName());
        v.setSortOrder(cmd.sortOrder() == null ? 0 : cmd.sortOrder());
        v.setIsRequired(Boolean.TRUE.equals(cmd.isRequired()));
        v.setIsDisplayed(cmd.isDisplayed() == null || cmd.isDisplayed());
        v.setIsEditable(cmd.isEditable() == null || cmd.isEditable());
        v.setDefaultValue(cmd.defaultValue());
        v.setValidationRule(cmd.validationRule());
        v.setPlaceholder(cmd.placeholder());
        v.setHelpText(cmd.helpText());
        v.setPublishedAt(LocalDateTime.now());
        v.setPublishedBy(cmd.operatedBy());
        v.setCreatedBy(cmd.operatedBy());
        FieldVersion savedVersion = versions.save(v);

        // 更新字段定义
        def.setCurrentVersionId(savedVersion.getId());
        def.setStatus("PUBLISHED");
        FieldDefinition savedDef = definitions.save(def);

        // 审计
        changeLogs.save(buildLog("VERSION", savedVersion.getId(), null, "PUBLISH",
                savedVersion, cmd.operatedBy()));
        changeLogs.save(buildLog("DEFINITION", savedDef.getId(), fromDef, "UPDATE",
                savedDef, cmd.operatedBy()));

        return savedVersion;
    }

    public Optional<FieldVersion> getCurrentVersion(Long fieldId) {
        Long tenantId = TenantContext.getTenantId();
        return versions.findTopByTenantIdAndFieldIdAndPublishedAtIsNotNullOrderByVersionDesc(tenantId, fieldId);
    }

    public List<FieldVersion> listVersions(Long fieldId) {
        Long tenantId = TenantContext.getTenantId();
        return versions.findByTenantIdAndFieldIdOrderByVersionDesc(tenantId, fieldId);
    }

    // ===== 选项管理 =====

    @Transactional
    public FieldOption addOption(Long fieldId, AddOptionCommand cmd) {
        Long tenantId = TenantContext.getTenantId();
        definitions.findByIdAndTenantId(fieldId, tenantId)
                .orElseThrow(() -> new IllegalArgumentException("字段定义不存在: " + fieldId));

        options.findByTenantIdAndFieldIdAndOptionCode(tenantId, fieldId, cmd.optionCode())
                .ifPresent(o -> {
                    throw new IllegalStateException("选项编码已存在: " + cmd.optionCode());
                });

        FieldOption opt = new FieldOption();
        opt.setFieldId(fieldId);
        opt.setOptionCode(cmd.optionCode());
        opt.setOptionLabel(cmd.optionLabel());
        opt.setSortOrder(cmd.sortOrder() == null ? 0 : cmd.sortOrder());
        opt.setIsActive(cmd.isActive() == null || cmd.isActive());
        opt.setParentOptionId(cmd.parentOptionId());
        FieldOption saved = options.save(opt);

        changeLogs.save(buildLog("OPTION", saved.getId(), null, "CREATE",
                saved, cmd.operatedBy()));
        return saved;
    }

    public List<FieldOption> listOptions(Long fieldId, boolean onlyActive) {
        Long tenantId = TenantContext.getTenantId();
        if (onlyActive) {
            return options.findByTenantIdAndFieldIdAndIsActiveTrueOrderBySortOrderAsc(tenantId, fieldId);
        }
        return options.findByTenantIdAndFieldIdOrderBySortOrderAsc(tenantId, fieldId);
    }

    @Transactional
    public FieldOption toggleOption(Long optionId, boolean active, Long operatedBy) {
        Long tenantId = TenantContext.getTenantId();
        FieldOption opt = options.findByIdAndTenantId(optionId, tenantId)
                .orElseThrow(() -> new IllegalArgumentException("选项不存在: " + optionId));
        FieldOption from = snapshot(opt);
        opt.setIsActive(active);
        FieldOption saved = options.save(opt);
        changeLogs.save(buildLog("OPTION", saved.getId(), from, "UPDATE", saved, operatedBy));
        return saved;
    }

    // ===== 启停与删除 =====

    /**
     * 停用字段（DEPRECATED）。
     * 不删除任何数据，仅状态转换，字段不再展示在新建/编辑表单。
     */
    @Transactional
    public FieldDefinition deprecate(Long fieldId, Long operatedBy) {
        Long tenantId = TenantContext.getTenantId();
        FieldDefinition def = definitions.findByIdAndTenantId(fieldId, tenantId)
                .orElseThrow(() -> new IllegalArgumentException("字段定义不存在: " + fieldId));
        FieldDefinition from = snapshot(def);
        def.setStatus("DEPRECATED");
        FieldDefinition saved = definitions.save(def);
        changeLogs.save(buildLog("DEFINITION", saved.getId(), from, "DEPRECATE",
                saved, operatedBy));
        return saved;
    }

    /**
     * 删除字段定义。
     * 规则：
     * - 系统字段禁止删除（isSystem=true）。
     * - 被权限、映射或已赋值引用的字段禁止删除（返回错误，应改为 deprecate）。
     * - DRAFT 状态、无引用的字段可物理删除。
     */
    @Transactional
    public void deleteDefinition(Long fieldId, Long operatedBy) {
        Long tenantId = TenantContext.getTenantId();
        FieldDefinition def = definitions.findByIdAndTenantId(fieldId, tenantId)
                .orElseThrow(() -> new IllegalArgumentException("字段定义不存在: " + fieldId));

        if (Boolean.TRUE.equals(def.getIsSystem())) {
            throw new IllegalStateException("系统字段禁止删除，请改用停用");
        }
        long permRefs = permissions.countByTenantIdAndFieldId(tenantId, fieldId);
        long mappingRefs = mappings.countByTenantIdAndFieldId(tenantId, fieldId);
        long valueRefs = values.countByTenantIdAndFieldId(tenantId, fieldId);
        if (permRefs + mappingRefs + valueRefs > 0) {
            throw new IllegalStateException(
                    "字段已被引用（权限 " + permRefs + " / 映射 " + mappingRefs + " / 赋值 " + valueRefs
                            + "），请改用停用");
        }

        // 仅 DRAFT 允许物理删除
        if (!"DRAFT".equals(def.getStatus())) {
            throw new IllegalStateException("非 DRAFT 字段禁止物理删除，请改用停用");
        }

        // 删除关联草稿版本与选项
        List<FieldVersion> vs = versions.findByTenantIdAndFieldIdOrderByVersionDesc(tenantId, fieldId);
        if (!vs.isEmpty()) versions.deleteAll(vs);
        List<FieldOption> opts = options.findByTenantIdAndFieldIdOrderBySortOrderAsc(tenantId, fieldId);
        if (!opts.isEmpty()) options.deleteAll(opts);

        FieldDefinition from = snapshot(def);
        definitions.delete(def);
        changeLogs.save(buildLog("DEFINITION", fieldId, from, "DELETE",
                null, operatedBy));
    }

    public List<FieldChangeLog> listChangeLogs(String entityType, Long entityId, Long fieldId) {
        Long tenantId = TenantContext.getTenantId();
        if (entityType != null && entityId != null) {
            return changeLogs.findByTenantIdAndEntityTypeAndEntityIdOrderByOperatedAtDesc(
                    tenantId, entityType, entityId);
        }
        if (fieldId != null) {
            return changeLogs.findByTenantIdAndFieldIdOrderByOperatedAtDesc(tenantId, fieldId);
        }
        if (entityType != null) {
            return changeLogs.findByTenantIdAndEntityTypeOrderByOperatedAtDesc(tenantId, entityType);
        }
        return changeLogs.findByTenantIdOrderByOperatedAtDesc(tenantId);
    }

    // ===== 私有工具 =====

    private FieldDefinition snapshot(FieldDefinition def) {
        FieldDefinition snap = new FieldDefinition();
        snap.setId(def.getId());
        snap.setObjectType(def.getObjectType());
        snap.setFieldCode(def.getFieldCode());
        snap.setFieldType(def.getFieldType());
        snap.setIsSystem(def.getIsSystem());
        snap.setStatus(def.getStatus());
        snap.setCurrentVersionId(def.getCurrentVersionId());
        snap.setDescription(def.getDescription());
        return snap;
    }

    private FieldOption snapshot(FieldOption opt) {
        FieldOption snap = new FieldOption();
        snap.setId(opt.getId());
        snap.setFieldId(opt.getFieldId());
        snap.setOptionCode(opt.getOptionCode());
        snap.setOptionLabel(opt.getOptionLabel());
        snap.setSortOrder(opt.getSortOrder());
        snap.setIsActive(opt.getIsActive());
        snap.setParentOptionId(opt.getParentOptionId());
        return snap;
    }

    private FieldChangeLog buildLog(String entityType, Long entityId, Object from, String action,
                                    Object to, Long operatedBy) {
        FieldChangeLog log = new FieldChangeLog();
        log.setEntityType(entityType);
        log.setEntityId(entityId);
        if (to instanceof FieldDefinition fd) log.setFieldId(fd.getId());
        else if (to instanceof FieldVersion fv) log.setFieldId(fv.getFieldId());
        else if (to instanceof FieldOption fo) log.setFieldId(fo.getFieldId());
        log.setAction(action);
        log.setOperatedBy(operatedBy);
        log.setOperatedAt(LocalDateTime.now());
        return log;
    }

    // ===== 命令对象 =====

    public record CreateDefinitionCommand(
            String objectType, String fieldCode, String fieldType,
            Boolean isSystem, String description, Long operatedBy) { }

    public record UpdateDefinitionCommand(
            String fieldCode, String fieldType, String description, Long operatedBy) { }

    public record PublishVersionCommand(
            String displayName, Integer sortOrder, Boolean isRequired,
            Boolean isDisplayed, Boolean isEditable,
            String defaultValue, String validationRule,
            String placeholder, String helpText, Long operatedBy) { }

    public record AddOptionCommand(
            String optionCode, String optionLabel, Integer sortOrder,
            Boolean isActive, Long parentOptionId, Long operatedBy) { }
}
