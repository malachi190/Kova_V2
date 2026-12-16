package com.kova.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.kova.IntegrationTest;
import com.kova.identity.application.AdminProvisioning;
import com.kova.identity.application.AdminProvisioning.AdminCredentials;
import com.kova.support.Api.Response;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.dao.DataAccessException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AdminIT extends IntegrationTest {

    @Autowired
    AdminProvisioning provisioning;

    @Autowired
    JdbcClient jdbc;

    @Test
    void adminSignsInWithPasswordAndAuthenticatorCode() {
        AdminCredentials admin = provisioning.createAdmin(uniqueEmail());

        String code = TotpCodes.now(admin.totpSecret());
        Response login = adminLogin(admin, code);
        assertThat(login.status()).isEqualTo(200);
        assertThat(api.get("/api/v1/me", login.text("accessToken")).body().get("roles").toString())
                .isEqualTo("[\"ADMIN\"]");

        // The same code cannot be used twice
        Response replay = adminLogin(admin, code);
        assertThat(replay.status()).isEqualTo(401);
    }

    @Test
    void adminNeedsTheAuthenticatorCode() {
        AdminCredentials admin = provisioning.createAdmin(uniqueEmail());
        String wrong = TotpCodes.now(admin.totpSecret()).equals("000000") ? "111111" : "000000";
        assertThat(adminLogin(admin, wrong).code()).isEqualTo("INVALID_CREDENTIALS");
    }

    @Test
    void adminCannotUseTheVendorLogin() {
        AdminCredentials admin = provisioning.createAdmin(uniqueEmail());
        Response response = api.post("/api/v1/auth/login",
                Map.of("identifier", admin.email(), "password", admin.password()));
        assertThat(response.status()).isEqualTo(401);
    }

    @Test
    void totpSecretIsStoredEncrypted() {
        AdminCredentials admin = provisioning.createAdmin(uniqueEmail());
        String stored = jdbc.sql("SELECT totp_secret_encrypted FROM users WHERE email = :e")
                .param("e", admin.email()).query(String.class).single();
        assertThat(stored).isNotEqualTo(admin.totpSecret()).doesNotContain(admin.totpSecret());
    }

    @Test
    void adminActionsReachTheAuditLog() {
        AdminCredentials admin = provisioning.createAdmin(uniqueEmail());
        String token = adminLogin(admin, TotpCodes.now(admin.totpSecret())).text("accessToken");
        String adminId = api.get("/api/v1/me", token).text("id");

        // Outbox → relay → RabbitMQ → admin.audit consumer → audit_log
        Response page = await().atMost(Duration.ofSeconds(10)).until(
                () -> api.get("/api/v1/admin/audit-log?targetType=user&targetId=" + adminId, token),
                r -> r.body().get("items").size() >= 2);
        assertThat(page.body().get("items").findValuesAsString("action")).contains("admin.created", "admin.login");
        assertThat(page.body().get("items").get(0).get("ip").asString()).isNotBlank();
    }

    @Test
    void auditLogPagesWithACursor() {
        AdminCredentials admin = provisioning.createAdmin(uniqueEmail());
        String token = adminLogin(admin, TotpCodes.now(admin.totpSecret())).text("accessToken");
        await().atMost(Duration.ofSeconds(10)).until(
                () -> api.get("/api/v1/admin/audit-log?limit=100", token).body().get("items").size() >= 2);

        Response first = api.get("/api/v1/admin/audit-log?limit=1", token);
        assertThat(first.body().get("items")).hasSize(1);
        String cursor = first.text("nextCursor");
        Response second = api.get("/api/v1/admin/audit-log?limit=1&cursor=" + cursor, token);
        assertThat(second.body().get("items").get(0).get("id").asString())
                .isNotEqualTo(first.body().get("items").get(0).get("id").asString());
    }

    @Test
    void auditLogIsAppendOnly() {
        assertThatThrownBy(() -> jdbc.sql("DELETE FROM audit_log").update())
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("append-only");
    }

    private Response adminLogin(AdminCredentials admin, String code) {
        return api.post("/api/v1/auth/admin/login",
                Map.of("email", admin.email(), "password", admin.password(), "totpCode", code));
    }

    /** Test-side TOTP: a code for the current step, computed the way an authenticator app would. */
    static final class TotpCodes {
        static String now(String secret) {
            return com.kova.identity.domain.Totp.codeAt(secret, com.kova.identity.domain.Totp.stepAt(Instant.now()));
        }
    }
}
