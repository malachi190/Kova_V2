package com.kova.catalog.infrastructure;

import com.kova.catalog.domain.ReportReason;
import com.kova.shared.id.UuidV7;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Reports buyers make about listings. */
@Component
public class ListingReports {

    public record Report(UUID listingId, ReportReason reason, @Nullable String note, Instant createdAt) {
    }

    private final JdbcClient jdbc;

    ListingReports(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Does nothing if this person already has an open report on the listing. */
    public void add(UUID listingId, UUID reporterId, ReportReason reason, @Nullable String note, Instant now) {
        jdbc.sql("""
                        INSERT INTO listing_reports (id, listing_id, reporter_id, reason, note, created_at)
                        VALUES (:id, :listing, :reporter, :reason, :note, :now)
                        ON CONFLICT (listing_id, reporter_id) WHERE status = 'OPEN' DO NOTHING
                        """)
                .param("id", UuidV7.generate())
                .param("listing", listingId)
                .param("reporter", reporterId)
                .param("reason", reason.name())
                .param("note", note)
                .param("now", now.atOffset(ZoneOffset.UTC))
                .update();
    }

    /** Listings with open reports, the longest-waiting first. */
    public List<UUID> reportedListings(int limit) {
        return jdbc.sql("""
                        SELECT r.listing_id FROM listing_reports r JOIN listings l ON l.id = r.listing_id
                        WHERE r.status = 'OPEN' AND l.status <> 'REMOVED'
                        GROUP BY r.listing_id ORDER BY min(r.created_at), r.listing_id LIMIT :limit
                        """)
                .param("limit", limit)
                .query(UUID.class)
                .list();
    }

    /** Oldest first. {@code openOnly} false = resolved ones too. */
    public List<Report> of(Collection<UUID> listingIds, boolean openOnly) {
        if (listingIds.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("SELECT listing_id, reason, note, created_at FROM listing_reports WHERE listing_id IN (:ids)"
                        + (openOnly ? " AND status = 'OPEN'" : "") + " ORDER BY created_at, id")
                .param("ids", listingIds)
                .query((rs, n) -> new Report(rs.getObject("listing_id", UUID.class), ReportReason.valueOf(rs.getString("reason")),
                        rs.getString("note"), rs.getTimestamp("created_at").toInstant()))
                .list();
    }

    /** Closes every open report on the listing. @return how many */
    public int close(UUID listingId, boolean upheld, UUID adminId, Instant now) {
        return jdbc.sql("""
                        UPDATE listing_reports SET status = :status, resolved_at = :now, resolved_by = :admin
                        WHERE listing_id = :listing AND status = 'OPEN'
                        """)
                .param("status", upheld ? "UPHELD" : "DISMISSED")
                .param("now", now.atOffset(ZoneOffset.UTC))
                .param("admin", adminId)
                .param("listing", listingId)
                .update();
    }
}
