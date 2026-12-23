package com.kova.orders.api;

import com.kova.orders.api.OrderDtos.CheckoutView;
import com.kova.orders.application.OrderService;
import com.kova.shared.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** One payment and the orders it covers. Only its buyer can see it. */
@RestController
@RequestMapping("/api/v1/checkouts")
@Tag(name = "Cart", description = "Buy from several sellers with one payment. Each seller's part becomes its own order.")
@SecurityRequirement(name = "bearer")
class CheckoutController {

    private final OrderService orders;
    private final OrderViews views;

    CheckoutController(OrderService orders, OrderViews views) {
        this.orders = orders;
        this.views = views;
    }

    @GetMapping("/{id}")
    CheckoutView get(@PathVariable UUID id) {
        return views.checkout(orders.checkoutForBuyer(id, CurrentUser.id()));
    }

    @PostMapping("/{id}/pay")
    @Operation(summary = "The Paystack page again (same payment, same amount).")
    CheckoutView pay(@PathVariable UUID id) {
        UUID user = CurrentUser.id();
        orders.startCheckout(orders.checkoutForBuyer(id, user).getFirst().id(), user);
        return get(id);
    }

    @PostMapping("/{id}/verify-payment")
    @Operation(summary = "After Paystack sends you back: Kova asks Paystack and marks every order paid. Safe to repeat.")
    CheckoutView verifyPayment(@PathVariable UUID id) {
        orders.checkoutForBuyer(id, CurrentUser.id());
        return views.checkout(orders.confirmCheckout(id));
    }
}
