package com.kova.catalog.application;

import com.kova.catalog.api.CatalogEvents;
import com.kova.catalog.domain.Listing;
import com.kova.catalog.domain.ListingStatus;
import com.kova.catalog.domain.ReportReason;
import com.kova.catalog.infrastructure.ListingReports;
import com.kova.catalog.infrastructure.ListingReports.Report;
import com.kova.catalog.infrastructure.ListingRepository;
import com.kova.shared.audit.AuditTrail;
import com.kova.shared.error.KovaException;
import com.kova.shared.outbox.Outbox;
import com.kova.shared.ratelimit.RateLimiter;
import com.kova.vendor.api.VendorDirectory;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reports and take-downs (SYSTEM.md §15). Reports never hide a listing by themselves, so nobody can knock
 * out a competitor by reporting; an admin decides. Orders already placed on a removed listing carry on.
 */
@Service
public class ModerationService {

    static final int QUEUE = 100;

    /** One listing with the reports about it (open ones in the queue, all of them once taken down). */
    public record Case(Listing listing, List<Report> reports) {
    }

    private final ListingRepository listings;
    private final ListingService listingService;
    private final ListingReports reports;
    private final VendorDirectory vendors;
    private final RateLimiter limiter;
    private final Outbox outbox;
    private final AuditTrail audit;
    private final Clock clock;

    ModerationService(ListingRepository listings, ListingService listingService, ListingReports reports,
                      VendorDirectory vendors, RateLimiter limiter, Outbox outbox, AuditTrail audit, Clock clock) {
        this.listings = listings;
        this.listingService = listingService;
        this.reports = reports;
        this.vendors = vendors;
        this.limiter = limiter;
        this.outbox = outbox;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional
    public void report(UUID userId, UUID listingId, ReportReason reason, @Nullable String note) {
        limiter.check("listing-report", userId.toString());
        Listing listing = listingService.view(listingId, userId);
        if (vendors.findByUserId(userId).filter(v -> v.id().equals(listing.vendorId())).isPresent()) {
            throw KovaException.unprocessable("OWN_LISTING", "This is your own listing.");
        }
        reports.add(listingId, userId, reason, note == null || note.isBlank() ? null : note.trim(), clock.instant());
    }

    /** Reported listings waiting for a decision, the longest-waiting first. */
    @Transactional(readOnly = true)
    public List<Case> queue() {
        return cases(listingService.byIdsInOrder(reports.reportedListings(QUEUE)), true);
    }

    /** Listings admins removed, latest first. */
    @Transactional(readOnly = true)
    public List<Case> takenDown() {
        return cases(listings.findByTakenDownAtIsNotNullOrderByTakenDownAtDesc(Limit.of(QUEUE)), false);
    }

    private List<Case> cases(List<Listing> found, boolean openOnly) {
        Map<UUID, List<Report>> byListing = reports.of(found.stream().map(Listing::id).toList(), openOnly).stream()
                .collect(Collectors.groupingBy(Report::listingId));
        return found.stream().map(l -> new Case(l, byListing.getOrDefault(l.id(), List.of()))).toList();
    }

    /** Hides the listing for good, upholds its reports and tells the seller why. */
    @Transactional
    public void takeDown(UUID adminId, UUID listingId, String reason) {
        Listing listing = find(listingId);
        ListingStatus before = listing.status();
        if (before == ListingStatus.REMOVED) {
            throw KovaException.conflict("LISTING_STATE", "That listing is already removed.");
        }
        Instant now = clock.instant();
        listing.takeDown(reason.trim(), now);
        int upheld = reports.close(listingId, true, adminId, now);
        audit.record("catalog.listing-taken-down", "listing", listingId, Map.of("status", before),
                Map.of("status", listing.status(), "reason", reason.trim(), "reportsUpheld", upheld));
        outbox.publish(CatalogEvents.TAKEN_DOWN, Map.of("listingId", listingId, "vendorId", listing.vendorId(),
                "title", listing.title(), "reason", reason.trim()));
    }

    /** Undoes a take-down. The listing comes back paused (or a draft), so the seller chooses when it is live. */
    @Transactional
    public void restore(UUID listingId) {
        Listing listing = find(listingId);
        if (listing.takenDownAt() == null) {
            throw KovaException.conflict("LISTING_STATE", "Kova did not remove that listing.");
        }
        String reason = listing.takenDownReason();
        listing.restore(clock.instant());
        audit.record("catalog.listing-restored", "listing", listingId, Map.of("status", ListingStatus.REMOVED, "reason", reason),
                Map.of("status", listing.status()));
        outbox.publish(CatalogEvents.RESTORED, Map.of("listingId", listingId, "vendorId", listing.vendorId(),
                "title", listing.title()));
    }

    /** Nothing wrong: closes the open reports, the listing stays as it is. */
    @Transactional
    public void dismiss(UUID adminId, UUID listingId) {
        find(listingId);
        int dismissed = reports.close(listingId, false, adminId, clock.instant());
        if (dismissed > 0) {
            audit.record("catalog.reports-dismissed", "listing", listingId, null, Map.of("reports", dismissed));
        }
    }

    private Listing find(UUID id) {
        return listings.findById(id).orElseThrow(ListingService::notFound);
    }
}
