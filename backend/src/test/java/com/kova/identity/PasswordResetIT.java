package com.kova.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.kova.IntegrationTest;
import com.kova.identity.application.AdminProvisioning;
import com.kova.support.Api.Response;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Forgot password: email → code → new password, signed in, other devices signed out. */
class PasswordResetIT extends IntegrationTest {

    static final String OLD = "correct horse battery";
    static final String NEW = "a brand new passphrase";

    @Autowired
    AdminProvisioning admins;

    String vendor() {
        String email = uniqueEmail();
        api.post("/api/v1/auth/vendor/signup", Map.of("email", email, "phone", uniquePhone(), "password", OLD));
        api.post("/api/v1/auth/vendor/signup/verify", Map.of("email", email, "code", mailpit.latestEmailCode(email)));
        return email;
    }

    Response login(String email, String password) {
        return api.post("/api/v1/auth/login", Map.of("email", email, "password", password));
    }

    Response forgot(String email) {
        return api.post("/api/v1/auth/password/forgot", Map.of("email", email));
    }

    Response reset(String email, String code, String password) {
        return api.post("/api/v1/auth/password/reset", Map.of("email", email, "code", code, "newPassword", password));
    }

    @Test
    void resetsThePasswordSignsInAndSignsOutOtherDevices() {
        String email = vendor();
        String oldSession = login(email, OLD).text("refreshToken");

        Response sent = forgot(email.toUpperCase());
        assertThat(sent.status()).isEqualTo(202);
        assertThat(mailpit.latestText(email, "is your Kova code")).contains("reset your Kova password");

        Response done = reset(email, mailpit.latestEmailCode(email), NEW);
        assertThat(done.status()).isEqualTo(200);
        assertThat(api.get("/api/v1/me", done.text("accessToken")).text("email")).isEqualTo(email);

        assertThat(login(email, OLD).code()).isEqualTo("INVALID_CREDENTIALS");
        assertThat(login(email, NEW).status()).isEqualTo(200);
        assertThat(api.post("/api/v1/auth/refresh", Map.of("refreshToken", oldSession)).status()).isEqualTo(401);
        // A "was this you?" email, and the same notice in the bell.
        await().atMost(Duration.ofSeconds(10)).until(() -> mailpit.count(email) >= 3);
        String html = mailpit.latestHtml(email, "Your Kova password was changed");
        assertThat(html).contains("signed out everywhere else", "Reset your password", "/vendor/forgot-password")
                .doesNotContain(" th:");
        String token = done.text("accessToken");
        await().atMost(Duration.ofSeconds(10)).until(() -> api.get("/api/v1/notifications", token).body().get("unread").asLong() >= 1);
    }

    @Test
    void liftsALockFromWrongPasswords() {
        String email = vendor();
        for (int i = 0; i < 5; i++) {
            login(email, "wrong password!!");
        }
        assertThat(login(email, OLD).code()).isEqualTo("ACCOUNT_LOCKED");
        forgot(email);
        assertThat(reset(email, mailpit.latestEmailCode(email), NEW).status()).isEqualTo(200);
        assertThat(login(email, NEW).status()).isEqualTo(200);
    }

    @Test
    void codeIsSingleUseAndOnlyForResets() {
        String email = vendor();
        forgot(email);
        String code = mailpit.latestEmailCode(email);
        assertThat(reset(email, "000000".equals(code) ? "111111" : "000000", NEW).code()).isEqualTo("INVALID_CODE");
        assertThat(reset(email, code, NEW).status()).isEqualTo(200);
        assertThat(reset(email, code, "yet another passphrase").code()).isEqualTo("INVALID_CODE");

        // A sign-in code for the same email can't reset the password.
        api.post("/api/v1/auth/buyer/code", Map.of("email", email));
        assertThat(reset(email, mailpit.latestEmailCode(email), "yet another passphrase").code()).isEqualTo("INVALID_CODE");
    }

    @Test
    void sameAnswerButNoEmailForUnknownBuyerOrAdmin() {
        String unknown = uniqueEmail();
        String buyer = uniqueEmail();
        api.post("/api/v1/auth/buyer/code", Map.of("email", buyer));
        api.post("/api/v1/auth/buyer/verify", Map.of("email", buyer, "code", mailpit.latestEmailCode(buyer)));
        String admin = admins.createAdmin(uniqueEmail()).email();
        int buyerMails = mailpit.count(buyer);

        Response vendorAnswer = forgot(vendor());
        for (String email : new String[] {unknown, buyer, admin}) {
            Response r = forgot(email);
            assertThat(r.status()).isEqualTo(202);
            assertThat(r.body()).isEqualTo(vendorAnswer.body());
        }
        assertThat(mailpit.count(unknown)).isZero();
        assertThat(mailpit.count(buyer)).isEqualTo(buyerMails);
        assertThat(mailpit.count(admin)).isZero();
    }

    @Test
    void newPasswordMustBeLongEnough() {
        String email = vendor();
        forgot(email);
        Response r = reset(email, mailpit.latestEmailCode(email), "short");
        assertThat(r.status()).isEqualTo(400);
        assertThat(login(email, OLD).status()).isEqualTo(200);
    }
}
