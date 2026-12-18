package com.kova.disputes.api;

import com.kova.disputes.application.DisputeService;
import com.kova.disputes.domain.Dispute;
import com.kova.disputes.domain.DisputeReason;
import com.kova.disputes.domain.DisputeStatus;
import com.kova.disputes.domain.Evidence;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

public final class DisputeDtos {

    private DisputeDtos() {
    }

    public record EvidenceUploadRequest(@NotNull UUID orderId, @NotBlank String contentType, @Min(1) long size) {
    }

    public record EvidenceUploadResponse(String key, String uploadUrl, String contentType, long expiresInSeconds) {
    }

    public record OpenDisputeRequest(@NotNull UUID orderId, @NotNull DisputeReason reason,
                                     @NotBlank @Size(max = 2000) String note,
                                     @Nullable @Size(max = 5) List<@NotBlank String> photoKeys) {
    }

    public record RespondRequest(@NotBlank @Size(max = 2000) String note,
                                 @Nullable @Size(max = 5) List<@NotBlank String> photoKeys) {
    }

    public record ResolveRequest(@NotNull Dispute.Resolution resolution, @NotBlank @Size(max = 2000) String note) {
    }

    public record EvidenceView(UUID id, String side, String url) {
    }

    public record DisputeView(UUID id, String ref, UUID orderId, String orderRef, String title, long priceKobo,
                              DisputeReason reason, String buyerNote, DisputeStatus status, Instant respondBy,
                              @Nullable String sellerNote, @Nullable Instant sellerRespondedAt,
                              Dispute.@Nullable Resolution resolution, @Nullable String resolutionNote,
                              @Nullable Instant resolvedAt, List<EvidenceView> photos, Instant createdAt) {
    }

    /** Admin view adds the fraud signals: disputes each side has lost before. */
    public record AdminDisputeView(DisputeView dispute, UUID buyerId, UUID vendorId, long buyerDisputesLost,
                                   long sellerDisputesLost) {
    }

    static DisputeView view(Dispute d, DisputeService service) {
        var order = service.order(d);
        return new DisputeView(d.id(), d.ref(), d.orderId(), order.ref(), order.title(), order.price().kobo(),
                d.reason(), d.buyerNote(), d.status(), d.respondBy(), d.sellerNote(), d.sellerRespondedAt(),
                d.resolution(), d.resolutionNote(), d.resolvedAt(),
                d.evidence().stream().map(e -> new EvidenceView(e.id(), e.side() == Evidence.Side.BUYER ? "buyer" : "seller",
                        service.url(e))).toList(), d.createdAt());
    }
}
