package com.kova.orders.api;

import com.kova.orders.api.OrderDtos.AdminOrderView;
import com.kova.orders.api.OrderDtos.OrderList;
import com.kova.orders.api.OrderDtos.RequiredReasonRequest;
import com.kova.orders.application.OrderAdminService;
import com.kova.orders.domain.Order;
import com.kova.orders.domain.OrderStatus;
import com.kova.shared.security.CurrentUser;
import com.kova.identity.api.UserDirectory;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/orders")
@SecurityRequirement(name = "bearer")
@Tag(name = "Admin: orders", description = "Held payments, failed refunds, order history.")
class AdminOrderController {

    private final OrderAdminService admin;
    private final OrderViews views;
    private final UserDirectory users;

    AdminOrderController(OrderAdminService admin, OrderViews views, UserDirectory users) {
        this.admin = admin;
        this.views = views;
        this.users = users;
    }

    @GetMapping
    OrderList list(@RequestParam(required = false) @Nullable List<OrderStatus> status) {
        return new OrderList(views.many(admin.list(status == null ? List.of() : status, 200), false));
    }

    @GetMapping("/held-payments")
    @Operation(summary = "Payments whose amount did not match the order. They need a decision.")
    OrderList heldPayments() {
        return new OrderList(views.many(admin.heldPayments(), false));
    }

    @GetMapping("/{id}")
    AdminOrderView get(@PathVariable UUID id) {
        return adminView(admin.get(id));
    }

    @PostMapping("/{id}/refund-held-payment")
    @Operation(summary = "Refund exactly what the buyer paid and close the order.")
    AdminOrderView refundHeldPayment(@PathVariable UUID id, @Valid @RequestBody RequiredReasonRequest request) {
        return adminView(admin.refundHeldPayment(id, CurrentUser.id(), request.reason()));
    }

    @PostMapping("/{id}/retry-refund")
    @Operation(summary = "Ask Paystack again for a refund that failed.")
    AdminOrderView retryRefund(@PathVariable UUID id) {
        return adminView(admin.retryRefund(id, CurrentUser.id()));
    }

    private AdminOrderView adminView(Order o) {
        return new AdminOrderView(views.one(o, false), o.buyerId(),
                users.find(o.buyerId()).map(UserDirectory.UserSummary::email).orElse(null), null, o.paidAmount(), o.paystackFee(),
                o.paymentFlag() == null ? null : o.paymentFlag().name(),
                admin.history(o.id()).stream().map(OrderDtos::event).toList());
    }
}
