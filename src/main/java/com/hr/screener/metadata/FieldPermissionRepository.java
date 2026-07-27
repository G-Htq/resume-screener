package com.hr.screener.metadata;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface FieldPermissionRepository extends JpaRepository<FieldPermission, Long> {

    Optional<FieldPermission> findByIdAndTenantId(Long id, Long tenantId);

    List<FieldPermission> findByTenantIdAndFieldId(Long tenantId, Long fieldId);

    List<FieldPermission> findByTenantIdAndFieldIdAndRoleCode(Long tenantId, Long fieldId, String roleCode);

    /** 同字段、角色、数据范围去重（用于幂等） */
    Optional<FieldPermission> findByTenantIdAndFieldIdAndRoleCodeAndDataScope(
            Long tenantId, Long fieldId, String roleCode, String dataScope);

    /** 列出某角色在某字段上的所有权限规则 */
    List<FieldPermission> findByTenantIdAndRoleCode(Long tenantId, String roleCode);

    /** 引用计数：用于判断字段是否已配置权限（禁止物理删除） */
    long countByTenantIdAndFieldId(Long tenantId, Long fieldId);
}
