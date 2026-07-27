package com.hr.screener.repository;
import com.hr.screener.entity.SysUser;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
import java.util.List;
public interface SysUserRepository extends JpaRepository<SysUser, Long> {
    Optional<SysUser> findByUsername(String username);
    List<SysUser> findByTenantId(Long tenantId);
    boolean existsByUsername(String username);
}
