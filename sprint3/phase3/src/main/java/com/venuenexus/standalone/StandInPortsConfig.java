package com.venuenexus.standalone;

import com.venuenexus.port.LocationDirectoryPort;
import com.venuenexus.port.OpsDataQueryPort;
import com.venuenexus.port.OrderCompletionPort;
import com.venuenexus.port.PaymentStatusQueryPort;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Registers default stand-in port adapters only when real teammate module beans
 * (or test {@code @MockBean}s) are absent.
 */
@Configuration
public class StandInPortsConfig {

    @Bean
    @ConditionalOnMissingBean(PaymentStatusQueryPort.class)
    PaymentStatusQueryPort standInPaymentStatusQueryPort() {
        return new StandInPaymentStatusQueryPort();
    }

    @Bean
    @ConditionalOnMissingBean(OrderCompletionPort.class)
    OrderCompletionPort standInOrderCompletionPort() {
        return new StandInOrderCompletionPort();
    }

    @Bean
    @ConditionalOnMissingBean(LocationDirectoryPort.class)
    LocationDirectoryPort standInLocationDirectoryPort() {
        return new StandInLocationDirectoryPort();
    }

    @Bean
    @ConditionalOnMissingBean(OpsDataQueryPort.class)
    OpsDataQueryPort standInOpsDataQueryPort() {
        return new StandInOpsDataQueryPort();
    }
}
