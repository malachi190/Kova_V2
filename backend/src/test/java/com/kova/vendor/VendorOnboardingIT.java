package com.kova.vendor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.kova.IntegrationTest;
import com.kova.support.Api.Response;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Onboarding end to end, with the simulated KYC and banking providers:
 * become a seller → verify phone → create store → BVN (checked by the worker) → payout account.
 */
class VendorOnboardingIT extends IntegrationTest {

    static final String PASSWORD = "correct horse battery";

    @Autowired
    JdbcClient jdbc;

    @Autowired
    AmqpAdmin amqp;

    @Test
    void buyerBecomesAVerifiedSellerWithAPayoutAccount() {
        String email = uniqueEmail();
        api.post("/api/v1/auth/buyer/code", Map.of("email", email));
        String buyerToken = api.post("/api/v1/auth/buyer/verify",
                Map.of("email", email, "code", mailpit.latestEmailCode(email))).text("accessToken");
        assertThat(api.get("/api/v1/vendor/profile", buyerToken).status()).isEqualTo(403);

        String phone = uniquePhone();
        Response seller = api.post("/api/v1/me/become-seller", Map.of("password", PASSWORD, "phone", phone), buyerToken);
        assertThat(seller.status()).isEqualTo(200);
        String token = seller.text("accessToken");
        assertThat(api.get("/api/v1/vendor/profile", token).code()).isEqualTo("NO_VENDOR_PROFILE");

        Response created = api.post("/api/v1/vendor/profile", profile("Ada's Fabrics " + suffix()), token);
        assertThat(created.status()).isEqualTo(201);
        assertThat(created.body().get("kyc").get("status").asString()).isEqualTo("UNVERIFIED");
        assertThat(created.body().get("canSell").asBoolean()).isFalse();

        // KYC needs a verified phone first
        Response noPhone = api.post("/api/v1/vendor/kyc", kyc("22212345671"), token);
        assertThat(noPhone.status()).isEqualTo(422);
        assertThat(noPhone.code()).isEqualTo("PHONE_NOT_VERIFIED");
        verifyPhone(token, phone);

        Response submitted = api.post("/api/v1/vendor/kyc", kyc("22212345671"), token);
        assertThat(submitted.status()).isEqualTo(202);
        assertThat(submitted.body().get("kyc").get("status").asString()).isEqualTo("PENDING");
        assertThat(submitted.body().get("kyc").get("bvnLast4").asString()).isEqualTo("5671");

        Response verified = awaitKyc(token, "VERIFIED");
        assertThat(verified.body().get("canSell").asBoolean()).isTrue();
        assertThat(mailpit.latest(email, "You're verified")).isNotNull();

        Response bank = api.post("/api/v1/vendor/bank-account",
                Map.of("bankCode", "058", "accountNumber", "0123456781"), token);
        assertThat(bank.status()).isEqualTo(200);
        assertThat(bank.body().get("bankAccount").get("status").asString()).isEqualTo("VERIFIED");
        assertThat(bank.body().get("bankAccount").get("bankName").asString()).isEqualTo("Guaranty Trust Bank");
        assertThat(bank.body().get("bankAccount").get("accountName").asString()).isEqualTo("OBI ADA CHIOMA");
        assertThat(bank.body().get("bankAccount").get("accountNumber").asString()).isEqualTo("******6781");

        Response again = api.post("/api/v1/vendor/bank-account",
                Map.of("bankCode", "058", "accountNumber", "0123456782"), token);
        assertThat(again.code()).isEqualTo("BANK_ACCOUNT_SET");

        String vendorId = bank.text("id");
        String recipient = jdbc.sql("SELECT recipient_code FROM vendor_profiles WHERE id = :id")
                .param("id", UUID.fromString(vendorId)).query(String.class).single();
        assertThat(recipient).startsWith("RCP_sim_");
    }

