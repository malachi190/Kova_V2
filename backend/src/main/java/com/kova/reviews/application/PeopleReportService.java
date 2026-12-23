package com.kova.reviews.application;

import com.kova.disputes.api.DisputeRecords;
import com.kova.identity.api.AccountSuspensions;
import com.kova.orders.api.Orders;
import com.kova.reviews.api.PeopleReports;
import com.kova.reviews.domain.PersonReportReason;
import com.kova.reviews.domain.ReportContext;
import com.kova.reviews.infrastructure.PersonReports;
import com.kova.reviews.infrastructure.PersonReports.Report;
import com.kova.reviews.infrastructure.ReviewStore;
import com.kova.shared.audit.AuditTrail;
import com.kova.shared.error.KovaException;
import com.kova.shared.ratelimit.RateLimiter;
import com.kova.vendor.api.VendorDirectory;
import com.kova.vendor.api.VendorDirectory.VendorSummary;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reports about people (SYSTEM.md §16). As with listings, a report only fills a queue: an admin decides,
 * and the strongest outcome is suspending the account.
 */
@Service
public class PeopleReportService implements PeopleReports {

    private static final int QUEUE = 100;
    /** Lost disputes in 12 months that put someone in the admin queue (SYSTEM.md §13). */
    static final int LOST_DISPUTES = 3;

    private final PersonReports reports;
    private final ReviewStore reviews;
    private final Orders orders;
    private final VendorDirectory vendors;
    private final DisputeRecords disputes;
    private final AccountSuspensions suspensions;
    private final RateLimiter limiter;
    private final AuditTrail audit;
    private final Clock clock;

    PeopleReportService(PersonReports reports, ReviewStore reviews, Orders orders, VendorDirectory vendors,
                        DisputeRecords disputes, AccountSuspensions suspensions, RateLimiter limiter, AuditTrail audit, Clock clock) {
        this.reports = reports;
        this.reviews = reviews;
        this.orders = orders;
        this.vendors = vendors;
        this.disputes = disputes;
        this.suspensions = suspensions;
        this.limiter = limiter;
        this.audit = audit;
        this.clock = clock;
    }

    /** From a store page, an order or a review: Kova works out who it is about. */
    @Transactional
    public void report(UUID reporterId, ReportContext context, UUID contextId, PersonReportReason reason, @Nullable String note) {
        UUID subject = switch (context) {
            case STORE -> vendors.find(contextId).map(VendorSummary::userId).orElse(null);
            case ORDER -> orders.find(contextId).map(o -> {
                UUID seller = vendors.find(o.vendorId()).map(VendorSummary::userId).orElse(null);
                return reporterId.equals(o.buyerId()) ? seller : reporterId.equals(seller) ? o.buyerId() : null;
            }).orElse(null);
            case REVIEW -> reviews.byId(contextId).map(ReviewStore.Review::buyerId).orElse(null);
            case CHAT -> null; // the chat module checks who is in the conversation, then calls the other method
        };
        if (subject == null) {
            throw KovaException.notFound("NOTHING_TO_REPORT", "We couldn't find what you're reporting.");
        }
        report(reporterId, subject, context, contextId, reason, note);
    }

    @Override
    @Transactional
    public void report(UUID reporterId, UUID subjectId, ReportContext context, UUID contextId, PersonReportReason reason,
                       @Nullable String note) {
        limiter.check("user-report", reporterId.toString());
        if (reason == PersonReportReason.LOST_DISPUTES) {
            throw KovaException.badRequest("BAD_REASON", "Pick one of the listed reasons.");
        }
        if (reporterId.equals(subjectId)) {
            throw KovaException.unprocessable("OWN_ACCOUNT", "You can't report yourself.");
        }
        reports.add(subjectId, reporterId, context, contextId, reason, note == null || note.isBlank() ? null : note.strip(),
                clock.instant());
    }

    /** A dispute was decided: flag whoever lost it if that keeps happening. */
    @Transactional
    public void afterDispute(UUID orderId, UUID buyerId, UUID vendorId, boolean buyerLost) {
        Instant now = clock.instant();
        Instant since = now.minus(TrustService.WINDOW);
        int lost = buyerLost ? disputes.lostByBuyer(buyerId, since) : disputes.lostBySeller(vendorId, since);
        if (lost < LOST_DISPUTES) {
            return;
        }
        String note = "Lost " + lost + " disputes in 12 months as " + (buyerLost ? "a buyer." : "a seller.");
        if (buyerLost) {
            reports.flag(buyerId, orderId, note, now);
        } else {
            vendors.find(vendorId).ifPresent(v -> reports.flag(v.userId(), orderId, note, now));
        }
    }

    public List<UUID> waiting() {
        return reports.waiting(QUEUE);
    }

    public List<AccountSuspensions.Suspension> suspended() {
        return suspensions.current(QUEUE);
    }

    public List<Report> about(List<UUID> people) {
        return reports.about(people);
    }

    @Transactional
    public void suspend(UUID adminId, UUID userId, String reason) {
        suspensions.suspend(userId, reason.strip());
        reports.close(userId, true, adminId, clock.instant());
    }

    @Transactional
    public void reinstate(UUID userId) {
        suspensions.reinstate(userId);
    }

    /** Closes the open reports without suspending. {@code upheld}: the reports were right, but a suspension isn't needed. */
    @Transactional
    public void close(UUID adminId, UUID userId, boolean upheld) {
        int n = reports.close(userId, upheld, adminId, clock.instant());
        if (n > 0) {
            audit.record(upheld ? "reviews.person-reports-upheld" : "reviews.person-reports-dismissed", "user", userId, null,
                    Map.of("reports", n));
        }
    }
}
