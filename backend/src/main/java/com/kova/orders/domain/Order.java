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
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * One order from one seller, with its own escrow. Status changes only through {@link #moveTo}, which checks {@link OrderStatus};
 * the service writes the history row, the outbox event and any ledger entry in the same transaction.
 */
@Entity
@Table(name = "orders")
public class Order {

    public enum PaymentFlag { AMOUNT_MISMATCH }

    public enum RefundState { PENDING, PROCESSED, FAILED }

    /** How the item travels. */
    public enum ShipMethod { OWN_RIDER, COURIER, WAYBILL }

    /** Who proved delivery: the rider (link + buyer's code), the seller (buyer's code), or the buyer's own tap. */
    public enum DeliveredVia { RIDER_LINK, SELLER, BUYER }

    /** Wrong delivery codes before code entry locks (SYSTEM.md §9.4). */
    public static final int MAX_CODE_ATTEMPTS = 5;

    @Id
    private UUID id;
    private UUID checkoutId;
    private String ref;
    private UUID buyerId;
    private UUID vendorId;
    private UUID listingId;
    private String title;
    private String itemTitles;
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
    private @Nullable Instant checkReminderAt;

    @Enumerated(EnumType.STRING)
    private @Nullable ShipMethod shipMethod;
    private @Nullable String carrier;
    private @Nullable String trackingNumber;
    private @Nullable Instant expectedBy;
    private @Nullable Instant deliveredAt;
    @Enumerated(EnumType.STRING)
    private @Nullable DeliveredVia deliveredVia;
    private @Nullable String deliveryCodeEncrypted;
    private int codeAttempts;
    private @Nullable Instant codeLockedAt;
    private @Nullable String riderTokenHash;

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

    /**
     * A new order with stock already reserved, waiting for payment.
     *
     * @param checkoutId what the buyer pays: shared by the orders of one cart, or this order's own id
     * @param items      this seller's lines, at least one. Several are summed up on the order itself
     *                   ("Jacket + 2 more", quantity 1, unit price = price); the lines are kept in order_items
     */
    public Order(UUID id, UUID checkoutId, UUID buyerId, UUID vendorId, List<OrderItem> items,
                 Money kovaFee, Money payoutReserve, int feeVersion, int deliveryDays, DeliveryAddress delivery,
                 Instant expiresAt, @Nullable String buyerIp, @Nullable String buyerUserAgent, Instant now) {
        OrderItem first = items.getFirst();
        boolean single = items.size() == 1;
        this.id = id;
        this.checkoutId = checkoutId;
        this.ref = PublicRef.generate().value();
        this.buyerId = buyerId;
        this.vendorId = vendorId;
        this.listingId = first.listingId();
        this.title = single ? first.title() : first.title() + " + " + (items.size() - 1) + " more";
        this.itemTitles = items.stream().map(OrderItem::title).collect(Collectors.joining("\n"));
        this.price = items.stream().map(OrderItem::price).reduce(Money.ZERO, Money::plus).kobo();
        this.unitPrice = single ? first.unitPrice().kobo() : price;
        this.quantity = single ? first.quantity() : 1;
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

    /**
     * On its way. If delivery is never confirmed, the money releases {@code unconfirmedRelease} after the
     * expected date (a silent buyer can't hold it forever).
     */
    public void shipped(ShipMethod method, @Nullable String carrier, @Nullable String trackingNumber,
                        @Nullable String note, Instant expectedBy, Duration unconfirmedRelease, Instant now) {
        moveTo(OrderStatus.SHIPPED, now);
        this.shippedAt = now;
        this.shipMethod = method;
        this.carrier = carrier;
        this.trackingNumber = trackingNumber;
        this.trackingNote = note;
        this.expectedBy = expectedBy;
        this.autoReleaseAt = expectedBy.plus(unconfirmedRelease);
    }

    /** Proof of delivery: the check window starts; the rider link stops working. */
    public void delivered(DeliveredVia via, Duration checkWindow, Instant now) {
        moveTo(OrderStatus.DELIVERED, now);
        this.deliveredAt = now;
        this.deliveredVia = via;
        this.autoReleaseAt = now.plus(checkWindow);
        this.riderTokenHash = null;
    }

    public void deliveryCodeIssued(String encrypted) {
        this.deliveryCodeEncrypted = encrypted;
    }

    public void riderLinkIssued(String tokenHash, Instant now) {
        this.riderTokenHash = tokenHash;
        this.updatedAt = now;
    }

    /** @return true if this attempt locked code entry */
    public boolean wrongCode(Instant now) {
        this.codeAttempts++;
        this.updatedAt = now;
        if (codeAttempts >= MAX_CODE_ATTEMPTS && codeLockedAt == null) {
            this.codeLockedAt = now;
            return true;
        }
        return false;
    }

    public void unlockCode(Instant now) {
        this.codeAttempts = 0;
        this.codeLockedAt = null;
        this.updatedAt = now;
    }

    public void checkReminderSent(Instant now) {
        this.checkReminderAt = now;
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
    public UUID checkoutId() { return checkoutId; }
    /** Paid together with other sellers' orders (a cart), not on its own. */
    public boolean sharedCheckout() { return !checkoutId.equals(id); }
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
    public @Nullable Instant checkReminderAt() { return checkReminderAt; }
    public @Nullable ShipMethod shipMethod() { return shipMethod; }
    public @Nullable String carrier() { return carrier; }
    public @Nullable String trackingNumber() { return trackingNumber; }
    public @Nullable Instant expectedBy() { return expectedBy; }
    public @Nullable Instant deliveredAt() { return deliveredAt; }
    public @Nullable DeliveredVia deliveredVia() { return deliveredVia; }
    public @Nullable String deliveryCodeEncrypted() { return deliveryCodeEncrypted; }
    public int codeAttempts() { return codeAttempts; }
    public boolean codeLocked() { return codeLockedAt != null; }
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
