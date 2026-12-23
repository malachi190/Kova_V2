package com.kova.payments.infrastructure;

import com.kova.payments.api.PaymentGateway;
import com.kova.payments.api.PaymentGateway.Charge;
import com.kova.payments.api.PaymentGateway.Checkout;
import com.kova.payments.api.PaymentGateway.Refund;
import com.kova.payments.api.PayoutGateway;
import com.kova.payments.api.PayoutGateway.TransferStatus;
import com.kova.shared.money.Money;
import java.time.Clock;
import java.time.LocalDate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(PaystackProperties.class)
class PaymentsConfig {

    /*
     * PaystackClient implements both PaymentGateway and PayoutGateway. Spring matches beans by their
     * real class, so returning it directly would make the payments bean a payout gateway too (and
     * clash with the simulated payouts used locally). Each bean therefore wraps it in a class that
     * implements only its own interface.
     */

    @Bean
    @ConditionalOnProperty(name = "kova.payments.provider", havingValue = "paystack")
    PaymentGateway paystackPayments(PaystackProperties p, JsonMapper json) {
        return new PaystackPayments(new PaystackClient(p.baseUrl(), require(p), json));
    }

    @Bean
    @ConditionalOnProperty(name = "kova.payments.provider", havingValue = "simulated", matchIfMissing = true)
    SimulatedPaymentGateway simulatedPayments(Clock clock) {
        return new SimulatedPaymentGateway(clock);
    }

    @Bean
    @ConditionalOnProperty(name = "kova.payments.payout-provider", havingValue = "paystack")
    PayoutGateway paystackPayouts(PaystackProperties p, JsonMapper json) {
        return new PaystackPayouts(new PaystackClient(p.baseUrl(), require(p), json));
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

    record PaystackPayments(PaystackClient paystack) implements PaymentGateway {

        @Override
        public Checkout initialize(String reference, Money amount, String email, String callbackUrl) {
            return paystack.initialize(reference, amount, email, callbackUrl);
        }

        @Override
        public Charge verify(String reference) {
            return paystack.verify(reference);
        }

        @Override
        public Refund refund(String reference, String orderRef, Money amount, String reason) {
            return paystack.refund(reference, orderRef, amount, reason);
        }

        @Override
        public Refund refundStatus(String refundId) {
            return paystack.refundStatus(refundId);
        }

        @Override
        public Money totalCollected(LocalDate day) {
            return paystack.totalCollected(day);
        }

        @Override
        public String name() {
            return paystack.name();
        }
    }

    record PaystackPayouts(PaystackClient paystack) implements PayoutGateway {

        @Override
        public TransferStatus transfer(String reference, Money amount, String recipientCode, String reason) {
            return paystack.transfer(reference, amount, recipientCode, reason);
        }

        @Override
        public TransferStatus status(String reference) {
            return paystack.status(reference);
        }

        @Override
        public String name() {
            return paystack.name();
        }
    }
}
