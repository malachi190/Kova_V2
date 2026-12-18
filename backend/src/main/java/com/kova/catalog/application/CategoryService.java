package com.kova.catalog.application;

import com.kova.catalog.domain.Category;
import com.kova.catalog.infrastructure.CategoryRepository;
import com.kova.shared.audit.AuditTrail;
import com.kova.shared.error.KovaException;
import java.text.Normalizer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * The category tree. It is small and rarely changes but is read on every listing card, so it is kept in
 * memory as an immutable snapshot: rebuilt after an admin change commits here, and at most a minute old
 * on any other API instance.
 */
@Service
public class CategoryService {

    /** The catch-all every listing without a category goes to. Seeded by V16; can't be hidden or deleted. */
    public static final String OTHER = "other";
    static final Duration MAX_AGE = Duration.ofMinutes(1);
    /** Icon keys the web app can draw for a top-level category. */
    public static final Set<String> ICONS = Set.of("smartphone", "tv", "laptop", "shirt", "sparkles", "sofa", "refrigerator",
            "baby", "dumbbell", "car", "gamepad", "shapes", "home", "gem", "book", "music", "camera", "watch", "bike",
            "wrench", "paw", "leaf", "utensils", "briefcase", "gift", "headphones");

    /** One category and (top level only) its subcategories, in display order. */
    public record Node(UUID id, @Nullable UUID parentId, String slug, String name, @Nullable String icon, int position,
                       boolean hidden, List<Node> children) {

        public boolean topLevel() {
            return parentId == null;
        }
    }

    public record Tree(List<Node> top, Map<UUID, Node> byId, Map<String, Node> bySlug, Instant loadedAt) {
    }

    private final CategoryRepository categories;
    private final JdbcClient jdbc;
    private final AuditTrail audit;
    private final Clock clock;
    private volatile @Nullable Tree tree;

    CategoryService(CategoryRepository categories, JdbcClient jdbc, AuditTrail audit, Clock clock) {
        this.categories = categories;
        this.jdbc = jdbc;
        this.audit = audit;
        this.clock = clock;
    }

    // ---- Reading ---------------------------------------------------------------------------------

    public Tree tree() {
        Tree t = tree;
        if (t == null || t.loadedAt().plus(MAX_AGE).isBefore(clock.instant())) {
            t = load();
            tree = t;
        }
        return t;
    }

    private Tree load() {
        List<Category> all = new ArrayList<>(categories.findAll());
        all.sort(Comparator.comparingInt(Category::position).thenComparing(Category::name));
        Map<UUID, List<Node>> children = new LinkedHashMap<>();
        for (Category c : all) {
            if (c.parentId() != null) {
                children.computeIfAbsent(c.parentId(), k -> new ArrayList<>()).add(node(c, List.of()));
            }
        }
        List<Node> top = new ArrayList<>();
        Map<UUID, Node> byId = new LinkedHashMap<>();
        Map<String, Node> bySlug = new LinkedHashMap<>();
        for (Category c : all) {
            if (c.parentId() == null) {
                Node n = node(c, List.copyOf(children.getOrDefault(c.id(), List.of())));
                top.add(n);
                byId.put(n.id(), n);
                bySlug.put(n.slug(), n);
                n.children().forEach(k -> {
                    byId.put(k.id(), k);
                    bySlug.put(k.slug(), k);
                });
            }
        }
        return new Tree(List.copyOf(top), Map.copyOf(byId), Map.copyOf(bySlug), clock.instant());
    }

    private static Node node(Category c, List<Node> children) {
        return new Node(c.id(), c.parentId(), c.slug(), c.name(), c.icon(), c.position(), c.hidden(), children);
    }

    public Node byId(UUID id) {
        Node n = tree().byId().get(id);
        if (n == null) {
            n = load().byId().get(id); // created on another instance in the last minute
        }
        if (n == null) {
            throw new IllegalStateException("No category " + id);
        }
        return n;
    }

    public Optional<Node> bySlug(String slug) {
        return Optional.ofNullable(tree().bySlug().get(slug.trim().toLowerCase(Locale.ROOT)));
    }

