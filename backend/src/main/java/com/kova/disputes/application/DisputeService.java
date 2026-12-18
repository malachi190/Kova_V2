package com.kova.disputes.application;

import com.kova.disputes.api.DisputeEvents;
import com.kova.disputes.domain.Dispute;
import com.kova.disputes.domain.DisputeReason;
import com.kova.disputes.domain.DisputeStatus;
import com.kova.disputes.domain.Evidence;
import com.kova.disputes.infrastructure.DisputeRepository;
import com.kova.orders.api.Orders;
import com.kova.orders.api.Orders.OrderSummary;
import com.kova.shared.audit.AuditTrail;
import com.kova.shared.error.KovaException;
import com.kova.shared.id.UuidV7;
import com.kova.shared.outbox.Outbox;
import com.kova.shared.storage.ObjectStorage;
import com.kova.shared.storage.ObjectStorage.StoredObject;
import com.kova.shared.storage.ObjectStorage.Upload;
import com.kova.vendor.api.VendorDirectory;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Disputes (SYSTEM.md §13). The order's status moves through the orders module, in the same transaction. */
@Service
public class DisputeService {

    static final Set<String> IMAGE_TYPES = Set.of("image/jpeg", "image/png", "image/webp");
    static final long MAX_IMAGE_BYTES = 5L * 1024 * 1024;

    private final DisputeRepository disputes;
    private final Orders orders;
    private final VendorDirectory vendors;
    private final ObjectStorage storage;
    private final Outbox outbox;
    private final AuditTrail audit;
    private final Clock clock;

    DisputeService(DisputeRepository disputes, Orders orders, VendorDirectory vendors, ObjectStorage storage,
                   Outbox outbox, AuditTrail audit, Clock clock) {
        this.disputes = disputes;
        this.orders = orders;
        this.vendors = vendors;
        this.storage = storage;
        this.outbox = outbox;
        this.audit = audit;
        this.clock = clock;
    }

    /** A presigned URL for one evidence photo, for the order's buyer or seller. */
    public Upload evidenceUpload(UUID userId, UUID orderId, String contentType, long size) {
        OrderSummary order = participantOrder(userId, orderId);
        checkPhoto(contentType, size);
        String ext = contentType.equals("image/png") ? "png" : contentType.equals("image/webp") ? "webp" : "jpg";
        return storage.presignUpload(prefix(order.id()) + UuidV7.generate(clock) + "." + ext, contentType);
    }

    @Transactional
    public Dispute open(UUID buyerId, UUID orderId, DisputeReason reason, String note, List<String> evidenceKeys) {
        OrderSummary order = orders.find(orderId).filter(o -> o.buyerId().equals(buyerId))
                .orElseThrow(DisputeService::orderNotFound);
        if (disputes.findByOrderId(orderId).isPresent()) {
            throw KovaException.conflict("DISPUTE_EXISTS", "There is already a dispute for this order.");
        }
        orders.openDispute(orderId, buyerId, reason.name()); // checks SHIPPED and the time window
        Instant now = clock.instant();
        Dispute d = new Dispute(orderId, buyerId, order.vendorId(), reason, note.trim(), now);
        attach(d, Evidence.Side.BUYER, orderId, evidenceKeys, now);
        try {
            disputes.saveAndFlush(d);
        } catch (DataIntegrityViolationException e) {
            throw KovaException.conflict("DISPUTE_EXISTS", "There is already a dispute for this order.");
        }
        publish(DisputeEvents.OPENED, d, null);
        return d;
    }

    @Transactional
    public Dispute respond(UUID sellerUserId, UUID disputeId, String note, List<String> evidenceKeys) {
        Dispute d = disputes.lock(disputeId).filter(x -> isSeller(x, sellerUserId)).orElseThrow(DisputeService::notFound);
        Instant now = clock.instant();
        if (d.status() != DisputeStatus.AWAITING_SELLER) {
            throw KovaException.conflict("RESPONSE_CLOSED", "The time to respond has passed; Kova is reviewing the case.");
        }
        d.sellerResponded(note.trim(), now);
        attach(d, Evidence.Side.SELLER, d.orderId(), evidenceKeys, now);
        publish(DisputeEvents.RESPONDED, d, null);
        return d;
    }

    /** Job: seller did not respond in 48 h → admin queue. */
    @Transactional
    public int escalateOverdue() {
        Instant now = clock.instant();
        int n = 0;
        for (UUID id : disputes.pastResponseDeadline(now, Limit.of(100))) {
            Dispute d = disputes.lock(id).orElseThrow();
            if (d.status() == DisputeStatus.AWAITING_SELLER && !d.respondBy().isAfter(now)) {
                d.escalate(now);
                publish(DisputeEvents.ESCALATED, d, null);
                n++;
            }
        }
        return n;
    }

