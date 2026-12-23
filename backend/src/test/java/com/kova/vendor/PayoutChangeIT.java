package com.kova.vendor;

import static org.assertj.core.api.Assertions.assertThat;

import com.kova.IntegrationTest;
import com.kova.support.Api.Response;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.JsonNode;

/** Changing the payout account: emailed code → name check → admin decision, with an email at each step. */
class PayoutChangeIT extends IntegrationTest {

    static final String PATH = "/api/v1/vendor/bank-account/change";
    static final String ADMIN = "/api/v1/admin/payout-changes";

    @Autowired
    JdbcClient jdbc;

    String code(Seller s) {
        assertThat(api.post(PATH + "-code", null, s.token()).status()).isEqualTo(204);
        return mailpit.latestEmailCode(s.email());
    }

    Response ask(Seller s, String account, String code) {
        return api.post(PATH, Map.of("bankCode", "044", "accountNumber", account, "code", code), s.token());
    }

    String recipient(Seller s) {
        return jdbc.sql("SELECT recipient_code FROM vendor_profiles WHERE id = :id").param("id", UUID.fromString(s.vendorId()))
                .query(String.class).single();
    }

    JsonNode waiting(Seller s, String admin) {
        for (JsonNode c : api.get(ADMIN, admin).body()) {
            if (c.get("vendorId").asString().equals(s.vendorId())) {
                return c;
            }
        }
        return null;
    }

    @Test
    void approvedChangeReplacesTheAccount() {
        Seller s = seller();
        String old = recipient(s);
        Response asked = ask(s, "0987654321", code(s));
        assertThat(asked.status()).isEqualTo(202);
        JsonNode bank = asked.body().get("bankAccount");
        assertThat(bank.get("accountNumber").asString()).isEqualTo("******6781"); // still the old one
        assertThat(bank.get("lastChange").get("status").asString()).isEqualTo("PENDING");
        assertThat(recipient(s)).isEqualTo(old);
        assertThat(mailpit.latestHtml(s.email(), "Someone asked to change your payout account")).contains("******4321").contains("******6781");
        assertThat(api.post(PATH + "-code", null, s.token()).code()).isEqualTo("CHANGE_PENDING");

        String admin = adminToken();
        JsonNode c = waiting(s, admin);
        assertThat(c.get("oldAccount").asString()).isEqualTo("******6781");
        assertThat(c.get("change").get("accountName").asString()).isNotBlank();
        String id = c.get("change").get("id").asString();
        assertThat(api.get(ADMIN, s.token()).status()).isEqualTo(403);
        assertThat(api.post(ADMIN + "/" + id + "/approve", null, admin).status()).isEqualTo(200);
        assertThat(api.post(ADMIN + "/" + id + "/approve", null, admin).code()).isEqualTo("NOT_PENDING");

        assertThat(api.get("/api/v1/vendor/profile", s.token()).body().get("bankAccount").get("accountNumber").asString()).isEqualTo("******4321");
        assertThat(recipient(s)).isNotEqualTo(old);
        assertThat(mailpit.latestHtml(s.email(), "Your payout account was changed")).contains("******4321");
    }

    @Test
    void rejectedOrCancelledKeepsTheOldAccount() {
        Seller s = seller();
        String old = recipient(s);
        ask(s, "0987654321", code(s));
        String admin = adminToken();
        String id = waiting(s, admin).get("change").get("id").asString();
        assertThat(api.post(ADMIN + "/" + id + "/reject", Map.of("reason", "Please call us first"), admin).status()).isEqualTo(200);
        assertThat(mailpit.latestHtml(s.email(), "wasn't approved")).contains("Please call us first");

        assertThat(ask(s, "0987654322", code(s)).status()).isEqualTo(202);
        assertThat(api.delete(PATH, s.token()).body().get("bankAccount").get("lastChange").get("status").asString()).isEqualTo("CANCELLED");
        assertThat(api.delete(PATH, s.token()).code()).isEqualTo("NO_PENDING_CHANGE");
        assertThat(recipient(s)).isEqualTo(old);
    }

    @Test
    void needsTheCodeAndTheSellersOwnName() {
        Seller s = seller();
        String code = code(s);
        assertThat(ask(s, "0987654321", code.equals("000000") ? "111111" : "000000").code()).isEqualTo("INVALID_CODE");
        assertThat(ask(s, "0987654329", code).code()).isEqualTo("ACCOUNT_NAME_MISMATCH"); // …9: someone else's (simulator)
        assertThat(waiting(s, adminToken())).isNull();
        assertThat(ask(s, "0987654321", code).status()).isEqualTo(202); // the code still works after a typo
    }
}
