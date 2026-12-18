package com.kova.catalog.api;

import com.kova.catalog.application.CategoryService;
import com.kova.catalog.application.CategoryService.Node;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The category tree, managed by admins: two levels, every change in the audit log. */
@RestController
@RequestMapping("/api/v1/admin/categories")
@SecurityRequirement(name = "bearer")
@Tag(name = "Admin: categories", description = "Add, rename, reorder, hide and delete categories. ADMIN only.")
class AdminCategoryController {

    /** {@code listings}: listings using it (not removed), so admins can see what a change touches. */
    record AdminCategoryView(UUID id, String slug, String name, @Nullable String icon, boolean hidden, long listings,
                             List<AdminCategoryView> subcategories) {
    }

    record CategoryTreeView(List<AdminCategoryView> categories, List<String> icons) {
    }

    record CreateCategoryRequest(
            @Nullable @Schema(description = "Slug of a top-level category; none = a new top-level category") String parent,
            @NotBlank @Size(min = 2, max = 40) String name,
            @Nullable @Schema(description = "Top level only; one of the icons listed") String icon) {
    }

    record UpdateCategoryRequest(@NotBlank @Size(min = 2, max = 40) String name, @Nullable String icon, boolean hidden) {
    }

    private final CategoryService categories;

    AdminCategoryController(CategoryService categories) {
        this.categories = categories;
    }

    @GetMapping
    @Operation(summary = "Every category, hidden ones too, with its listing count, plus the icons a top-level category can use.")
    CategoryTreeView tree() {
        Map<UUID, Long> counts = categories.listingCounts();
        List<AdminCategoryView> top = categories.tree().top().stream().map(c -> view(c, counts)).toList();
        return new CategoryTreeView(top, CategoryService.ICONS.stream().sorted().toList());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Add a category (or a subcategory, with parent). Its slug is made from the name and never changes.")
    AdminCategoryView create(@Valid @RequestBody CreateCategoryRequest request) {
        return view(categories.create(request.parent(), request.name(), request.icon()), Map.of());
    }

    @PutMapping("/{id}")
    @Operation(summary = "Rename, change the icon, hide or show. Hidden: not shown or offered; its listings stay up.")
    AdminCategoryView update(@PathVariable UUID id, @Valid @RequestBody UpdateCategoryRequest request) {
        return view(categories.update(id, request.name(), request.icon(), request.hidden()), Map.of());
    }

    @PostMapping("/{id}/move")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Move one place up or down among its siblings.")
    void move(@PathVariable UUID id, @RequestParam @Pattern(regexp = "up|down") String direction) {
        categories.move(id, "up".equals(direction) ? -1 : 1);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete an unused category with no subcategories. Otherwise CATEGORY_IN_USE: hide it instead.")
    void delete(@PathVariable UUID id) {
        categories.delete(id);
    }

    private static AdminCategoryView view(Node n, Map<UUID, Long> counts) {
        return new AdminCategoryView(n.id(), n.slug(), n.name(), n.icon(), n.hidden(), counts.getOrDefault(n.id(), 0L),
                n.children().stream().map(c -> view(c, counts)).toList());
    }
}