    public @Nullable Node parentOf(Node n) {
        return n.parentId() == null ? null : byId(n.parentId());
    }

    /** Shown to buyers and offered to sellers: not hidden, and neither is its parent. */
    public boolean visible(Node n) {
        Node parent = parentOf(n);
        return !n.hidden() && (parent == null || !parent.hidden());
    }

    /** A category and all its subcategories (hidden ones too: their listings stay findable under the parent). */
    public Set<UUID> withChildren(Node n) {
        Set<UUID> ids = new HashSet<>();
        ids.add(n.id());
        n.children().forEach(c -> ids.add(c.id()));
        return ids;
    }

    /**
     * The category a seller picked (by slug; none = Other). It must be visible, and specific: a category
     * with subcategories needs one of them. A listing may keep the category it already has, even if that has
     * since been hidden or split.
     */
    public UUID forListing(@Nullable String slug, @Nullable UUID current) {
        Node n = bySlug(slug == null || slug.isBlank() ? OTHER : slug)
                .orElseThrow(() -> KovaException.badRequest("UNKNOWN_CATEGORY", "Pick a category from the list."));
        if (n.id().equals(current)) {
            return n.id();
        }
        if (!visible(n)) {
            throw KovaException.badRequest("UNKNOWN_CATEGORY", "Pick a category from the list.");
        }
        if (n.children().stream().anyMatch(c -> !c.hidden())) {
            throw KovaException.unprocessable("SUBCATEGORY_REQUIRED", "Pick the closest match under " + n.name() + ".");
        }
        return n.id();
    }

    // ---- Admin -------------------------------------------------------------------------------------

    /** For the admin screen: every category with how many listings (any status) use it. */
    @Transactional(readOnly = true)
    public Map<UUID, Long> listingCounts() {
        Map<UUID, Long> counts = new LinkedHashMap<>();
        jdbc.sql("SELECT category_id, count(*) FROM listings WHERE status <> 'REMOVED' GROUP BY category_id")
                .query((rs, i) -> counts.put(rs.getObject(1, UUID.class), rs.getLong(2))).list();
        return counts;
    }

    @Transactional
    public Node create(@Nullable String parentSlug, String name, @Nullable String icon) {
        Tree t = load();
        Node parent = null;
        if (parentSlug != null && !parentSlug.isBlank()) {
            parent = Optional.ofNullable(t.bySlug().get(parentSlug)).orElseThrow(() ->
                    KovaException.notFound("CATEGORY_NOT_FOUND", "That category no longer exists."));
            if (!parent.topLevel()) {
                throw KovaException.unprocessable("TOO_DEEP", "Categories go two levels deep: add it under a top-level category.");
            }
            if (parent.slug().equals(OTHER)) {
                throw KovaException.unprocessable("OTHER_IS_CATCH_ALL", "\"Other\" is the catch-all and has no subcategories.");
            }
        }
        List<Node> siblings = parent == null ? t.top() : parent.children();
        requireUniqueName(siblings, name, null);
        int position = siblings.stream().mapToInt(Node::position).max().orElse(0) + 1;
        Category c = categories.save(new Category(parent == null ? null : parent.id(), uniqueSlug(name), name,
                parent == null ? checkedIcon(icon) : null, position, clock.instant()));
        categories.flush();
        audit.record("catalog.category-created", "category", c.id(), null, snapshot(c));
        changed();
        return node(c, List.of());
    }

    /** Rename, change the icon, hide or show. The slug stays, so links keep working. */
    @Transactional
    public Node update(UUID id, String name, @Nullable String icon, boolean hidden) {
        Category c = find(id);
        Map<String, Object> before = snapshot(c);
        Tree t = load();
        Node n = t.byId().get(id);
        List<Node> siblings = n.topLevel() ? t.top() : t.byId().get(n.parentId()).children();
        requireUniqueName(siblings, name, id);
        if (hidden && c.slug().equals(OTHER)) {
            throw KovaException.unprocessable("OTHER_IS_CATCH_ALL", "\"Other\" is the catch-all and can't be hidden.");
        }
        c.update(name, c.parentId() == null ? checkedIcon(icon) : null, hidden, clock.instant());
        audit.record("catalog.category-updated", "category", id, before, snapshot(c));
        changed();
        return node(c, List.of());
    }

