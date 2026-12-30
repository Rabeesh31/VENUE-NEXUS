package com.venuenexus.security.rls;

import com.venuenexus.security.ScopeContext;
import com.venuenexus.security.StaffRole;
import com.venuenexus.security.TenantContext;
import com.venuenexus.security.context.CurrentStaff;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Helper for scheduled jobs, outbox relays, and Kafka consumers to run work inside an isolated
 * tenant or platform context with {@code REQUIRES_NEW} transaction semantics and guaranteed cleanup.
 */
@Component
public class TenantJobRunner {

    private final TransactionTemplate requiresNewTx;

    public TenantJobRunner(PlatformTransactionManager transactionManager) {
        this.requiresNewTx = new TransactionTemplate(transactionManager);
        this.requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public <T> T runInTenant(UUID tenantId, Supplier<T> action) {
        if (tenantId == null) {
            throw new IllegalArgumentException("tenantId must not be null for runInTenant");
        }
        return executeWithContext(tenantId, false, action);
    }

    public void runInTenant(UUID tenantId, Runnable action) {
        runInTenant(tenantId, () -> {
            action.run();
            return null;
        });
    }

    public <T> T runAsPlatform(Supplier<T> action) {
        return executeWithContext(null, true, action);
    }

    public void runAsPlatform(Runnable action) {
        runAsPlatform(() -> {
            action.run();
            return null;
        });
    }

    private <T> T executeWithContext(UUID tenantId, boolean platformMode, Supplier<T> action) {
        UUID prevTenant = TenantContext.get();
        UUID prevCtxTenant = com.venuenexus.security.context.TenantContext.getTenantId();
        ScopeContext.ScopePrincipal prevScope = ScopeContext.get();
        com.venuenexus.security.context.ScopeContext prevCtxScope = com.venuenexus.security.context.ScopeContext.get();
        CurrentStaff prevStaff = CurrentStaff.get();

        try {
            TenantContext.set(tenantId);
            com.venuenexus.security.context.TenantContext.setTenantId(tenantId);
            if (platformMode) {
                ScopeContext.set(new ScopeContext.ScopePrincipal(
                        new UUID(0L, 0L), null, Set.of(), Set.of(StaffRole.PLATFORM_ADMIN.name())));
            } else {
                ScopeContext.clear();
            }
            com.venuenexus.security.context.ScopeContext.clear();
            CurrentStaff.clear();
            return requiresNewTx.execute(status -> action.get());
        } finally {
            TenantContext.set(prevTenant);
            com.venuenexus.security.context.TenantContext.setTenantId(prevCtxTenant);
            ScopeContext.set(prevScope);
            com.venuenexus.security.context.ScopeContext.set(prevCtxScope);
            CurrentStaff.set(prevStaff);
        }
    }
}
