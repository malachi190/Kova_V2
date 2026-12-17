package com.kova.disputes.domain;

import com.kova.shared.id.PublicRef;
import com.kova.shared.id.UuidV7;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

@Entity
@Table(name = "disputes")
public class Dispute {

    public static final int MAX_EVIDENCE_PER_SIDE = 5;
    public static final Duration SELLER_RESPONSE_TIME = Duration.ofHours(48);

    public enum Resolution { RELEASED_TO_SELLER, REFUNDED_TO_BUYER }

    @Id
    private UUID id;
    private String ref;
    private UUID orderId;
    private UUID buyerId;
    private UUID vendorId;
    @Enumerated(EnumType.STRING)
    private DisputeReason reason;
    private String buyerNote;
    @Enumerated(EnumType.STRING)
    private DisputeStatus status;
    private Instant respondBy;
    private @Nullable String sellerNote;
    private @Nullable Instant sellerRespondedAt;
    private @Nullable Instant escalatedAt;
    @Enumerated(EnumType.STRING)
    private @Nullable Resolution resolution;
    private @Nullable String resolutionNote;
    private @Nullable UUID resolvedBy;
    private @Nullable Instant resolvedAt;
    private Instant createdAt;
    private Instant updatedAt;
    @Version
    private long version;

    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER) // ≤ 10, always shown
    @JoinColumn(name = "dispute_id", nullable = false)
    @OrderBy("createdAt")
    private List<Evidence> evidence = new ArrayList<>();

    protected Dispute() {
        // for JPA
    }

    public Dispute(UUID orderId, UUID buyerId, UUID vendorId, DisputeReason reason, String buyerNote, Instant now) {
        this.id = UuidV7.generate();
        this.ref = PublicRef.generate().value();
        this.orderId = orderId;
        this.buyerId = buyerId;
        this.vendorId = vendorId;
        this.reason = reason;
        this.buyerNote = buyerNote;
        this.status = DisputeStatus.AWAITING_SELLER;
        this.respondBy = now.plus(SELLER_RESPONSE_TIME);
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void addEvidence(Evidence.Side side, String key, String contentType, long size, Instant now) {
        if (evidence.stream().filter(e -> e.side() == side).count() >= MAX_EVIDENCE_PER_SIDE) {
            throw new IllegalStateException("Up to " + MAX_EVIDENCE_PER_SIDE + " photos each");
        }
        evidence.add(new Evidence(side, key, contentType, size, now));
        updatedAt = now;
    }

    public void sellerResponded(String note, Instant now) {
        if (status != DisputeStatus.AWAITING_SELLER) {
            throw new IllegalStateException("The response window has closed");
        }
        sellerNote = note;
        sellerRespondedAt = now;
        status = DisputeStatus.AWAITING_ADMIN;
        updatedAt = now;
    }

    public void escalate(Instant now) {
        if (status != DisputeStatus.AWAITING_SELLER) {
            throw new IllegalStateException("Not waiting for the seller");
        }
        status = DisputeStatus.AWAITING_ADMIN;
        escalatedAt = now;
        updatedAt = now;
    }

    /** Admins may decide before the seller responds (e.g. an obvious case). */
    public void resolve(Resolution resolution, String note, UUID adminId, Instant now) {
        if (status == DisputeStatus.RESOLVED) {
            throw new IllegalStateException("Already resolved");
        }
        this.resolution = resolution;
        this.resolutionNote = note;
        this.resolvedBy = adminId;
        this.resolvedAt = now;
        this.status = DisputeStatus.RESOLVED;
        this.updatedAt = now;
    }

    public UUID id() { return id; }
    public String ref() { return ref; }
    public UUID orderId() { return orderId; }
    public UUID buyerId() { return buyerId; }
    public UUID vendorId() { return vendorId; }
    public DisputeReason reason() { return reason; }
    public String buyerNote() { return buyerNote; }
    public DisputeStatus status() { return status; }
    public Instant respondBy() { return respondBy; }
    public @Nullable String sellerNote() { return sellerNote; }
    public @Nullable Instant sellerRespondedAt() { return sellerRespondedAt; }
    public @Nullable Instant escalatedAt() { return escalatedAt; }
    public @Nullable Resolution resolution() { return resolution; }
    public @Nullable String resolutionNote() { return resolutionNote; }
    public @Nullable Instant resolvedAt() { return resolvedAt; }
    public Instant createdAt() { return createdAt; }
    public List<Evidence> evidence() { return List.copyOf(evidence); }
}
