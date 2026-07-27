package com.hr.screener.offer;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface OfferDocumentRepository extends JpaRepository<OfferDocument, Long> {

    Optional<OfferDocument> findByIdAndTenantId(Long id, Long tenantId);

    List<OfferDocument> findByTenantIdAndOfferIdOrderByVersionDesc(Long tenantId, Long offerId);

    Optional<OfferDocument> findByTenantIdAndOfferIdAndVersion(Long tenantId, Long offerId, Integer version);

    /** 当前最新版本（version 最大） */
    Optional<OfferDocument> findTopByTenantIdAndOfferIdOrderByVersionDesc(Long tenantId, Long offerId);
}
