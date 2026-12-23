package com.kova.reviews.api;

import com.kova.disputes.api.DisputeRecords;
import com.kova.identity.api.AccountSuspensions.Suspension;
import com.kova.identity.api.UserDirectory;
import com.kova.identity.api.UserDirectory.UserSummary;
import com.kova.reviews.application.PeopleReportService;
import com.kova.reviews.domain.PersonReportReason;
import com.kova.reviews.domain.ReportContext;
import com.kova.reviews.infrastructure.PersonReports.Report;
import com.kova.reviews.infrastructure.ReviewStore;
import com.kova.shared.security.CurrentUser;
import com.kova.vendor.api.VendorDirectory;
import com.kova.vendor.api.VendorDirectory.VendorSummary;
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
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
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
@Tag(name = "Reports about people", description = "Anyone signed in can report a seller, a buyer or a reviewer; admins decide.")
class PeopleReportController {

    enum PeopleQueue {
        REPORTED,
        SUSPENDED
    }

    record ReportPersonRequest(@NotNull @Schema(description = "Where you met them: STORE, ORDER or REVIEW") ReportContext context,
                               @NotNull @Schema(description = "The store, order or review id") UUID contextId,
                               @NotNull PersonReportReason reason, @Nullable @Size(max = 1000) String note) {
    }

    record PersonReportView(ReportContext context, UUID contextId, PersonReportReason reason, @Nullable String note, String status,
                            Instant createdAt, @Nullable @Schema(description = "For REVIEW: what it says") String reviewText,
                            @Nullable @Schema(description = "For REVIEW: already taken down") Boolean reviewHidden) {
    }

    record ReportedPerson(UUID userId, String name, String email, @Nullable UUID vendorId, @Nullable String storeName,
                          int disputesLostAsBuyer, int disputesLostAsSeller, List<PersonReportView> reports,
                          @Nullable Instant suspendedAt, @Nullable String suspendedReason) {
    }

    record SuspendRequest(@NotBlank @Size(min = 5, max = 500) @Schema(description = "Shown to the person") String reason) {
    }

    record CloseReportsRequest(@Schema(description = "The reports were right, but a suspension isn't needed") boolean upheld) {
    }

    private final PeopleReportService reports;
    private final UserDirectory users;
    private final VendorDirectory vendors;
    private final DisputeRecords disputes;
    private final ReviewStore reviews;

    PeopleReportController(PeopleReportService reports, UserDirectory users, VendorDirectory vendors, DisputeRecords disputes,
                           ReviewStore reviews) {
        this.reports = reports;
        this.users = users;
        this.vendors = vendors;
        this.disputes = disputes;
        this.reviews = reviews;
    }

    @PostMapping("/api/v1/reports")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Report a seller, the other side of an order, or a reviewer. They aren't told.")
    void report(@Valid @RequestBody ReportPersonRequest r) {
        reports.report(CurrentUser.id(), r.context(), r.contextId(), r.reason(), r.note());
    }

    @GetMapping("/api/v1/admin/people")
    @Operation(summary = "Admin: people with open reports (longest-waiting first), or the suspended ones (latest first). Up to 100.")
    List<ReportedPerson> people(@RequestParam(defaultValue = "REPORTED") PeopleQueue queue) {
        Map<UUID, Suspension> suspended = reports.suspended().stream().collect(Collectors.toMap(Suspension::userId, Function.identity()));
        List<UUID> ids = queue == PeopleQueue.REPORTED ? reports.waiting() : reports.suspended().stream().map(Suspension::userId).toList();
        Map<UUID, List<Report>> about = reports.about(ids).stream().collect(Collectors.groupingBy(Report::subjectId));
        return ids.stream().map(id -> person(id, about.getOrDefault(id, List.of()), suspended.get(id))).toList();
    }

    @PostMapping("/api/v1/admin/people/{userId}/suspend")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Admin: block the account. Signs them out, takes their listings off sale and closes the reports. Open orders carry on.")
    void suspend(@PathVariable UUID userId, @Valid @RequestBody SuspendRequest r) {
        reports.suspend(CurrentUser.id(), userId, r.reason());
    }

    @PostMapping("/api/v1/admin/people/{userId}/reinstate")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Admin: lift the suspension. Listings stay paused until the seller puts them back.")
    void reinstate(@PathVariable UUID userId) {
        reports.reinstate(userId);
    }

    @PostMapping("/api/v1/admin/people/{userId}/close-reports")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Admin: close the open reports without suspending.")
    void close(@PathVariable UUID userId, @Valid @RequestBody CloseReportsRequest r) {
        reports.close(CurrentUser.id(), userId, r.upheld());
    }

    private ReportedPerson person(UUID id, List<Report> about, @Nullable Suspension s) {
        VendorSummary store = vendors.findByUserId(id).orElse(null);
        return new ReportedPerson(id, users.publicName(id), users.find(id).map(UserSummary::email).orElse(""),
                store == null ? null : store.id(), store == null ? null : store.storeName(), disputes.lostByBuyer(id, Instant.EPOCH),
                store == null ? 0 : disputes.lostBySeller(store.id(), Instant.EPOCH), about.stream().map(this::view).toList(),
                s == null ? null : s.since(), s == null ? null : s.reason());
    }

    private PersonReportView view(Report r) {
        ReviewStore.Review review = r.context() == ReportContext.REVIEW ? reviews.byId(r.contextId()).orElse(null) : null;
        return new PersonReportView(r.context(), r.contextId(), r.reason(), r.note(), r.status(), r.createdAt(),
                review == null ? null : review.rating() + "★ " + (review.comment() == null ? "(no comment)" : review.comment()),
                review == null ? null : review.hiddenAt() != null);
    }
}
