package com.kova.orders.domain;

import com.kova.shared.money.Money;
import java.util.UUID;

/** One line of an order, copied from the listing at placement. */
public record OrderItem(UUID listingId, String title, Money unitPrice, int quantity) {

    public Money price() {
        return unitPrice.times(quantity);
    }
}
