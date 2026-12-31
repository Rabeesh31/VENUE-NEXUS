package com.venuenexus.payment.config;

import com.venuenexus.config.NexusSprint3Properties;
import com.venuenexus.payment.provider.FakePaymentProvider;
import com.venuenexus.payment.provider.PaymentProvider;
import com.venuenexus.payment.provider.RazorpayPaymentProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.net.URI;
import java.time.Clock;

/**
 * Configures the active {@link PaymentProvider} bean from {@code nexus.payment.*}.
 */
@Configuration
public class PaymentProviderConfig {

    private static final String RAZORPAY_BASE_URL = "https://api.razorpay.com";

    @Bean
    @ConditionalOnMissingBean(PaymentProvider.class)
    public PaymentProvider paymentProvider(NexusSprint3Properties properties, Clock clock) {
        NexusSprint3Properties.Payment paymentProps = properties.getPayment();
        String provider = paymentProps.getProvider() != null ? paymentProps.getProvider().trim() : "fake";
        if ("razorpay".equalsIgnoreCase(provider)) {
            return new RazorpayPaymentProvider(
                    URI.create(RAZORPAY_BASE_URL),
                    paymentProps.getRazorpayKeyId(),
                    paymentProps.getRazorpayKeySecret()
            );
        }
        return new FakePaymentProvider(paymentProps.getRazorpayKeySecret(), clock);
    }
}
