package com.kova.payments.infrastructure;

import com.kova.payments.api.PaymentGateway;
import com.kova.payments.api.PaystackFees;
import com.kova.shared.money.Money;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.jspecify.annotations.Nullable;

/**
 * Paystack stand-in for tests and CI. Payments are "made" with {@link #pay}; state is in memory.
 * Refunds are processed at once unless {@link #holdRefunds} is set.
 */
public class SimulatedPaymentGateway implements PaymentGateway {

    record Payment(Money expected, @Nullable Money paid, java.time.@Nullable Instant paidAt) {
    }

    private final Map<String, Payment> payments = new ConcurrentHashMap<>();
    private final Map<String, Refund> refunds = new ConcurrentHashMap<>();
    private final Map<String, String> refundByOrder = new ConcurrentHashMap<>();
    private final Map<String, Money> refundedByReference = new ConcurrentHashMap<>();
    private final Clock clock;
    private volatile boolean holdRefunds;
    private volatile boolean down;

    public SimulatedPaymentGateway(Clock clock) {
        this.clock = clock;
    }

    @Override
    public Checkout initialize(String reference, Money amount, String email, String callbackUrl) {
        failIfDown();
        payments.putIfAbsent(reference, new Payment(amount, null, null));
        return new Checkout(reference, "https://checkout.simulated.kova.local/" + reference);
    }

    /** Test hook: the buyer pays {@code amount} (normally the amount asked for). */
    public void pay(String reference, Money amount) {
        payments.compute(reference, (k, p) -> new Payment(p == null ? amount : p.expected(), amount, clock.instant()));
    }

    public void pay(String reference) {
        Payment p = Optional.ofNullable(payments.get(reference)).orElseThrow();
        pay(reference, p.expected());
    }

    @Override
    public Charge verify(String reference) {
        failIfDown();
        Payment p = payments.get(reference);
        if (p == null) {
            return Charge.notFound(reference);
        }
        if (p.paid() == null) {
            return new Charge(reference, ChargeStatus.PENDING, p.expected(), Money.ZERO, null, null, "sim-" + reference);
        }
        return new Charge(reference, ChargeStatus.SUCCESS, p.paid(), PaystackFees.collection(p.paid()), p.paidAt(),
                "bank_transfer", "sim-" + reference);
    }

    @Override
    public Refund refund(String reference, String orderRef, Money amount, String reason) {
        failIfDown();
        String existing = refundByOrder.get(orderRef);
        if (existing != null && refunds.get(existing).status() != RefundStatus.FAILED) {
            return refunds.get(existing);
        }
        String id = "rfnd-" + orderRef + (existing == null ? "" : "-again");
        refundedByReference.merge(reference, amount, Money::plus);
        Refund refund = new Refund(id, holdRefunds ? RefundStatus.PENDING : RefundStatus.PROCESSED);
        refunds.put(id, refund);
        refundByOrder.put(orderRef, id);
        return refund;
    }

    /** Test hook: everything asked back from one payment so far. */
    public Money refunded(String reference) {
        return refundedByReference.getOrDefault(reference, Money.ZERO);
    }

    /** Test hook: settle a held refund. */
    public void settleRefund(String orderRef, RefundStatus status) {
        String id = refundByOrder.get(orderRef);
        refunds.put(id, new Refund(id, status));
    }

    public void holdRefunds(boolean hold) {
        this.holdRefunds = hold;
    }

    /** Test hook: the provider is unreachable. */
    public void down(boolean down) {
        this.down = down;
    }

    @Override
    public Refund refundStatus(String refundId) {
        failIfDown();
        return refunds.get(refundId);
    }

    @Override
    public Money totalCollected(LocalDate day) {
        ZoneId lagos = ZoneId.of("Africa/Lagos");
        return payments.values().stream()
                .filter(p -> p.paid() != null && p.paidAt().atZone(lagos).toLocalDate().equals(day))
                .map(Payment::paid).reduce(Money.ZERO, Money::plus);
    }

    @Override
    public String name() {
        return "simulated";
    }

    private void failIfDown() {
        if (down) {
            throw new com.kova.payments.api.PaymentProviderException("Simulated outage");
        }
    }
}
