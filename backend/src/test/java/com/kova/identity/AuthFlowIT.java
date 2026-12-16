package com.kova.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.kova.IntegrationTest;
import com.kova.support.Api.Response;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Sign-up and sign-in end to end: HTTP → services → Postgres/Redis → Mailpit. */
class AuthFlowIT extends IntegrationTest {

    static final String PASSWORD = "correct horse battery";

    @Autowired
    JdbcClient jdbc;

    // ---- vendor ---------------------------------------------------------------------------------

    @Test
    void vendorSignsUpVerifiesEmailAndSignsInWithEmail() {
        String email = uniqueEmail();
        Response signup = api.post("/api/v1/auth/vendor/signup",
                Map.of("email", email.toUpperCase(), "phone", "0803 123 4567", "password", PASSWORD));
        assertThat(signup.status()).isEqualTo(202);
        assertThat(signup.body().get("expiresInSeconds").asLong()).isEqualTo(600);

        // Cannot sign in before confirming the email
        Response early = api.post("/api/v1/auth/login", Map.of("identifier", email, "password", PASSWORD));
        assertThat(early.status()).isEqualTo(403);
        assertThat(early.code()).isEqualTo("EMAIL_NOT_VERIFIED");

        Response verified = api.post("/api/v1/auth/vendor/signup/verify",
                Map.of("email", email, "code", mailpit.latestEmailCode(email)));
        assertThat(verified.status()).isEqualTo(200);
        assertThat(verified.text("tokenType")).isEqualTo("Bearer");

        Response me = api.get("/api/v1/me", verified.text("accessToken"));
        assertThat(me.status()).isEqualTo(200);
        assertThat(me.text("email")).isEqualTo(email);
        assertThat(me.text("phone")).isEqualTo("+2348031234567");
        assertThat(me.body().get("roles").toString()).contains("BUYER", "VENDOR");

        Response login = api.post("/api/v1/auth/login", Map.of("identifier", email, "password", PASSWORD));
        assertThat(login.status()).isEqualTo(200);

        String hash = jdbc.sql("SELECT password_hash FROM users WHERE email = :e").param("e", email)
                .query(String.class).single();
        assertThat(hash).startsWith("$argon2id$");
    }

    @Test
    void emailCanOnlyBeRegisteredOnce() {
        String email = signUpVendor(uniquePhone());
        Response again = api.post("/api/v1/auth/vendor/signup",
                Map.of("email", email, "phone", uniquePhone(), "password", PASSWORD));
        assertThat(again.status()).isEqualTo(409);
        assertThat(again.code()).isEqualTo("EMAIL_TAKEN");
    }

    @Test
    void signsInWithVerifiedPhoneOnly() {
        String phone = uniquePhone();
        String email = signUpVendor(phone);
        String token = login(email).text("accessToken");

        // Phone not verified yet: phone sign-in does not find the account
        assertThat(api.post("/api/v1/auth/login", Map.of("identifier", phone, "password", PASSWORD)).status())
                .isEqualTo(401);

        assertThat(api.post("/api/v1/me/phone/code", Map.of("phone", phone), token).status()).isEqualTo(202);
        Response verified = api.post("/api/v1/me/phone/verify", Map.of("code", mailpit.latestSmsCode(phone)), token);
        assertThat(verified.status()).isEqualTo(200);
        assertThat(verified.body().get("phoneVerified").asBoolean()).isTrue();

        String national = "0" + phone.substring(4);
        assertThat(api.post("/api/v1/auth/login", Map.of("identifier", national, "password", PASSWORD)).status())
                .isEqualTo(200);
    }

    @Test
    void fiveWrongPasswordsLockTheAccount() {
        String email = signUpVendor(uniquePhone());
        for (int i = 0; i < 5; i++) {
            Response wrong = api.post("/api/v1/auth/login", Map.of("identifier", email, "password", "wrong password!"));
            assertThat(wrong.status()).isEqualTo(401);
            assertThat(wrong.code()).isEqualTo("INVALID_CREDENTIALS");
        }
        Response locked = api.post("/api/v1/auth/login", Map.of("identifier", email, "password", PASSWORD));
        assertThat(locked.status()).isEqualTo(423);
        assertThat(locked.code()).isEqualTo("ACCOUNT_LOCKED");
    }

    @Test
    void unknownUserAndWrongPasswordLookTheSame() {
        Response unknown = api.post("/api/v1/auth/login", Map.of("identifier", uniqueEmail(), "password", PASSWORD));
        assertThat(unknown.status()).isEqualTo(401);
        assertThat(unknown.code()).isEqualTo("INVALID_CREDENTIALS");
    }

    // ---- buyer ----------------------------------------------------------------------------------

    @Test
    void buyerSignsInWithEmailCodeAndAccountIsCreated() {
        String email = uniqueEmail();
        assertThat(api.post("/api/v1/auth/buyer/code", Map.of("email", email)).status()).isEqualTo(202);
        Response tokens = api.post("/api/v1/auth/buyer/verify",
                Map.of("email", email, "code", mailpit.latestEmailCode(email)));
        assertThat(tokens.status()).isEqualTo(200);

        Response me = api.get("/api/v1/me", tokens.text("accessToken"));
        assertThat(me.body().get("roles").toString()).isEqualTo("[\"BUYER\"]");
        assertThat(me.text("displayName")).isNotBlank();
    }