    /** Swap with the neighbour above (-1) or below (+1) among its siblings. */
    @Transactional
    public void move(UUID id, int direction) {
        Tree t = load();
        Node n = Optional.ofNullable(t.byId().get(id)).orElseThrow(() ->
                KovaException.notFound("CATEGORY_NOT_FOUND", "That category no longer exists."));
        List<Node> siblings = n.topLevel() ? t.top() : t.byId().get(n.parentId()).children();
        int i = siblings.indexOf(n);
        int j = i + Integer.signum(direction);
        if (direction == 0 || j < 0 || j >= siblings.size()) {
            return;
        }
        // Renumber the whole group 1..n in the new order, so ties or gaps can't stick.
        List<Node> order = new ArrayList<>(siblings);
        order.set(i, siblings.get(j));
        order.set(j, n);
        Instant now = clock.instant();
        for (int k = 0; k < order.size(); k++) {
            find(order.get(k).id()).moveTo(k + 1, now);
        }
        audit.record("catalog.category-moved", "category", id, Map.of("position", i + 1), Map.of("position", j + 1));
        changed();
    }

    /** Only an unused category with no subcategories can go; otherwise hide it. */
    @Transactional
    public void delete(UUID id) {
        Category c = find(id);
        if (c.slug().equals(OTHER)) {
            throw KovaException.unprocessable("OTHER_IS_CATCH_ALL", "\"Other\" is the catch-all and can't be deleted.");
        }
        boolean inUse = jdbc.sql("SELECT EXISTS (SELECT 1 FROM listings WHERE category_id = :id)"
                        + " OR EXISTS (SELECT 1 FROM categories WHERE parent_id = :id)")
                .param("id", id).query(Boolean.class).single();
        if (inUse) {
            throw KovaException.conflict("CATEGORY_IN_USE",
                    "Listings or subcategories use this category. Hide it instead: its listings stay up.");
        }
        audit.record("catalog.category-deleted", "category", id, snapshot(c), null);
        categories.delete(c);
        changed();
    }

    private Category find(UUID id) {
        return categories.findById(id).orElseThrow(() ->
                KovaException.notFound("CATEGORY_NOT_FOUND", "That category no longer exists."));
    }

    private static void requireUniqueName(List<Node> siblings, String name, @Nullable UUID self) {
        String wanted = name.trim();
        if (siblings.stream().anyMatch(s -> !s.id().equals(self) && s.name().equalsIgnoreCase(wanted))) {
            throw KovaException.conflict("CATEGORY_NAME_TAKEN", "There's already a category called \"" + wanted + "\" here.");
        }
    }

    private static @Nullable String checkedIcon(@Nullable String icon) {
        if (icon == null || icon.isBlank()) {
            return "shapes";
        }
        if (!ICONS.contains(icon)) {
            throw KovaException.badRequest("UNKNOWN_ICON", "Pick an icon from the list.");
        }
        return icon;
    }

    private static final Pattern NOT_SLUG = Pattern.compile("[^a-z0-9]+");

    /** "Women's shoes & bags" → "womens-shoes-bags"; "-2", "-3"… if taken. */
    String uniqueSlug(String name) {
        String base = NOT_SLUG.matcher(Normalizer.normalize(name, Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                        .replace("'", "").replace("’", "").toLowerCase(Locale.ROOT)).replaceAll("-")
                .replaceAll("(^-+|-+$)", "");
        if (base.length() > 50) {
            base = base.substring(0, 50).replaceAll("-+$", "");
        }
        if (base.isEmpty()) {
            base = "category";
        }
        String slug = base;
        for (int n = 2; categories.existsBySlug(slug); n++) {
            slug = base + "-" + n;
        }
        return slug;
    }

    private static Map<String, Object> snapshot(Category c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("slug", c.slug());
        m.put("name", c.name());
        m.put("icon", c.icon());
        m.put("hidden", c.hidden());
        m.put("parentId", c.parentId());
        return m;
    }

    /** Rebuild the snapshot once the change is committed (a rollback leaves it as it was). */
    private void changed() {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                tree = null;
            }
        });
    }
}
