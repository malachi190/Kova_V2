package com.kova.chat.domain;

import static com.kova.chat.domain.ContactKind.ACCOUNT_NUMBER;
import static com.kova.chat.domain.ContactKind.EMAIL;
import static com.kova.chat.domain.ContactKind.LINK;
import static com.kova.chat.domain.ContactKind.OTHER_APP;
import static com.kova.chat.domain.ContactKind.OUTSIDE_PAYMENT;
import static com.kova.chat.domain.ContactKind.PHONE;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ContactDetectorTest {

    @ParameterizedTest
    @ValueSource(strings = {"08031234567", "Call 0803 123 4567 now", "+234 803 123 4567", "2348031234567", "0803-123-4567", "+234 (0) 803 123 4567",
            "0 8 0 3 1 2 3 4 5 6 7", "o8o31234567", "zero eight zero three one two three four five six seven", "０８０３１２３４５６７", "08031234567 08121234567"})
    void phoneNumbers(String text) {
        assertThat(ContactDetector.find(text)).contains(PHONE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0123456789", "GTB 0123456789 Ada", "012 345 6789", "0123-456-789", "0 1 2 3 4 5 6 7 8 9"})
    void accountNumbers(String text) {
        assertThat(ContactDetector.find(text)).containsExactly(ACCOUNT_NUMBER);
    }

    @ParameterizedTest
    @ValueSource(strings = {"WhatsApp me", "are you on whats app?", "watsapp", "wassapp", "what's app", "find me on Telegram", "my IG is adaobi", "@ada_store", "call me", "DM me"})
    void otherApps(String text) {
        assertThat(ContactDetector.find(text)).containsExactly(OTHER_APP);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Let's do this outside Kova", "You can pay me directly", "send your account number", "Send the money to my opay", "Do you do pay on delivery?"})
    void outsidePayments(String text) {
        assertThat(ContactDetector.find(text)).contains(OUTSIDE_PAYMENT);
    }

    @Test
    void emailsAndLinks() {
        assertThat(ContactDetector.find("ada@mail.com")).containsExactly(EMAIL);
        assertThat(ContactDetector.find("ada (at) mail (dot) com")).containsExactly(EMAIL);
        assertThat(ContactDetector.find("ada at gmail")).containsExactly(EMAIL);
        assertThat(ContactDetector.find("see https://example.com/x")).containsExactly(LINK);
        assertThat(ContactDetector.find("wa.me/234")).contains(LINK);
    }

    /** Normal shopping talk must stay quiet, or people stop reading the warning. */
    @ParameterizedTest
    @ValueSource(strings = {"Is it still available?", "Can you do ₦1,500,000?", "₦1000000000", "N25,000 last price", "It cost me 1,250,000.00 in 2024",
            "Can you ship on 23/12/2026 at 14:30?", "2026-12-23 10 am works", "IMEI 356938035643809", "Size 42, 10 pairs, 3 colours",
            "What app does it need?", "What's a good time?", "The signal is strong", "I'll pay on Friday", "one two three testing",
            "iPhone 13 128GB, battery 89%", "Does it have account lock?", "Order KV-8F2K9Q", "Off white, not pure white", "Pay with card please"})
    void ordinaryMessages(String text) {
        assertThat(ContactDetector.find(text)).isEmpty();
    }
}
