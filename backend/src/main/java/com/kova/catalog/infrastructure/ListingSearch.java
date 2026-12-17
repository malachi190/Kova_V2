package com.kova.catalog.infrastructure;

import com.kova.catalog.domain.Category;
import com.kova.catalog.domain.ItemCondition;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
 *   <li>Offset pages: search results are browsed a few pages deep, so keyset paging isn't worth it.</li>
 * </ul>
 */
@Component
public class ListingSearch {

    public enum Sort { RELEVANCE, NEWEST, PRICE_LOW, PRICE_HIGH }

    public record Query(@Nullable String text, @Nullable Category category, @Nullable Long minKobo,
                        @Nullable Long maxKobo, @Nullable ItemCondition condition, @Nullable String state, Sort sort,
                        int page, int size) {
    }

    public record Result(List<UUID> ids, long total) {
    }

    private final JdbcClient jdbc;

    ListingSearch(JdbcClient jdbc) {
        this.jdbc = jdbc;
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
        if (q.category() != null) {
            where.append(" AND category = :category");
            params.put("category", q.category().name());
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

        Sort sort = q.sort() == Sort.RELEVANCE && !hasText ? Sort.NEWEST : q.sort();
        String order = switch (sort) {
            case RELEVANCE -> "ts_rank(search_vector, websearch_to_tsquery('english', :q)) + word_similarity(:q, title) DESC";
            case NEWEST -> "published_at DESC";
            case PRICE_LOW -> "price ASC";
            case PRICE_HIGH -> "price DESC";
        };

        long total = jdbc.sql("SELECT count(*) FROM listings WHERE " + where).params(params).query(Long.class).single();
        Map<String, Object> page = new HashMap<>(params);
        page.put("limit", q.size());
        page.put("offset", q.page() * q.size());
        List<UUID> ids = jdbc.sql("SELECT id FROM listings WHERE " + where
                        + " ORDER BY (status = 'SOLD_OUT'), " + order + ", published_at DESC, id DESC LIMIT :limit OFFSET :offset")
                .params(page).query(UUID.class).list();
        return new Result(new ArrayList<>(ids), total);
    }

    /** Live (buyable) listings per category, for the home page tiles. */
    public Map<Category, Long> liveCounts() {
        Map<Category, Long> counts = new EnumMap<>(Category.class);
        jdbc.sql("SELECT category, count(*) FROM listings WHERE status = 'ACTIVE' GROUP BY category")
                .query((rs, i) -> counts.put(Category.valueOf(rs.getString(1)), rs.getLong(2))).list();
        return counts;
    }
}
