package com.kova.orders.api;

import com.kova.orders.api.OrderDtos.AddressRequest;
import com.kova.orders.api.OrderDtos.CheckoutView;
import com.kova.orders.application.CartService;
import com.kova.orders.application.CartService.Cart;
import com.kova.shared.security.CurrentUser;
import com.kova.shared.web.ClientInfo;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/cart")
@Tag(name = "Cart", description = "Buy from several sellers with one payment. Each seller's part becomes its own order.")
@SecurityRequirement(name = "bearer")
class CartController {

    record CartQuantityRequest(@Min(1) @Max(10) int quantity) {
    }

    record CartCheckoutRequest(@NotNull @Valid AddressRequest delivery,
                               @Schema(description = "The totalKobo you were shown; a different total now answers CART_CHANGED") long totalKobo) {
    }

    record CartItemView(UUID listingId, String title, @Nullable String coverUrl, long unitPriceKobo, int quantity,
                        long priceKobo, @Schema(description = "How many can be bought now (0: sold out or taken off sale)") int available) {
    }

    /** Amounts leave out items that can't be bought. */
    record CartSellerView(UUID vendorId, String storeName, List<CartItemView> items, long priceKobo, long serviceFeeKobo,
                          long totalKobo, @Nullable String problem) {
    }

    record CartView(List<CartSellerView> sellers, @Schema(description = "Items counted with their quantities") int units,
                    long priceKobo, long serviceFeeKobo, long totalKobo,
                    @Schema(description = "Can be checked out as it is") boolean ready) {

        static CartView of(Cart cart) {
            List<CartSellerView> sellers = cart.sellers().stream().map(s -> new CartSellerView(s.vendorId(), s.storeName(),
                    s.items().stream().map(i -> new CartItemView(i.listing().id(), i.listing().title(), i.listing().coverImageUrl(),
                            i.listing().price().kobo(), i.quantity(), i.price().kobo(), i.listing().available())).toList(),
                    s.quote() == null ? 0 : s.quote().price().kobo(), s.quote() == null ? 0 : s.quote().serviceFee().kobo(),
                    s.quote() == null ? 0 : s.quote().total().kobo(), s.problem())).toList();
            return new CartView(sellers, cart.units(), sellers.stream().mapToLong(CartSellerView::priceKobo).sum(),
                    sellers.stream().mapToLong(CartSellerView::serviceFeeKobo).sum(), cart.total().kobo(), cart.ready());
        }
    }

    private final CartService cart;
    private final OrderViews views;

    CartController(CartService cart, OrderViews views) {
        this.cart = cart;
        this.views = views;
    }

    @GetMapping
    @Operation(summary = "Your cart, grouped by seller, with live prices, stock and fees.")
    CartView get() {
        return CartView.of(cart.of(CurrentUser.id()));
    }

    @PutMapping("/items/{listingId}")
    @Operation(summary = "Add an item, or set how many of it. Nothing is reserved until checkout.")
    CartView put(@PathVariable UUID listingId, @Valid @RequestBody CartQuantityRequest request) {
        return CartView.of(cart.put(CurrentUser.id(), listingId, request.quantity()));
    }

    @DeleteMapping("/items/{listingId}")
    @Operation(summary = "Remove an item.")
    CartView remove(@PathVariable UUID listingId) {
        return CartView.of(cart.remove(CurrentUser.id(), listingId));
    }

    @PostMapping("/checkout")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "One order per seller, stock reserved for 30 minutes, one Paystack payment. Empties the cart.")
    CheckoutView checkout(@Valid @RequestBody CartCheckoutRequest request) {
        return views.checkout(cart.checkout(CurrentUser.id(), request.delivery().toAddress(), request.totalKobo(), ClientInfo.current()));
    }
}
