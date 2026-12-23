package com.kova.reviews.infrastructure;

import com.kova.reviews.domain.TrustScore;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** The stored trust record of each seller. */
@Component
public class TrustRecords {

    public record Stored(TrustScore score, boolean trusted) {
    }

    private final JdbcClient jdbc;

    TrustRecords(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** One recount per seller at a time, so an older count never overwrites a newer one. Held to the end of the transaction. */
    public void lock(UUID vendorId) {
        jdbc.sql("SELECT pg_advisory_xact_lock(hashtextextended('trust:' || :id, 0))").param("id", vendorId.toString())
                .query((rs, n) -> 1).list();
    }

    public Optional<Stored> find(UUID vendorId) {
        return jdbc.sql("SELECT * FROM vendor_trust WHERE vendor_id = :id").param("id", vendorId)
                .query((rs, n) -> new Stored(new TrustScore(rs.getInt("completed"), rs.getInt("shipped"), rs.getInt("shipped_on_time"),
                        rs.getInt("not_shipped"), rs.getInt("disputes_lost"), rs.getInt("reviews"), rs.getInt("rating_sum")),
                        rs.getBoolean("trusted")))
                .optional();
    }

    public List<UUID> all() {
        return jdbc.sql("SELECT vendor_id FROM vendor_trust").query(UUID.class).list();
    }

    public void save(UUID vendorId, TrustScore t, Instant now) {
        jdbc.sql("""
                        INSERT INTO vendor_trust (vendor_id, completed, shipped, shipped_on_time, not_shipped, disputes_lost, reviews,
                                                  rating_sum, score, trusted, updated_at)
                        VALUES (:id, :completed, :shipped, :onTime, :notShipped, :lost, :reviews, :sum, :score, :trusted, :now)
                        ON CONFLICT (vendor_id) DO UPDATE SET completed = excluded.completed, shipped = excluded.shipped,
                            shipped_on_time = excluded.shipped_on_time, not_shipped = excluded.not_shipped,
                            disputes_lost = excluded.disputes_lost, reviews = excluded.reviews, rating_sum = excluded.rating_sum,
                            score = excluded.score, trusted = excluded.trusted, updated_at = excluded.updated_at
                        """)
                .param("id", vendorId).param("completed", t.completed()).param("shipped", t.shipped())
                .param("onTime", t.shippedOnTime()).param("notShipped", t.notShipped()).param("lost", t.disputesLost())
                .param("reviews", t.reviews()).param("sum", t.ratingSum()).param("score", t.score()).param("trusted", t.trusted())
                .param("now", ReviewStore.utc(now)).update();
    }
}
