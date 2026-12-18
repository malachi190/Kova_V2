package com.kova.notifications;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.kova.IntegrationTest;
import com.kova.notifications.application.EmailSender;
import com.kova.support.FlakyEmail;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * One event emails the buyer and the seller. When the seller's email fails, the event is retried,
 * and the buyer must still get exactly one email (the owner got four copies before this fix).
 */
class EmailOncePerRecipientIT extends IntegrationTest {

    @Autowired
    EmailSender email;

    FlakyEmail flaky() {
        return (FlakyEmail) email;
    }

    @Test
    void aTemporaryFailureRetriesOnlyTheFailedRecipient() {
        Seller seller = seller();
        Buyer buyer = buyer();
        flaky().failTemporarily(seller.email(), 1);

        paidOrder(seller, buyer, 12_000);

        await().atMost(Duration.ofSeconds(10)).until(() -> mailpit.count(seller.email(), "New order") == 1);
        assertThat(mailpit.count(buyer.email(), "Payment received")).isEqualTo(1);
    }

    @Test
    void aRefusedAddressIsNotRetriedAndOthersGetOneEmail() throws InterruptedException {
        Seller seller = seller();
        Buyer buyer = buyer();
        flaky().refuse(seller.email());

        paidOrder(seller, buyer, 12_000);

        await().atMost(Duration.ofSeconds(10)).until(() -> mailpit.count(buyer.email(), "Payment received") == 1);
        Thread.sleep(2_000); // longer than all three test retries (200ms each)
        assertThat(mailpit.count(buyer.email(), "Payment received")).isEqualTo(1);
        assertThat(mailpit.count(seller.email(), "New order")).isZero();
    }
}
