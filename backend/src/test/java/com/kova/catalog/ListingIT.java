package com.kova.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import com.kova.IntegrationTest;
import com.kova.support.Api.Response;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.JsonNode;

class ListingIT extends IntegrationTest {

    @Autowired
    JdbcClient jdbc;

    @Autowired
    com.kova.catalog.api.Catalog catalog;

    @Autowired
    org.springframework.transaction.support.TransactionTemplate tx;

    @Test
    void sellerCreatesADraftAddsPhotosAndPublishes() {
        Seller seller = seller();
        Response created = api.post("/api/v1/vendor/listings", listingBody(18_500, 3), seller.token());
        assertThat(created.status()).isEqualTo(201);
        assertThat(created.text("status")).isEqualTo("DRAFT");
        assertThat(created.body().get("priceKobo").asLong()).isEqualTo(1_850_000);
        String id = created.text("id");

        // drafts are invisible to others, visible to their seller
        assertThat(api.get("/api/v1/listings/" + id, null).status()).isEqualTo(404);
        assertThat(api.get("/api/v1/listings/" + id, buyer().token()).status()).isEqualTo(404);
        assertThat(api.get("/api/v1/listings/" + id, seller.token()).status()).isEqualTo(200);

        assertThat(api.post("/api/v1/vendor/listings/" + id + "/publish", null, seller.token()).code()).isEqualTo("PHOTO_REQUIRED");

        Response upload = api.post("/api/v1/vendor/listings/" + id + "/photos/uploads",
                Map.of("contentType", "image/png", "size", 300_000), seller.token());
        assertThat(upload.status()).isEqualTo(200);
        String key = upload.text("key");
        assertThat(key).startsWith("listings/" + id + "/").endsWith(".png");
        assertThat(upload.text("uploadUrl")).contains(key);

        Response attached = api.post("/api/v1/vendor/listings/" + id + "/photos", Map.of("key", key), seller.token());
        assertThat(attached.body().get("photos")).hasSize(1);
        // attaching the same key twice is harmless
        assertThat(api.post("/api/v1/vendor/listings/" + id + "/photos", Map.of("key", key), seller.token())
                .body().get("photos")).hasSize(1);

        Response live = api.post("/api/v1/vendor/listings/" + id + "/publish", null, seller.token());
        assertThat(live.text("status")).isEqualTo("ACTIVE");
        Response page = api.get("/api/v1/listings/" + id, null);
        assertThat(page.status()).isEqualTo(200);
        assertThat(page.body().get("store").get("id").asString()).isEqualTo(seller.vendorId());
        assertThat(page.body().get("photos").get(0).get("url").asString()).endsWith(key);
    }

    @Test
    void photoRulesAreChecked() {
        Seller seller = seller();
        String id = api.post("/api/v1/vendor/listings", listingBody(5_000, 1), seller.token()).text("id");
        String path = "/api/v1/vendor/listings/" + id + "/photos";
        assertThat(api.post(path + "/uploads", Map.of("contentType", "image/gif", "size", 1000), seller.token()).code())
                .isEqualTo("PHOTO_TYPE");
        assertThat(api.post(path + "/uploads", Map.of("contentType", "image/jpeg", "size", 6_000_000), seller.token()).code())
                .isEqualTo("PHOTO_TOO_LARGE");
        assertThat(api.post(path, Map.of("key", "listings/" + UUID.randomUUID() + "/x.jpg"), seller.token()).code())
                .isEqualTo("BAD_PHOTO_KEY");
        assertThat(api.post(path, Map.of("key", "listings/" + id + "/missing.jpg"), seller.token()).code())
                .isEqualTo("PHOTO_NOT_UPLOADED");

        for (int i = 0; i < 6; i++) {
            String key = api.post(path + "/uploads", Map.of("contentType", "image/jpeg", "size", 1000), seller.token()).text("key");
            api.post(path, Map.of("key", key), seller.token());
        }
        assertThat(api.post(path + "/uploads", Map.of("contentType", "image/jpeg", "size", 1000), seller.token()).code())
                .isEqualTo("TOO_MANY_PHOTOS");

        JsonNode photos = api.get("/api/v1/vendor/listings/" + id, seller.token()).body().get("photos");
        String last = photos.get(5).get("id").asString();
        Response cover = api.post(path + "/" + last + "/cover", null, seller.token());
        assertThat(cover.body().get("photos").get(0).get("id").asString()).isEqualTo(last);
        Response removed = api.delete(path + "/" + last, seller.token());
        assertThat(removed.body().get("photos")).hasSize(5);
    }