    @Test
    void rejectedKycCanBeFixedAndResubmitted() {
        String token = verifiedVendorWithStore();
        api.post("/api/v1/vendor/kyc", kyc("22212345679"), token); // simulator: ...9 = no match
        Response rejected = awaitKyc(token, "REJECTED");
        assertThat(rejected.body().get("kyc").get("failureReason").asString()).contains("does not match");

        // Legal name can be corrected after a rejection, then KYC resubmitted
        assertThat(api.patch("/api/v1/vendor/profile", Map.of("middleName", ""), token).status()).isEqualTo(200);
        assertThat(api.post("/api/v1/vendor/kyc", kyc("22212345671"), token).status()).isEqualTo(202);
        awaitKyc(token, "VERIFIED");
    }

    @Test
    void unknownBvnIsRejected() {
        String token = verifiedVendorWithStore();
        api.post("/api/v1/vendor/kyc", kyc("22212345670"), token); // ...0 = not found
        assertThat(awaitKyc(token, "REJECTED").body().get("kyc").get("failureReason").asString())
                .contains("could not find");
    }

    @Test
    void providerOutageRetriesThenParksInTheDlqAndKycStaysPending() {
        String dlq = "kova.vendor.kyc-check.dlq";
        long before = dlqCount(dlq);
        String token = verifiedVendorWithStore();
        api.post("/api/v1/vendor/kyc", kyc("22212345678"), token); // ...8 = provider unavailable

        await().atMost(Duration.ofSeconds(15)).until(() -> dlqCount(dlq) > before);
        assertThat(api.get("/api/v1/vendor/profile", token).body().get("kyc").get("status").asString())
                .isEqualTo("PENDING");
        // While PENDING, a second submission is refused
        assertThat(api.post("/api/v1/vendor/kyc", kyc("22212345671"), token).code())
                .isEqualTo("KYC_IN_PROGRESS_OR_DONE");
    }

    @Test
    void bvnIsStoredEncrypted() {
        String token = verifiedVendorWithStore();
        String id = api.post("/api/v1/vendor/kyc", kyc("22298765431"), token).text("id");
        Map<String, Object> row = jdbc.sql("SELECT bvn_encrypted, bvn_last4 FROM vendor_profiles WHERE id = :id")
                .param("id", UUID.fromString(id)).query().singleRow();
        assertThat((String) row.get("bvn_encrypted")).doesNotContain("22298765431");
        assertThat(row.get("bvn_last4")).isEqualTo("5431");
        Long inOutbox = jdbc.sql("SELECT count(*) FROM outbox WHERE payload::text LIKE '%22298765431%'")
                .query(Long.class).single();
        assertThat(inOutbox).isZero();
    }

    @Test
    void legalNameIsLockedOnceKycIsSubmitted() {
        String token = verifiedVendorWithStore();
        api.post("/api/v1/vendor/kyc", kyc("22212345671"), token);
        awaitKyc(token, "VERIFIED");
        assertThat(api.patch("/api/v1/vendor/profile", Map.of("firstName", "Someone"), token).code())
                .isEqualTo("LEGAL_NAME_LOCKED");
        // The store name can still change
        assertThat(api.patch("/api/v1/vendor/profile", Map.of("storeName", "New Name " + suffix()), token).status())
                .isEqualTo(200);
    }

    @Test
    void bankAccountChecks() {
        String token = verifiedVendorWithStore();
        Response tooEarly = api.post("/api/v1/vendor/bank-account",
                Map.of("bankCode", "058", "accountNumber", "0123456781"), token);
        assertThat(tooEarly.code()).isEqualTo("KYC_REQUIRED");

        api.post("/api/v1/vendor/kyc", kyc("22212345671"), token);
        awaitKyc(token, "VERIFIED");

        assertThat(api.post("/api/v1/vendor/bank-account",
                Map.of("bankCode", "999", "accountNumber", "0123456781"), token).code()).isEqualTo("UNKNOWN_BANK");
        assertThat(api.post("/api/v1/vendor/bank-account",
                Map.of("bankCode", "058", "accountNumber", "0123456780"), token).code()).isEqualTo("ACCOUNT_NOT_FOUND");
        Response mismatch = api.post("/api/v1/vendor/bank-account",
                Map.of("bankCode", "058", "accountNumber", "0123456789"), token);
        assertThat(mismatch.code()).isEqualTo("ACCOUNT_NAME_MISMATCH");
        // A failed check leaves no half-set account behind
        assertThat(api.get("/api/v1/vendor/profile", token).body().get("bankAccount").get("status").asString())
                .isEqualTo("NONE");
    }

