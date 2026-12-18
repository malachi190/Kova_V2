package com.kova.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.kova.IntegrationTest;
import com.kova.support.Api.Response;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.JsonNode;

class CategoryTreeIT extends IntegrationTest {

    @Autowired
    JdbcClient jdbc;

    final String tag = UUID.randomUUID().toString().substring(0, 6);

    Map<String, Object> listing(String category) {
        Map<String, Object> b = new HashMap<>(listingBody(10_000, 3));
        b.put("category", category);
        return b;
    }

    static JsonNode bySlug(JsonNode list, String slug) {
        return list.valueStream().filter(c -> c.get("slug").asString().equals(slug)).findFirst().orElse(null);
    }

    @Test
    void adminsShapeTheTreeAndSellersPickFromIt() {
        String admin = adminToken();
        // A new top-level category: the slug comes from the name.
        Response top = api.post("/api/v1/admin/categories",
                Map.of("name", "Pets' corner " + tag, "icon", "paw"), admin);
        assertThat(top.status()).isEqualTo(201);
        String topSlug = top.text("slug");
        assertThat(topSlug).isEqualTo("pets-corner-" + tag);
        assertThat(api.post("/api/v1/admin/categories", Map.of("name", "PETS' CORNER " + tag), admin).code())
                .isEqualTo("CATEGORY_NAME_TAKEN");
        assertThat(api.post("/api/v1/admin/categories", Map.of("name", "Odd " + tag, "icon", "rocket"), admin).code())
                .isEqualTo("UNKNOWN_ICON");

        String dogsId = api.post("/api/v1/admin/categories", Map.of("parent", topSlug, "name", "Dogs"), admin).text("id");
        String catsSlug = api.post("/api/v1/admin/categories", Map.of("parent", topSlug, "name", "Cats"), admin).text("slug");
        assertThat(catsSlug).isEqualTo("cats"); // first come; a later "Cats" elsewhere gets cats-2
        // Two levels only, and Other stays the catch-all.
        assertThat(api.post("/api/v1/admin/categories", Map.of("parent", catsSlug, "name", "Kittens"), admin).code()).isEqualTo("TOO_DEEP");
        assertThat(api.post("/api/v1/admin/categories", Map.of("parent", "other", "name", "Misc"), admin).code()).isEqualTo("OTHER_IS_CATCH_ALL");

        // Buyers see it at once (this instance), with its subcategories in order.
        JsonNode pub = bySlug(api.get("/api/v1/listings/categories", null).body(), topSlug);
        assertThat(pub.get("icon").asString()).isEqualTo("paw");
        assertThat(pub.get("subcategories").findValuesAsString("name")).containsExactly("Dogs", "Cats");

        // Sellers must be specific where there are subcategories.
        Seller seller = seller();
        assertThat(api.post("/api/v1/vendor/listings", listing(topSlug), seller.token()).code()).isEqualTo("SUBCATEGORY_REQUIRED");
        assertThat(api.post("/api/v1/vendor/listings", listing("nope"), seller.token()).code()).isEqualTo("UNKNOWN_CATEGORY");
        String inCats = liveListing(seller, listing(catsSlug));

        // Reorder.
        assertThat(api.post("/api/v1/admin/categories/" + dogsId + "/move?direction=down", null, admin).status()).isEqualTo(204);
        pub = bySlug(api.get("/api/v1/listings/categories", null).body(), topSlug);
        assertThat(pub.get("subcategories").findValuesAsString("name")).containsExactly("Cats", "Dogs");
        assertThat(pub.get("liveListings").asLong()).isEqualTo(1);

        // In use: can't delete, only hide. Hidden = gone from menus and the seller's choices…
        String catsId = bySlug(bySlug(api.get("/api/v1/admin/categories", admin).body().get("categories"), topSlug)
                .get("subcategories"), catsSlug).get("id").asString();
        assertThat(api.delete("/api/v1/admin/categories/" + catsId, admin).code()).isEqualTo("CATEGORY_IN_USE");
        Response hidden = api.put("/api/v1/admin/categories/" + catsId, Map.of("name", "Cats & kittens", "hidden", true), admin);
        assertThat(hidden.status()).isEqualTo(200);
        assertThat(hidden.text("slug")).isEqualTo(catsSlug); // renaming keeps the link
        pub = bySlug(api.get("/api/v1/listings/categories", null).body(), topSlug);
        assertThat(pub.get("subcategories").findValuesAsString("slug")).containsExactly(bySlug(pub.get("subcategories"), "dogs") == null
                ? "dogs-2" : "dogs").doesNotContain(catsSlug);
        assertThat(api.post("/api/v1/vendor/listings", listing(catsSlug), seller.token()).code()).isEqualTo("UNKNOWN_CATEGORY");
        // …but its listing stays up, findable under the parent, and its seller can still edit it.
        assertThat(api.get("/api/v1/listings/search?category=" + topSlug, null).body().get("items").findValuesAsString("id")).contains(inCats);
        assertThat(api.put("/api/v1/vendor/listings/" + inCats, listing(catsSlug), seller.token()).status()).isEqualTo(200);
        assertThat(api.get("/api/v1/listings/" + inCats, null).body().get("category").get("name").asString()).isEqualTo("Cats & kittens");

        // An unused category can go. Every change is in the audit log.
        assertThat(api.delete("/api/v1/admin/categories/" + dogsId, admin).status()).isEqualTo(204);
        assertThat(api.put("/api/v1/admin/categories/" + topId(admin, "other"), Map.of("name", "Other", "hidden", true), admin).code())
                .isEqualTo("OTHER_IS_CATCH_ALL");
        await().atMost(Duration.ofSeconds(10)).until(
                () -> api.get("/api/v1/admin/audit-log?targetType=category&targetId=" + catsId, admin).body().get("items")
                        .findValuesAsString("action"),
                actions -> actions.containsAll(List.of("catalog.category-created", "catalog.category-updated")));
    }

    String topId(String admin, String slug) {
        return bySlug(api.get("/api/v1/admin/categories", admin).body().get("categories"), slug).get("id").asString();
    }

    @Test
    void onlyAdminsManageCategories() {
        Seller seller = seller();
        assertThat(api.get("/api/v1/admin/categories", seller.token()).status()).isEqualTo(403);
        assertThat(api.post("/api/v1/admin/categories", Map.of("name", "Sneaky " + tag), seller.token()).status()).isEqualTo(403);
    }

    @Test
    void theDatabaseKeepsItTwoLevelsDeep() {
        UUID mobile = jdbc.sql("SELECT id FROM categories WHERE slug = 'mobile-phones'").query(UUID.class).single();
        assertThatThrownBy(() -> jdbc.sql("INSERT INTO categories (parent_id, slug, name, position) VALUES (:p, :s, 'Deep', 1)")
                .param("p", mobile).param("s", "deep-" + tag).update())
                .isInstanceOf(DataAccessException.class).hasMessageContaining("two levels");
    }
}
