package com.hr.screener.organization;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface EmployeeDepartmentRepository extends JpaRepository<EmployeeDepartment, Long> {

    List<EmployeeDepartment> findByTenantIdAndEmployeeId(Long tenantId, Long employeeId);

    List<EmployeeDepartment> findByTenantIdAndDepartmentId(Long tenantId, Long departmentId);

    long deleteByTenantIdAndEmployeeId(Long tenantId, Long employeeId);

    long countByTenantIdAndDepartmentId(Long tenantId, Long departmentId);
}
