package com.kova.orders.api;

import com.kova.orders.domain.DeliveryAddress;
import com.kova.orders.domain.FeeCalculator;
import com.kova.orders.domain.Order;
import com.kova.orders.domain.Order.DeliveredVia;
import com.kova.orders.domain.Order.ShipMethod;
import com.kova.orders.domain.OrderStatus;
import com.kova.orders.domain.RefundKind;
import com.kova.orders.infrastructure.OrderHistory;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Money is whole kobo ({@code …Kobo}). */
public final class OrderDtos {

    private OrderDtos() {
    }

    public record AddressRequest(
            @NotBlank @Size(max = 80) String name,
            @NotBlank @Pattern(regexp = "^\\+?[0-9 ]{10,16}$", message = "Enter a phone number.") String phone,
            @NotBlank @Size(max = 200) String address,
            @NotBlank @Size(max = 60) String city,
            @NotBlank @Size(max = 40) String state,
            @Nullable @Size(max = 200) String note) {

        DeliveryAddress toAddress() {
            return new DeliveryAddress(name.trim(), phone.replace(" ", ""), address.trim(), city.trim(), state.trim(),
                    note == null || note.isBlank() ? null : note.trim());
        }
    }

    public record PlaceOrderRequest(@NotNull UUID listingId, @Min(1) @Max(10) int quantity,
                                    @NotNull @Valid AddressRequest delivery) {
    }

    public record ReasonRequest(@Nullable @Size(max = 300) String reason) {
    }

    public record RequiredReasonRequest(@NotBlank @Size(max = 300) String reason) {
    }

    /** Everything optional for older clients: defaults to own rider, expected in 2 days. */
    public record ShipRequest(
            @Nullable ShipMethod method,
            @Nullable @Size(max = 60) @Schema(description = "Courier or transport company. Required for COURIER") String carrier,
            @Nullable @Size(max = 60) @Schema(description = "Tracking or waybill number. Required for WAYBILL") String trackingNumber,
            @Nullable @Schema(description = "Expected delivery date (Lagos), today to 7 days ahead") LocalDate expectedBy,
            @Nullable @Size(max = 200) @Schema(description = "Anything else for the buyer") String trackingNote) {
    }

    public record DeliveryCodeRequest(@NotBlank @Pattern(regexp = "\\s*\\d{6}\\s*", message = "must be 6 digits")
                                      @Schema(description = "The buyer's 6-digit code") String code) {
    }

    /** Proof of delivery, for the seller, buyer and admin views. */
    public record DeliveryInfo(@Nullable ShipMethod method, @Nullable String carrier, @Nullable String trackingNumber,
                               @Nullable Instant expectedBy, @Nullable Instant deliveredAt, @Nullable DeliveredVia deliveredVia,
                               @Nullable @Schema(description = "Buyer only, until delivered") String code,
                               @Schema(description = "Wrong codes so far (seller and admin)") int codeAttempts,
                               boolean codeLocked,
                               @Nullable @Schema(description = "Seller only, right after shipping or asking for a new one: "
                                       + "the rider link's path (/deliver/<token>). Shown once") String riderLinkPath) {
    }

    public record QuoteResponse(long priceKobo, long serviceFeeKobo, long totalKobo, int feeVersion) {

        static QuoteResponse of(FeeCalculator.Quote q) {
            return new QuoteResponse(q.price().kobo(), q.serviceFee().kobo(), q.total().kobo(), q.version());
        }
    }

    public record DeliveryView(String name, String phone, String address, String city, String state, @Nullable String note) {
    }

    public record RefundView(@Nullable RefundKind kind, long amountKobo, Order.RefundState status,
                             @Nullable Instant requestedAt, @Nullable Instant refundedAt) {
    }

    public record EventView(@Nullable OrderStatus from, OrderStatus to, String actor, @Nullable String reason, Instant at) {
    }

    public record OrderItemView(UUID listingId, String title, @Nullable String coverUrl, int quantity, long unitPriceKobo,
                                long priceKobo) {
    }

    /** The payment an order shares with other sellers' orders (it came from a cart). */
    public record SharedCheckout(UUID id, long orders, long totalKobo) {
    }

    /** One payment and its orders. {@code checkoutUrl} is null if Paystack couldn't be reached yet (POST …/pay). */
    public record CheckoutView(UUID id, long totalKobo, @Nullable String checkoutUrl, List<OrderView> orders) {
    }

    /**
     * One order, for its buyer or its seller. An order with several {@code items} has a summed-up
     * {@code title} ("Jacket + 2 more"), {@code quantity} 1 and {@code unitPriceKobo} = price. {@code delivery} is shown to the seller only once paid.
     * {@code paymentHeld}: the amount paid did not match; an admin is reviewing.
     */
    public record OrderView(UUID id, String ref, OrderStatus status, UUID listingId, String title,
                            @Nullable String coverUrl, int quantity, long unitPriceKobo, long priceKobo,
                            long serviceFeeKobo, long totalKobo, UUID vendorId, String storeName,
                            @Nullable String checkoutUrl, boolean paymentHeld, @Nullable DeliveryView delivery,
                            Instant createdAt, Instant expiresAt, @Nullable Instant paidAt, @Nullable Instant shipBy,
                            @Nullable Instant graceUntil, @Nullable Instant shippedAt, @Nullable String trackingNote,
                            @Nullable Instant autoReleaseAt, @Nullable Instant completedAt, @Nullable RefundView refund,
                            @Nullable String closeReason, DeliveryInfo shipping, List<OrderItemView> items,
                            @Nullable @Schema(description = "Buyer only") SharedCheckout sharedCheckout) {
    }

    public record OrderList(List<OrderView> items) {
    }

    /** One page of a "load more" list; {@code nextCursor} is null on the last page. */
    public record OrderPage(List<OrderView> items, @Nullable String nextCursor) {
    }

    /** Seller dashboard: counts by what needs doing, and sales. */
    public record SellerOrderSummary(long toShip, long overdue, long inTransit, long disputed, long completed,
                                     long awaitingPayment, long salesLast30DaysKobo) {
    }

    public record AdminOrderView(OrderView order, UUID buyerId, @Nullable String buyerEmail, @Nullable String buyerIp, long paidAmountKobo,
                                 long paystackFeeKobo, @Nullable String paymentFlag, List<EventView> history) {
    }

    static EventView event(OrderHistory.Entry e) {
        return new EventView(e.from(), e.to(), e.actorType().name().toLowerCase(), e.reason(), e.at());
    }
}
