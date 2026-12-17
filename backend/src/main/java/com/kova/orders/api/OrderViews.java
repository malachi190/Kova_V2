package com.kova.orders.api;

import com.kova.catalog.api.Catalog;
import com.kova.orders.api.OrderDtos.DeliveryView;
import com.kova.orders.api.OrderDtos.OrderView;
import com.kova.orders.api.OrderDtos.RefundView;
import com.kova.orders.domain.DeliveryAddress;
import com.kova.orders.domain.Order;
import com.kova.orders.domain.OrderStatus;
import com.kova.vendor.api.VendorDirectory;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** Builds {@link OrderView}s with the cover photo and store name looked up in one go. */
@Component
class OrderViews {

    private final Catalog catalog;
    private final VendorDirectory vendors;

    OrderViews(Catalog catalog, VendorDirectory vendors) {
        this.catalog = catalog;
        this.vendors = vendors;
    }

    OrderView one(Order o, boolean forSeller) {
        return many(List.of(o), forSeller).getFirst();
    }

    List<OrderView> many(Collection<Order> orders, boolean forSeller) {
        Map<UUID, String> covers = catalog.coverImages(orders.stream().map(Order::listingId).distinct().toList());
        Map<UUID, String> stores = orders.stream().map(Order::vendorId).distinct()
                .collect(Collectors.toMap(id -> id, id -> vendors.find(id).map(v -> v.storeName()).orElse("Kova seller")));
        return orders.stream().map(o -> view(o, covers.get(o.listingId()), stores.get(o.vendorId()), forSeller)).toList();
    }

    static OrderView view(Order o, String cover, String store, boolean forSeller) {
        boolean showAddress = !forSeller || (o.paidAt() != null && o.status() != OrderStatus.PENDING_PAYMENT);
        DeliveryAddress d = o.delivery();
        RefundView refund = o.refundStatus() == null ? null : new RefundView(o.refundKind(),
                o.refundAmount() == null ? 0 : o.refundAmount(), o.refundStatus(), o.refundRequestedAt(), o.refundedAt());
        return new OrderView(o.id(), o.ref(), o.status(), o.listingId(), o.title(), cover, o.quantity(),
                o.unitPrice().kobo(), o.price().kobo(), o.serviceFee().kobo(), o.total().kobo(), o.vendorId(), store,
                forSeller ? null : o.checkoutUrl(), o.paymentFlag() != null,
                showAddress ? new DeliveryView(d.name(), d.phone(), d.address(), d.city(), d.state(), d.note()) : null,
                o.createdAt(), o.expiresAt(), o.paidAt(), o.shipBy(), o.graceUntil(), o.shippedAt(), o.trackingNote(),
                o.autoReleaseAt(), o.completedAt(), refund, o.closeReason());
    }
}