    @Test
    void onlyTheOwnerCanManageAListing() {
        Seller owner = seller();
        Seller other = seller();
        String id = liveListing(owner, 5_000, 1);
        assertThat(api.put("/api/v1/vendor/listings/" + id, listingBody(1_000, 1), other.token()).status()).isEqualTo(404);
        assertThat(api.post("/api/v1/vendor/listings/" + id + "/pause", null, other.token()).status()).isEqualTo(404);
        assertThat(api.post("/api/v1/vendor/listings", listingBody(5_000, 1), buyer().token()).status()).isEqualTo(403);
    }

    @Test
    void sellersNeedKycAndAPayoutAccountToPublish() {
        String email = uniqueEmail();
        api.post("/api/v1/auth/vendor/signup", Map.of("email", email, "phone", uniquePhone(), "password", "correct horse battery"));
        String token = api.post("/api/v1/auth/vendor/signup/verify",
                Map.of("email", email, "code", mailpit.latestEmailCode(email))).text("accessToken");
        api.post("/api/v1/vendor/profile", Map.of("storeName", "Unverified " + UUID.randomUUID().toString().substring(0, 6),
                "firstName", "Ada", "lastName", "Obi"), token);
        String id = api.post("/api/v1/vendor/listings", listingBody(5_000, 1), token).text("id");
        assertThat(api.post("/api/v1/vendor/listings/" + id + "/publish", null, token).code()).isEqualTo("KYC_REQUIRED");
    }

    @Test
    void newestFirstWithCursorPaging() {
        Seller seller = seller();
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            ids.add(liveListing(seller, 1_000 + i, 1));
        }
        Response first = api.get("/api/v1/listings?limit=2", null);
        assertThat(first.body().get("items").get(0).get("id").asString()).isEqualTo(ids.get(2));
        assertThat(first.body().get("items").get(1).get("id").asString()).isEqualTo(ids.get(1));
        String cursor = first.text("nextCursor");
        Response second = api.get("/api/v1/listings?limit=2&cursor=" + cursor, null);
        assertThat(second.body().get("items").get(0).get("id").asString()).isEqualTo(ids.get(0));

        api.post("/api/v1/vendor/listings/" + ids.get(2) + "/pause", null, seller.token());
        assertThat(api.get("/api/v1/listings?limit=1", null).body().get("items").get(0).get("id").asString())
                .isEqualTo(ids.get(1));
        assertThat(api.get("/api/v1/listings?cursor=nonsense", null).code()).isEqualTo("BAD_CURSOR");
    }

    @Test
    void twoBuyersRaceForTheLastItemAndOnlyOneGetsIt() throws Exception {
        UUID id = UUID.fromString(liveListing(seller(), 5_000, 1));
        List<Callable<Boolean>> buyers = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            buyers.add(() -> tx.execute(s -> catalog.reserve(id, 1)));
        }
        int wins = 0;
        try (var pool = Executors.newFixedThreadPool(8)) {
            for (Future<Boolean> f : pool.invokeAll(buyers)) {
                wins += f.get() ? 1 : 0;
            }
        }
        assertThat(wins).isEqualTo(1);
        assertThat(api.get("/api/v1/listings/" + id, null).text("status")).isEqualTo("SOLD_OUT");

        tx.executeWithoutResult(s -> catalog.release(id, 1));
        Response back = api.get("/api/v1/listings/" + id, null);
        assertThat(back.text("status")).isEqualTo("ACTIVE");
        assertThat(back.body().get("stock").asInt()).isEqualTo(1);
    }
}
