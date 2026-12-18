package com.kova.orders.application;

import com.kova.orders.api.OrderEvents;
import com.kova.orders.domain.Actor;
import com.kova.orders.domain.Order;
import com.kova.orders.domain.Order.DeliveredVia;
import com.kova.orders.domain.Order.ShipMethod;
import com.kova.orders.domain.OrderStatus;
import com.kova.orders.infrastructure.OrderHistory;
import com.kova.orders.infrastructure.OrderRepository;
import com.kova.shared.audit.AuditTrail;
import com.kova.shared.error.KovaException;
import com.kova.shared.web.ClientInfo;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Shipping and proof of delivery (SYSTEM.md §9.4): the seller ships with details and an expected date and gets a
 * rider link; the buyer's 6-digit code, entered on that link or by the seller, marks the order DELIVERED (or the
 * buyer taps "I've received it"); a 24h check window follows, then the money releases.
 */
@Service
public class DeliveryService {

    private static final Logger log = LoggerFactory.getLogger(DeliveryService.class);
    static final ZoneId LAGOS = ZoneId.of("Africa/Lagos");

    public record ShipDetails(@Nullable ShipMethod method, @Nullable String carrier, @Nullable String trackingNumber,
                              @Nullable String note, @Nullable LocalDate expectedBy) {
    }

    /** The order and, right after shipping or asking for a new one, the rider link token (shown once). */
    public record Shipped(Order order, @Nullable String riderToken) {
    }

    /** What the rider sees: enough to hand over the right parcel, nothing that identifies the buyer further. */
    public record RiderView(String ref, String title, int quantity, String storeName, String buyerFirstName,
                            String city, String state, OrderStatus status, boolean codeLocked) {
    }

    private final OrderRepository orders;
    private final OrderService orderService;
    private final OrderHistory history;
    private final DeliveryCodes codes;
    private final AuditTrail audit;
    private final OrderProperties props;
    private final Clock clock;

    DeliveryService(OrderRepository orders, OrderService orderService, OrderHistory history, DeliveryCodes codes,
                    AuditTrail audit, OrderProperties props, Clock clock) {
        this.orders = orders;
        this.orderService = orderService;
        this.history = history;
        this.codes = codes;
        this.audit = audit;
        this.props = props;
        this.clock = clock;
    }

    // ---- Seller ------------------------------------------------------------------------------------

    @Transactional
    public Shipped ship(UUID orderId, UUID sellerUserId, ShipDetails d) {
        Order o = orderService.lockedForSeller(orderId, sellerUserId);
        if (o.status() != OrderStatus.PAID && o.status() != OrderStatus.SHIP_OVERDUE) {
            throw KovaException.conflict("CANNOT_SHIP", "Only paid orders can be marked as shipped.");
        }
        Instant now = clock.instant();
        LocalDate today = LocalDate.ofInstant(now, LAGOS);
        LocalDate expected = d.expectedBy() == null ? today.plusDays(2) : d.expectedBy();
        if (expected.isBefore(today) || expected.isAfter(today.plusDays(props.maxTransit().toDays()))) {
            throw KovaException.badRequest("BAD_EXPECTED_DATE",
                    "Pick an expected delivery date from today to " + props.maxTransit().toDays() + " days ahead.");
        }
        ShipMethod method = d.method() == null ? ShipMethod.OWN_RIDER : d.method();
        String carrier = clean(d.carrier());
        String tracking = clean(d.trackingNumber());
        if (method == ShipMethod.COURIER && carrier == null) {
            throw KovaException.badRequest("CARRIER_REQUIRED", "Add the courier's name.");
        }
        if (method == ShipMethod.WAYBILL && tracking == null) {
            throw KovaException.badRequest("WAYBILL_REQUIRED", "Add the waybill number.");
        }
        OrderStatus from = o.status();
        codes.ensureCode(o);
        o.shipped(method, carrier, tracking, clean(d.note()), expected.atTime(LocalTime.of(23, 59, 59)).atZone(LAGOS).toInstant(),
                props.unconfirmedRelease(), now);
        String token = newRiderLink(o, now);
        history.record(o.id(), from, OrderStatus.SHIPPED, Actor.vendor(sellerUserId), describe(o), now);
        orderService.publish(OrderEvents.SHIPPED, o, null);
        return new Shipped(o, token);
    }

