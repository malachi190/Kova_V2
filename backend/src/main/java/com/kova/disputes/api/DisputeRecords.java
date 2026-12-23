package com.kova.disputes.api;

import java.time.Instant;
import java.util.UUID;

/** Lost disputes, for the trust score and for admins looking at a person. */
public interface DisputeRecords {

    int lostBySeller(UUID vendorId, Instant since);

    int lostByBuyer(UUID buyerId, Instant since);
}
