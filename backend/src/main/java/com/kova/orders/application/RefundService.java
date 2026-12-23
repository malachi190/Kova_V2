package com.kova.orders.application;

import com.kova.ledger.api.Ledger;
import com.kova.ledger.api.LedgerEntries;
import com.kova.orders.api.OrderEvents;
import com.kova.orders.domain.Actor;
import com.kova.orders.domain.Order;
import com.kova.orders.domain.OrderStatus;
import com.kova.orders.infrastructure.OrderHistory;
import com.kova.orders.infrastructure.OrderRepository;
import com.kova.payments.api.PaymentGateway;
import com.kova.payments.api.PaymentGateway.Refund;
import com.kova.payments.api.PaymentGateway.RefundStatus;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Refunds (SYSTEM.md §10.2): asked for when an order enters REFUNDING (worker), and settled when Paystack
 * confirms (webhook or the stuck-refund job). The ledger entry is posted only on confirmation, in the
 * same transaction that moves the order to REFUNDED, so a failed refund needs no reversal.
 */
@Service
public class RefundService {

    private static final Logger log = LoggerFactory.getLogger(RefundService.class);

    private final OrderRepository orders;
    private final OrderHistory history;
    private final OrderService orderService;
    private final Ledger ledger;
    private final PaymentGateway payments;
    private final TransactionTemplate tx;
    private final Clock clock;

    RefundService(OrderRepository orders, OrderHistory history, OrderService orderService, Ledger ledger,
                  PaymentGateway payments, TransactionTemplate tx, Clock clock) {
        this.orders = orders;
        this.history = history;
        this.orderService = orderService;
        this.ledger = ledger;
        this.payments = payments;
        this.tx = tx;
        this.clock = clock;
    }

    /** Asks Paystack to refund. A {@link com.kova.payments.api.PaymentProviderException} is retried by the queue. */
    public void request(UUID orderId) {
        Order o = orders.findById(orderId).orElse(null);
        if (o == null || o.refundStatus() != Order.RefundState.PENDING || o.refundId() != null) {
            return; // nothing to ask, or already asked
        }
        Refund refund = payments.refund(o.checkoutId().toString(), o.ref(), com.kova.shared.money.Money.ofKobo(o.refundAmount()),
                o.closeReason());
        tx.executeWithoutResult(s -> {
            Order locked = orders.lock(orderId).orElseThrow();
            if (locked.refundId() == null) {
                locked.refundRequested(refund.id(), clock.instant());
            }
            apply(locked, refund.status());
        });
        log.info("Refund for {} requested: {} ({})", o.ref(), refund.id(), refund.status());
    }

    /** Asks Paystack how a refund is going (webhook consumer and the stuck-refund job). */
    public void check(UUID orderId) {
        Order o = orders.findById(orderId).orElse(null);
        if (o == null || o.refundStatus() != Order.RefundState.PENDING) {
            return;
        }
        if (o.refundId() == null) {
            request(orderId);
            return;
        }
        Refund refund = payments.refundStatus(o.refundId());
        tx.executeWithoutResult(s -> apply(orders.lock(orderId).orElseThrow(), refund.status()));
    }

    /** Paystack says a refund on this payment moved, but not whose: check each of its orders still waiting for one. */
    public void checkAll(UUID checkoutId) {
        orders.findByCheckoutIdOrderById(checkoutId).forEach(o -> check(o.id()));
    }

    private void apply(Order o, RefundStatus status) {
        if (o.refundStatus() != Order.RefundState.PENDING || status == RefundStatus.PENDING) {
            return;
        }
        Instant now = clock.instant();
        if (status == RefundStatus.FAILED) {
            o.refundFailed(now);
            orderService.publish(OrderEvents.REFUND_FAILED, o, "Paystack could not process the refund");
            log.error("ALERT refund failed for order {}: needs an admin", o.ref());
            return;
        }
        if (o.status() != OrderStatus.REFUNDING) {
            o.refundSettledWithoutSale(now); // admin refund of a mismatched payment: no ledger entry
            log.info("Held payment for {} refunded", o.ref());
            return;
        }
        o.refunded(now);
        ledger.post(switch (o.refundKind()) {
            case PRICE_ONLY -> LedgerEntries.refundPriceOnly(o.id(), o.vendorId(), o.price());
            case FULL_MINUS_PROVIDER_FEE -> LedgerEntries.refundFullMinusProviderFee(o.id(), o.vendorId(), o.price(),
                    o.kovaFee(), o.payoutReserve(), com.kova.shared.money.Money.ofKobo(o.paystackFee()));
        });
        history.record(o.id(), OrderStatus.REFUNDING, OrderStatus.REFUNDED, Actor.SYSTEM, "Refund confirmed by Paystack", now);
        orderService.publish(OrderEvents.REFUNDED, o, o.closeReason());
        log.info("Order {} refunded: {}", o.ref(), com.kova.shared.money.Money.ofKobo(o.refundAmount()));
    }
}
