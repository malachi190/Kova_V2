package com.kova.identity.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class UserTest {

    private final Instant now = Instant.parse("2026-12-16T10:00:00Z");

    @Test
    void fifthFailedLoginLocksForFifteenMinutes() {
        User user = User.pendingVendor("ada@kova.ng", "+2348031234567", "hash", now);
        for (int i = 0; i < 4; i++) {
            assertThat(user.recordFailedLogin(now, 5, Duration.ofMinutes(15))).isFalse();
        }
        assertThat(user.recordFailedLogin(now, 5, Duration.ofMinutes(15))).isTrue();
        assertThat(user.isLocked(now.plusSeconds(14 * 60))).isTrue();
        assertThat(user.isLocked(now.plusSeconds(15 * 60))).isFalse();
    }

    @Test
    void successfulLoginClearsFailures() {
        User user = User.pendingVendor("ada@kova.ng", "+2348031234567", "hash", now);
        user.recordFailedLogin(now, 5, Duration.ofMinutes(15));
        user.recordSuccessfulLogin(now);
        for (int i = 0; i < 4; i++) {
            assertThat(user.recordFailedLogin(now, 5, Duration.ofMinutes(15))).isFalse();
        }
    }

    @Test
    void vendorsCanAlsoBuy() {
        assertThat(User.pendingVendor("a@b.ng", "+2348031234567", "h", now).roles())
                .containsExactlyInAnyOrder(Role.VENDOR, Role.BUYER);
    }

    @Test
    void becomeSellerAddsPasswordPhoneAndRole() {
        User buyer = User.verifiedBuyer("a@b.ng", now);
        buyer.becomeSeller("+2348031234567", "hash", now);
        assertThat(buyer.roles()).containsExactlyInAnyOrder(Role.BUYER, Role.VENDOR);
        assertThat(buyer.hasPassword()).isTrue();
        assertThat(buyer.isPhoneVerified()).isFalse();
        assertThatThrownBy(() -> buyer.becomeSeller("+2348031234567", "hash", now)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void changingPhoneDropsVerification() {
        User user = User.pendingVendor("a@b.ng", "+2348031234567", "h", now);
        user.verifyPhone(now);
        user.changePhone("+2348031234567", now);
        assertThat(user.isPhoneVerified()).isTrue();
        user.changePhone("+2349031234567", now);
        assertThat(user.isPhoneVerified()).isFalse();
    }

    @Test
    void displayNameFromEmail() {
        assertThat(BuyerProfile.displayNameFromEmail("ada.obi_22@mail.com")).isEqualTo("Ada Obi");
        assertThat(BuyerProfile.displayNameFromEmail("1234@mail.com")).isEqualTo("Kova buyer");
    }
}
