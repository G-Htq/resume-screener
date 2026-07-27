package com.hr.screener.organization;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface EmploymentRepository extends JpaRepository<Employment, Long> {

    List<Employment> findByTenantIdAndEmployeeId(Long tenantId, Long employeeId);

    /** 当前在职任职：end_date 为空 */
    Optional<Employment> findFirstByTenantIdAndEmployeeIdAndEndDateIsNullOrderByStartDateDesc(
            Long tenantId, Long employeeId);

    /** 查询某员工所有未关闭的任职 */
    List<Employment> findByTenantIdAndEmployeeIdAndEndDateIsNull(Long tenantId, Long employeeId);

    long countByTenantIdAndEmployeeIdAndEndDateIsNull(Long tenantId, Long employeeId);
}
