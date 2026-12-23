package com.kova.catalog.infrastructure;

import com.kova.catalog.domain.ItemCondition;
import com.kova.shared.web.Cursor;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Search over live listings with explicit SQL (filters vary, so the WHERE clause is built from the
 * ones given; values are always bound parameters, never pasted in).
 * <ul>
 *   <li>Words: full-text match on title + description ({@code websearch_to_tsquery}: quotes and -minus
 *       work like a search engine) <b>or</b> a close match to a word in the title, for typos
 *       ({@code pg_trgm} word similarity {@code <%}: "jaket" finds "Denim jacket").</li>
 *   <li>Relevance = text rank + word similarity. Sold-out listings sort after available ones.</li>
 *   <li>"Load more" with no page cap: Newest and price sorts continue right after the last listing shown
 *       (keyset); Best match continues by position (offset), since its score isn't stored.</li>
 * </ul>
 */
@Component
public class ListingSearch {

    public enum Sort { RELEVANCE, NEWEST, PRICE_LOW, PRICE_HIGH }

    public record Query(@Nullable String text, @Nullable Set<UUID> categoryIds, @Nullable Long minKobo,
                        @Nullable Long maxKobo, @Nullable ItemCondition condition, @Nullable String state, Sort sort,
                        @Nullable String cursor, int size,
                        @Nullable UUID vendorId) {
    }

    /** @param total only on the first page (null after); @param nextCursor null on the last page */
    public record Result(List<UUID> ids, @Nullable Long total, @Nullable String nextCursor) {
    }

    private final JdbcClient jdbc;

