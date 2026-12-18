package com.kova.orders.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import org.jspecify.annotations.Nullable;

@Embeddable
public record DeliveryAddress(
        @Column(name = "delivery_name") String name,
        @Column(name = "delivery_phone") String phone,
        @Column(name = "delivery_address") String address,
        @Column(name = "delivery_city") String city,
        @Column(name = "delivery_state") String state,
        @Column(name = "delivery_note") @Nullable String note) {
}
