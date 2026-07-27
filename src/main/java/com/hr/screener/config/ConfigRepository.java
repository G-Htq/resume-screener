package com.hr.screener.config;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ConfigRepository extends JpaRepository<ConfigEntity, Long> {

    /** 查询租户级配置 */
    Optional<ConfigEntity> findByTenantIdAndConfigKey(Long tenantId, String configKey);

    /** 查询全局配置（tenant_id为NULL） */
    Optional<ConfigEntity> findByTenantIdIsNullAndConfigKey(String configKey);

    /** 查询某租户的所有配置 */
    List<ConfigEntity> findByTenantId(Long tenantId);

    /** 查询所有全局配置 */
    List<ConfigEntity> findByTenantIdIsNull();

    /** 查找显式启用某项功能的租户配置。 */
    List<ConfigEntity> findByConfigKeyAndConfigValueIgnoreCase(String configKey, String configValue);

    /** 查询所有配置（全局+租户） */
    List<ConfigEntity> findAll();
}
