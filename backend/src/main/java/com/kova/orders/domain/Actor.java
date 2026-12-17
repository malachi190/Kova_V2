package com.kova.orders.domain;

import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Who moved an order: recorded in {@code order_events}. */
public record Actor(Type type, @Nullable UUID id) {

    public enum Type { BUYER, VENDOR, ADMIN, SYSTEM }

    public static final Actor SYSTEM = new Actor(Type.SYSTEM, null);

    public static Actor buyer(UUID userId) {
        return new Actor(Type.BUYER, userId);
    }

    public static Actor vendor(UUID userId) {
        return new Actor(Type.VENDOR, userId);
    }

    public static Actor admin(UUID userId) {
        return new Actor(Type.ADMIN, userId);
    }
}
