package com.kova.orders.application;

import com.kova.identity.api.UserDirectory;
import com.kova.orders.domain.Order;
import com.kova.orders.domain.OrderStatus;
import com.kova.orders.infrastructure.OrderRepository;
import com.kova.orders.infrastructure.OrderSearch;
import com.kova.shared.web.Cursor;
import com.kova.vendor.api.VendorDirectory;
import java.time.Instant;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * "Load more" order lists with search, for admins (every order) and sellers (their own).
 * <ul>
 *   <li>Search looks in the item title, the delivery name and the order number. Admins can also
 *       type a buyer's email (exact) or part of a store name.</li>
 *   <li>Pages are newest first and continue from a cursor (created_at + id of the last order).</li>
 * </ul>
 */
@Service
public class OrderLists {

    public static final int DEFAULT_PAGE = 50;
    public static final int MAX_PAGE = 100;

    public record Page(List<Order> items, @Nullable String nextCursor) {
    }

    private final OrderSearch search;
    private final OrderRepository orders;
    private final UserDirectory users;
    private final VendorDirectory vendors;

    OrderLists(OrderSearch search, OrderRepository orders, UserDirectory users, VendorDirectory vendors) {
        this.search = search;
        this.orders = orders;
        this.users = users;
        this.vendors = vendors;
    }

    @Transactional(readOnly = true)
    public Page admin(Collection<OrderStatus> statuses, @Nullable String q, @Nullable String cursor, int limit) {
        String text = blankToNull(q);
        UUID buyer = text != null && text.contains("@") ? users.findByEmail(text).map(UserDirectory.UserSummary::id).orElse(null) : null;
        List<UUID> stores = text != null && text.length() >= 2 ? vendors.idsByStoreName(text, 50) : List.of();
        return page(null, statuses, text, buyer, stores, cursor, limit);
    }

    @Transactional(readOnly = true)
    public Page seller(UUID vendorId, Collection<OrderStatus> statuses, @Nullable String q, @Nullable String cursor, int limit) {
        return page(vendorId, statuses, blankToNull(q), null, List.of(), cursor, limit);
    }

    private Page page(@Nullable UUID vendorId, Collection<OrderStatus> statuses, @Nullable String text,
                      @Nullable UUID buyer, List<UUID> stores, @Nullable String cursor, int limit) {
        if (text != null && text.length() > 100) {
            throw com.kova.shared.error.KovaException.badRequest("QUERY_TOO_LONG", "Keep the search under 100 characters.");
        }
        int size = Math.clamp(limit, 1, MAX_PAGE);
        Instant afterTime = null;
        UUID afterId = null;
        String[] parts = Cursor.decode(cursor, 2);
        if (parts != null) {
            try {
                afterTime = Instant.parse(parts[0]);
                afterId = UUID.fromString(parts[1]);
            } catch (RuntimeException e) {
                throw Cursor.badCursor();
            }
        }
        var wanted = statuses.isEmpty() ? EnumSet.allOf(OrderStatus.class) : EnumSet.copyOf(statuses);
        List<UUID> ids = search.ids(new OrderSearch.Query(vendorId, wanted, text, buyer, stores, afterTime, afterId, size));
        boolean more = ids.size() > size;
        List<UUID> pageIds = more ? ids.subList(0, size) : ids;

        Map<UUID, Order> found = new HashMap<>();
        orders.findAllById(pageIds).forEach(o -> found.put(o.id(), o));
        List<Order> items = pageIds.stream().map(found::get).filter(Objects::nonNull).toList();
        String next = more && !items.isEmpty() ? Cursor.encode(items.getLast().createdAt(), items.getLast().id()) : null;
        return new Page(items, next);
    }

    private static @Nullable String blankToNull(@Nullable String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }
}
