package com.kova.orders.api;

import com.kova.orders.api.OrderDtos.OrderList;
import com.kova.orders.api.OrderDtos.OrderView;
import com.kova.orders.api.OrderDtos.PlaceOrderRequest;
import com.kova.orders.api.OrderDtos.QuoteResponse;
import com.kova.orders.api.OrderDtos.ReasonRequest;
import com.kova.orders.application.DeliveryService;
import com.kova.orders.application.OrderService;
import com.kova.orders.domain.Order;
import com.kova.orders.infrastructure.OrderRepository;
import com.kova.shared.security.CurrentUser;
import com.kova.shared.web.ClientInfo;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Buying. Any signed-in user can buy (sellers too, just not their own listings).
 * Flow: place → go to {@code checkoutUrl} (Paystack) → come back → {@code verify-payment} → PAID.
 */
@RestController
@RequestMapping("/api/v1/orders")
@Tag(name = "Orders", description = "Buy now, pay, track, confirm delivery.")
class OrderController {

    private final OrderService orders;
    private final OrderRepository repository;
    private final OrderViews views;
    private final DeliveryService delivery;

    OrderController(OrderService orders, OrderRepository repository, OrderViews views, DeliveryService delivery) {
        this.delivery = delivery;
        this.orders = orders;
        this.repository = repository;
        this.views = views;
    }

    @GetMapping("/quote")
    @Operation(summary = "Price, service fee and total for a quantity of a listing. Public.")
    QuoteResponse quote(@RequestParam UUID listingId, @RequestParam(defaultValue = "1") int quantity) {
        return QuoteResponse.of(orders.quote(listingId, Math.clamp(quantity, 1, 10)));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @SecurityRequirement(name = "bearer")
    @Operation(summary = "Buy now: reserves stock for 30 minutes and returns the Paystack checkoutUrl.")
    OrderView place(@Valid @RequestBody PlaceOrderRequest request) {
        Order o = orders.place(CurrentUser.id(), request.listingId(), request.quantity(), request.delivery().toAddress(),
                ClientInfo.current());
        return views.one(o, OrderViews.Viewer.BUYER);
    }

    @GetMapping
    @SecurityRequirement(name = "bearer")
    @Operation(summary = "Your purchases, newest first.")
    OrderList mine() {
        return new OrderList(views.many(repository.findByBuyerIdOrderByCreatedAtDesc(CurrentUser.id(), Limit.of(100)), OrderViews.Viewer.BUYER));
    }

    @GetMapping("/{id}")
    @SecurityRequirement(name = "bearer")
    @Operation(summary = "One order, for its buyer or its seller.")
    OrderView get(@PathVariable UUID id) {
        UUID user = CurrentUser.id();
        Order o = orders.forParticipant(id, user);
        return views.one(o, o.buyerId().equals(user) ? OrderViews.Viewer.BUYER : OrderViews.Viewer.SELLER);
    }

    @PostMapping("/{id}/checkout")
    @SecurityRequirement(name = "bearer")
    @Operation(summary = "The Paystack checkout page again (same order, same reference).")
    OrderView checkout(@PathVariable UUID id) {
        return views.one(orders.startCheckout(id, CurrentUser.id()), OrderViews.Viewer.BUYER);
    }

    @PostMapping("/{id}/verify-payment")
    @SecurityRequirement(name = "bearer")
    @Operation(summary = "After Paystack sends you back: Kova asks Paystack and marks the order paid. Safe to repeat.")
    OrderView verifyPayment(@PathVariable UUID id) {
        orders.forBuyer(id, CurrentUser.id());
        return views.one(orders.confirmPayment(id), OrderViews.Viewer.BUYER);
    }

    @PostMapping("/{id}/cancel")
    @SecurityRequirement(name = "bearer")
    @Operation(summary = "Before payment: cancel. After payment, before shipping: cancel and get the price back.")
    OrderView cancel(@PathVariable UUID id, @Valid @RequestBody(required = false) ReasonRequest request) {
        return views.one(orders.cancelByBuyer(id, CurrentUser.id(), request == null ? null : request.reason()), OrderViews.Viewer.BUYER);
    }

    @PostMapping("/{id}/received")
    @Operation(summary = "\"I've received it\" (for couriers and waybills): marks it delivered and starts the 24h check window.")
    OrderView received(@PathVariable UUID id) {
        return views.one(delivery.receivedByBuyer(id, CurrentUser.id()), OrderViews.Viewer.BUYER);
    }

    @PostMapping("/{id}/confirm")
    @SecurityRequirement(name = "bearer")
    @Operation(summary = "I got it: releases the money to the seller.")
    OrderView confirm(@PathVariable UUID id) {
        return views.one(orders.confirmDelivery(id, CurrentUser.id()), OrderViews.Viewer.BUYER);
    }
}
