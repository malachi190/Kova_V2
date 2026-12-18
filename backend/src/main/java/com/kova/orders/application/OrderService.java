package com.kova.orders.application;

import com.kova.catalog.api.Catalog;
import com.kova.catalog.api.Catalog.ListingSnapshot;
import com.kova.identity.api.UserDirectory;
import com.kova.ledger.api.Ledger;
import com.kova.ledger.api.LedgerEntries;
import com.kova.orders.api.OrderEvents;
import com.kova.orders.api.Orders;
import com.kova.orders.domain.Actor;
import com.kova.orders.domain.DeliveryAddress;
import com.kova.orders.domain.FeeCalculator;
import com.kova.orders.domain.Order;
import com.kova.orders.domain.OrderStatus;
import com.kova.orders.domain.RefundKind;
import com.kova.orders.infrastructure.OrderHistory;
import com.kova.orders.infrastructure.OrderRepository;
import com.kova.payments.api.PaymentGateway;
import com.kova.payments.api.PaymentGateway.Charge;
import com.kova.payments.api.PaymentGateway.ChargeStatus;
import com.kova.payments.api.PaymentGateway.Checkout;
import com.kova.payments.api.PaymentProviderException;
import com.kova.shared.audit.AuditTrail;
import com.kova.shared.error.KovaException;
import com.kova.shared.id.UuidV7;
import com.kova.shared.money.Money;
import com.kova.shared.outbox.Outbox;
import com.kova.shared.ratelimit.RateLimiter;
import com.kova.shared.web.ClientInfo;
import com.kova.vendor.api.VendorDirectory;
import com.kova.vendor.api.VendorDirectory.VendorSummary;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Orders and escrow (SYSTEM.md §9). Each status change happens in one transaction with the order row
 * locked: status → {@code order_events} row → outbox event → ledger entry when money moves.
 * Calls to Paystack happen <b>outside</b> transactions; their answers are applied in a short one after.
 */
