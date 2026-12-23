package com.kova.disputes.infrastructure;

import com.kova.disputes.api.DisputeRecords;
import com.kova.disputes.domain.Dispute.Resolution;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
class DisputeRecordQueries implements DisputeRecords {

    private final DisputeRepository disputes;

    DisputeRecordQueries(DisputeRepository disputes) {
        this.disputes = disputes;
    }

    @Override
    public int lostBySeller(UUID vendorId, Instant since) {
        return Math.toIntExact(disputes.countByVendorIdAndResolutionAndResolvedAtGreaterThanEqual(vendorId, Resolution.REFUNDED_TO_BUYER, since));
    }

    @Override
    public int lostByBuyer(UUID buyerId, Instant since) {
        return Math.toIntExact(disputes.countByBuyerIdAndResolutionAndResolvedAtGreaterThanEqual(buyerId, Resolution.RELEASED_TO_SELLER, since));
    }
}
