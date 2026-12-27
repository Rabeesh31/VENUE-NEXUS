package com.venuenexus.order.service;

import com.venuenexus.order.repository.CustomerOrderRepository;
import com.venuenexus.port.SessionBillPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Computes the unpaid session balance in paise.
 * Sprint 2 has no payment ledger; per TR-2-8, paid amount is therefore zero until Sprint 3.
 */
@Service
@RequiredArgsConstructor
public class SessionBillService implements SessionBillPort {
    private final CustomerOrderRepository orders;

    @Override
    @Transactional(readOnly = true)
    public long outstanding(UUID tenantId, UUID sessionId) {
        if (tenantId == null || sessionId == null) {
            throw new IllegalArgumentException("tenantId and sessionId must not be null");
        }
        return orders.sumNonCancelledTotalPaiseByTenantIdAndSessionId(tenantId, sessionId);
    }
}