@Service
@EnableConfigurationProperties(OrderProperties.class)
public class OrderService implements Orders {

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);

    private final OrderRepository orders;
    private final OrderHistory history;
    private final Catalog catalog;
    private final VendorDirectory vendors;
    private final UserDirectory users;
    private final Ledger ledger;
    private final PaymentGateway payments;
    private final Outbox outbox;
    private final AuditTrail audit;
    private final RateLimiter rateLimiter;
    private final OrderProperties props;
    private final TransactionTemplate tx;
    private final JdbcClient jdbc;
    private final Clock clock;
    private final String frontendOrigin;
    private final DeliveryCodes codes;

    OrderService(OrderRepository orders, OrderHistory history, Catalog catalog, VendorDirectory vendors,
                 UserDirectory users, Ledger ledger, PaymentGateway payments, Outbox outbox, AuditTrail audit,
                 RateLimiter rateLimiter, OrderProperties props, TransactionTemplate tx, JdbcClient jdbc, Clock clock,
                 @Value("${kova.security.frontend-origin}") String frontendOrigin, DeliveryCodes codes) {
        this.codes = codes;
        this.orders = orders;
        this.history = history;
        this.catalog = catalog;
        this.vendors = vendors;
        this.users = users;
        this.ledger = ledger;
        this.payments = payments;
        this.outbox = outbox;
        this.audit = audit;
        this.rateLimiter = rateLimiter;
        this.props = props;
        this.tx = tx;
        this.jdbc = jdbc;
        this.clock = clock;
        this.frontendOrigin = frontendOrigin;
    }

    // ---- Placing and paying ---------------------------------------------------------------------

    public FeeCalculator.Quote quote(UUID listingId, int quantity) {
        ListingSnapshot listing = catalog.find(listingId).orElseThrow(OrderService::listingGone);
        return FeeCalculator.quote(listing.price().times(quantity));
    }

    /**
     * "Buy now": checks, reserves stock and creates the order (one transaction), then asks Paystack for a
     * checkout page. If Paystack is down the order still exists; the buyer can retry {@link #startCheckout}.
     */
    public Order place(UUID buyerId, UUID listingId, int quantity, DeliveryAddress address, ClientInfo client) {
        rateLimiter.check("checkout", buyerId.toString());
        Order order = tx.execute(s -> {
            ListingSnapshot listing = catalog.find(listingId).orElseThrow(OrderService::listingGone);
            VendorSummary vendor = vendors.find(listing.vendorId()).orElseThrow(OrderService::listingGone);
            if (vendor.userId().equals(buyerId)) {
                throw KovaException.unprocessable("OWN_LISTING", "You can't buy your own listing.");
            }
            Money price = listing.price().times(quantity);
            FeeCalculator.Quote quote = FeeCalculator.quote(price);
            Instant now = clock.instant();
            if (vendor.newTier()) {
                if (price.kobo() > props.newVendorMaxOrder()) {
                    throw KovaException.unprocessable("NEW_SELLER_ORDER_LIMIT", "New sellers can take orders up to "
                            + Money.ofKobo(props.newVendorMaxOrder()) + ". Try a smaller quantity.");
                }
                // One placement per vendor at a time, so two buyers cannot both squeeze under the limit.
                jdbc.sql("SELECT pg_advisory_xact_lock(hashtextextended(:key, 0))")
                        .param("key", "vendor-exposure:" + vendor.id()).query().singleRow();
                if (orders.openExposure(vendor.id(), now) + price.kobo() > props.newVendorMaxExposure()) {
                    throw KovaException.unprocessable("NEW_SELLER_BUSY",
                            "This seller has reached their limit of open orders for now. Try again later.");
                }
            }
            if (!catalog.reserve(listingId, quantity)) {
                throw KovaException.conflict("OUT_OF_STOCK", "This item is sold out or no longer available.");
            }
            Order o = new Order(UuidV7.generate(clock), buyerId, vendor.id(), listingId, listing.title(),
                    listing.price(), quantity, quote.kovaFee(), quote.payoutReserve(), quote.version(),
                    listing.deliveryDays(), address, now.plus(props.checkoutTtl()), client.ip(), client.userAgent(), now);
            orders.saveAndFlush(o); // the history row (plain SQL) references it
            history.record(o.id(), null, OrderStatus.PENDING_PAYMENT, Actor.buyer(buyerId), null, now);
            log.info("Order {} placed: {} × {} = {}", o.ref(), quantity, listing.title(), o.total());
            return o;
        });
        try {
            return startCheckout(order.id(), buyerId);
        } catch (KovaException e) {
            log.warn("Checkout for {} not started yet: {}", order.ref(), e.getMessage());
            return order;
        }
    }

    /** Paystack checkout page for an unpaid order. The same URL is returned on retries. */
    public Order startCheckout(UUID orderId, UUID buyerId) {
        Order order = buyersOrder(orderId, buyerId);
        if (order.status() != OrderStatus.PENDING_PAYMENT || order.paymentFlag() != null) {
            throw KovaException.conflict("NOT_AWAITING_PAYMENT", "This order is not waiting for payment.");
        }
        if (!order.expiresAt().isAfter(clock.instant())) {
            throw KovaException.conflict("CHECKOUT_EXPIRED", "This checkout has expired. Place the order again.");
        }
        if (order.checkoutUrl() != null) {
            return order;
        }
        String email = users.find(buyerId).orElseThrow().email();
        Checkout checkout;
        try {
            checkout = payments.initialize(order.id().toString(), order.total(), email,
                    frontendOrigin + "/orders/" + order.id() + "?checkout=done");
        } catch (PaymentProviderException e) {
            log.warn("Paystack initialize failed for {}: {}", order.ref(), e.getMessage());
            throw providerDown();
        }
        return tx.execute(s -> {
            Order o = orders.lock(orderId).orElseThrow();
            if (o.checkoutUrl() == null) {
                o.checkoutStarted(checkout.authorizationUrl());
            }
            return o;
        });
    }

    /**
     * Asks Paystack whether this order was paid and applies the answer. Called when the buyer comes back
     * from checkout, by the {@code charge.success} webhook consumer and safe to call any number of times.
     */
    public Order confirmPayment(UUID orderId) {
        Order current = orders.findById(orderId).orElseThrow(OrderService::notFound);
        if (current.status() != OrderStatus.PENDING_PAYMENT && current.status() != OrderStatus.EXPIRED
                && current.status() != OrderStatus.CANCELLED) {
            return current;
        }
        Charge charge;
        try {
            charge = payments.verify(orderId.toString());
        } catch (PaymentProviderException e) {
            log.warn("Paystack verify failed for {}: {}", current.ref(), e.getMessage());
            throw providerDown();
        }
        if (charge.status() != ChargeStatus.SUCCESS) {
            return current;
        }
        return tx.execute(s -> applyPayment(orders.lock(orderId).orElseThrow(), charge));
    }

    private Order applyPayment(Order o, Charge charge) {
        Instant now = clock.instant();
        boolean open = o.status() == OrderStatus.PENDING_PAYMENT;
        boolean closed = o.status() == OrderStatus.EXPIRED || o.status() == OrderStatus.CANCELLED;
        if ((!open && !closed) || o.paymentFlag() != null) {
            return o; // already handled
        }
        Instant paidAt = charge.paidAt() != null ? charge.paidAt() : now;
        if (!charge.amount().equals(o.total())) {
            // SYSTEM.md §9.2: stays where it is, flagged for an admin; no ledger entry.
            o.flagAmountMismatch(charge.amount(), now);
            publish(OrderEvents.PAYMENT_FLAGGED, o, "Paid " + charge.amount() + ", expected " + o.total());
            audit.record("order.payment-flagged", "order", o.id(), null,
                    Map.of("expected", o.total().kobo(), "paid", charge.amount().kobo()));
            log.error("ALERT amount mismatch on {}: paid {}, expected {}", o.ref(), charge.amount(), o.total());
            return o;
        }
        if (closed) {
            if (catalog.reserve(o.listingId(), o.quantity())) {
                o.stockReservedAgain();
            } else {
                // Late payment and nothing left to sell: Kova's side, so everything back but Paystack's fee.
                o.paymentReceivedWithoutSale(charge.amount(), charge.fees(), paidAt);
                ledger.post(LedgerEntries.buyerPaid(o.id(), o.vendorId(), o.price(), o.kovaFee(), o.payoutReserve(), charge.fees()));
                OrderStatus from = o.status();
                o.refunding(RefundKind.FULL_MINUS_PROVIDER_FEE, "Paid after the order closed, and the item sold out", now);
                history.record(o.id(), from, OrderStatus.REFUNDING, Actor.SYSTEM, o.closeReason(), now);
                publish(OrderEvents.REFUND_REQUESTED, o, o.closeReason());
                return o;
            }
        }
        OrderStatus from = o.status();
        o.paid(charge.amount(), charge.fees(), paidAt, props.grace(), now);
        codes.ensureCode(o);
        ledger.post(LedgerEntries.buyerPaid(o.id(), o.vendorId(), o.price(), o.kovaFee(), o.payoutReserve(), charge.fees()));
        history.record(o.id(), from, OrderStatus.PAID, Actor.SYSTEM, "Payment verified with " + payments.name(), now);
        publish(OrderEvents.PAID, o, null);
        log.info("Order {} paid: {} in escrow", o.ref(), o.price());
        return o;
    }

    // ---- Buyer and seller actions -----------------------------------------------------------------

    /** Before payment: cancel and free the stock. After payment, before shipping: refund of the price. */
    @Transactional
    public Order cancelByBuyer(UUID orderId, UUID buyerId, @Nullable String reason) {
        Order o = lockedForBuyer(orderId, buyerId);
        Instant now = clock.instant();
        String why = reason == null || reason.isBlank() ? "Cancelled by the buyer" : "Cancelled by the buyer: " + reason.trim();
        switch (o.status()) {
            case PENDING_PAYMENT -> {
                if (o.paymentFlag() != null) {
                    throw KovaException.conflict("PAYMENT_UNDER_REVIEW", "Your payment is being reviewed. We'll contact you.");
                }
                o.moveTo(OrderStatus.CANCELLED, now);
                o.closed(why);
                releaseStock(o);
                history.record(o.id(), OrderStatus.PENDING_PAYMENT, OrderStatus.CANCELLED, Actor.buyer(buyerId), why, now);
                publish(OrderEvents.CANCELLED, o, why);
            }
            case PAID -> startRefund(o, RefundKind.PRICE_ONLY, why, Actor.buyer(buyerId), true);
            default -> throw KovaException.conflict("CANNOT_CANCEL", "This order can't be cancelled now.");
        }
        return o;
    }

    /** Seller can't fulfil a paid order: the buyer gets the price back. */
    @Transactional
    public Order cancelBySeller(UUID orderId, UUID sellerUserId, String reason) {
        Order o = lockedForSeller(orderId, sellerUserId);
        if (o.status() != OrderStatus.PAID && o.status() != OrderStatus.SHIP_OVERDUE) {
            throw KovaException.conflict("CANNOT_CANCEL", "Only paid orders that haven't shipped can be cancelled.");
        }
        startRefund(o, RefundKind.PRICE_ONLY, "Cancelled by the seller: " + reason.trim(), Actor.vendor(sellerUserId), true);
        return o;
    }

    /** Buyer accepts the order (on its way or in the check window): escrow goes to the seller's Available balance. */
    @Transactional
    public Order confirmDelivery(UUID orderId, UUID buyerId) {
        Order o = lockedForBuyer(orderId, buyerId);
        if (o.status() != OrderStatus.SHIPPED && o.status() != OrderStatus.DELIVERED) {
            throw KovaException.conflict("CANNOT_CONFIRM", "You can confirm delivery once the seller has shipped.");
        }
        complete(o, "The buyer accepted the order", Actor.buyer(buyerId));
        return o;
    }

    // ---- Disputes (called by the disputes module) -------------------------------------------------

    @Override
    @Transactional
    public void openDispute(UUID orderId, UUID buyerUserId, String reason) {
        Order o = lockedForBuyer(orderId, buyerUserId);
        Instant now = clock.instant();
        if (o.status() != OrderStatus.SHIPPED && o.status() != OrderStatus.DELIVERED) {
            throw KovaException.conflict("CANNOT_DISPUTE", "You can open a dispute once the order has shipped.");
        }
        if (o.status() == OrderStatus.DELIVERED && "NOT_RECEIVED".equals(reason)) {
            throw KovaException.conflict("ALREADY_DELIVERED",
                    "Delivery was confirmed for this order, so it can't be reported as not received. Report what's wrong with the item instead.");
        }
        OrderStatus from = o.status();
        if (o.autoReleaseAt() != null && !now.isBefore(o.autoReleaseAt())) {
            throw KovaException.conflict("DISPUTE_WINDOW_CLOSED", "The time to open a dispute on this order has passed.");
        }
        o.moveTo(OrderStatus.DISPUTED, now);
        history.record(o.id(), from, OrderStatus.DISPUTED, Actor.buyer(buyerUserId), reason, now);
        publish(OrderEvents.DISPUTED, o, reason);
    }

    @Override
    @Transactional
    public void resolveDispute(UUID orderId, boolean releaseToSeller, UUID adminId, String reason) {
        Order o = orders.lock(orderId).orElseThrow(OrderService::notFound);
        if (o.status() != OrderStatus.DISPUTED) {
            throw KovaException.conflict("NOT_DISPUTED", "This order is not in dispute.");
        }
        if (releaseToSeller) {
            complete(o, "Dispute resolved for the seller: " + reason, Actor.admin(adminId));
        } else {
            startRefund(o, RefundKind.PRICE_ONLY, "Dispute resolved for the buyer: " + reason, Actor.admin(adminId), false);
        }
    }

    // ---- Shared steps -----------------------------------------------------------------------------

    public void complete(Order o, String reason, Actor actor) {
        Instant now = clock.instant();
        OrderStatus from = o.status();
        o.completed(reason, now);
        ledger.post(LedgerEntries.release(o.id(), o.vendorId(), o.price()));
        history.record(o.id(), from, OrderStatus.COMPLETED, actor, reason, now);
        publish(OrderEvents.COMPLETED, o, reason);
        log.info("Order {} completed ({}): {} released to the seller", o.ref(), reason, o.price());
    }

    /** → REFUNDING. The worker asks Paystack; the ledger entry waits for Paystack's confirmation. */
    public void startRefund(Order o, RefundKind kind, String reason, Actor actor, boolean returnStock) {
        Instant now = clock.instant();
        OrderStatus from = o.status();
        o.refunding(kind, reason, now);
        if (returnStock) {
            releaseStock(o);
        }
        history.record(o.id(), from, OrderStatus.REFUNDING, actor, reason, now);
        publish(OrderEvents.REFUND_REQUESTED, o, reason);
    }

    public void releaseStock(Order o) {
        if (o.stockReserved()) {
            catalog.release(o.listingId(), o.quantity());
            o.stockReleased();
        }
    }

    public void publish(String type, Order o, @Nullable String reason) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("orderId", o.id());
        payload.put("ref", o.ref());
        payload.put("buyerId", o.buyerId());
        payload.put("vendorId", o.vendorId());
        if (reason != null) {
            payload.put("reason", reason);
        }
        outbox.publish(type, payload);
    }

    // ---- Reading ----------------------------------------------------------------------------------

    @Override
    @Transactional(readOnly = true)
    public Money escrowTotal() {
        return Money.ofKobo(orders.escrowTotal());
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<OrderSummary> find(UUID orderId) {
        return orders.findById(orderId).map(OrderService::summary);
    }

    static OrderSummary summary(Order o) {
        return new OrderSummary(o.id(), o.ref(), o.buyerId(), o.vendorId(), o.listingId(), o.title(), o.quantity(),
                o.status().name(), o.price(), o.serviceFee(), o.total(), o.paidAt(), o.shipBy(), o.graceUntil(),
                o.shippedAt(), o.trackingNote(), o.autoReleaseAt(), o.refundAmount(), o.closeReason(),
                o.delivery().name(), o.delivery().city(), o.delivery().state(), o.createdAt(), o.expectedBy(), o.deliveredAt(),
                shippedHow(o));
    }

    /** "by GIG Logistics, tracking 12345" for messages; null when it wasn't said. */
    static @Nullable String shippedHow(Order o) {
        if (o.shipMethod() == null) {
            return o.trackingNote();
        }
        String how = switch (o.shipMethod()) {
            case OWN_RIDER -> "with the seller's rider";
            case COURIER -> "by " + o.carrier();
            case WAYBILL -> "by waybill" + (o.carrier() == null ? "" : " via " + o.carrier());
        };
        return o.trackingNumber() == null ? how : how + ", tracking " + o.trackingNumber();
    }

    @Transactional(readOnly = true)
    public Order forBuyer(UUID orderId, UUID buyerId) {
        return buyersOrder(orderId, buyerId);
    }

    /** The buyer or the seller of this order. */
    @Transactional(readOnly = true)
    public Order forParticipant(UUID orderId, UUID userId) {
        Order o = orders.findById(orderId).orElseThrow(OrderService::notFound);
        if (o.buyerId().equals(userId) || isSeller(o, userId)) {
            return o;
        }
        throw notFound();
    }

    public boolean isSeller(Order o, UUID userId) {
        return vendors.findByUserId(userId).map(v -> v.id().equals(o.vendorId())).orElse(false);
    }

    private Order buyersOrder(UUID orderId, UUID buyerId) {
        return orders.findById(orderId).filter(o -> o.buyerId().equals(buyerId)).orElseThrow(OrderService::notFound);
    }

    Order lockedForBuyer(UUID orderId, UUID buyerId) {
        return orders.lock(orderId).filter(o -> o.buyerId().equals(buyerId)).orElseThrow(OrderService::notFound);
    }

    Order lockedForSeller(UUID orderId, UUID sellerUserId) {
        UUID vendorId = vendors.findByUserId(sellerUserId).map(VendorSummary::id).orElseThrow(OrderService::notFound);
        return orders.lock(orderId).filter(o -> o.vendorId().equals(vendorId)).orElseThrow(OrderService::notFound);
    }

    static KovaException notFound() {
        return KovaException.notFound("ORDER_NOT_FOUND", "That order does not exist.");
    }

    private static KovaException listingGone() {
        return KovaException.notFound("LISTING_NOT_FOUND", "That listing does not exist.");
    }

    static KovaException providerDown() {
        return new KovaException(HttpStatus.SERVICE_UNAVAILABLE, "PAYMENT_PROVIDER_UNAVAILABLE",
                "We couldn't reach our payment provider. Try again in a minute.");
    }
}
