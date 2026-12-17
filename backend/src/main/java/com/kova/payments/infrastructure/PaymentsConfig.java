package com.kova.payments.infrastructure;

import com.kova.payments.api.PaymentGateway;
import com.kova.payments.api.PayoutGateway;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(PaystackProperties.class)
class PaymentsConfig {

    @Bean
    @ConditionalOnProperty(name = "kova.payments.provider", havingValue = "paystack")
    PaymentGateway paystackPayments(PaystackProperties p, JsonMapper json) {
        return new PaystackClient(p.baseUrl(), require(p), json);
    }

    @Bean
    @ConditionalOnProperty(name = "kova.payments.provider", havingValue = "simulated", matchIfMissing = true)
    SimulatedPaymentGateway simulatedPayments(Clock clock) {
        return new SimulatedPaymentGateway(clock);
    }

    @Bean
    @ConditionalOnProperty(name = "kova.payments.payout-provider", havingValue = "paystack")
    PayoutGateway paystackPayouts(PaystackProperties p, JsonMapper json) {
        return new PaystackClient(p.baseUrl(), require(p), json);
    }

    @Bean
    @ConditionalOnProperty(name = "kova.payments.payout-provider", havingValue = "simulated", matchIfMissing = true)
    SimulatedPayoutGateway simulatedPayouts() {
        return new SimulatedPayoutGateway();
    }

    private static String require(PaystackProperties p) {
        if (p.secretKey() == null || p.secretKey().isBlank()) {
            throw new IllegalStateException("kova.payments.provider=paystack needs KOVA_PAYSTACK_SECRET_KEY");
        }
        return p.secretKey();
    }
}
