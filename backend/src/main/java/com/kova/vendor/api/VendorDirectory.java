package com.kova.vendor.api;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Read-only view of stores for other modules (catalog, orders, wallet). They keep only the vendor id. */
public interface VendorDirectory {

    /**
     * @param id            vendor profile id (what listings, orders and ledger accounts refer to)
     * @param canSell       KYC verified and not suspended: may publish listings
     * @param newTier       tier NEW: order limits apply (SYSTEM.md §11.2)
     * @param since         when the store was opened
     * @param recipientCode Paystack transfer recipient; null until the payout account is verified
     */
    record VendorSummary(UUID id, UUID userId, String storeName, boolean canSell, boolean newTier,
                         int completedOrders, @Nullable String recipientCode, @Nullable String bankName,
                         @Nullable String accountNumberMasked, @Nullable String accountName, Instant since) {

        public boolean payoutReady() {
            return recipientCode != null;
        }
    }

    Optional<VendorSummary> find(UUID vendorId);

    Optional<VendorSummary> findByUserId(UUID userId);

    /** Stores whose name contains this text (any case), at most {@code limit}. For admin search. */
    List<UUID> idsByStoreName(String part, int limit);
}
