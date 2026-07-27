package com.hr.screener.organization;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface EmployeeRepository extends JpaRepository<Employee, Long> {

    List<Employee> findByTenantId(Long tenantId);

    List<Employee> findByTenantIdAndLifecycleStatus(Long tenantId, String lifecycleStatus);

    List<Employee> findByTenantIdAndEmploymentStatus(Long tenantId, String employmentStatus);

    Optional<Employee> findByIdAndTenantId(Long id, Long tenantId);

    Optional<Employee> findByTenantIdAndDingtalkUserId(Long tenantId, String dingtalkUserId);

    Optional<Employee> findByTenantIdAndJobNumber(Long tenantId, String jobNumber);

    Optional<Employee> findByTenantIdAndPhoneHash(Long tenantId, String phoneHash);

    Optional<Employee> findByTenantIdAndEmailHash(Long tenantId, String emailHash);

    /** 同步对账：统计租户内某状态的员工数 */
    long countByTenantIdAndLifecycleStatus(Long tenantId, String lifecycleStatus);

    long countByTenantIdAndEmploymentStatus(Long tenantId, String employmentStatus);
}
