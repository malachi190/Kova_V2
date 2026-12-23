package com.kova.notifications.application;

import com.kova.catalog.api.CatalogEvents;
import com.kova.chat.api.ChatEvents;
import com.kova.disputes.api.DisputeEvents;
import com.kova.identity.api.IdentityEvents;
import com.kova.identity.api.UserDirectory;
import com.kova.orders.api.OrderEvents;
import com.kova.orders.api.Orders;
import com.kova.orders.api.Orders.OrderSummary;
import com.kova.reviews.api.ReviewEvents;
import com.kova.shared.messaging.EventEnvelope;
import com.kova.shared.money.Money;
import com.kova.vendor.api.VendorDirectory;
import com.kova.vendor.api.VendorEvents;
import com.kova.wallet.api.WalletEvents;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * What to tell whom when something happens to an order, a withdrawal or a dispute. One event can
 * produce messages for the buyer and the seller; each is shown in the bell, and the important ones
 * are also emailed. Wording follows the product voice (SYSTEM.md §18.1): plain, short, reassuring.
 */
@Component
public class ActivityMessages {

    static final ZoneId LAGOS = ZoneId.of("Africa/Lagos");
    static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("EEE d MMM, h:mm a", Locale.ENGLISH).withZone(LAGOS);
    static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH).withZone(LAGOS);

    /** One message to one user. {@code email} = also send it by email (subject = title). */
    public record Message(UUID userId, String kind, String title, String body, String link, boolean email,
                          String pill, Map<String, String> rows, String ctaLabel, @Nullable String secondaryLabel,
                          @Nullable String secondaryLink) {
    }

    private final Orders orders;
    private final VendorDirectory vendors;
    private final UserDirectory users;

    ActivityMessages(Orders orders, VendorDirectory vendors, UserDirectory users) {
        this.orders = orders;
        this.vendors = vendors;
        this.users = users;
    }

    public List<Message> of(EventEnvelope event) {
        JsonNode p = event.payload();
        String type = event.type();
        if (type.startsWith("wallet.")) {
            return wallet(type, p);
        }
        if (type.startsWith("listing.")) {
            return listing(type, p);
        }
        if (type.equals(IdentityEvents.PASSWORD_CHANGED)) {
            return List.of(passwordChanged(p));
        }
        if (type.equals(IdentityEvents.SUSPENDED) || type.equals(IdentityEvents.REINSTATED)) {
            return List.of(suspension(type, p));
        }
        if (type.equals(ChatEvents.UNREAD)) {
            String from = p.get("senderName").asString();
            return List.of(new Message(UUID.fromString(p.get("recipientId").asString()), type, "New message from " + from,
                    from + " wrote to you about " + p.get("title").asString() + ". Reply in Kova: never share your phone number or pay outside the app.",
                    "/messages/" + p.get("conversationId").asString(), true, "New message", new LinkedHashMap<>(), "Read and reply", null, null));
        }
        if (type.equals(ReviewEvents.BADGE_EARNED)) {
            return badge(type, p);
        }
        if (type.startsWith("vendor.payout-change-")) {
            return List.of(payoutChange(type, p));
        }
        UUID orderId = UUID.fromString(p.get("orderId").asString());
        OrderSummary o = orders.find(orderId).orElse(null);
        if (o == null) {
            return List.of();
        }
        UUID seller = vendors.find(o.vendorId()).map(VendorDirectory.VendorSummary::userId).orElse(null);
        String store = vendors.find(o.vendorId()).map(VendorDirectory.VendorSummary::storeName).orElse("The seller");
        String buyerLink = "/orders/" + o.id();
        String sellerLink = "/seller/orders/" + o.id();
        List<Message> out = new ArrayList<>();
        Map<String, String> rows = rows(o);

        switch (type) {
            case OrderEvents.PAID -> {
                rows.put("Ship by", when(o.shipBy()));
                out.add(new Message(o.buyerId(), type, "Payment received: your money is safe",
                        "We've got your " + o.total() + ". " + store + " ships by " + when(o.shipBy())
                                + ", and the money only reaches them after you confirm delivery.",
                        buyerLink, true, "Payment received", rows, "View your order", "Download receipt (PDF)",
                        buyerLink + "/receipt"));
                if (seller != null) {
                    out.add(new Message(seller, type, "New order: " + o.title(),
                            "A buyer paid " + o.price() + " for " + o.title() + ". It's held safely by Kova. Ship by "
                                    + when(o.shipBy()) + " and mark it shipped.",
                            sellerLink, true, "New order", rows(o, "Ship by", when(o.shipBy())), "Ship this order", null, null));
                }
            }
            case OrderEvents.PAYMENT_FLAGGED -> out.add(new Message(o.buyerId(), type, "We're checking your payment",
                    "The amount we received doesn't match your order, so we've paused it. Our team will sort it out and contact you.",
                    buyerLink, true, "Payment under review", rows, "View your order", null, null));
            case OrderEvents.SHIPPED -> out.add(new Message(o.buyerId(), type, "Your order is on its way",
                    store + " has shipped " + o.title() + (o.shippedHow() == null ? "" : " " + o.shippedHow()) + ". Expected by "
                            + day(o.expectedBy()) + ". Your 6-digit delivery code is on your order page: give it to the rider only "
                            + "once the item is in your hands. Kova will never ask you for it. Collecting it yourself? "
                            + "Tap \"I've received it\" on your order.",
                    buyerLink, true, "Shipped", rows(o, "Expected by", day(o.expectedBy())), "See your delivery code", null, null));
            case OrderEvents.DELIVERED -> {
                out.add(new Message(o.buyerId(), type, "Delivered: you have 24 hours to check it",
                        "Check " + o.title() + ". Happy with it? Accept it and the seller gets paid. Something wrong? "
                                + "Report it before " + when(o.autoReleaseAt()) + ". After that, the payment goes to the seller.",
                        buyerLink, true, "Delivered", rows(o, "Report a problem by", when(o.autoReleaseAt())), "Accept or report a problem", null, null));
                if (seller != null) {
                    out.add(new Message(seller, type, "Delivered: " + o.title(),
                            "Delivery is confirmed. The buyer has 24 hours to check the item. If they're happy or don't report "
                                    + "a problem, " + o.price() + " goes to your wallet on " + when(o.autoReleaseAt()) + ".",
                            sellerLink, false, "Delivered", rows(o, "Releases", when(o.autoReleaseAt())), "View order", null, null));
                }
            }
            case OrderEvents.CHECK_REMINDER -> out.add(new Message(o.buyerId(), type, "A few hours left to check your order",
                    "If " + o.title() + " is as described, accept it. If not, report a problem before " + when(o.autoReleaseAt())
                            + ". After that, the payment goes to the seller.",
                    buyerLink, true, "Action needed", rows(o, "Report a problem by", when(o.autoReleaseAt())), "Accept or report a problem", null, null));
            case OrderEvents.DELIVERY_CODE_LOCKED -> {
                out.add(new Message(o.buyerId(), type, "Wrong delivery codes were entered for your order",
                        "Someone entered the wrong delivery code 5 times for order " + o.ref() + ", so code entry is locked. "
                                + "If you have the item, tap \"I've received it\" on your order. Never share your code before the "
                                + "item is in your hands. Something not right? Contact Kova support.",
                        buyerLink, true, "Security", rows, "View your order", null, null));
                if (seller != null) {
                    out.add(new Message(seller, type, "Delivery code locked: " + o.title(),
                            "The wrong delivery code was entered 5 times, so code entry is locked for order " + o.ref()
                                    + ". The buyer can still confirm delivery themselves, or Kova support can unlock it.",
                            sellerLink, true, "Code locked", rows, "View order", null, null));
                }
            }
            case OrderEvents.SHIP_OVERDUE -> {
                if (seller != null) {
                    out.add(new Message(seller, type, "Ship today or the order is refunded",
                            "You missed the ship-by date for " + o.title() + ". Ship and mark it shipped before "
                                    + when(o.graceUntil()) + ", or the buyer gets an automatic refund.",
                            sellerLink, true, "Ship-by date missed", rows(o, "Last chance", when(o.graceUntil())), "Ship this order", null, null));
                }
                out.add(new Message(o.buyerId(), type, "Your order is running late",
                        store + " hasn't shipped yet. If they don't ship by " + when(o.graceUntil())
                                + ", you'll get your money back automatically.",
                        buyerLink, false, "Running late", rows, "View your order", null, null));
            }
            case OrderEvents.COMPLETED -> {
                if (seller != null) {
                    out.add(new Message(seller, type, o.price() + " is in your wallet",
                            "The money for " + o.title() + " has been released. You can withdraw it to your bank.",
                            "/seller/wallet", true, "Money released", rows(o, "Released", o.price().toString()), "Go to your wallet", null, null));
                }
                out.add(new Message(o.buyerId(), type, "Order complete",
                        "Thanks for shopping safely. How was " + store + "? Your review helps the next buyer.", buyerLink, false,
                        "Complete", rows, "Leave a review", null, null));
            }
            case OrderEvents.EXPIRED -> out.add(new Message(o.buyerId(), type, "Your checkout expired",
                    "We didn't receive payment for " + o.title() + " in time, so it went back on sale.",
                    o.items().size() == 1 ? "/listings/" + o.listingId() : buyerLink, false, "Expired", rows,
                    o.items().size() == 1 ? "See the listing" : "View your order", null, null));
            case OrderEvents.REFUND_REQUESTED -> {
                out.add(new Message(o.buyerId(), type, "Your refund is on its way",
                        "Order " + o.ref() + " was cancelled (" + reason(p, o) + "). We've asked our payment provider to refund "
                                + money(o.refundAmountKobo()) + ".",
                        buyerLink, false, "Refund started", rows, "View your order", null, null));
                if (seller != null && o.paidAt() != null) {
                    out.add(new Message(seller, type, "Order cancelled: " + o.title(),
                            "Order " + o.ref() + " was cancelled (" + reason(p, o) + "). The buyer is being refunded.",
                            sellerLink, false, "Cancelled", rows, "View order", null, null));
                }
            }
            case OrderEvents.REFUNDED -> out.add(new Message(o.buyerId(), type, "Refund sent: " + money(o.refundAmountKobo()),
                    "Your refund for " + o.title() + " has been sent. Banks can take a few days to show it.",
                    buyerLink, true, "Refunded", rows(o, "Refunded", money(o.refundAmountKobo())), "View your order", null, null));
            case OrderEvents.REFUND_FAILED -> out.add(new Message(o.buyerId(), type, "We're working on your refund",
                    "Our payment provider couldn't complete your refund yet. Our team is on it; you don't need to do anything.",
                    buyerLink, true, "Refund delayed", rows, "View your order", null, null));
            case OrderEvents.SHIP_REMINDER -> {
                if (seller != null) {
                    out.add(new Message(seller, type, "Reminder: ship " + o.title(),
                            "Ship by " + when(o.shipBy()) + " to keep your order on track.", sellerLink, true, "Ship soon",
                            rows(o, "Ship by", when(o.shipBy())), "Ship this order", null, null));
                }
            }
            case OrderEvents.CONFIRM_REMINDER -> out.add(new Message(o.buyerId(), type, "Has your order arrived?",
                    o.title() + " was expected by " + day(o.expectedBy()) + ". Got it? Tap \"I've received it\". Not yet? "
                            + "Report it before " + when(o.autoReleaseAt()) + ", when the payment goes to the seller.",
                    buyerLink, true, "Action needed", rows(o, "Report by", when(o.autoReleaseAt())), "Update your order", null, null));
            case ReviewEvents.POSTED -> {
                int stars = p.path("rating").asInt();
                if (seller != null) {
                    out.add(new Message(seller, type, "New review: " + stars + (stars == 1 ? " star" : " stars"),
                            "A buyer reviewed " + o.title() + ". You can reply once, and everyone will see it.", sellerLink, false,
                            "New review", rows, "Read it", null, null));
                }
            }
            case ReviewEvents.REPLIED -> out.add(new Message(o.buyerId(), type, store + " replied to your review",
                    "See what they said about " + o.title() + ".", buyerLink, false, "Reply", rows, "Read the reply", null, null));
            case DisputeEvents.OPENED -> {
                if (seller != null) {
                    out.add(new Message(seller, type, "A buyer reported a problem",
                            "The buyer of " + o.title() + " opened a dispute. Respond within 48 hours with your side and any photos.",
                            sellerLink, true, "Dispute opened", rows, "Respond now", null, null));
                }
                out.add(new Message(o.buyerId(), type, "We've received your report",
                        "The money for " + o.title() + " stays held while we look into it. The seller has 48 hours to respond.",
                        buyerLink, false, "Dispute opened", rows, "View your order", null, null));
            }
            case DisputeEvents.RESPONDED -> out.add(new Message(o.buyerId(), type, "The seller responded",
                    store + " responded to your report. Kova will now decide.", buyerLink, false, "Under review", rows,
                    "View your order", null, null));
            case DisputeEvents.ESCALATED -> out.add(new Message(o.buyerId(), type, "Kova is reviewing your report",
                    "The seller didn't respond in time. Our team will decide.", buyerLink, false, "Under review", rows,
                    "View your order", null, null));
            case DisputeEvents.RESOLVED -> {
                boolean released = "RELEASED_TO_SELLER".equals(p.path("resolution").asString(""));
                out.add(new Message(o.buyerId(), type, released ? "Dispute closed: payment released" : "Dispute closed: you'll be refunded",
                        released ? "After reviewing the case, Kova released the payment to the seller."
                                : "After reviewing the case, Kova is refunding " + o.price() + " to you.",
                        buyerLink, true, "Dispute resolved", rows, "View your order", null, null));
                if (seller != null) {
                    out.add(new Message(seller, type, released ? "Dispute closed in your favour" : "Dispute closed: buyer refunded",
                            released ? o.price() + " has been released to your wallet."
                                    : "After reviewing the case, Kova refunded the buyer.",
                            sellerLink, true, "Dispute resolved", rows, "View order", null, null));
                }
            }
            default -> {
                // nothing to tell
            }
        }
        return out;
    }

    private List<Message> wallet(String type, JsonNode p) {
        UUID vendorId = UUID.fromString(p.get("vendorId").asString());
        UUID seller = vendors.find(vendorId).map(VendorDirectory.VendorSummary::userId).orElse(null);
        if (seller == null) {
            return List.of();
        }
        String amount = Money.ofKobo(p.get("amountKobo").asLong()).toString();
        Map<String, String> rows = new LinkedHashMap<>(Map.of("Amount", amount));
        String reason = p.path("reason").asString("");
        Message m = switch (type) {
            case WalletEvents.WITHDRAWAL_SUCCEEDED -> new Message(seller, type, amount + " is on its way to your bank",
                    "Your withdrawal was sent. Most banks show it within minutes.", "/seller/wallet", true, "Withdrawal sent",
                    rows, "Go to your wallet", null, null);
            case WalletEvents.WITHDRAWAL_FAILED, WalletEvents.WITHDRAWAL_REVERSED -> new Message(seller, type,
                    "Your withdrawal didn't go through", reason + ". The " + amount + " is back in your Available balance.",
                    "/seller/wallet", true, "Withdrawal failed", rows, "Go to your wallet", null, null);
            case WalletEvents.WITHDRAWAL_REJECTED -> new Message(seller, type, "Your withdrawal was declined",
                    "Kova declined this withdrawal (" + reason + "). The " + amount + " is back in your Available balance.",
                    "/seller/wallet", true, "Withdrawal declined", rows, "Go to your wallet", null, null);
            case WalletEvents.WITHDRAWAL_AWAITING_APPROVAL -> new Message(seller, type, "Your withdrawal is being reviewed",
                    "Withdrawals over ₦500,000 get a quick check by our team before they're sent.", "/seller/wallet", false,
                    "In review", rows, "Go to your wallet", null, null);
            default -> null;
        };
        return m == null ? List.of() : List.of(m);
    }

    /** An admin took a listing down, or brought it back. */
    private List<Message> listing(String type, JsonNode p) {
        UUID seller = vendors.find(UUID.fromString(p.get("vendorId").asString()))
                .map(VendorDirectory.VendorSummary::userId).orElse(null);
        if (seller == null) {
            return List.of();
        }
        String title = p.get("title").asString();
        Map<String, String> rows = new LinkedHashMap<>();
        rows.put("Listing", title);
        if (type.equals(CatalogEvents.TAKEN_DOWN)) {
            rows.put("Reason", p.get("reason").asString());
            return List.of(new Message(seller, type, "We removed your listing: " + title,
                    "Our team reviewed this listing and took it down. Reason: " + p.get("reason").asString()
                            + " Orders already placed on it carry on as normal.",
                    "/seller/listings", true, "Listing removed", rows, "Go to your listings", null, null));
        }
        return List.of(new Message(seller, type, "Your listing is back: " + title,
                "We took another look and restored this listing. It's hidden for now: publish it when you're ready.",
                "/seller/listings/" + p.get("listingId").asString(), true, "Listing restored", rows, "Open your listing", null, null));
    }

    private static Message suspension(String type, JsonNode p) {
        UUID user = UUID.fromString(p.get("userId").asString());
        if (type.equals(IdentityEvents.REINSTATED)) {
            return new Message(user, type, "Your Kova account is open again",
                    "The suspension has been lifted and you can sign in as usual. If you sell on Kova, your listings are paused: "
                            + "check them and put them back on sale.",
                    "/account", true, "Account open", new LinkedHashMap<>(), "Go to your account", null, null);
        }
        String reason = p.get("reason").asString();
        return new Message(user, type, "Your Kova account was suspended",
                "Our team reviewed your account and suspended it, so you can't sign in for now. Orders already paid for carry on: "
                        + "money is released or refunded by the usual rules. Think this is a mistake? Reply to this email.",
                "/", true, "Account suspended", new LinkedHashMap<>(Map.of("Reason", reason)), "Go to Kova", null, null);
    }

    private List<Message> badge(String type, JsonNode p) {
        return vendors.find(UUID.fromString(p.get("vendorId").asString())).map(v -> List.of(new Message(v.userId(), type,
                "You're now a Trusted seller", "Great reviews, orders shipped on time and happy buyers: " + v.storeName()
                        + " has earned the Trusted seller badge. Buyers see it on your store and listings.",
                "/stores/" + v.id(), true, "Badge earned", new LinkedHashMap<>(), "See your store", null, null))).orElse(List.of());
    }

    /** Security emails: whoever asked, the owner of the store hears about it at their own address. */
    private Message payoutChange(String type, JsonNode p) {
        UUID user = UUID.fromString(p.get("userId").asString());
        String to = p.get("bankName").asString() + " " + p.get("account").asString();
        String from = p.get("oldBankName").asString() + " " + p.get("oldAccount").asString();
        Map<String, String> rows = new LinkedHashMap<>();
        rows.put("New account", to);
        rows.put("Current account", from);
        String link = "/seller/settings";
        return switch (type) {
            case VendorEvents.PAYOUT_CHANGE_REQUESTED -> new Message(user, type, "Someone asked to change your payout account",
                    "We were asked to pay you into " + to + " instead. Our team will review it; until then, your money still goes to "
                            + from + ". Wasn't you? Cancel it in your store settings now and change your password.",
                    link, true, "Security", rows, "Review the change", null, null);
            case VendorEvents.PAYOUT_CHANGE_APPROVED -> {
                rows.clear();
                rows.put("New account", to);
                rows.put("Old account", from);
                yield new Message(user, type, "Your payout account was changed",
                        "New withdrawals now go to " + to + ". Wasn't you? Change your password and contact Kova support right away.",
                        link, true, "Security", rows, "Open settings", null, null);
            }
            default -> new Message(user, type, "Your new payout account wasn't approved",
                    "Your money still goes to " + from + ". Reason: " + p.path("reason").asString("") + ".",
                    link, true, "Not approved", rows, "Open settings", null, null);
        };
    }

    /** A security notice: always emailed, so the owner hears about it even if someone else did it. */
    private Message passwordChanged(JsonNode p) {
        UUID userId = UUID.fromString(p.get("userId").asString());
        String when = WHEN.format(Instant.parse(p.get("changedAt").asString()));
        Map<String, String> rows = new LinkedHashMap<>();
        rows.put("When", when + " (Lagos time)");
        rows.put("How", "Forgot password, with a code sent to this email");
        return new Message(userId, IdentityEvents.PASSWORD_CHANGED, "Your Kova password was changed",
                "Your password was just reset, and you were signed out everywhere else. If this was you, there's nothing "
                        + "to do. If it wasn't, reset your password right away: that signs out whoever did it.",
                "/vendor/forgot-password", true, "Security", rows, "Reset your password", null, null);
    }

    public String email(UUID userId) {
        return users.find(userId).map(UserDirectory.UserSummary::email).orElse(null);
    }

    private static Map<String, String> rows(OrderSummary o) {
        Map<String, String> rows = new LinkedHashMap<>();
        rows.put("Order", o.ref());
        rows.put("Item", o.quantity() > 1 ? o.quantity() + " × " + o.title() : o.title());
        rows.put("Total", o.total().toString());
        return rows;
    }

    private static Map<String, String> rows(OrderSummary o, String label, String value) {
        Map<String, String> rows = new LinkedHashMap<>();
        rows.put("Order", o.ref());
        rows.put("Item", o.quantity() > 1 ? o.quantity() + " × " + o.title() : o.title());
        rows.put(label, value);
        return rows;
    }

    private static String reason(JsonNode p, OrderSummary o) {
        String r = p.path("reason").asString(o.closeReason() == null ? "" : o.closeReason());
        return r.isBlank() ? "cancelled" : Character.toLowerCase(r.charAt(0)) + r.substring(1);
    }

    /** A date without the time, e.g. "Mon 21 Dec"; "soon" if unknown. */
    static String day(@Nullable Instant t) {
        return t == null ? "soon" : DAY.format(t);
    }

    static String when(@Nullable Instant t) {
        return t == null ? "soon" : WHEN.format(t);
    }

    private static String money(@Nullable Long kobo) {
        return kobo == null ? "your money" : Money.ofKobo(kobo).toString();
    }
}
