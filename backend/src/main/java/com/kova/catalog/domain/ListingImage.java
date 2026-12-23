package com.kova.catalog.domain;

import com.kova.shared.id.UuidV7;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A photo in object storage. Position 0 is the cover. */
@Entity
@Table(name = "listing_images")
public class ListingImage {

    @Id
    private UUID id;
    private String objectKey;
    /** Written only by the worker's SQL, so saving a stale copy of this entity can't wipe it. */
    @Column(insertable = false, updatable = false)
    private @Nullable String thumbKey;
    private int position;
    private String contentType;
    private long sizeBytes;
    private Instant createdAt;

    protected ListingImage() {
        // for JPA
    }

    ListingImage(String objectKey, int position, String contentType, long sizeBytes, Instant now) {
        this.id = UuidV7.generate();
        this.objectKey = objectKey;
        this.position = position;
        this.contentType = contentType;
        this.sizeBytes = sizeBytes;
        this.createdAt = now;
    }

    void moveTo(int position) {
        this.position = position;
    }

    public UUID id() { return id; }
    public String objectKey() { return objectKey; }
    /** The small version's key; null until the worker has made it. */
    public @Nullable String thumbKey() { return thumbKey; }
    public int position() { return position; }

    /** {@code listings/a/b.png} → {@code listings/a/b_thumb.jpg} */
    public static String thumbKeyFor(String objectKey) {
        return objectKey.substring(0, objectKey.lastIndexOf('.')) + "_thumb.jpg";
    }
}
