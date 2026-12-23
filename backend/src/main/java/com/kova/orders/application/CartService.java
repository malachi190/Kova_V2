package com.kova.orders.application;

import com.kova.catalog.api.Catalog;
import com.kova.catalog.api.Catalog.ListingSnapshot;
import com.kova.orders.domain.DeliveryAddress;
import com.kova.orders.domain.FeeCalculator;
import com.kova.orders.domain.Order;
import com.kova.orders.infrastructure.CartItems;
import com.kova.shared.error.KovaException;
import com.kova.shared.money.Money;
import com.kova.shared.ratelimit.RateLimiter;
import com.kova.shared.web.ClientInfo;
import com.kova.vendor.api.VendorDirectory;
import com.kova.vendor.api.VendorDirectory.VendorSummary;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * A signed-in user's cart (SYSTEM.md §9.1). It holds listing ids and quantities only: prices, stock and fees
 * are worked out each time it is read, per seller, exactly as if each seller's part were bought alone
 * (owner decision 2026-12-18). Nothing is reserved until checkout.
 */
@Service
public class CartService {

    static final int MAX_LINES = 30;

    /** Not {@link #ok()} when fewer are left than asked for. */
    public record Item(ListingSnapshot listing, int quantity) {

        public Money price() {
            return listing.price().times(quantity);
        }

        public boolean ok() {
            return listing.available() >= quantity;
        }
    }

    /** One seller's part: becomes one order. {@code quote} is null when nothing in it can be bought. */
    public record SellerPart(UUID vendorId, String storeName, List<Item> items, FeeCalculator.@Nullable Quote quote,
                             @Nullable String problem) {
    }

    public record Cart(List<SellerPart> sellers) {

        public Money total() {
            return sellers.stream().map(SellerPart::quote).filter(java.util.Objects::nonNull)
                    .map(FeeCalculator.Quote::total).reduce(Money.ZERO, Money::plus);
        }

        public int units() {
            return sellers.stream().flatMap(s -> s.items().stream()).mapToInt(Item::quantity).sum();
        }

        /** Everything in it can be bought as it stands. */
        public boolean ready() {
            return !sellers.isEmpty() && sellers.stream().allMatch(s -> s.problem() == null && s.items().stream().allMatch(Item::ok));
        }
    }

    private final CartItems items;
    private final Catalog catalog;
    private final VendorDirectory vendors;
    private final OrderService orders;
    private final OrderProperties props;
    private final RateLimiter rateLimiter;
    private final TransactionTemplate tx;
    private final Clock clock;

    CartService(CartItems items, Catalog catalog, VendorDirectory vendors, OrderService orders, OrderProperties props,
                RateLimiter rateLimiter, TransactionTemplate tx, Clock clock) {
        this.items = items;
        this.catalog = catalog;
        this.vendors = vendors;
        this.orders = orders;
        this.props = props;
        this.rateLimiter = rateLimiter;
        this.tx = tx;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Cart of(UUID userId) {
        return build(items.of(userId));
    }

    /** Adds a listing, or changes how many of it. */
    @Transactional
    public Cart put(UUID userId, UUID listingId, int quantity) {
        ListingSnapshot listing = catalog.find(listingId)
                .orElseThrow(() -> KovaException.notFound("LISTING_NOT_FOUND", "That listing does not exist."));
        if (vendors.findByUserId(userId).map(v -> v.id().equals(listing.vendorId())).orElse(false)) {
            throw KovaException.unprocessable("OWN_LISTING", "You can't buy your own listing.");
        }
        if (listing.available() < quantity) {
            throw KovaException.conflict("OUT_OF_STOCK", listing.available() == 0
                    ? "This item is sold out or no longer available." : "Only " + listing.available() + " left.");
        }
        List<CartItems.Line> now = items.of(userId);
        if (now.size() >= MAX_LINES && now.stream().noneMatch(l -> l.listingId().equals(listingId))) {
            throw KovaException.conflict("CART_FULL", "Your cart can hold " + MAX_LINES + " different items. Check out or remove one first.");
        }
        items.put(userId, listingId, quantity, clock.instant());
        return of(userId);
    }

    @Transactional
    public Cart remove(UUID userId, UUID listingId) {
        items.remove(userId, listingId);
        return of(userId);
    }

    /**
     * Turns the cart into one order per seller under one payment, and empties it, in one transaction.
     *
     * @param expectedTotal what the buyer was shown. If a price or anything else changed since, nothing is
     *                      placed and they are asked to look again.
     */
    public List<Order> checkout(UUID userId, DeliveryAddress address, long expectedTotal, ClientInfo client) {
        rateLimiter.check("checkout", userId.toString());
        List<Order> placed = tx.execute(s -> {
            Cart cart = build(items.lock(userId));
            if (cart.sellers().isEmpty()) {
                throw KovaException.conflict("CART_EMPTY", "Your cart is empty.");
            }
            if (!cart.ready() || cart.total().kobo() != expectedTotal) {
                throw changed();
            }
            List<Order> created = orders.create(userId, cart.sellers().stream().flatMap(p -> p.items().stream())
                    .map(i -> new OrderService.Line(i.listing().id(), i.quantity())).toList(), address, client);
            if (OrderService.total(created).kobo() != expectedTotal) {
                throw changed(); // a price changed in between: undo it all
            }
            items.clear(userId);
            return created;
        });
        return orders.withCheckout(placed, userId);
    }

    private static KovaException changed() {
        return KovaException.conflict("CART_CHANGED", "Something in your cart changed. Check it and try again.");
    }

    private Cart build(List<CartItems.Line> lines) {
        Map<UUID, ListingSnapshot> listings = catalog.findAll(lines.stream().map(CartItems.Line::listingId).toList());
        Map<UUID, List<Item>> bySeller = new LinkedHashMap<>();
        for (CartItems.Line line : lines) {
            ListingSnapshot l = listings.get(line.listingId());
            if (l != null) {
                bySeller.computeIfAbsent(l.vendorId(), k -> new ArrayList<>()).add(new Item(l, line.quantity()));
            }
        }
        return new Cart(bySeller.entrySet().stream().map(e -> part(e.getKey(), e.getValue())).toList());
    }

    private SellerPart part(UUID vendorId, List<Item> all) {
        VendorSummary vendor = vendors.find(vendorId).orElseThrow();
        Money price = all.stream().filter(Item::ok).map(Item::price).reduce(Money.ZERO, Money::plus);
        String problem = vendor.newTier() && price.kobo() > props.newVendorMaxOrder()
                ? vendor.storeName() + " is a new seller and can take orders up to " + Money.ofKobo(props.newVendorMaxOrder())
                        + ". Remove something to continue." : null;
        return new SellerPart(vendorId, vendor.storeName(), all, price.isZero() ? null : FeeCalculator.quote(price), problem);
    }
}
