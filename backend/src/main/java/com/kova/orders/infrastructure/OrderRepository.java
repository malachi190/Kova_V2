package com.kova.orders.infrastructure;

import com.kova.orders.domain.Order;
import com.kova.orders.domain.OrderStatus;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface OrderRepository extends JpaRepository<Order, UUID> {

    /** Row lock for any change: users, consumers and jobs take turns on one order. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM Order o WHERE o.id = :id")
    Optional<Order> lock(UUID id);

    /**
     * Every order of one payment, locked. Always in id order, so two of these never wait for each other.
     * Don't load any of them earlier in the same transaction: Hibernate would hand back the old copy.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM Order o WHERE o.checkoutId = :checkoutId ORDER BY o.id")
    List<Order> lockCheckout(UUID checkoutId);

    List<Order> findByCheckoutIdOrderById(UUID checkoutId);

    /** The id only, so the order itself isn't loaded before it is locked. */
    @Query("SELECT o.checkoutId FROM Order o WHERE o.id = :id")
    Optional<UUID> checkoutIdOf(UUID id);

    interface CheckoutTotal {
        UUID getCheckoutId();
        long getOrders();
        long getTotal();
    }

    @Query("SELECT o.checkoutId AS checkoutId, count(o) AS orders, sum(o.total) AS total FROM Order o WHERE o.checkoutId IN :ids GROUP BY o.checkoutId")
    List<CheckoutTotal> checkoutTotals(Collection<UUID> ids);

    /** Jobs: lock it unless someone else is working on it right now (then it is picked up next run). */
    @Query(value = "SELECT * FROM orders WHERE id = :id FOR UPDATE SKIP LOCKED", nativeQuery = true)
    Optional<Order> lockIfFree(UUID id);

    Optional<Order> findByRiderTokenHash(String riderTokenHash);

    List<Order> findByBuyerIdOrderByCreatedAtDesc(UUID buyerId, Limit limit);

    /** Wrong amounts still waiting for an admin, whether or not the order has closed since. */
    List<Order> findByPaymentFlagIsNotNullAndRefundStatusIsNullOrderByUpdatedAtDesc(Limit limit);

    /** Vendor limits (SYSTEM.md §11.2): escrow + unpaid orders still open. */
    @Query("""
            SELECT coalesce(sum(o.price), 0) FROM Order o
            WHERE o.vendorId = :vendorId
              AND (o.status IN (com.kova.orders.domain.OrderStatus.PAID, com.kova.orders.domain.OrderStatus.SHIP_OVERDUE,
                                com.kova.orders.domain.OrderStatus.SHIPPED, com.kova.orders.domain.OrderStatus.DELIVERED,
                                com.kova.orders.domain.OrderStatus.DISPUTED)
                   OR (o.status = com.kova.orders.domain.OrderStatus.PENDING_PAYMENT AND o.expiresAt > :now))
            """)
    long openExposure(UUID vendorId, Instant now);

    // ---- due work for the sweeper jobs (ids only; each is then locked and re-checked) ------------

    @Query(value = "SELECT id FROM orders WHERE status = 'PENDING_PAYMENT' AND payment_flag IS NULL AND expires_at <= :now ORDER BY expires_at LIMIT :n", nativeQuery = true)
    List<UUID> dueToExpire(Instant now, int n);

    @Query(value = "SELECT id FROM orders WHERE status = 'PAID' AND ship_by <= :now ORDER BY ship_by LIMIT :n", nativeQuery = true)
    List<UUID> dueShipOverdue(Instant now, int n);

    @Query(value = "SELECT id FROM orders WHERE status = 'SHIP_OVERDUE' AND grace_until <= :now ORDER BY grace_until LIMIT :n", nativeQuery = true)
    List<UUID> dueGraceExpired(Instant now, int n);

    @Query(value = "SELECT id FROM orders WHERE status IN ('SHIPPED', 'DELIVERED') AND auto_release_at <= :now ORDER BY auto_release_at LIMIT :n", nativeQuery = true)
    List<UUID> dueAutoRelease(Instant now, int n);

    @Query(value = "SELECT id FROM orders WHERE status = 'PAID' AND ship_reminder_at IS NULL AND ship_by <= :soon AND ship_by > :now LIMIT :n", nativeQuery = true)
    List<UUID> dueShipReminder(Instant now, Instant soon, int n);

    /** On its way: "got it?" on the expected date (older orders without one: a day before release). */
    @Query(value = "SELECT id FROM orders WHERE status = 'SHIPPED' AND confirm_reminder_at IS NULL"
            + " AND coalesce(expected_by, auto_release_at - interval '24 hours') <= :now AND auto_release_at > :now LIMIT :n", nativeQuery = true)
    List<UUID> dueConfirmReminder(Instant now, int n);

    /** Delivered: "accept or report a problem" a few hours before the check window ends. */
    @Query(value = "SELECT id FROM orders WHERE status = 'DELIVERED' AND check_reminder_at IS NULL"
            + " AND auto_release_at <= :soon AND auto_release_at > :now LIMIT :n", nativeQuery = true)
    List<UUID> dueCheckReminder(Instant now, Instant soon, int n);

    /** Refunds asked for and not settled for a while: ask Paystack (stuck-refund job). */
    @Query(value = "SELECT id FROM orders WHERE refund_status = 'PENDING' AND refund_requested_at <= :before ORDER BY refund_requested_at LIMIT :n", nativeQuery = true)
    List<UUID> refundsToCheck(Instant before, int n);

    /** Σ prices of orders whose money is in escrow (ledger invariant). */
    @Query(value = "SELECT coalesce(sum(price), 0) FROM orders WHERE status IN ('PAID', 'SHIP_OVERDUE', 'SHIPPED', 'DELIVERED', 'DISPUTED', 'REFUNDING')", nativeQuery = true)
    long escrowTotal();

    @Query(value = "SELECT coalesce(sum(price), 0) FROM orders WHERE vendor_id = :vendorId AND status IN ('PAID', 'SHIP_OVERDUE', 'SHIPPED', 'DELIVERED', 'DISPUTED', 'REFUNDING')", nativeQuery = true)
    long escrowTotal(UUID vendorId);

    @Query(value = "SELECT status, count(*) FROM orders WHERE vendor_id = :vendorId GROUP BY status", nativeQuery = true)
    List<Object[]> countByStatus(UUID vendorId);

    @Query(value = "SELECT coalesce(sum(price), 0) FROM orders WHERE vendor_id = :vendorId AND status = 'COMPLETED' AND completed_at >= :since", nativeQuery = true)
    long completedSalesSince(UUID vendorId, Instant since);
}