    /** Admin decision: release everything to the seller, or refund the price to the buyer. */
    @Transactional
    public Dispute resolve(UUID adminId, UUID disputeId, Dispute.Resolution resolution, String note) {
        Dispute d = disputes.lock(disputeId).orElseThrow(DisputeService::notFound);
        if (d.status() == DisputeStatus.RESOLVED) {
            throw KovaException.conflict("ALREADY_RESOLVED", "This dispute is already resolved.");
        }
        orders.resolveDispute(d.orderId(), resolution == Dispute.Resolution.RELEASED_TO_SELLER, adminId, note);
        d.resolve(resolution, note.trim(), adminId, clock.instant());
        publish(DisputeEvents.RESOLVED, d, resolution.name());
        audit.record("dispute.resolved", adminId, "dispute", d.id(), Map.of("status", "OPEN"),
                Map.of("resolution", resolution, "note", note, "orderId", d.orderId()));
        return d;
    }

    // ---- reading ----------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public Dispute forParticipant(UUID userId, UUID disputeId) {
        return disputes.findById(disputeId).filter(d -> d.buyerId().equals(userId) || isSeller(d, userId))
                .orElseThrow(DisputeService::notFound);
    }

    @Transactional(readOnly = true)
    public @Nullable Dispute forOrder(UUID userId, UUID orderId) {
        return disputes.findByOrderId(orderId).filter(d -> d.buyerId().equals(userId) || isSeller(d, userId)).orElse(null);
    }

    @Transactional(readOnly = true)
    public List<Dispute> asBuyer(UUID userId) {
        return disputes.findByBuyerIdOrderByCreatedAtDesc(userId, Limit.of(100));
    }

    @Transactional(readOnly = true)
    public List<Dispute> asSeller(UUID userId) {
        return vendors.findByUserId(userId)
                .map(v -> disputes.findByVendorIdOrderByCreatedAtDesc(v.id(), Limit.of(100))).orElse(List.of());
    }

    @Transactional(readOnly = true)
    public List<Dispute> byStatus(DisputeStatus status) {
        return disputes.findByStatusOrderByCreatedAtAsc(status, Limit.of(200));
    }

    @Transactional(readOnly = true)
    public Dispute get(UUID disputeId) {
        return disputes.findById(disputeId).orElseThrow(DisputeService::notFound);
    }

    public long lostByBuyer(UUID buyerId) {
        return disputes.lostByBuyer(buyerId);
    }

    public long lostBySeller(UUID vendorId) {
        return disputes.lostBySeller(vendorId);
    }

    public String url(Evidence e) {
        return storage.publicUrl(e.objectKey());
    }

    public OrderSummary order(Dispute d) {
        return orders.find(d.orderId()).orElseThrow();
    }

    // ---- helpers ----------------------------------------------------------------------------------

    private void attach(Dispute d, Evidence.Side side, UUID orderId, List<String> keys, Instant now) {
        for (String key : keys) {
            if (!key.startsWith(prefix(orderId)) || key.contains("..")) {
                throw KovaException.badRequest("BAD_PHOTO_KEY", "That upload does not belong to this order.");
            }
            StoredObject stored = storage.head(key).orElseThrow(() ->
                    KovaException.unprocessable("PHOTO_NOT_UPLOADED", "A photo did not finish uploading. Try again."));
            checkPhoto(stored.contentType(), stored.size());
            try {
                d.addEvidence(side, key, stored.contentType(), stored.size(), now);
            } catch (IllegalStateException e) {
                throw KovaException.unprocessable("TOO_MANY_PHOTOS", "You can add up to " + Dispute.MAX_EVIDENCE_PER_SIDE + " photos.");
            }
        }
    }

    private OrderSummary participantOrder(UUID userId, UUID orderId) {
        OrderSummary o = orders.find(orderId).orElseThrow(DisputeService::orderNotFound);
        boolean seller = vendors.findByUserId(userId).map(v -> v.id().equals(o.vendorId())).orElse(false);
        if (!o.buyerId().equals(userId) && !seller) {
            throw orderNotFound();
        }
        return o;
    }

    private boolean isSeller(Dispute d, UUID userId) {
        return vendors.findByUserId(userId).map(v -> v.id().equals(d.vendorId())).orElse(false);
    }

    private void publish(String type, Dispute d, @Nullable String resolution) {
        Map<String, Object> payload = new HashMap<>(Map.of("disputeId", d.id(), "orderId", d.orderId(),
                "buyerId", d.buyerId(), "vendorId", d.vendorId(), "ref", d.ref()));
        if (resolution != null) {
            payload.put("resolution", resolution);
        }
        outbox.publish(type, payload);
    }

    private static void checkPhoto(@Nullable String contentType, long size) {
        if (contentType == null || !IMAGE_TYPES.contains(contentType)) {
            throw KovaException.unprocessable("PHOTO_TYPE", "Photos must be JPEG, PNG or WebP.");
        }
        if (size <= 0 || size > MAX_IMAGE_BYTES) {
            throw KovaException.unprocessable("PHOTO_TOO_LARGE", "Photos can be up to 5 MB.");
        }
    }

    static String prefix(UUID orderId) {
        return "disputes/" + orderId + "/";
    }

    private static KovaException notFound() {
        return KovaException.notFound("DISPUTE_NOT_FOUND", "That dispute does not exist.");
    }

    private static KovaException orderNotFound() {
        return KovaException.notFound("ORDER_NOT_FOUND", "That order does not exist.");
    }
}
