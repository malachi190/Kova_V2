package com.kova.catalog.domain;

import com.kova.shared.id.UuidV7;
import com.kova.shared.money.Money;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.BatchSize;
import org.jspecify.annotations.Nullable;

/**
 * Something a seller offers. Stock changes from orders go through atomic SQL in
 * {@code ListingStock}, never through this entity, so a stale copy cannot oversell.
 */
@Entity
@Table(name = "listings")
public class Listing {

    public static final int MAX_IMAGES = 6;

    @Id
    private UUID id;
    private UUID vendorId;
    private String title;
    private String description;
    private long price;
    private int stock;
    private int deliveryDays;

    @Enumerated(EnumType.STRING)
    private ItemCondition condition;

    private UUID categoryId;
    private String city;
    private String state;

    @Enumerated(EnumType.STRING)
    private ListingStatus status;
    private @Nullable Instant publishedAt;
    private @Nullable Instant takenDownAt;
    private @Nullable String takenDownReason;
    private Instant createdAt;
    private Instant updatedAt;

    @Version
    private long version;

    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER) // ≤ 6, always shown
    @BatchSize(size = 50)
    @JoinColumn(name = "listing_id", nullable = false)
    @OrderBy("position")
    private List<ListingImage> images = new ArrayList<>();

    protected Listing() {
        // for JPA
    }

    public Listing(UUID vendorId, Details details, Instant now) {
        this.id = UuidV7.generate();
        this.vendorId = vendorId;
        this.status = ListingStatus.DRAFT;
        this.createdAt = now;
        apply(details, now);
    }

    /** Everything the seller edits. */
    public record Details(String title, String description, Money price, int stock, int deliveryDays,
                          ItemCondition condition, UUID categoryId, String city, String state) {
    }

    public void edit(Details details, Instant now) {
        requireNotRemoved();
        apply(details, now);
        if (status == ListingStatus.ACTIVE && stock == 0) {
            status = ListingStatus.SOLD_OUT;
        } else if (status == ListingStatus.SOLD_OUT && stock > 0) {
            status = ListingStatus.ACTIVE;
        }
    }

    private void apply(Details d, Instant now) {
        this.title = d.title().trim();
        this.description = d.description().trim();
        this.price = d.price().kobo();
        this.stock = d.stock();
        this.deliveryDays = d.deliveryDays();
        this.condition = d.condition();
        this.categoryId = d.categoryId();
        this.city = d.city().trim();
        this.state = d.state().trim();
        this.updatedAt = now;
    }

    /** DRAFT or PAUSED → live (SOLD_OUT if there is no stock). Needs at least one photo. */
    public void publish(Instant now) {
        if (status != ListingStatus.DRAFT && status != ListingStatus.PAUSED) {
            throw new IllegalStateException("Only drafts and paused listings can go live, not " + status);
        }
        if (images.isEmpty()) {
            throw new IllegalStateException("A listing needs at least one photo");
        }
        status = stock > 0 ? ListingStatus.ACTIVE : ListingStatus.SOLD_OUT;
        if (publishedAt == null) {
            publishedAt = now;
        }
        updatedAt = now;
    }

    public void pause(Instant now) {
        if (status != ListingStatus.ACTIVE && status != ListingStatus.SOLD_OUT) {
            throw new IllegalStateException("Only live listings can be paused, not " + status);
        }
        status = ListingStatus.PAUSED;
        updatedAt = now;
    }

    public void remove(Instant now) {
        status = ListingStatus.REMOVED;
        updatedAt = now;
    }

    /** Removed by an admin; the seller can't bring it back. */
    public void takeDown(String reason, Instant now) {
        requireNotRemoved();
        remove(now);
        takenDownAt = now;
        takenDownReason = reason;
    }

    /** Undoes {@link #takeDown}. Never straight back to live: that is the seller's choice. */
    public void restore(Instant now) {
        if (takenDownAt == null) {
            throw new IllegalStateException("Only listings taken down by an admin can be restored");
        }
        takenDownAt = null;
        takenDownReason = null;
        status = publishedAt == null ? ListingStatus.DRAFT : ListingStatus.PAUSED;
        updatedAt = now;
    }

    public ListingImage addImage(String key, String contentType, long size, Instant now) {
        requireNotRemoved();
        if (images.size() >= MAX_IMAGES) {
            throw new IllegalStateException("At most " + MAX_IMAGES + " photos");
        }
        ListingImage image = new ListingImage(key, images.size(), contentType, size, now);
        images.add(image);
        updatedAt = now;
        return image;
    }

    /** Removes a photo; a live listing keeps at least one. */
    public ListingImage removeImage(UUID imageId, Instant now) {
        ListingImage image = images.stream().filter(i -> i.id().equals(imageId)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("No such photo"));
        if (images.size() == 1 && isLive()) {
            throw new IllegalStateException("A live listing needs at least one photo");
        }
        images.remove(image);
        renumber();
        updatedAt = now;
        return image;
    }

    /** Makes a photo the cover (position 0), keeping the others in order. */
    public void makeCover(UUID imageId, Instant now) {
        ListingImage image = images.stream().filter(i -> i.id().equals(imageId)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("No such photo"));
        images.remove(image);
        images.addFirst(image);
        renumber();
        updatedAt = now;
    }

    private void renumber() {
        for (int i = 0; i < images.size(); i++) {
            images.get(i).moveTo(i);
        }
    }

    private void requireNotRemoved() {
        if (status == ListingStatus.REMOVED) {
            throw new IllegalStateException("Listing was removed");
        }
    }

    /** Buyers can see it (ACTIVE, SOLD_OUT). */
    public boolean isLive() {
        return status == ListingStatus.ACTIVE || status == ListingStatus.SOLD_OUT;
    }

    public UUID id() { return id; }
    public UUID vendorId() { return vendorId; }
    public String title() { return title; }
    public String description() { return description; }
    public Money price() { return Money.ofKobo(price); }
    public int stock() { return stock; }
    public int deliveryDays() { return deliveryDays; }
    public ItemCondition condition() { return condition; }
    public UUID categoryId() { return categoryId; }
    public String city() { return city; }
    public String state() { return state; }
    public ListingStatus status() { return status; }
    public @Nullable Instant publishedAt() { return publishedAt; }
    public @Nullable Instant takenDownAt() { return takenDownAt; }
    public @Nullable String takenDownReason() { return takenDownReason; }
    public Instant createdAt() { return createdAt; }
    public Instant updatedAt() { return updatedAt; }
    public List<ListingImage> images() { return List.copyOf(images); }
}
