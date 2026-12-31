package com.venuenexus.payment.repository;

import com.venuenexus.payment.entity.PaymentProviderType;
import com.venuenexus.payment.entity.WebhookEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

/**
 * Global provider webhook de-duplication repository (not tenant-owned; keyed by provider + event id).
 */
@Repository
public interface WebhookEventRepository extends JpaRepository<WebhookEvent, UUID> {

    Optional<WebhookEvent> findByProviderAndProviderEventId(PaymentProviderType provider, String providerEventId);

    boolean existsByProviderAndProviderEventId(PaymentProviderType provider, String providerEventId);
}
