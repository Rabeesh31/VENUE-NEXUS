package com.venuenexus.orders.service;

import com.venuenexus.session.repository.CustomerSessionRepository;
import com.venuenexus.session.service.PaymentInFlightGuard;
import com.venuenexus.venue.repository.LocationRepository;
import jakarta.servlet.http.HttpServletRequest;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "venue.orders.enabled", havingValue = "true")
public class OrderConfiguration {
    @Bean
    JdbcOrderStore orderStore(org.springframework.jdbc.core.JdbcTemplate sql,
                              com.venuenexus.audit.service.AuditLogService audit,
                              com.venuenexus.port.CheckoutInvalidationPort payments) {
        return new JdbcOrderStore(sql, audit, payments);
    }

    @Bean
    @Primary
    SessionBillService sessionBillService(org.springframework.jdbc.core.JdbcTemplate sql) {
        return new SessionBillService(sql);
    }

    @Bean
    OrderPlacementService placement(org.springframework.jdbc.core.JdbcTemplate sql, JdbcOrderStore store,
                                    PaymentInFlightGuard guard) {
        return new OrderPlacementService(sql,store,guard);
    }

    @Bean
    OrderAccess orderAccess(OrderStore store, CustomerSessionRepository sessions,
                            LocationRepository locations, HttpServletRequest request) {
        return new SessionOrderAccess(store, sessions, locations, () -> request.getParameter("venueId"));
    }

    @Bean
    OrderOpsMetrics orderOpsMetrics(OrderStore store) {
        return new OrderOpsMetrics(store);
    }

    @Bean
    OrderCompletionService orderCompletionService(CustomerSessionRepository sessions,
                                                   OrderStore store, OrderWorkflowService workflow) {
        return new OrderCompletionService(sessions, store, workflow);
    }

    @Bean
    OrderWorkflowService orderWorkflowService(OrderStore store, PaymentInFlightGuard guard,
            MeterRegistry registry,
            @Value("${nexus.stock.enabled:false}") boolean stockEnabled,
            @Value("${nexus.ticket.late-after-minutes:15}") int minutes) {
        return new OrderWorkflowService(store, Clock.systemUTC(), Duration.ofMinutes(minutes),
                stockEnabled, new OrderMetrics(registry), guard::guardOrderCancellation);
    }
}