    ListingSearch(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** How many listings a store has for sale (sold out ones not counted). */
    public long liveCount(UUID vendorId) {
        return jdbc.sql("SELECT count(*) FROM listings WHERE vendor_id = :vendor AND status = 'ACTIVE'")
                .param("vendor", vendorId).query(Long.class).single();
    }

    /** How close a typo must be to a title word (0–1). pg_trgm's default 0.6 misses "samsng" (0.57). */
    static final String TYPO_THRESHOLD = "0.4";

    @Transactional(readOnly = true)
    public Result search(Query q) {
        StringBuilder where = new StringBuilder("status IN ('ACTIVE', 'SOLD_OUT')");
        Map<String, Object> params = new HashMap<>();
        boolean hasText = q.text() != null && !q.text().isBlank();
        if (hasText) {
            // For this transaction only, so the trigram index still serves the <% operator.
            jdbc.sql("SELECT set_config('pg_trgm.word_similarity_threshold', :t, true)").param("t", TYPO_THRESHOLD)
                    .query(String.class).single();
            where.append(" AND (search_vector @@ websearch_to_tsquery('english', :q) OR :q <% title)");
            params.put("q", q.text().trim());
        }
        if (q.categoryIds() != null) {
            where.append(" AND category_id IN (:categories)");
            params.put("categories", q.categoryIds());
        }
        if (q.minKobo() != null) {
            where.append(" AND price >= :min");
            params.put("min", q.minKobo());
        }
        if (q.maxKobo() != null) {
            where.append(" AND price <= :max");
            params.put("max", q.maxKobo());
        }
        if (q.condition() != null) {
            where.append(" AND condition = :condition");
            params.put("condition", q.condition().name());
        }
        if (q.state() != null && !q.state().isBlank()) {
            where.append(" AND state = :state");
            params.put("state", q.state().trim());
        }

        if (q.vendorId() != null) {
            where.append(" AND vendor_id = :vendor");
            params.put("vendor", q.vendorId());
        }

        Sort sort = q.sort() == Sort.RELEVANCE && !hasText ? Sort.NEWEST : q.sort();
        Long total = q.cursor() == null
                ? jdbc.sql("SELECT count(*) FROM listings WHERE " + where).params(params).query(Long.class).single()
                : null;

        Map<String, Object> page = new HashMap<>(params);
        page.put("limit", q.size() + 1);
        String[] after = Cursor.decode(q.cursor(), 4);
        if (after != null && !after[0].equals(kind(sort))) {
            throw Cursor.badCursor(); // the sort changed: start again
        }
        List<Row> rows;
        if (sort == Sort.RELEVANCE) {
            // Ranked by score, which isn't stored, so later pages continue by position (OFFSET).
            long offset = after == null ? 0 : parseLong(after[2]);
            page.put("offset", offset);
            rows = jdbc.sql("SELECT id, status = 'SOLD_OUT' AS sold_out, 0 AS k FROM listings WHERE " + where
                            + " ORDER BY sold_out, ts_rank(search_vector, websearch_to_tsquery('english', :q))"
                            + " + word_similarity(:q, title) DESC, published_at DESC, id DESC LIMIT :limit OFFSET :offset")
                    .params(page).query((rs, i) -> new Row(rs.getObject(1, UUID.class), rs.getBoolean(2), null)).list();
            String next = rows.size() > q.size() ? Cursor.encode(kind(sort), "-", offset + q.size(), "-") : null;
            return new Result(ids(rows, q.size()), total, next);
        }

        // Keyset: sold out last, then the sort key, then id; continue right after the last row shown.
        String key = sort == Sort.NEWEST ? "published_at" : "price";
        boolean desc = sort != Sort.PRICE_LOW;
        if (after != null) {
            try {
                page.put("afterSoldOut", Boolean.parseBoolean(after[1]));
                page.put("afterKey", sort == Sort.NEWEST ? Instant.parse(after[2]).atOffset(ZoneOffset.UTC) : Long.parseLong(after[2]));
                page.put("afterId", UUID.fromString(after[3]));
            } catch (RuntimeException e) {
                throw Cursor.badCursor();
            }
            String soldOut = "(status = 'SOLD_OUT')";
            where.append(" AND (" + soldOut + " > :afterSoldOut OR (" + soldOut + " = :afterSoldOut AND (" + key
                    + (desc ? " < " : " > ") + ":afterKey OR (" + key + " = :afterKey AND id < :afterId))))");
        }
        rows = jdbc.sql("SELECT id, status = 'SOLD_OUT' AS sold_out, " + key + " AS k FROM listings WHERE " + where
                        + " ORDER BY sold_out, " + key + (desc ? " DESC" : " ASC") + ", id DESC LIMIT :limit")
                .params(page)
                .query((rs, i) -> new Row(rs.getObject(1, UUID.class), rs.getBoolean(2),
                        sort == Sort.NEWEST ? rs.getObject(3, OffsetDateTime.class).toInstant().toString() : String.valueOf(rs.getLong(3))))
                .list();
        String next = null;
        if (rows.size() > q.size()) {
            Row last = rows.get(q.size() - 1);
            next = Cursor.encode(kind(sort), last.soldOut(), last.key(), last.id());
        }
        return new Result(ids(rows, q.size()), total, next);
    }

    private record Row(UUID id, boolean soldOut, @Nullable String key) {
    }

    private static List<UUID> ids(List<Row> rows, int size) {
        return rows.stream().limit(size).map(Row::id).toList();
    }

    private static String kind(Sort sort) {
        return sort.name().substring(0, 2);
    }

    private static long parseLong(String s) {
        try {
            long n = Long.parseLong(s);
            if (n >= 0) {
                return n;
            }
        } catch (NumberFormatException e) {
            // fall through
        }
        throw Cursor.badCursor();
    }

    /** Live (buyable) listings per category id, for the home page tiles and menus. */
    public Map<UUID, Long> liveCounts() {
        Map<UUID, Long> counts = new HashMap<>();
        jdbc.sql("SELECT category_id, count(*) FROM listings WHERE status = 'ACTIVE' GROUP BY category_id")
                .query((rs, i) -> counts.put(rs.getObject(1, UUID.class), rs.getLong(2))).list();
        return counts;
    }
}
