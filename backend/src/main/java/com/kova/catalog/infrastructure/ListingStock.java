package com.kova.catalog.infrastructure;

import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Stock changes from orders, each one atomic SQL statement (SYSTEM.md §9.1). The row lock taken by the
 * UPDATE serialises racing buyers: whoever comes second sees the reduced stock.
 */
@Component
public class ListingStock {

    private final JdbcClient jdbc;

    ListingStock(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** @return false if the listing is not ACTIVE or has fewer than {@code quantity} left */
    public boolean reserve(UUID listingId, int quantity) {
        return jdbc.sql("""
                        UPDATE listings
                        SET stock = stock - :q,
                            status = CASE WHEN stock - :q = 0 THEN 'SOLD_OUT' ELSE status END,
                            version = version + 1
                        WHERE id = :id AND status = 'ACTIVE' AND stock >= :q
                        """)
                .param("q", quantity)
                .param("id", listingId)
                .update() == 1;
    }

    /** Gives stock back (order expired or cancelled before shipping). A sold-out listing goes live again. */
    public void release(UUID listingId, int quantity) {
        jdbc.sql("""
                        UPDATE listings
                        SET stock = stock + :q,
                            status = CASE WHEN status = 'SOLD_OUT' THEN 'ACTIVE' ELSE status END,
                            version = version + 1
                        WHERE id = :id
                        """)
                .param("q", quantity)
                .param("id", listingId)
                .update();
    }
}
