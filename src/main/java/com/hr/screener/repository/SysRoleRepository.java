package com.hr.screener.repository;
import com.hr.screener.entity.SysRole;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
public interface SysRoleRepository extends JpaRepository<SysRole, Long> {
    List<SysRole> findByTenantId(Long tenantId);
    List<SysRole> findByTenantIdIsNull();
    Optional<SysRole> findByRoleCode(String roleCode);
}
