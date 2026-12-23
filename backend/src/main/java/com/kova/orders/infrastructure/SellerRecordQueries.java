package com.kova.orders.infrastructure;

import com.kova.orders.api.SellerRecords;
import com.kova.orders.application.OrderService;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
class SellerRecordQueries implements SellerRecords {

    private final JdbcClient jdbc;

    SellerRecordQueries(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public SellerRecord of(UUID vendorId, Instant since) {
        return jdbc.sql("""
                        SELECT count(*) FILTER (WHERE status = 'COMPLETED') AS completed,
                               count(*) FILTER (WHERE shipped_at IS NOT NULL) AS shipped,
                               count(*) FILTER (WHERE shipped_at <= ship_by) AS on_time,
                               count(*) FILTER (WHERE shipped_at IS NULL AND refund_requested_at IS NOT NULL
                                   AND (refund_requested_at > ship_by OR close_reason LIKE :sellerCancelled)) AS not_shipped
                        FROM orders WHERE vendor_id = :vendor AND paid_at >= :since
                        """)
                .param("sellerCancelled", OrderService.CANCELLED_BY_SELLER + "%")
                .param("vendor", vendorId)
                .param("since", since.atOffset(ZoneOffset.UTC))
                .query((rs, n) -> new SellerRecord(rs.getInt("completed"), rs.getInt("shipped"), rs.getInt("on_time"),
                        rs.getInt("not_shipped")))
                .single();
    }
}
