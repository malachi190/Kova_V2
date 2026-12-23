package com.kova.orders.infrastructure;

import com.kova.orders.domain.OrderItem;
import com.kova.shared.money.Money;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** {@code order_items}: written once at placement, never changed. */
@Component
public class OrderItems {

    private record Row(UUID orderId, OrderItem item) {
    }

    private final JdbcClient jdbc;

    OrderItems(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(UUID orderId, List<OrderItem> items) {
        for (int i = 0; i < items.size(); i++) {
            OrderItem item = items.get(i);
            jdbc.sql("""
                            INSERT INTO order_items (order_id, position, listing_id, title, unit_price, quantity, price)
                            VALUES (:order, :position, :listing, :title, :unitPrice, :quantity, :price)
                            """)
                    .param("order", orderId).param("position", i).param("listing", item.listingId())
                    .param("title", item.title()).param("unitPrice", item.unitPrice().kobo())
                    .param("quantity", item.quantity()).param("price", item.price().kobo()).update();
        }
    }

    public List<OrderItem> of(UUID orderId) {
        return of(List.of(orderId)).getOrDefault(orderId, List.of());
    }

    /** The lines of several orders in one query. */
    public Map<UUID, List<OrderItem>> of(Collection<UUID> orderIds) {
        if (orderIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, List<OrderItem>> byOrder = new LinkedHashMap<>();
        jdbc.sql("""
                        SELECT order_id, listing_id, title, unit_price, quantity FROM order_items
                        WHERE order_id IN (:ids) ORDER BY order_id, position
                        """)
                .param("ids", orderIds)
                .query((rs, i) -> new Row(rs.getObject(1, UUID.class), new OrderItem(rs.getObject(2, UUID.class),
                        rs.getString(3), Money.ofKobo(rs.getLong(4)), rs.getInt(5))))
                .list().forEach(r -> byOrder.computeIfAbsent(r.orderId(), k -> new java.util.ArrayList<>()).add(r.item()));
        return byOrder;
    }
}