    @Test
    void storeNamesAreUniqueIgnoringCase() {
        String name = "Mama Put " + suffix();
        api.post("/api/v1/vendor/profile", profile(name), vendorToken(uniquePhone()));
        Response taken = api.post("/api/v1/vendor/profile", profile(name.toUpperCase()), vendorToken(uniquePhone()));
        assertThat(taken.status()).isEqualTo(409);
        assertThat(taken.code()).isEqualTo("STORE_NAME_TAKEN");
    }

    @Test
    void bankListIsPublic() {
        Response banks = api.get("/api/v1/vendor/banks", null);
        assertThat(banks.status()).isEqualTo(200);
        assertThat(banks.body().findValuesAsString("code")).contains("058", "044");
    }

    @Test
    void vendorActionsAreAudited() {
        String token = verifiedVendorWithStore();
        String vendorId = api.post("/api/v1/vendor/kyc", kyc("22212345671"), token).text("id");
        awaitKyc(token, "VERIFIED");
        Long rows = await().atMost(Duration.ofSeconds(10)).until(() -> jdbc.sql("""
                        SELECT count(*) FROM audit_log WHERE target_type = 'vendor' AND target_id = :id
                        AND action IN ('vendor.kyc-submitted', 'vendor.kyc-verified')
                        """).param("id", vendorId).query(Long.class).single(), n -> n == 2);
        assertThat(rows).isEqualTo(2);
    }

    // ---- helpers --------------------------------------------------------------------------------

    /** Vendor signed up directly, phone verified, store created. Returns an access token. */
    String verifiedVendorWithStore() {
        String phone = uniquePhone();
        String token = vendorToken(phone);
        verifyPhone(token, phone);
        assertThat(api.post("/api/v1/vendor/profile", profile("Store " + suffix()), token).status()).isEqualTo(201);
        return token;
    }

    String vendorToken(String phone) {
        String email = uniqueEmail();
        api.post("/api/v1/auth/vendor/signup", Map.of("email", email, "phone", phone, "password", PASSWORD));
        return api.post("/api/v1/auth/vendor/signup/verify",
                Map.of("email", email, "code", mailpit.latestEmailCode(email))).text("accessToken");
    }

    void verifyPhone(String token, String phone) {
        assertThat(api.post("/api/v1/me/phone/code", Map.of("phone", phone), token).status()).isEqualTo(202);
        assertThat(api.post("/api/v1/me/phone/verify", Map.of("code", mailpit.latestSmsCode(phone)), token).status())
                .isEqualTo(200);
    }

    Response awaitKyc(String token, String status) {
        return await().atMost(Duration.ofSeconds(10)).until(() -> api.get("/api/v1/vendor/profile", token),
                r -> r.body().get("kyc").get("status").asString().equals(status));
    }

    long dlqCount(String queue) {
        var info = amqp.getQueueInfo(queue);
        return info == null ? 0 : info.getMessageCount();
    }

    static Map<String, Object> profile(String storeName) {
        Map<String, Object> body = new HashMap<>();
        body.put("storeName", storeName);
        body.put("firstName", "Ada");
        body.put("middleName", "Chioma");
        body.put("lastName", "Obi");
        return body;
    }

    static Map<String, Object> kyc(String bvn) {
        return Map.of("bvn", bvn, "dateOfBirth", "1990-05-17");
    }

    static String suffix() {
        return UUID.randomUUID().toString().substring(0, 8);
    }
}
