package com.hr.screener.repository;

import com.hr.screener.entity.Department;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface DepartmentRepository extends JpaRepository<Department, Long> {
    List<Department> findByTenantIdAndStatus(Long tenantId, String status);
    List<Department> findByTenantId(Long tenantId);
    Optional<Department> findByIdAndTenantId(Long id, Long tenantId);

    // ===== V11 扩展：组织同步查询 =====
    List<Department> findByTenantIdAndLifecycleStatus(Long tenantId, String lifecycleStatus);

    Optional<Department> findByTenantIdAndExternalParentId(Long tenantId, String externalParentId);

    long countByTenantIdAndLifecycleStatus(Long tenantId, String lifecycleStatus);
}
