package com.kova.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.kova.IntegrationTest;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class SavedAddressIT extends IntegrationTest {

    static final String PATH = "/api/v1/me/addresses";

    Map<String, Object> address(String city, boolean makeDefault) {
        Map<String, Object> body = new HashMap<>(ADDRESS);
        body.put("city", city);
        body.put("makeDefault", makeDefault);
        return body;
    }

    String id(JsonNode list, int i) {
        return list.get(i).get("id").asString();
    }

    @Test
    void thereIsAlwaysOneDefaultAndItComesFirst() {
        String token = buyer().token();
        JsonNode list = api.post(PATH, address("Ikeja", false), token).body();
        assertThat(list.get(0).get("isDefault").asBoolean()).isTrue();
        list = api.post(PATH, address("Lekki", false), token).body();
        assertThat(list.get(0).get("city").asString()).isEqualTo("Ikeja");
        list = api.post(PATH + "/" + id(list, 1) + "/default", null, token).body();
        assertThat(list.get(0).get("city").asString()).isEqualTo("Lekki");
        assertThat(list.get(1).get("isDefault").asBoolean()).isFalse();

        list = api.put(PATH + "/" + id(list, 1), address("Yaba", true), token).body();
        assertThat(list.get(0).get("city").asString()).isEqualTo("Yaba");
        list = api.delete(PATH + "/" + id(list, 0), token).body();
        assertThat(list).hasSize(1);
        assertThat(list.get(0).get("isDefault").asBoolean()).isTrue();
    }

    @Test
    void onlyTheOwnerCanTouchThem() {
        String token = buyer().token();
        String id = id(api.post(PATH, address("Ikeja", false), token).body(), 0);
        String other = buyer().token();
        assertThat(api.get(PATH, other).body()).isEmpty();
        assertThat(api.put(PATH + "/" + id, address("Lekki", false), other).status()).isEqualTo(404);
        assertThat(api.post(PATH + "/" + id + "/default", null, other).status()).isEqualTo(404);
        assertThat(api.delete(PATH + "/" + id, other).status()).isEqualTo(404);
        assertThat(api.get(PATH, null).status()).isEqualTo(401);
        assertThat(api.get(PATH, token).body().get(0).get("city").asString()).isEqualTo("Ikeja");
    }

    @Test
    void tenAtMostAndThePhoneIsChecked() {
        String token = buyer().token();
        Map<String, Object> bad = address("Ikeja", false);
        bad.put("phone", "call me");
        assertThat(api.post(PATH, bad, token).status()).isEqualTo(400);
        for (int i = 0; i < 10; i++) {
            assertThat(api.post(PATH, address("City " + i, false), token).status()).isEqualTo(201);
        }
        assertThat(api.post(PATH, address("One more", false), token).code()).isEqualTo("TOO_MANY_ADDRESSES");
    }

    @Test
    void buyersAndSellersCanChangeTheirDisplayName() {
        assertThat(api.patch("/api/v1/me", Map.of("displayName", "Ada O."), buyer().token()).text("displayName")).isEqualTo("Ada O.");
        String seller = seller().token();
        api.patch("/api/v1/me", Map.of("displayName", "Ben"), seller);
        assertThat(api.get("/api/v1/me", seller).text("displayName")).isEqualTo("Ben");
        assertThat(api.patch("/api/v1/me", Map.of("displayName", " "), seller).status()).isEqualTo(400);
    }
}
