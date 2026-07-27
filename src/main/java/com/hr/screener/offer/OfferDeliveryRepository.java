package com.hr.screener.offer;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface OfferDeliveryRepository extends JpaRepository<OfferDelivery, Long> {

    Optional<OfferDelivery> findByIdAndTenantId(Long id, Long tenantId);

    List<OfferDelivery> findByTenantIdAndOfferId(Long tenantId, Long offerId);

    /** 幂等键查询：(tenant, offer, channel, business_version) */
    Optional<OfferDelivery> findByTenantIdAndOfferIdAndChannelAndBusinessVersion(
            Long tenantId, Long offerId, String channel, Integer businessVersion);

    Optional<OfferDelivery> findByTenantIdAndMessageId(Long tenantId, String messageId);
}
