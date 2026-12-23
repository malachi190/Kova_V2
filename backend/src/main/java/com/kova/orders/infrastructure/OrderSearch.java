package com.kova.orders.infrastructure;

import com.kova.orders.domain.OrderStatus;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Order lists for admins and sellers: newest first, filtered, searched, paged by (created_at, id).
 * The WHERE clause is built from the filters given; every value is a bound parameter.
 */
@Component
public class OrderSearch {

    /**
     * @param vendorId    only this store's orders (sellers); null = all (admins)
     * @param text        words to find in the item title, delivery name or order number
     * @param alsoBuyer   also match this buyer (the text was their email)
     * @param alsoVendors also match these stores (their names contain the text)
     */
    public record Query(@Nullable UUID vendorId, Collection<OrderStatus> statuses, @Nullable String text,
                        @Nullable UUID alsoBuyer, List<UUID> alsoVendors, @Nullable Instant afterTime,
                        @Nullable UUID afterId, int limit) {
    }

    private final JdbcClient jdbc;

    OrderSearch(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Ids in list order; one more than {@code limit} when there is a next page. */
    public List<UUID> ids(Query q) {
        StringBuilder where = new StringBuilder("status IN (:statuses)");
        Map<String, Object> params = new HashMap<>();
        params.put("statuses", q.statuses().stream().map(Enum::name).toList());
        if (q.vendorId() != null) {
            where.append(" AND vendor_id = :vendor");
            params.put("vendor", q.vendorId());
        }
        if (q.text() != null && !q.text().isBlank()) {
            where.append(" AND (item_titles ILIKE :like ESCAPE '\\' OR delivery_name ILIKE :like ESCAPE '\\' OR ref ILIKE :like ESCAPE '\\'");
            params.put("like", "%" + literal(q.text().strip()) + "%");
            if (q.alsoBuyer() != null) {
                where.append(" OR buyer_id = :buyer");
                params.put("buyer", q.alsoBuyer());
            }
            if (!q.alsoVendors().isEmpty()) {
                where.append(" OR vendor_id IN (:vendors)");
                params.put("vendors", q.alsoVendors());
            }
            where.append(')');
        }
        if (q.afterTime() != null && q.afterId() != null) {
            where.append(" AND (created_at, id) < (:afterTime, :afterId)");
            params.put("afterTime", q.afterTime().atOffset(ZoneOffset.UTC));
            params.put("afterId", q.afterId());
        }
        params.put("limit", q.limit() + 1);
        return jdbc.sql("SELECT id FROM orders WHERE " + where + " ORDER BY created_at DESC, id DESC LIMIT :limit")
                .params(params).query(UUID.class).list();
    }

    /** Typed % and _ are searched for, not used as wildcards. */
    static String literal(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
