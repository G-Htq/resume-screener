package com.hr.screener.organization;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface CompanyRepository extends JpaRepository<Company, Long> {

    List<Company> findByTenantId(Long tenantId);

    List<Company> findByTenantIdAndStatus(Long tenantId, String status);

    Optional<Company> findByIdAndTenantId(Long id, Long tenantId);

    Optional<Company> findByTenantIdAndCompanyCode(Long tenantId, String companyCode);

    Optional<Company> findByTenantIdAndCorpId(Long tenantId, String corpId);
}
