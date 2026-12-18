package com.kova.catalog.api;

import com.kova.catalog.api.ListingDtos.ListingDetail;
import com.kova.catalog.api.ListingDtos.ListingPage;
import com.kova.catalog.application.ListingService;
import com.kova.catalog.domain.Listing;
import com.kova.shared.error.KovaException;
import com.kova.shared.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.kova.catalog.api.ListingDtos.CategoryView;
import com.kova.catalog.api.ListingDtos.ListingCard;
import com.kova.catalog.api.ListingDtos.SearchPage;
import com.kova.catalog.domain.Category;
import com.kova.catalog.domain.ItemCondition;
import com.kova.catalog.infrastructure.ListingSearch;
import com.kova.shared.web.Cursor;
import java.util.Arrays;
import java.util.Map;

/** Public: anyone can browse. Sellers browse and buy like everyone else. */
@RestController
@RequestMapping("/api/v1/listings")
@Tag(name = "Listings", description = "Browse live listings. Public.")
class ListingController {

    static final int MAX_PAGE = 48;

    private final ListingService listings;
    private final ListingSearch search;

    ListingController(ListingService listings, ListingSearch search) {
        this.listings = listings;
        this.search = search;
    }

    @GetMapping
    @Operation(summary = "Newest live listings first. Page with the returned cursor.")
    ListingPage newest(@RequestParam(required = false) @Nullable String cursor,
                       @RequestParam(defaultValue = "24") int limit) {
        int size = Math.clamp(limit, 1, MAX_PAGE);
        Instant afterTime = null;
        UUID afterId = null;
        String[] parts = Cursor.decode(cursor, 2);
        if (parts != null) {
            try {
                afterTime = Instant.parse(parts[0]);
                afterId = UUID.fromString(parts[1]);
            } catch (RuntimeException e) {
                throw Cursor.badCursor();
            }
        }
        List<Listing> page = listings.newest(afterTime, afterId, size);
        String next = null;
        if (page.size() == size) {
            Listing last = page.getLast();
            next = Cursor.encode(last.publishedAt(), last.id());
        }
        return new ListingPage(page.stream().map(l -> ListingDtos.card(l, listings)).toList(), next);
    }

    @GetMapping("/search")
    @Operation(summary = "Search live listings: words (typos forgiven), category, price, condition, state. 24 a page; "
            + "continue with the returned nextCursor (no page limit). total is on the first page only.")
    SearchPage search(@RequestParam(required = false) @Nullable String q,
                      @RequestParam(required = false) @Nullable Category category,
                      @RequestParam(required = false) @Nullable Long minPriceKobo,
                      @RequestParam(required = false) @Nullable Long maxPriceKobo,
                      @RequestParam(required = false) @Nullable ItemCondition condition,
                      @RequestParam(required = false) @Nullable String state,
                      @RequestParam(defaultValue = "RELEVANCE") ListingSearch.Sort sort,
                      @RequestParam(required = false) @Nullable String cursor,
                      @RequestParam(defaultValue = "24") int limit) {
        if (q != null && q.length() > 100) {
            throw KovaException.badRequest("QUERY_TOO_LONG", "Keep the search under 100 characters.");
        }
        int size = Math.clamp(limit, 1, MAX_PAGE);
        ListingSearch.Result result = search.search(new ListingSearch.Query(q, category, minPriceKobo, maxPriceKobo,
                condition, state, sort, cursor == null || cursor.isBlank() ? null : cursor, size));
        List<ListingCard> items = listings.byIdsInOrder(result.ids()).stream().map(l -> ListingDtos.card(l, listings)).toList();
        return new SearchPage(items, result.total(), result.nextCursor());
    }

    @GetMapping("/categories")
    @Operation(summary = "Every category with how many listings are for sale in it.")
    List<CategoryView> categories() {
        Map<Category, Long> counts = search.liveCounts();
        return Arrays.stream(Category.values()).map(c -> new CategoryView(c, c.label(), counts.getOrDefault(c, 0L))).toList();
    }

    @GetMapping("/{id}")
    @Operation(summary = "One listing. Drafts are visible only to their seller.")
    ListingDetail get(@PathVariable UUID id) {
        return ListingDtos.detail(listings.view(id, CurrentUser.find().orElse(null)), listings);
    }
}
