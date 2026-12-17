package com.kova.disputes.api;

import com.kova.disputes.api.DisputeDtos.AdminDisputeView;
import com.kova.disputes.api.DisputeDtos.DisputeView;
import com.kova.disputes.api.DisputeDtos.EvidenceUploadRequest;
import com.kova.disputes.api.DisputeDtos.EvidenceUploadResponse;
import com.kova.disputes.api.DisputeDtos.OpenDisputeRequest;
import com.kova.disputes.api.DisputeDtos.ResolveRequest;
import com.kova.disputes.api.DisputeDtos.RespondRequest;
import com.kova.disputes.application.DisputeService;
import com.kova.disputes.domain.Dispute;
import com.kova.disputes.domain.DisputeStatus;
import com.kova.shared.error.KovaException;
import com.kova.shared.security.CurrentUser;
import com.kova.shared.storage.ObjectStorage.Upload;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@SecurityRequirement(name = "bearer")
@Tag(name = "Disputes", description = "Something wrong with an order: buyer opens, seller responds, Kova decides.")
class DisputeController {

    private final DisputeService disputes;

    DisputeController(DisputeService disputes) {
        this.disputes = disputes;
    }

    @PostMapping("/api/v1/disputes/photos/uploads")
    @Operation(summary = "A URL to PUT one evidence photo to (buyer or seller of the order).")
    EvidenceUploadResponse photoUpload(@Valid @RequestBody EvidenceUploadRequest request) {
        Upload u = disputes.evidenceUpload(CurrentUser.id(), request.orderId(), request.contentType(), request.size());
        return new EvidenceUploadResponse(u.key(), u.url(), u.contentType(), u.expiresIn().toSeconds());
    }

    @PostMapping("/api/v1/disputes")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Open a dispute on a shipped order, before it is released. Pauses the release.")
    DisputeView open(@Valid @RequestBody OpenDisputeRequest r) {
        return DisputeDtos.view(disputes.open(CurrentUser.id(), r.orderId(), r.reason(), r.note(),
                r.photoKeys() == null ? List.of() : r.photoKeys()), disputes);
    }

    @GetMapping("/api/v1/disputes")
    @Operation(summary = "Disputes you opened.")
    List<DisputeView> mine() {
        return disputes.asBuyer(CurrentUser.id()).stream().map(d -> DisputeDtos.view(d, disputes)).toList();
    }

    @GetMapping("/api/v1/disputes/{id}")
    DisputeView get(@PathVariable UUID id) {
        return DisputeDtos.view(disputes.forParticipant(CurrentUser.id(), id), disputes);
    }

    @GetMapping("/api/v1/orders/{orderId}/dispute")
    @Operation(summary = "The dispute on an order, if any (404 if none).")
    DisputeView forOrder(@PathVariable UUID orderId) {
        Dispute d = disputes.forOrder(CurrentUser.id(), orderId);
        if (d == null) {
            throw KovaException.notFound("DISPUTE_NOT_FOUND", "No dispute on this order.");
        }
        return DisputeDtos.view(d, disputes);
    }

    @GetMapping("/api/v1/vendor/disputes")
    @Operation(summary = "Disputes on your orders.")
    List<DisputeView> sellerDisputes() {
        return disputes.asSeller(CurrentUser.id()).stream().map(d -> DisputeDtos.view(d, disputes)).toList();
    }

    @PostMapping("/api/v1/vendor/disputes/{id}/response")
    @Operation(summary = "Your side of the story, within 48 hours.")
    DisputeView respond(@PathVariable UUID id, @Valid @RequestBody RespondRequest r) {
        return DisputeDtos.view(disputes.respond(CurrentUser.id(), id, r.note(),
                r.photoKeys() == null ? List.of() : r.photoKeys()), disputes);
    }

    @GetMapping("/api/v1/admin/disputes")
    @Operation(summary = "Admin: disputes by status (default: waiting for a decision), oldest first.")
    List<AdminDisputeView> adminList(@RequestParam(defaultValue = "AWAITING_ADMIN") DisputeStatus status) {
        return disputes.byStatus(status).stream().map(this::admin).toList();
    }

    @GetMapping("/api/v1/admin/disputes/{id}")
    AdminDisputeView adminGet(@PathVariable UUID id) {
        return admin(disputes.get(id));
    }

    @PostMapping("/api/v1/admin/disputes/{id}/resolve")
    @Operation(summary = "Admin: full release to the seller, or refund of the price to the buyer.")
    AdminDisputeView resolve(@PathVariable UUID id, @Valid @RequestBody ResolveRequest r) {
        return admin(disputes.resolve(CurrentUser.id(), id, r.resolution(), r.note()));
    }

    private AdminDisputeView admin(Dispute d) {
        return new AdminDisputeView(DisputeDtos.view(d, disputes), d.buyerId(), d.vendorId(),
                disputes.lostByBuyer(d.buyerId()), disputes.lostBySeller(d.vendorId()));
    }
}
