package com.kova.reviews.infrastructure;

import com.kova.shared.id.UuidV7;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Reviews of completed orders. */
@Component
public class ReviewStore {

    public record Review(UUID id, UUID orderId, UUID buyerId, UUID vendorId, String itemTitle, String reviewerName, int rating,
                         @Nullable String comment, Instant createdAt, @Nullable String reply, @Nullable Instant repliedAt,
                         @Nullable Instant hiddenAt, @Nullable String hiddenReason) {
    }

    /** Visible reviews: how many, their sum, and how many of each star (index 0 = one star). */
    public record Ratings(int count, int sum, List<Integer> stars) {
    }

    private final JdbcClient jdbc;

    ReviewStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Review> byOrder(UUID orderId) {
        return jdbc.sql("SELECT * FROM reviews WHERE order_id = :id").param("id", orderId).query(ReviewStore::map).optional();
    }

    public Optional<Review> byId(UUID id) {
        return jdbc.sql("SELECT * FROM reviews WHERE id = :id").param("id", id).query(ReviewStore::map).optional();
    }

    /** @return false if this order already has a review (two taps at once) */
    public boolean add(Review r) {
        return jdbc.sql("""
                        INSERT INTO reviews (id, order_id, buyer_id, vendor_id, item_title, reviewer_name, rating, comment, created_at, updated_at)
                        VALUES (:id, :order, :buyer, :vendor, :item, :name, :rating, :comment, :now, :now)
                        ON CONFLICT (order_id) DO NOTHING
                        """)
                .param("id", r.id()).param("order", r.orderId()).param("buyer", r.buyerId()).param("vendor", r.vendorId())
                .param("item", r.itemTitle()).param("name", r.reviewerName()).param("rating", r.rating())
                .param("comment", r.comment()).param("now", utc(r.createdAt())).update() == 1;
    }

    public static UUID newId() {
        return UuidV7.generate();
    }

    public void edit(UUID id, int rating, @Nullable String comment, Instant now) {
        jdbc.sql("UPDATE reviews SET rating = :rating, comment = :comment, updated_at = :now WHERE id = :id")
                .param("rating", rating).param("comment", comment).param("now", utc(now)).param("id", id).update();
    }

    /** @return false if the seller already replied */
    public boolean reply(UUID id, String text, Instant now) {
        return jdbc.sql("UPDATE reviews SET reply = :text, replied_at = :now WHERE id = :id AND reply IS NULL")
                .param("text", text).param("now", utc(now)).param("id", id).update() == 1;
    }

    /** @param reason null shows it again */
    public void hide(UUID id, @Nullable String reason, Instant now) {
        jdbc.sql("UPDATE reviews SET hidden_reason = :reason, hidden_at = CASE WHEN :hide THEN :now END WHERE id = :id")
                .param("reason", reason).param("hide", reason != null).param("now", utc(now)).param("id", id).update();
    }

    /** Visible reviews of a seller, newest first, after a (created_at, id) cursor. */
    public List<Review> page(UUID vendorId, @Nullable Instant afterTime, @Nullable UUID afterId, int limit) {
        boolean paged = afterTime != null && afterId != null;
        JdbcClient.StatementSpec q = jdbc.sql("SELECT * FROM reviews WHERE vendor_id = :vendor AND hidden_at IS NULL"
                        + (paged ? " AND (created_at, id) < (:time, :id)" : "") + " ORDER BY created_at DESC, id DESC LIMIT :limit")
                .param("vendor", vendorId).param("limit", limit);
        if (paged) {
            q = q.param("time", utc(afterTime)).param("id", afterId);
        }
        return q.query(ReviewStore::map).list();
    }

    /** Visible reviews since {@code since} (null = ever). */
    public Ratings ratings(UUID vendorId, @Nullable Instant since) {
        int[] stars = new int[5];
        jdbc.sql("SELECT rating, count(*) AS n FROM reviews WHERE vendor_id = :vendor AND hidden_at IS NULL AND created_at >= :since GROUP BY rating")
                .param("vendor", vendorId).param("since", utc(since == null ? Instant.EPOCH : since))
                .query((rs, n) -> stars[rs.getInt("rating") - 1] = rs.getInt("n")).list();
        int count = 0;
        int sum = 0;
        for (int i = 0; i < 5; i++) {
            count += stars[i];
            sum += stars[i] * (i + 1);
        }
        return new Ratings(count, sum, java.util.Arrays.stream(stars).boxed().toList());
    }

    private static Review map(ResultSet rs, int n) throws SQLException {
        return new Review(rs.getObject("id", UUID.class), rs.getObject("order_id", UUID.class), rs.getObject("buyer_id", UUID.class),
                rs.getObject("vendor_id", UUID.class), rs.getString("item_title"), rs.getString("reviewer_name"), rs.getInt("rating"),
                rs.getString("comment"), rs.getTimestamp("created_at").toInstant(), rs.getString("reply"),
                instant(rs.getTimestamp("replied_at")), instant(rs.getTimestamp("hidden_at")), rs.getString("hidden_reason"));
    }

    private static @Nullable Instant instant(@Nullable Timestamp t) {
        return t == null ? null : t.toInstant();
    }

    static OffsetDateTime utc(Instant t) {
        return t.atOffset(ZoneOffset.UTC);
    }
}
