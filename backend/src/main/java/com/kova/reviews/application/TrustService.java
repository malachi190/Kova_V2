package com.kova.reviews.application;

import com.kova.disputes.api.DisputeRecords;
import com.kova.orders.api.SellerRecords;
import com.kova.orders.api.SellerRecords.SellerRecord;
import com.kova.reviews.api.ReviewEvents;
import com.kova.reviews.domain.TrustScore;
import com.kova.reviews.infrastructure.ReviewStore;
import com.kova.reviews.infrastructure.ReviewStore.Ratings;
import com.kova.reviews.infrastructure.TrustRecords;
import com.kova.reviews.infrastructure.TrustRecords.Stored;
import com.kova.shared.outbox.Outbox;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Counts a seller's last 12 months into their trust record. Always a full recount, so repeating an event is harmless. */
@Service
public class TrustService {

    static final Duration WINDOW = Duration.ofDays(365);

    private final SellerRecords orders;
    private final DisputeRecords disputes;
    private final ReviewStore reviews;
    private final TrustRecords records;
    private final Outbox outbox;
    private final Clock clock;

    TrustService(SellerRecords orders, DisputeRecords disputes, ReviewStore reviews, TrustRecords records, Outbox outbox, Clock clock) {
        this.orders = orders;
        this.disputes = disputes;
        this.reviews = reviews;
        this.records = records;
        this.outbox = outbox;
        this.clock = clock;
    }

    /** The stored record, or a fresh count for a seller the worker hasn't reached yet. */
    @Transactional(readOnly = true)
    public Stored of(UUID vendorId) {
        return records.find(vendorId).orElseGet(() -> {
            TrustScore t = count(vendorId);
            return new Stored(t, t.trusted());
        });
    }

    @Transactional
    public void refresh(UUID vendorId) {
        records.lock(vendorId);
        boolean before = records.find(vendorId).map(Stored::trusted).orElse(false);
        TrustScore now = count(vendorId);
        records.save(vendorId, now, clock.instant());
        if (now.trusted() && !before) {
            outbox.publish(ReviewEvents.BADGE_EARNED, Map.of("vendorId", vendorId));
        }
    }

    /** Sellers with a record: old orders drop out of the 12 months even when nothing new happens. */
    public List<UUID> known() {
        return records.all();
    }

    private TrustScore count(UUID vendorId) {
        Instant since = clock.instant().minus(WINDOW);
        SellerRecord o = orders.of(vendorId, since);
        Ratings r = reviews.ratings(vendorId, since);
        return new TrustScore(o.completed(), o.shipped(), o.shippedOnTime(), o.notShipped(), disputes.lostBySeller(vendorId, since),
                r.count(), r.sum());
    }
}
