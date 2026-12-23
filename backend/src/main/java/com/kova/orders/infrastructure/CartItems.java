package com.kova.orders.infrastructure;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** {@code cart_items}: listing and quantity only; titles, prices and stock are always read live. */
@Component
public class CartItems {

    public record Line(UUID listingId, int quantity) {
    }

    private final JdbcClient jdbc;

    CartItems(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** In the order they were added. */
    public List<Line> of(UUID userId) {
        return jdbc.sql("SELECT listing_id, quantity FROM cart_items WHERE user_id = :user ORDER BY added_at, listing_id")
                .param("user", userId)
                .query((rs, i) -> new Line(rs.getObject(1, UUID.class), rs.getInt(2))).list();
    }

    public void put(UUID userId, UUID listingId, int quantity, Instant now) {
        jdbc.sql("""
                        INSERT INTO cart_items (user_id, listing_id, quantity, added_at) VALUES (:user, :listing, :q, :now)
                        ON CONFLICT (user_id, listing_id) DO UPDATE SET quantity = :q
                        """)
                .param("user", userId).param("listing", listingId).param("q", quantity)
                .param("now", Timestamp.from(now)).update();
    }

    public void remove(UUID userId, UUID listingId) {
        jdbc.sql("DELETE FROM cart_items WHERE user_id = :user AND listing_id = :listing")
                .param("user", userId).param("listing", listingId).update();
    }

    /** Locks the cart until the transaction ends: of two checkouts at once, the second finds it empty. */
    public List<Line> lock(UUID userId) {
        return jdbc.sql("SELECT listing_id, quantity FROM cart_items WHERE user_id = :user ORDER BY added_at, listing_id FOR UPDATE")
                .param("user", userId)
                .query((rs, i) -> new Line(rs.getObject(1, UUID.class), rs.getInt(2))).list();
    }

    public void clear(UUID userId) {
        jdbc.sql("DELETE FROM cart_items WHERE user_id = :user").param("user", userId).update();
    }
}
