package com.hr.screener.repository;
import com.hr.screener.entity.SysTenant;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
import java.util.List;
public interface SysTenantRepository extends JpaRepository<SysTenant, Long> {
    Optional<SysTenant> findByTenantCode(String code);
    List<SysTenant> findByStatus(String status);
    List<SysTenant> findByParentId(Long parentId);
}