    /** A fresh rider link; the old one stops working (e.g. it went to the wrong person). */
    @Transactional
    public Shipped newRiderLink(UUID orderId, UUID sellerUserId) {
        Order o = orderService.lockedForSeller(orderId, sellerUserId);
        if (o.status() != OrderStatus.SHIPPED) {
            throw KovaException.conflict("NOT_SHIPPED", "Rider links work only while the order is on its way.");
        }
        String token = newRiderLink(o, clock.instant());
        audit.record("orders.rider-link-renewed", sellerUserId, "order", o.id(), null, null);
        return new Shipped(o, token);
    }

    /** The seller hands over in person and enters the buyer's code. */
    @Transactional(noRollbackFor = KovaException.class) // a wrong attempt must still be counted
    public Order confirmBySeller(UUID orderId, UUID sellerUserId, String code) {
        Order o = orderService.lockedForSeller(orderId, sellerUserId);
        return confirmWithCode(o, code, DeliveredVia.SELLER, Actor.vendor(sellerUserId));
    }

    // ---- Rider link (no sign-in) ----------------------------------------------------------------------

    @Transactional(readOnly = true)
    public RiderView riderView(String token, String storeName) {
        Order o = byToken(token);
        return riderView(o, storeName);
    }

    @Transactional(readOnly = true)
    public Order orderForToken(String token) {
        return byToken(token);
    }

    @Transactional(noRollbackFor = KovaException.class)
    public Order confirmByRider(String token, String code) {
        Order o = orders.findByRiderTokenHash(DeliveryCodes.hash(token)).flatMap(found -> orders.lock(found.id()))
                .orElseThrow(DeliveryService::linkDead);
        return confirmWithCode(o, code, DeliveredVia.RIDER_LINK, new Actor(Actor.Type.VENDOR, null));
    }

    public static RiderView riderView(Order o, String storeName) {
        String first = o.delivery().name().trim().split("\\s+")[0];
        return new RiderView(o.ref(), o.title(), o.quantity(), storeName, first, o.delivery().city(), o.delivery().state(),
                o.status(), o.codeLocked());
    }

    // ---- Buyer ----------------------------------------------------------------------------------------

    /** "I've received it": for couriers and waybills, where no one enters the code. */
    @Transactional
    public Order receivedByBuyer(UUID orderId, UUID buyerId) {
        Order o = orderService.lockedForBuyer(orderId, buyerId);
        if (o.status() != OrderStatus.SHIPPED) {
            throw KovaException.conflict("CANNOT_CONFIRM", "You can confirm delivery once the seller has shipped.");
        }
        markDelivered(o, DeliveredVia.BUYER, Actor.buyer(buyerId), "The buyer confirmed they received it");
        return o;
    }

    @Transactional(readOnly = true)
    public @Nullable String codeForBuyer(Order o) {
        boolean beforeDelivery = o.status() == OrderStatus.PAID || o.status() == OrderStatus.SHIP_OVERDUE
                || o.status() == OrderStatus.SHIPPED;
        return beforeDelivery ? codes.code(o) : null;
    }

    // ---- Admin --------------------------------------------------------------------------------------

    @Transactional
    public Order unlockCode(UUID orderId, UUID adminId) {
        Order o = orders.lock(orderId).orElseThrow(OrderService::notFound);
        Map<String, Object> before = Map.of("attempts", o.codeAttempts(), "locked", o.codeLocked());
        o.unlockCode(clock.instant());
        audit.record("orders.delivery-code-unlocked", adminId, "order", o.id(), before, Map.of("attempts", 0, "locked", false));
        return o;
    }

