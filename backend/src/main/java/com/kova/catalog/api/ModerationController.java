package com.kova.catalog.api;

import com.kova.catalog.api.ListingDtos.ListingDetail;
import com.kova.catalog.application.BannedWords;
import com.kova.catalog.application.ListingService;
import com.kova.catalog.application.ModerationService;
import com.kova.catalog.domain.ReportReason;
import com.kova.shared.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@SecurityRequirement(name = "bearer")
@Tag(name = "Moderation", description = "Anyone signed in can report a listing; admins decide.")
class ModerationController {

    enum ModerationQueue {
        REPORTED,
        TAKEN_DOWN
    }

    record ReportListingRequest(@NotNull ReportReason reason, @Nullable @Size(max = 1000) String note) {
    }

    record ListingReportView(ReportReason reason, @Nullable String note, Instant createdAt) {
    }

    record ModerationCase(ListingDetail listing, List<ListingReportView> reports, @Nullable Instant takenDownAt,
                          @Nullable String takenDownReason) {
    }

    record TakeDownRequest(@NotBlank @Size(min = 5, max = 500) @Schema(description = "Shown to the seller") String reason) {
    }

    record BannedPhrase(UUID id, String phrase) {
    }

    record AddBannedPhraseRequest(@NotBlank @Size(max = 60) String phrase) {
    }

    private final ModerationService moderation;
    private final ListingService listings;
    private final BannedWords words;

    ModerationController(ModerationService moderation, ListingService listings, BannedWords words) {
        this.moderation = moderation;
        this.listings = listings;
        this.words = words;
    }

    @PostMapping("/api/v1/listings/{id}/reports")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Report a listing to Kova. Reporting the same listing again while the first report is open changes nothing.")
    void report(@PathVariable UUID id, @Valid @RequestBody ReportListingRequest r) {
        moderation.report(CurrentUser.id(), id, r.reason(), r.note());
    }

    @GetMapping("/api/v1/admin/moderation/listings")
    @Operation(summary = "Admin: listings with open reports (longest-waiting first), or the ones admins removed (latest first). Up to 100.")
    List<ModerationCase> cases(@RequestParam(defaultValue = "REPORTED") ModerationQueue queue) {
        return (queue == ModerationQueue.REPORTED ? moderation.queue() : moderation.takenDown()).stream()
                .map(c -> new ModerationCase(ListingDtos.detail(c.listing(), listings),
                        c.reports().stream().map(r -> new ListingReportView(r.reason(), r.note(), r.createdAt())).toList(),
                        c.listing().takenDownAt(), c.listing().takenDownReason()))
                .toList();
    }

    @PostMapping("/api/v1/admin/moderation/listings/{id}/take-down")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Admin: remove a listing (reported or not). The seller is told the reason; placed orders carry on.")
    void takeDown(@PathVariable UUID id, @Valid @RequestBody TakeDownRequest r) {
        moderation.takeDown(CurrentUser.id(), id, r.reason());
    }

    @PostMapping("/api/v1/admin/moderation/listings/{id}/restore")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Admin: undo a removal. The listing comes back paused; its seller puts it live again.")
    void restore(@PathVariable UUID id) {
        moderation.restore(id);
    }

    @PostMapping("/api/v1/admin/moderation/listings/{id}/dismiss")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Admin: nothing wrong, close the open reports.")
    void dismiss(@PathVariable UUID id) {
        moderation.dismiss(CurrentUser.id(), id);
    }

    @GetMapping("/api/v1/admin/moderation/banned-words")
    @Operation(summary = "Admin: words and phrases sellers can't use in a listing.")
    List<BannedPhrase> bannedWords() {
        return words.all().stream().map(p -> new BannedPhrase(p.id(), p.phrase())).toList();
    }

    @PostMapping("/api/v1/admin/moderation/banned-words")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Admin: ban a word or phrase (whole words, any case). Listings already live are not touched.")
    BannedPhrase ban(@Valid @RequestBody AddBannedPhraseRequest r) {
        BannedWords.Phrase p = words.add(r.phrase());
        return new BannedPhrase(p.id(), p.phrase());
    }

    @DeleteMapping("/api/v1/admin/moderation/banned-words/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void unban(@PathVariable UUID id) {
        words.delete(id);
    }
}
