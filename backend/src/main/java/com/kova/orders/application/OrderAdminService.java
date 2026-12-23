package com.kova.orders.application;

import com.kova.orders.api.OrderEvents;
import com.kova.orders.domain.Actor;
import com.kova.orders.domain.Order;
import com.kova.orders.domain.OrderStatus;
import com.kova.orders.infrastructure.OrderHistory;
import com.kova.orders.infrastructure.OrderRepository;
import com.kova.shared.audit.AuditTrail;
import com.kova.shared.error.KovaException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Admin work on orders: held payments, failed refunds. Every action is audit-logged. */
@Service
public class OrderAdminService {

    private final OrderRepository orders;
    private final OrderHistory history;
    private final OrderService orderService;
    private final AuditTrail audit;
    private final Clock clock;

    OrderAdminService(OrderRepository orders, OrderHistory history, OrderService orderService, AuditTrail audit,
                      Clock clock) {
        this.orders = orders;
        this.history = history;
        this.orderService = orderService;
        this.audit = audit;
        this.clock = clock;
    }

    /** Payments that did not match the order total, waiting for a decision. */
    @Transactional(readOnly = true)
    public List<Order> heldPayments() {
        return orders.findByPaymentFlagIsNotNullAndRefundStatusIsNullOrderByUpdatedAtDesc(Limit.of(100));
    }

    @Transactional(readOnly = true)
    public Order get(UUID orderId) {
        return orders.findById(orderId).orElseThrow(OrderService::notFound);
    }

    @Transactional(readOnly = true)
    public List<OrderHistory.Entry> history(UUID orderId) {
        return history.of(orderId);
    }

    /**
     * Wrong amount paid: give the buyer back exactly what they paid and close the order. A cart is one
     * payment, so the same decision covers all its orders; their shares add up to what was paid.
     */
    @Transactional
    public Order refundHeldPayment(UUID orderId, UUID adminId, String reason) {
        List<Order> group = orders.lockCheckout(orders.checkoutIdOf(orderId).orElseThrow(OrderService::notFound));
        Order asked = group.stream().filter(o -> o.id().equals(orderId)).findFirst().orElseThrow(OrderService::notFound);
        if (asked.paymentFlag() == null || asked.refundStatus() != null) {
            throw KovaException.conflict("NO_HELD_PAYMENT", "This order has no held payment to refund.");
        }
        Instant now = clock.instant();
        for (Order o : group) {
            if (o.paymentFlag() == null || o.refundStatus() != null) {
                continue;
            }
            if (o.status() == OrderStatus.PENDING_PAYMENT) {
                o.moveTo(OrderStatus.CANCELLED, now);
                orderService.releaseStock(o);
                history.record(o.id(), OrderStatus.PENDING_PAYMENT, OrderStatus.CANCELLED, Actor.admin(adminId), reason, now);
            }
            o.refundPaymentWithoutSale("Payment refunded by Kova: " + reason, now);
            orderService.publish(OrderEvents.REFUND_REQUESTED, o, reason);
            audit.record("order.held-payment-refunded", adminId, "order", o.id(), null,
                    Map.of("paid", o.paidAmount(), "reason", reason));
        }
        return asked;
    }

    /** A refund Paystack failed: ask again. */
    @Transactional
    public Order retryRefund(UUID orderId, UUID adminId) {
        Order o = orders.lock(orderId).orElseThrow(OrderService::notFound);
        if (o.refundStatus() != Order.RefundState.FAILED) {
            throw KovaException.conflict("REFUND_NOT_FAILED", "Only failed refunds can be retried.");
        }
        o.retryRefund(clock.instant());
        orderService.publish(OrderEvents.REFUND_REQUESTED, o, "Refund retried by an admin");
        audit.record("order.refund-retried", adminId, "order", o.id(), null, Map.of("ref", o.ref()));
        return o;
    }
}
