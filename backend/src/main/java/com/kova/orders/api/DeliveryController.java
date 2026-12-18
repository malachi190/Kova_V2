package com.kova.orders.api;

import com.kova.orders.api.OrderDtos.DeliveryCodeRequest;
import com.kova.orders.application.DeliveryService;
import com.kova.orders.application.DeliveryService.RiderView;
import com.kova.orders.domain.Order;
import com.kova.shared.ratelimit.RateLimit;
import com.kova.vendor.api.VendorDirectory;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The rider link (SYSTEM.md §9.4): no sign-in, the token in the path is the key. It shows only what the rider
 * needs to hand over the right parcel, and works only while the order is on its way. Marking it delivered also
 * needs the buyer's code. Rate-limited per IP, and 5 wrong codes lock code entry for the order.
 */
@RestController
@RequestMapping("/api/v1/deliveries")
@Tag(name = "Deliveries", description = "The rider link: enter the buyer's code on handover. No sign-in.")
class DeliveryController {

    private final DeliveryService delivery;
    private final VendorDirectory vendors;

    DeliveryController(DeliveryService delivery, VendorDirectory vendors) {
        this.delivery = delivery;
        this.vendors = vendors;
    }

    @GetMapping("/{token}")
    @RateLimit("delivery-link")
    @Operation(summary = "The order this rider link is for. LINK_NOT_FOUND once delivered or replaced.")
    RiderView get(@PathVariable String token) {
        Order o = delivery.orderForToken(token);
        return DeliveryService.riderView(o, store(o));
    }

    @PostMapping("/{token}/confirm")
    @RateLimit("delivery-code")
    @Operation(summary = "Enter the buyer's 6-digit code: marks the order delivered. WRONG_CODE / CODE_LOCKED.")
    RiderView confirm(@PathVariable String token, @Valid @RequestBody DeliveryCodeRequest request) {
        Order o = delivery.confirmByRider(token, request.code());
        return DeliveryService.riderView(o, store(o));
    }

    private String store(Order o) {
        return vendors.find(o.vendorId()).map(VendorDirectory.VendorSummary::storeName).orElse("Kova seller");
    }
}
