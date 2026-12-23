package com.kova.orders.api;

import com.kova.catalog.api.Catalog;
import com.kova.orders.api.OrderDtos.CheckoutView;
import com.kova.orders.api.OrderDtos.DeliveryInfo;
import com.kova.orders.api.OrderDtos.DeliveryView;
import com.kova.orders.api.OrderDtos.OrderItemView;
import com.kova.orders.api.OrderDtos.OrderView;
import com.kova.orders.api.OrderDtos.RefundView;
import com.kova.orders.api.OrderDtos.SharedCheckout;
import com.kova.orders.application.DeliveryService;
import com.kova.orders.domain.DeliveryAddress;
import com.kova.orders.domain.Order;
import com.kova.orders.domain.OrderItem;
import com.kova.orders.domain.OrderStatus;
import com.kova.orders.infrastructure.OrderItems;
import com.kova.orders.infrastructure.OrderRepository;
import com.kova.vendor.api.VendorDirectory;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Builds {@link OrderView}s with the cover photo and store name looked up in one go. */
@Component
class OrderViews {

    private final Catalog catalog;
    private final VendorDirectory vendors;
    private final DeliveryService delivery;
    private final OrderItems orderItems;
    private final OrderRepository orders;

    OrderViews(Catalog catalog, VendorDirectory vendors, DeliveryService delivery, OrderItems orderItems,
               OrderRepository orders) {
        this.orderItems = orderItems;
        this.orders = orders;
        this.delivery = delivery;
        this.catalog = catalog;
        this.vendors = vendors;
    }

    /** Who is looking decides what they see: only the buyer sees the delivery code; sellers see the address once paid. */
    enum Viewer { BUYER, SELLER, ADMIN }

    OrderView one(Order o, Viewer viewer) {
        return one(o, viewer, null);
    }

    /** {@code riderToken}: a fresh rider link token to show the seller once. */
    OrderView one(Order o, Viewer viewer, @Nullable String riderToken) {
        OrderView v = many(List.of(o), viewer).getFirst();
        if (riderToken == null) {
            return v;
        }
        DeliveryInfo d = v.shipping();
        return new OrderView(v.id(), v.ref(), v.status(), v.listingId(), v.title(), v.coverUrl(), v.quantity(), v.unitPriceKobo(),
                v.priceKobo(), v.serviceFeeKobo(), v.totalKobo(), v.vendorId(), v.storeName(), v.checkoutUrl(), v.paymentHeld(),
                v.delivery(), v.createdAt(), v.expiresAt(), v.paidAt(), v.shipBy(), v.graceUntil(), v.shippedAt(), v.trackingNote(),
                v.autoReleaseAt(), v.completedAt(), v.refund(), v.closeReason(),
                new DeliveryInfo(d.method(), d.carrier(), d.trackingNumber(), d.expectedBy(), d.deliveredAt(), d.deliveredVia(),
                        d.code(), d.codeAttempts(), d.codeLocked(), "/deliver/" + riderToken), v.items(), v.sharedCheckout());
    }

    List<OrderView> many(Collection<Order> orders, Viewer viewer) {
        Map<UUID, List<OrderItem>> items = orderItems.of(orders.stream().map(Order::id).toList());
        Map<UUID, String> covers = catalog.coverImages(items.values().stream().flatMap(List::stream)
                .map(OrderItem::listingId).distinct().toList());
        Map<UUID, SharedCheckout> shared = viewer == Viewer.BUYER ? sharedCheckouts(orders) : Map.of();
        Map<UUID, String> stores = orders.stream().map(Order::vendorId).distinct()
                .collect(Collectors.toMap(id -> id, id -> vendors.find(id).map(v -> v.storeName()).orElse("Kova seller")));
        return orders.stream().map(o -> view(o, items.getOrDefault(o.id(), List.of()), covers, stores.get(o.vendorId()),
                shared.get(o.checkoutId()), viewer)).toList();
    }

    CheckoutView checkout(List<Order> group) {
        return new CheckoutView(group.getFirst().checkoutId(), group.stream().mapToLong(o -> o.total().kobo()).sum(),
                group.getFirst().checkoutUrl(), many(group, Viewer.BUYER));
    }

    private Map<UUID, SharedCheckout> sharedCheckouts(Collection<Order> list) {
        List<UUID> ids = list.stream().filter(Order::sharedCheckout).map(Order::checkoutId).distinct().toList();
        return ids.isEmpty() ? Map.of() : orders.checkoutTotals(ids).stream()
                .collect(Collectors.toMap(t -> t.getCheckoutId(), t -> new SharedCheckout(t.getCheckoutId(), t.getOrders(), t.getTotal())));
    }

    private OrderView view(Order o, List<OrderItem> items, Map<UUID, String> covers, String store,
                           @Nullable SharedCheckout shared, Viewer viewer) {
        boolean forSeller = viewer == Viewer.SELLER;
        boolean showAddress = !forSeller || (o.paidAt() != null && o.status() != OrderStatus.PENDING_PAYMENT);
        DeliveryAddress d = o.delivery();
        RefundView refund = o.refundStatus() == null ? null : new RefundView(o.refundKind(),
                o.refundAmount() == null ? 0 : o.refundAmount(), o.refundStatus(), o.refundRequestedAt(), o.refundedAt());
        return new OrderView(o.id(), o.ref(), o.status(), o.listingId(), o.title(), covers.get(o.listingId()), o.quantity(),
                o.unitPrice().kobo(), o.price().kobo(), o.serviceFee().kobo(), o.total().kobo(), o.vendorId(), store,
                forSeller ? null : o.checkoutUrl(), o.paymentFlag() != null,
                showAddress ? new DeliveryView(d.name(), d.phone(), d.address(), d.city(), d.state(), d.note()) : null,
                o.createdAt(), o.expiresAt(), o.paidAt(), o.shipBy(), o.graceUntil(), o.shippedAt(), o.trackingNote(),
                o.autoReleaseAt(), o.completedAt(), refund, o.closeReason(),
                new DeliveryInfo(o.shipMethod(), o.carrier(), o.trackingNumber(), o.expectedBy(), o.deliveredAt(), o.deliveredVia(),
                        viewer == Viewer.BUYER ? delivery.codeForBuyer(o) : null,
                        viewer == Viewer.BUYER ? 0 : o.codeAttempts(), o.codeLocked(), null),
                items.stream().map(i -> new OrderItemView(i.listingId(), i.title(), covers.get(i.listingId()), i.quantity(),
                        i.unitPrice().kobo(), i.price().kobo())).toList(), shared);
    }
}
