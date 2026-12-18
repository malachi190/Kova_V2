package com.kova.catalog.domain;

import com.kova.shared.id.UuidV7;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A category in the admin-managed tree, two levels deep: a top-level category (with an icon) and its
 * subcategories. The database enforces the depth with a trigger. The slug is the public name used in
 * links and the API ({@code mobile-phones}); it never changes, so shared links keep working.
 * A hidden category is not shown or offered to sellers; its listings stay up.
 */
@Entity
@Table(name = "categories")
public class Category {

    @Id
    private UUID id;
    private @Nullable UUID parentId;
    private String slug;
    private String name;
    private @Nullable String icon;
    private int position;
    private boolean hidden;
    private Instant createdAt;
    private Instant updatedAt;

    protected Category() {
    }

    public Category(@Nullable UUID parentId, String slug, String name, @Nullable String icon, int position, Instant now) {
        this.id = UuidV7.generate();
        this.parentId = parentId;
        this.slug = slug;
        this.position = position;
        this.createdAt = now;
        update(name, icon, false, now);
    }

    public void update(String name, @Nullable String icon, boolean hidden, Instant now) {
        this.name = name.trim();
        this.icon = parentId == null ? icon : null; // icons are for the top level
        this.hidden = hidden;
        this.updatedAt = now;
    }

    public void moveTo(int position, Instant now) {
        this.position = position;
        this.updatedAt = now;
    }

    public UUID id() { return id; }
    public @Nullable UUID parentId() { return parentId; }
    public String slug() { return slug; }
    public String name() { return name; }
    public @Nullable String icon() { return icon; }
    public int position() { return position; }
    public boolean hidden() { return hidden; }
}
