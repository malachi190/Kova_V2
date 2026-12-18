package com.kova.orders.application;

import com.kova.orders.api.OrderEvents;
import com.kova.orders.domain.Actor;
import com.kova.orders.domain.Order;
import com.kova.orders.domain.OrderStatus;
import com.kova.orders.domain.RefundKind;
import com.kova.orders.infrastructure.OrderHistory;
import com.kova.orders.infrastructure.OrderRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Timer work for the scheduled jobs (SYSTEM.md §7). Each sweep finds due orders, then handles each in
 * its own transaction: lock it ({@code SKIP LOCKED}: skip it if a user is acting on it right now),
 * re-check that it is still due, act. Returns how many orders it changed.
 */
@Service
public class OrderSweeper {

    static final int BATCH = 100;
    private static final Logger log = LoggerFactory.getLogger(OrderSweeper.class);

    private final OrderRepository orders;
    private final OrderHistory history;
    private final OrderService orderService;
    private final RefundService refunds;
    private final OrderProperties props;
    private final TransactionTemplate tx;
    private final Clock clock;

    OrderSweeper(OrderRepository orders, OrderHistory history, OrderService orderService, RefundService refunds,
                 OrderProperties props, TransactionTemplate tx, Clock clock) {
        this.orders = orders;
        this.history = history;
        this.orderService = orderService;
        this.refunds = refunds;
        this.props = props;
        this.tx = tx;
        this.clock = clock;
    }

    /** Unpaid for 30 min → EXPIRED, stock back. Orders with a flagged payment wait for an admin. */
    public int expireCheckouts() {
        Instant now = clock.instant();
        return each(orders.dueToExpire(now, BATCH),
                o -> o.status() == OrderStatus.PENDING_PAYMENT && o.paymentFlag() == null && !o.expiresAt().isAfter(now),
                o -> {
                    o.moveTo(OrderStatus.EXPIRED, now);
                    o.closed("Not paid in time");
                    orderService.releaseStock(o);
                    history.record(o.id(), OrderStatus.PENDING_PAYMENT, OrderStatus.EXPIRED, Actor.SYSTEM, "Not paid in time", now);
                    orderService.publish(OrderEvents.EXPIRED, o, null);
                });
    }

    /** PAID past ship_by → SHIP_OVERDUE: seller warned, buyer told, 24 h grace starts. */
    public int markShipOverdue() {
        Instant now = clock.instant();
        return each(orders.dueShipOverdue(now, BATCH),
                o -> o.status() == OrderStatus.PAID && !o.shipBy().isAfter(now),
                o -> {
                    o.moveTo(OrderStatus.SHIP_OVERDUE, now);
                    history.record(o.id(), OrderStatus.PAID, OrderStatus.SHIP_OVERDUE, Actor.SYSTEM, "Ship-by date passed", now);
                    orderService.publish(OrderEvents.SHIP_OVERDUE, o, null);
                });
    }

    /** SHIP_OVERDUE past the grace period → automatic refund; Kova's side, so all but Paystack's fee. */
    public int refundAfterGrace() {
        Instant now = clock.instant();
        return each(orders.dueGraceExpired(now, BATCH),
                o -> o.status() == OrderStatus.SHIP_OVERDUE && !o.graceUntil().isAfter(now),
                o -> orderService.startRefund(o, RefundKind.FULL_MINUS_PROVIDER_FEE, "The seller didn't ship in time",
                        Actor.SYSTEM, true));
    }

    /**
     * Money releases (SYSTEM.md §9.4): DELIVERED past its 24h check window, or SHIPPED and never confirmed past
     * expected date + 3 days. No dispute in either case (a dispute moves the order out of these states).
     */
    public int autoRelease() {
        Instant now = clock.instant();
        return each(orders.dueAutoRelease(now, BATCH),
                o -> (o.status() == OrderStatus.SHIPPED || o.status() == OrderStatus.DELIVERED) && !o.autoReleaseAt().isAfter(now),
                o -> orderService.complete(o, o.status() == OrderStatus.DELIVERED
                        ? "Released after the 24h check window" : "Released: delivery wasn't confirmed and no problem was reported", Actor.SYSTEM));
    }

    /** "Ship soon" to sellers; "got it?" to buyers on the expected date; "accept or report" near the check window's end. Once each. */
    public int sendReminders() {
        Instant now = clock.instant();
        Instant soon = now.plus(props.reminderBefore());
        int ship = each(orders.dueShipReminder(now, soon, BATCH),
                o -> o.status() == OrderStatus.PAID && o.shipReminderAt() == null,
                o -> {
                    o.shipReminderSent(now);
                    orderService.publish(OrderEvents.SHIP_REMINDER, o, null);
                });
        int confirm = each(orders.dueConfirmReminder(now, BATCH),
                o -> o.status() == OrderStatus.SHIPPED && o.confirmReminderAt() == null,
                o -> {
                    o.confirmReminderSent(now);
                    orderService.publish(OrderEvents.CONFIRM_REMINDER, o, null);
                });
        int check = each(orders.dueCheckReminder(now, now.plus(props.checkReminderBefore()), BATCH),
                o -> o.status() == OrderStatus.DELIVERED && o.checkReminderAt() == null,
                o -> {
                    o.checkReminderSent(now);
                    orderService.publish(OrderEvents.CHECK_REMINDER, o, null);
                });
        return ship + confirm + check;
    }

    /** Refunds still pending after a while: ask Paystack (webhooks can be lost, and never reach a laptop). */
    public int checkStuckRefunds() {
        List<UUID> due = orders.refundsToCheck(clock.instant().minus(props.refundCheckAfter()), BATCH);
        int checked = 0;
        for (UUID id : due) {
            try {
                refunds.check(id);
                checked++;
            } catch (RuntimeException e) {
                log.warn("Refund check for {} failed, will retry: {}", id, e.getMessage());
            }
        }
        return checked;
    }

    private int each(List<UUID> ids, Predicate<Order> stillDue, java.util.function.Consumer<Order> action) {
        int done = 0;
        for (UUID id : ids) {
            Boolean changed = tx.execute(s -> {
                Order o = orders.lockIfFree(id).orElse(null);
                if (o == null || !stillDue.test(o)) {
                    return false;
                }
                action.accept(o);
                return true;
            });
            if (Boolean.TRUE.equals(changed)) {
                done++;
            }
        }
        return done;
    }
}