    // ---- Steps ----------------------------------------------------------------------------------------

    private Order confirmWithCode(Order o, String code, DeliveredVia via, Actor actor) {
        if (o.status() != OrderStatus.SHIPPED) {
            throw o.status() == OrderStatus.DELIVERED || o.status() == OrderStatus.COMPLETED
                    ? KovaException.conflict("ALREADY_DELIVERED", "This order is already marked delivered.")
                    : KovaException.conflict("NOT_SHIPPED", "This order isn't out for delivery.");
        }
        if (o.codeLocked()) {
            throw KovaException.conflict("CODE_LOCKED",
                    "Too many wrong codes. Ask the buyer to tap \"I've received it\" in Kova, or contact Kova support.");
        }
        Instant now = clock.instant();
        if (!codes.matches(o, code)) {
            boolean locked = o.wrongCode(now);
            if (locked) {
                orderService.publish(OrderEvents.DELIVERY_CODE_LOCKED, o, null);
                log.warn("ALERT delivery code locked for order {} after {} wrong attempts (last via {}, ip {})",
                        o.ref(), o.codeAttempts(), via, ClientInfo.current().ip());
                throw KovaException.conflict("CODE_LOCKED",
                        "Too many wrong codes. Ask the buyer to tap \"I've received it\" in Kova, or contact Kova support.");
            }
            int left = Order.MAX_CODE_ATTEMPTS - o.codeAttempts();
            throw KovaException.unprocessable("WRONG_CODE",
                    "That code isn't right. " + left + (left == 1 ? " try" : " tries") + " left. Check the code with the buyer.");
        }
        ClientInfo client = ClientInfo.current();
        markDelivered(o, via, actor, "Delivery code entered " + (via == DeliveredVia.RIDER_LINK ? "on the rider link" : "by the seller")
                + " (ip " + client.ip() + ", " + abbreviate(client.userAgent()) + ")");
        return o;
    }

    private void markDelivered(Order o, DeliveredVia via, Actor actor, String reason) {
        Instant now = clock.instant();
        o.delivered(via, props.checkWindow(), now);
        history.record(o.id(), OrderStatus.SHIPPED, OrderStatus.DELIVERED, actor, reason, now);
        orderService.publish(OrderEvents.DELIVERED, o, null);
    }

    private static String newRiderLink(Order o, Instant now) {
        String token = DeliveryCodes.newToken();
        o.riderLinkIssued(DeliveryCodes.hash(token), now);
        return token;
    }

    private Order byToken(String token) {
        if (token == null || token.length() > 100) {
            throw linkDead();
        }
        return orders.findByRiderTokenHash(DeliveryCodes.hash(token)).orElseThrow(DeliveryService::linkDead);
    }

    static KovaException linkDead() {
        return KovaException.notFound("LINK_NOT_FOUND",
                "This delivery link isn't active. The order may already be delivered, or the seller made a new link.");
    }

    private static String describe(Order o) {
        StringBuilder s = new StringBuilder(switch (o.shipMethod()) {
            case OWN_RIDER -> "Own rider";
            case COURIER -> "Courier: " + o.carrier();
            case WAYBILL -> "Waybill" + (o.carrier() == null ? "" : " via " + o.carrier());
            case null -> "Shipped";
        });
        if (o.trackingNumber() != null) {
            s.append(" · ").append(o.trackingNumber());
        }
        if (o.trackingNote() != null) {
            s.append(" · ").append(o.trackingNote());
        }
        return s.toString();
    }

    private static @Nullable String clean(@Nullable String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static String abbreviate(@Nullable String s) {
        return s == null ? "unknown device" : s.length() > 60 ? s.substring(0, 60) + "…" : s;
    }
}
