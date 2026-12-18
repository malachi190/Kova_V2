package com.kova.payments.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.kova.payments.api.PaymentGateway;
import com.kova.payments.api.PayoutGateway;
import java.time.Clock;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import tools.jackson.databind.json.JsonMapper;

/** Each provider setting picks exactly one bean per role, including the local mix (real payments, simulated payouts). */
class PaymentsConfigTest {

    final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(PaymentsConfig.class)
            .withBean(Clock.class, Clock::systemUTC)
            .withBean(JsonMapper.class, JsonMapper::new)
            .withPropertyValues("kova.payments.secret-key=sk_test_x", "kova.payments.base-url=http://localhost:1");

    @Test
    void realPaymentsWithSimulatedPayouts() {
        runner.withPropertyValues("kova.payments.provider=paystack", "kova.payments.payout-provider=simulated").run(ctx -> {
            assertThat(ctx).hasNotFailed();
            assertThat(ctx.getBeansOfType(PaymentGateway.class)).hasSize(1);
            assertThat(ctx.getBeansOfType(PayoutGateway.class)).hasSize(1);
            assertThat(ctx.getBean(PayoutGateway.class)).isInstanceOf(SimulatedPayoutGateway.class);
            assertThat(ctx.getBean(PaymentGateway.class).name()).isEqualTo("paystack");
        });
    }

    @Test
    void allPaystack() {
        runner.withPropertyValues("kova.payments.provider=paystack", "kova.payments.payout-provider=paystack").run(ctx -> {
            assertThat(ctx.getBeansOfType(PaymentGateway.class)).hasSize(1);
            assertThat(ctx.getBeansOfType(PayoutGateway.class)).hasSize(1);
        });
    }

    @Test
    void allSimulatedByDefault() {
        runner.run(ctx -> {
            assertThat(ctx.getBean(PaymentGateway.class)).isInstanceOf(SimulatedPaymentGateway.class);
            assertThat(ctx.getBean(PayoutGateway.class)).isInstanceOf(SimulatedPayoutGateway.class);
        });
    }
}
