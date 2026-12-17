package com.kova.orders.domain;

import com.kova.shared.id.PublicRef;
import com.kova.shared.money.Money;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One "buy now" order. Status changes only through {@link #moveTo}, which checks {@link OrderStatus};
 * the service writes the history row, the outbox event and any ledger entry in the same transaction.
 */
@Entity
@Table(name = "orders")
public class Order {

    public enum PaymentFlag { AMOUNT_MISMATCH }

    public enum RefundState { PENDING, PROCESSED, FAILED }

    @Id
    private UUID id;
    private String ref;
    private UUID buyerId;
    private UUID vendorId;
    private UUID listingId;
    private String title;
    private long unitPrice;
    private int quantity;
    private long price;
    private long kovaFee;
    private long payoutReserve;
    private long total;
    private int feeVersion;
    private @Nullable Long paystackFee;
    private int deliveryDays;

    @Enumerated(EnumType.STRING)
    private OrderStatus status;
    @Enumerated(EnumType.STRING)
    private @Nullable PaymentFlag paymentFlag;
    private @Nullable Long paidAmount;
    private @Nullable String checkoutUrl;
    private boolean stockReserved;

    @Embedded
    private DeliveryAddress delivery;

    private Instant expiresAt;
    private @Nullable Instant paidAt;
    private @Nullable Instant shipBy;
    private @Nullable Instant graceUntil;
    private @Nullable Instant shippedAt;
    private @Nullable String trackingNote;
    private @Nullable Instant autoReleaseAt;
    private @Nullable Instant completedAt;
    private @Nullable Instant shipReminderAt;
    private @Nullable Instant confirmReminderAt;

    @Enumerated(EnumType.STRING)
    private @Nullable RefundKind refundKind;
    private @Nullable Long refundAmount;
    private @Nullable String refundId;
    @Enumerated(EnumType.STRING)
    private @Nullable RefundState refundStatus;
    private @Nullable Instant refundRequestedAt;
    private @Nullable Instant refundedAt;
    private @Nullable String closeReason;

    private @Nullable String buyerIp;
    private @Nullable String buyerUserAgent;
    private Instant createdAt;
    private Instant updatedAt;

    @Version
    private long version;

    protected Order() {
        // for JPA
    }

    /** A new order with stock already reserved, waiting for payment. */
    public Order(UUID id, UUID buyerId, UUID vendorId, UUID listingId, String title, Money unitPrice, int quantity,
                 Money kovaFee, Money payoutReserve, int feeVersion, int deliveryDays, DeliveryAddress delivery,
                 Instant expiresAt, @Nullable String buyerIp, @Nullable String buyerUserAgent, Instant now) {
        this.id = id;
        this.ref = PublicRef.generate().value();
        this.buyerId = buyerId;
        this.vendorId = vendorId;
        this.listingId = listingId;
        this.title = title;
        this.unitPrice = unitPrice.kobo();
        this.quantity = quantity;
        this.price = unitPrice.times(quantity).kobo();
        this.kovaFee = kovaFee.kobo();
        this.payoutReserve = payoutReserve.kobo();
        this.total = Math.addExact(Math.addExact(price, this.kovaFee), this.payoutReserve);
        this.feeVersion = feeVersion;
        this.deliveryDays = deliveryDays;
        this.delivery = delivery;
        this.status = OrderStatus.PENDING_PAYMENT;
        this.stockReserved = true;
        this.expiresAt = expiresAt;
        this.buyerIp = buyerIp;
        this.buyerUserAgent = buyerUserAgent;
        this.createdAt = now;
        this.updatedAt = now;
    }

    /** @return the status before the move */
    public OrderStatus moveTo(OrderStatus target, Instant now) {
        if (!status.canMoveTo(target)) {
            throw new IllegalStateException("Order " + ref + " cannot go from " + status + " to " + target);
        }
        OrderStatus from = status;
        status = target;
        updatedAt = now;
        return from;
    }

    public void checkoutStarted(String url) {
        this.checkoutUrl = url;
    }

    public void flagAmountMismatch(Money paid, Instant now) {
        this.paymentFlag = PaymentFlag.AMOUNT_MISMATCH;
        this.paidAmount = paid.kobo();
        this.updatedAt = now;
    }

    /** Payment verified: start the ship-by clock. */
    public void paid(Money amount, Money paystackFee, Instant paidAt, Duration grace, Instant now) {
        moveTo(OrderStatus.PAID, now);
        this.paidAmount = amount.kobo();
        this.paystackFee = paystackFee.kobo();
        this.paidAt = paidAt;
        // ship_by = paid_at + delivery window, counted from when Kova learns of the payment
        // (never earlier than now), so a slow webhook does not eat into the seller's time.
        Instant start = paidAt.isAfter(now) ? paidAt : now;
        this.shipBy = start.plus(Duration.ofDays(deliveryDays));
        this.graceUntil = shipBy.plus(grace);
    }

    /** Money arrived but nothing can be sold (late payment, no stock): record it, then refund. */
    public void paymentReceivedWithoutSale(Money amount, Money paystackFee, Instant paidAt) {
        this.paidAmount = amount.kobo();
        this.paystackFee = paystackFee.kobo();
        this.paidAt = paidAt;
    }

    public void shipped(@Nullable String trackingNote, Duration releaseAfter, Instant now) {
        moveTo(OrderStatus.SHIPPED, now);
        this.shippedAt = now;
        this.trackingNote = trackingNote;
        Instant base = shipBy != null && shipBy.isAfter(now) ? shipBy : now;
        this.autoReleaseAt = base.plus(releaseAfter);
    }

    public void completed(String reason, Instant now) {
        moveTo(OrderStatus.COMPLETED, now);
        this.completedAt = now;
        this.closeReason = reason;
    }

    public void refunding(RefundKind kind, String reason, Instant now) {
        moveTo(OrderStatus.REFUNDING, now);
        this.refundKind = kind;
        this.refundAmount = switch (kind) {
            case PRICE_ONLY -> price;
            case FULL_MINUS_PROVIDER_FEE -> Math.subtractExact(paidAmount(), paystackFee());
        };
        this.refundStatus = RefundState.PENDING;
        this.refundRequestedAt = now;
        this.closeReason = reason;
    }

    public void refundRequested(String refundId, Instant now) {
        this.refundId = refundId;
        this.updatedAt = now;
    }

    public void refundFailed(Instant now) {
        this.refundStatus = RefundState.FAILED;
        this.updatedAt = now;
    }

    /** Admin asks for the refund again after a failure. */
    public void retryRefund(Instant now) {
        this.refundStatus = RefundState.PENDING;
        this.refundId = null;
        this.refundRequestedAt = now;
        this.updatedAt = now;
    }

    public void refunded(Instant now) {
        moveTo(OrderStatus.REFUNDED, now);
        this.refundStatus = RefundState.PROCESSED;
        this.refundedAt = now;
    }

    /** Admin refunds a payment that never became a sale (amount mismatch). No ledger entry: none was posted. */
    public void refundPaymentWithoutSale(String reason, Instant now) {
        if (paymentFlag == null || refundStatus != null) {
            throw new IllegalStateException("Order " + ref + " has no held payment to refund");
        }
        this.refundAmount = paidAmount();
        this.refundStatus = RefundState.PENDING;
        this.refundRequestedAt = now;
        this.closeReason = reason;
        this.updatedAt = now;
    }

    public void refundSettledWithoutSale(Instant now) {
        this.refundStatus = RefundState.PROCESSED;
        this.refundedAt = now;
        this.updatedAt = now;
    }

    public void closed(String reason) {
        this.closeReason = reason;
    }

    public void stockReleased() {
        this.stockReserved = false;
    }

    public void stockReservedAgain() {
        this.stockReserved = true;
    }

    public void shipReminderSent(Instant now) {
        this.shipReminderAt = now;
    }

    public void confirmReminderSent(Instant now) {
        this.confirmReminderAt = now;
    }

    public UUID id() { return id; }
    public String ref() { return ref; }
    public UUID buyerId() { return buyerId; }
    public UUID vendorId() { return vendorId; }
    public UUID listingId() { return listingId; }
    public String title() { return title; }
    public Money unitPrice() { return Money.ofKobo(unitPrice); }
    public int quantity() { return quantity; }
    public Money price() { return Money.ofKobo(price); }
    public Money kovaFee() { return Money.ofKobo(kovaFee); }
    public Money payoutReserve() { return Money.ofKobo(payoutReserve); }
    public Money serviceFee() { return Money.ofKobo(kovaFee + payoutReserve); }
    public Money total() { return Money.ofKobo(total); }
    public int feeVersion() { return feeVersion; }
    public long paystackFee() { return paystackFee == null ? 0 : paystackFee; }
    public long paidAmount() { return paidAmount == null ? 0 : paidAmount; }
    public int deliveryDays() { return deliveryDays; }
    public OrderStatus status() { return status; }
    public @Nullable PaymentFlag paymentFlag() { return paymentFlag; }
    public @Nullable String checkoutUrl() { return checkoutUrl; }
    public boolean stockReserved() { return stockReserved; }
    public DeliveryAddress delivery() { return delivery; }
    public Instant expiresAt() { return expiresAt; }
    public @Nullable Instant paidAt() { return paidAt; }
    public @Nullable Instant shipBy() { return shipBy; }
    public @Nullable Instant graceUntil() { return graceUntil; }
    public @Nullable Instant shippedAt() { return shippedAt; }
    public @Nullable String trackingNote() { return trackingNote; }
    public @Nullable Instant autoReleaseAt() { return autoReleaseAt; }
    public @Nullable Instant completedAt() { return completedAt; }
    public @Nullable Instant shipReminderAt() { return shipReminderAt; }
    public @Nullable Instant confirmReminderAt() { return confirmReminderAt; }
    public @Nullable RefundKind refundKind() { return refundKind; }
    public @Nullable Long refundAmount() { return refundAmount; }
    public @Nullable String refundId() { return refundId; }
    public @Nullable RefundState refundStatus() { return refundStatus; }
    public @Nullable Instant refundRequestedAt() { return refundRequestedAt; }
    public @Nullable Instant refundedAt() { return refundedAt; }
    public @Nullable String closeReason() { return closeReason; }
    public Instant createdAt() { return createdAt; }
    public Instant updatedAt() { return updatedAt; }
}
