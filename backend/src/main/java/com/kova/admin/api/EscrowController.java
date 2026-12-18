package com.kova.admin.api;

import com.kova.ledger.api.Ledger;
import com.kova.ledger.api.Ledger.SellerMoney;
import com.kova.ledger.api.Ledger.SellerMoneyFilter;
import com.kova.shared.error.KovaException;
import com.kova.shared.web.Cursor;
import com.kova.vendor.api.VendorDirectory;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The escrow view for admins (owner request 2026-12-18): where sellers' money is, from the ledger.
 * Read-only: money moves only through orders, disputes and withdrawals, each with its own checks.
 */
@RestController
@RequestMapping("/api/v1/admin/escrow")
@SecurityRequirement(name = "bearer")
@Tag(name = "Admin: escrow", description = "Money held, released, processing and paid out. ADMIN only.")
class EscrowController {

    static final int DEFAULT_PAGE = 50;
    static final int MAX_PAGE = 100;

    /** Amounts in kobo. See {@link Ledger.EscrowTotals} for what each one means. */
    record EscrowOverview(long heldKobo, long availableKobo, long processingKobo, long paidOutKobo, long releasedKobo,
                          long refundedKobo, long feeRevenueKobo, long paystackBalanceKobo) {
    }

    record SellerMoneyView(UUID vendorId, String storeName, long heldKobo, long availableKobo, long processingKobo,
                           long paidOutKobo, long releasedKobo, long owedKobo) {
    }

    record SellerMoneyPage(List<SellerMoneyView> items, @Nullable String nextCursor) {
    }

    private final Ledger ledger;
    private final VendorDirectory vendors;

    EscrowController(Ledger ledger, VendorDirectory vendors) {
        this.ledger = ledger;
        this.vendors = vendors;
    }

    @GetMapping
    @Operation(summary = "Totals: held in escrow, available in sellers' wallets, withdrawals processing, paid out, "
            + "released, refunded, Kova's fees and the Paystack balance.")
    EscrowOverview overview() {
        Ledger.EscrowTotals t = ledger.escrowTotals();
        return new EscrowOverview(t.held().kobo(), t.available().kobo(), t.processing().kobo(), t.paidOut().kobo(),
                t.released().kobo(), t.refunded().kobo(), t.feeRevenue().kobo(), t.paystackBalance().kobo());
    }

    @GetMapping("/sellers")
    @Operation(summary = "Sellers by money: filter HELD, AVAILABLE, PROCESSING, PAID_OUT (only those with some, "
            + "largest first) or ALL (by total owed). q = part of a store name. 50 a page; continue with nextCursor.")
    SellerMoneyPage sellers(@RequestParam(defaultValue = "ALL") SellerMoneyFilter filter,
                            @RequestParam(required = false) @Nullable String q,
                            @RequestParam(required = false) @Nullable String cursor,
                            @RequestParam(defaultValue = "50") int limit) {
        if (q != null && q.length() > 100) {
            throw KovaException.badRequest("QUERY_TOO_LONG", "Keep the search under 100 characters.");
        }
        int size = Math.clamp(limit, 1, MAX_PAGE);
        Long afterValue = null;
        UUID afterVendor = null;
        String[] parts = Cursor.decode(cursor, 3);
        if (parts != null) {
            try {
                if (!parts[0].equals(filter.name())) {
                    throw Cursor.badCursor();
                }
                afterValue = Long.parseLong(parts[1]);
                afterVendor = UUID.fromString(parts[2]);
            } catch (IllegalArgumentException e) {
                throw Cursor.badCursor();
            }
        }
        List<UUID> only = q == null || q.isBlank() ? null : vendors.idsByStoreName(q, 200);
        List<SellerMoney> rows = ledger.sellerMoney(filter, only, afterValue, afterVendor, size + 1);
        boolean more = rows.size() > size;
        List<SellerMoney> page = more ? rows.subList(0, size) : rows;
        String next = more ? Cursor.encode(filter.name(), page.getLast().sortValue(filter), page.getLast().vendorId()) : null;
        return new SellerMoneyPage(page.stream().map(this::view).toList(), next);
    }

    private SellerMoneyView view(SellerMoney m) {
        String store = vendors.find(m.vendorId()).map(VendorDirectory.VendorSummary::storeName).orElse("Unknown store");
        return new SellerMoneyView(m.vendorId(), store, m.held().kobo(), m.available().kobo(), m.processing().kobo(),
                m.paidOut().kobo(), m.released().kobo(), m.owed().kobo());
    }
}