    @Test
    void codeWorksOnceAndOnlyForItsPurpose() {
        String email = uniqueEmail();
        api.post("/api/v1/auth/buyer/code", Map.of("email", email));
        String code = mailpit.latestEmailCode(email);

        Response wrongPurpose = api.post("/api/v1/auth/vendor/signup/verify", Map.of("email", email, "code", code));
        assertThat(wrongPurpose.code()).isEqualTo("INVALID_CODE");

        assertThat(api.post("/api/v1/auth/buyer/verify", Map.of("email", email, "code", code)).status()).isEqualTo(200);
        Response reused = api.post("/api/v1/auth/buyer/verify", Map.of("email", email, "code", code));
        assertThat(reused.status()).isEqualTo(400);
        assertThat(reused.code()).isEqualTo("INVALID_CODE");
    }

    @Test
    void codeIsDiscardedAfterFiveWrongGuesses() {
        String email = uniqueEmail();
        api.post("/api/v1/auth/buyer/code", Map.of("email", email));
        String code = mailpit.latestEmailCode(email);
        String wrong = code.equals("000000") ? "111111" : "000000";
        for (int i = 0; i < 5; i++) {
            assertThat(api.post("/api/v1/auth/buyer/verify", Map.of("email", email, "code", wrong)).code())
                    .isEqualTo("INVALID_CODE");
        }
        assertThat(api.post("/api/v1/auth/buyer/verify", Map.of("email", email, "code", code)).code())
                .isEqualTo("INVALID_CODE");
    }

    @Test
    void codeCannotOpenAPasswordAccount() {
        String email = signUpVendor(uniquePhone());
        api.post("/api/v1/auth/buyer/code", Map.of("email", email));
        Response response = api.post("/api/v1/auth/buyer/verify",
                Map.of("email", email, "code", mailpit.latestEmailCode(email)));
        assertThat(response.status()).isEqualTo(403);
        assertThat(response.code()).isEqualTo("PASSWORD_LOGIN_REQUIRED");
    }

    @Test
    void codeIsStoredHashedNeverInPlainText() {
        String email = uniqueEmail();
        api.post("/api/v1/auth/buyer/code", Map.of("email", email));
        String code = mailpit.latestEmailCode(email);
        Long outboxHits = jdbc.sql("SELECT count(*) FROM outbox WHERE payload::text LIKE :c")
                .param("c", "%" + code + "%").query(Long.class).single();
        assertThat(outboxHits).isZero();
    }

    // ---- tokens ---------------------------------------------------------------------------------

    @Test
    void refreshRotatesAndReuseRevokesTheWholeSession() {
        Response first = buyerTokens();
        String original = first.text("refreshToken");

        Response second = api.post("/api/v1/auth/refresh", Map.of("refreshToken", original));
        assertThat(second.status()).isEqualTo(200);
        String rotated = second.text("refreshToken");
        assertThat(rotated).isNotEqualTo(original);

        // The old token shows up again: someone copied it. Both tokens die.
        Response reuse = api.post("/api/v1/auth/refresh", Map.of("refreshToken", original));
        assertThat(reuse.status()).isEqualTo(401);
        assertThat(reuse.code()).isEqualTo("REFRESH_TOKEN_REUSED");
        assertThat(api.post("/api/v1/auth/refresh", Map.of("refreshToken", rotated)).code())
                .isEqualTo("INVALID_REFRESH_TOKEN");
    }

    @Test
    void logoutEndsTheSession() {
        String refresh = buyerTokens().text("refreshToken");
        assertThat(api.post("/api/v1/auth/logout", Map.of("refreshToken", refresh)).status()).isEqualTo(204);
        assertThat(api.post("/api/v1/auth/refresh", Map.of("refreshToken", refresh)).status()).isEqualTo(401);
    }

    @Test
    void protectedEndpointsNeedAValidToken() {
        Response none = api.get("/api/v1/me", null);
        assertThat(none.status()).isEqualTo(401);
        assertThat(none.code()).isEqualTo("UNAUTHORIZED");
        assertThat(none.headers().getFirst("WWW-Authenticate")).startsWith("Bearer");

        assertThat(api.get("/api/v1/me", "not.a.jwt").status()).isEqualTo(401);
    }

    @Test
    void buyerCannotUseVendorOrAdminEndpoints() {
        String token = buyerTokens().text("accessToken");
        Response vendor = api.get("/api/v1/vendor/profile", token);
        assertThat(vendor.status()).isEqualTo(403);
        assertThat(vendor.code()).isEqualTo("FORBIDDEN");
        assertThat(api.get("/api/v1/admin/audit-log", token).status()).isEqualTo(403);
    }

    @Test
    void validationErrorsListTheFields() {
        Response bad = api.post("/api/v1/auth/vendor/signup", Map.of("email", "nope", "phone", "1", "password", "short"));
        assertThat(bad.status()).isEqualTo(400);
        assertThat(bad.code()).isEqualTo("VALIDATION_FAILED");
        assertThat(bad.body().get("errors").toString()).contains("email", "password");
    }

    // ---- helpers --------------------------------------------------------------------------------

    /** Signs up and verifies a vendor; returns the email. */
    String signUpVendor(String phone) {
        String email = uniqueEmail();
        api.post("/api/v1/auth/vendor/signup", Map.of("email", email, "phone", phone, "password", PASSWORD));
        assertThat(api.post("/api/v1/auth/vendor/signup/verify",
                Map.of("email", email, "code", mailpit.latestEmailCode(email))).status()).isEqualTo(200);
        return email;
    }

    Response login(String email) {
        return api.post("/api/v1/auth/login", Map.of("identifier", email, "password", PASSWORD));
    }

    Response buyerTokens() {
        String email = uniqueEmail();
        api.post("/api/v1/auth/buyer/code", Map.of("email", email));
        return api.post("/api/v1/auth/buyer/verify", Map.of("email", email, "code", mailpit.latestEmailCode(email)));
    }
}
