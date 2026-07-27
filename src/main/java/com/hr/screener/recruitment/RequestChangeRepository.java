package com.hr.screener.recruitment;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface RequestChangeRepository extends JpaRepository<RequestChange, Long> {

    List<RequestChange> findByTenantIdAndRequestId(Long tenantId, Long requestId);

    List<RequestChange> findByTenantIdAndRequestIdOrderByOperatedAtAsc(Long tenantId, Long requestId);
}
