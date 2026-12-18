package com.kova.orders.api;

import com.kova.orders.api.OrderDtos.OrderView;
import com.kova.orders.api.OrderDtos.RequiredReasonRequest;
import com.kova.orders.api.OrderDtos.SellerOrderSummary;
import com.kova.orders.api.OrderDtos.ShipRequest;
import com.kova.orders.application.OrderService;
import com.kova.orders.domain.OrderStatus;
import com.kova.orders.infrastructure.OrderRepository;
import com.kova.shared.error.KovaException;
import com.kova.shared.security.CurrentUser;
import com.kova.vendor.api.VendorDirectory;
import com.kova.orders.application.OrderLists;
import com.kova.orders.api.OrderDtos.OrderPage;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.Clock;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The seller's side of orders: what to ship, marking shipped, cancelling. */
@RestController
@RequestMapping("/api/v1/vendor/orders")
@SecurityRequirement(name = "bearer")
@Tag(name = "Seller orders", description = "Orders for your listings.")
class SellerOrderController {

    private final OrderService orders;
    private final OrderRepository repository;
    private final VendorDirectory vendors;
    private final OrderViews views;
    private final Clock clock;
    private final OrderLists lists;

    SellerOrderController(OrderService orders, OrderRepository repository, VendorDirectory vendors, OrderViews views,
                          Clock clock, OrderLists lists) {
        this.lists = lists;
        this.orders = orders;
        this.repository = repository;
        this.vendors = vendors;
        this.views = views;
        this.clock = clock;
    }

    @GetMapping
    @Operation(summary = "Your orders, newest first, 50 a page (limit ≤ 100). Filter with ?status=PAID&status=SHIP_OVERDUE; "
            + "q = order number, item or buyer's delivery name. Continue with the returned nextCursor.")
    OrderPage list(@RequestParam(required = false) @Nullable List<OrderStatus> status,
                   @RequestParam(required = false) @Nullable String q,
                   @RequestParam(required = false) @Nullable String cursor,
                   @RequestParam(defaultValue = "50") int limit) {
        OrderLists.Page page = lists.seller(vendorId(), status == null ? List.of() : status, q, cursor, limit);
        return new OrderPage(views.many(page.items(), true), page.nextCursor());
    }

    @GetMapping("/summary")
    @Operation(summary = "Counts for the dashboard.")
    SellerOrderSummary summary() {
        UUID vendor = vendorId();
        Map<String, Long> counts = new HashMap<>();
        for (Object[] row : repository.countByStatus(vendor)) {
            counts.put((String) row[0], ((Number) row[1]).longValue());
        }
        return new SellerOrderSummary(counts.getOrDefault("PAID", 0L), counts.getOrDefault("SHIP_OVERDUE", 0L),
                counts.getOrDefault("SHIPPED", 0L), counts.getOrDefault("DISPUTED", 0L),
                counts.getOrDefault("COMPLETED", 0L), counts.getOrDefault("PENDING_PAYMENT", 0L),
                repository.completedSalesSince(vendor, clock.instant().minus(Duration.ofDays(30))));
    }

    @PostMapping("/{id}/ship")
    @Operation(summary = "Mark as shipped. Starts the buyer's confirmation window.")
    OrderView ship(@PathVariable UUID id, @Valid @RequestBody(required = false) ShipRequest request) {
        return views.one(orders.ship(id, CurrentUser.id(), request == null ? null : request.trackingNote()), true);
    }

    @PostMapping("/{id}/cancel")
    @Operation(summary = "Can't fulfil it: the buyer gets the price back.")
    OrderView cancel(@PathVariable UUID id, @Valid @RequestBody RequiredReasonRequest request) {
        return views.one(orders.cancelBySeller(id, CurrentUser.id(), request.reason()), true);
    }

    private UUID vendorId() {
        return vendors.findByUserId(CurrentUser.id()).map(VendorDirectory.VendorSummary::id)
                .orElseThrow(() -> KovaException.notFound("NO_VENDOR_PROFILE", "Create your store first."));
    }
}
