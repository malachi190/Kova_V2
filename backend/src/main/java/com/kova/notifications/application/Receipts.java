package com.kova.notifications.application;

import com.kova.identity.api.UserDirectory;
import com.kova.orders.api.Orders;
import com.kova.orders.api.Orders.OrderSummary;
import com.kova.shared.error.KovaException;
import com.kova.shared.money.Money;
import com.kova.vendor.api.VendorDirectory;
import java.io.ByteArrayOutputStream;
import java.text.NumberFormat;
import java.time.Clock;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;
import org.xhtmlrenderer.pdf.ITextRenderer;

/**
 * PDF receipts, generated when asked for (owner decision 2026-12-17: nothing stored). Thymeleaf fills
 * {@code templates/pdf/receipt.html} (XHTML), Flying Saucer renders it with OpenPDF.
 * Amounts read "NGN": the built-in PDF fonts have no naira sign.
 */
@Service
public class Receipts {

    static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMMM yyyy, h:mm a", Locale.ENGLISH)
            .withZone(ZoneId.of("Africa/Lagos"));

    private final Orders orders;
    private final VendorDirectory vendors;
    private final UserDirectory users;
    private final TemplateEngine engine;
    private final Clock clock;

    Receipts(Orders orders, VendorDirectory vendors, UserDirectory users, TemplateEngine engine, Clock clock) {
        this.orders = orders;
        this.vendors = vendors;
        this.users = users;
        this.engine = engine;
        this.clock = clock;
    }

    public record Pdf(String filename, byte[] bytes) {
    }

    /** For the order's buyer or seller, once it has been paid. */
    public Pdf forOrder(UUID orderId, UUID userId) {
        OrderSummary o = orders.find(orderId).orElseThrow(Receipts::notFound);
        var vendor = vendors.find(o.vendorId()).orElseThrow();
        if (!o.buyerId().equals(userId) && !vendor.userId().equals(userId)) {
            throw notFound();
        }
        if (o.paidAt() == null) {
            throw KovaException.conflict("NOT_PAID", "A receipt is available once the order is paid.");
        }
        Context ctx = new Context(Locale.ENGLISH);
        ctx.setVariables(Map.ofEntries(
                Map.entry("ref", o.ref()),
                Map.entry("paidAt", DATE.format(o.paidAt())),
                Map.entry("buyerEmail", users.find(o.buyerId()).map(UserDirectory.UserSummary::email).orElse("")),
                Map.entry("storeName", vendor.storeName()),
                Map.entry("deliverTo", o.deliveryName() + ", " + o.deliveryCity() + ", " + o.deliveryState()),
                Map.entry("status", o.status().charAt(0) + o.status().substring(1).toLowerCase().replace('_', ' ')),
                Map.entry("title", o.title()),
                Map.entry("quantity", o.quantity()),
                Map.entry("unitPrice", ngn(Money.ofKobo(o.price().kobo() / o.quantity()))),
                Map.entry("price", ngn(o.price())),
                Map.entry("serviceFee", ngn(o.serviceFee())),
                Map.entry("total", ngn(o.total())),
                Map.entry("generatedAt", DATE.format(clock.instant()))));
        String html = engine.process("pdf/receipt", ctx);
        try (var out = new ByteArrayOutputStream()) {
            ITextRenderer renderer = new ITextRenderer();
            renderer.setDocumentFromString(html, Receipts.class.getResource("/email/").toExternalForm());
            renderer.layout();
            renderer.createPDF(out);
            return new Pdf("kova-receipt-" + o.ref() + ".pdf", out.toByteArray());
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Could not render receipt " + o.ref(), e);
        }
    }

    static String ngn(Money m) {
        NumberFormat f = NumberFormat.getNumberInstance(Locale.ENGLISH);
        f.setMinimumFractionDigits(2);
        f.setMaximumFractionDigits(2);
        return "NGN " + f.format(m.toNaira());
    }

    private static KovaException notFound() {
        return KovaException.notFound("ORDER_NOT_FOUND", "That order does not exist.");
    }
}
