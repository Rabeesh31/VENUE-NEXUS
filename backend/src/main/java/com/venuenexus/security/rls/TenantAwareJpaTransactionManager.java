package com.venuenexus.security.rls;

import com.venuenexus.security.ScopeContext;
import com.venuenexus.security.TenantContext;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.Session;
import org.springframework.orm.jpa.EntityManagerHolder;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.sql.PreparedStatement;
import java.util.UUID;

/**
 * Applies PostgreSQL transaction-local RLS settings ({@code app.tenant_id} and {@code app.role})
 * at the start of every JPA transaction using bind parameters ({@code set_config(..., true)}).
 *
 * <p>Because {@code is_local = true}, PostgreSQL automatically resets both settings on commit or
 * rollback, preventing context leaks across pooled connections (T-RLS-04).
 */
public class TenantAwareJpaTransactionManager extends JpaTransactionManager {

    private static final String SET_CONFIG_SQL =
            "SELECT set_config('app.tenant_id', ?, true), set_config('app.role', ?, true)";

    private final boolean rlsEnabled;

    public TenantAwareJpaTransactionManager(EntityManagerFactory emf, boolean rlsEnabled) {
        super(emf);
        this.rlsEnabled = rlsEnabled;
    }

    @Override
    protected void doBegin(Object transaction, TransactionDefinition definition) {
        super.doBegin(transaction, definition);
        if (!rlsEnabled) {
            return;
        }
        applyRlsSettings();
    }

    private void applyRlsSettings() {
        EntityManagerFactory emf = getEntityManagerFactory();
        if (emf == null) {
            return;
        }
        EntityManagerHolder holder = (EntityManagerHolder) TransactionSynchronizationManager.getResource(emf);
        if (holder == null || holder.getEntityManager() == null) {
            return;
        }

        UUID tenantId = resolveTenantId();
        String role = resolveAppRole();
        String tenantParam = tenantId == null ? "" : tenantId.toString();

        Session session = holder.getEntityManager().unwrap(Session.class);
        session.doWork(connection -> {
            try (PreparedStatement ps = connection.prepareStatement(SET_CONFIG_SQL)) {
                ps.setString(1, tenantParam);
                ps.setString(2, role);
                ps.execute();
            }
        });
    }

    private UUID resolveTenantId() {
        UUID tenantId = TenantContext.get();
        if (tenantId != null) {
            return tenantId;
        }
        return com.venuenexus.security.context.TenantContext.getTenantId();
    }

    private String resolveAppRole() {
        ScopeContext.ScopePrincipal principal = ScopeContext.get();
        if (principal != null && principal.isPlatformAdmin()) {
            return "PLATFORM";
        }
        return "";
    }
}
