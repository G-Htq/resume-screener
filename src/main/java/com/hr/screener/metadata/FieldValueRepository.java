package com.hr.screener.metadata;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface FieldValueRepository extends JpaRepository<FieldValue, Long> {

    Optional<FieldValue> findByIdAndTenantId(Long id, Long tenantId);

    Optional<FieldValue> findByTenantIdAndFieldIdAndObjectId(Long tenantId, Long fieldId, Long objectId);

    List<FieldValue> findByTenantIdAndObjectId(Long tenantId, Long objectId);

    List<FieldValue> findByTenantIdAndFieldId(Long tenantId, Long fieldId);

    List<FieldValue> findByTenantIdAndObjectTypeAndObjectId(Long tenantId, String objectType, Long objectId);

    /** 引用计数：用于判断字段是否已被赋值（禁止删除） */
    long countByTenantIdAndFieldId(Long tenantId, Long fieldId);
}
