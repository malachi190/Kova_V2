package com.kova.catalog.application;

import com.kova.catalog.domain.ListingImage;
import com.kova.shared.storage.ObjectStorage;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * Makes the small version of one photo and notes it on the row. Safe to repeat: the thumbnail's key is
 * derived from the photo's. A photo that can't be decoded keeps showing at full size.
 */
@Service
public class ListingThumbnails {

    private static final Logger log = LoggerFactory.getLogger(ListingThumbnails.class);

    private final ObjectStorage storage;
    private final Thumbnailer thumbnailer;
    private final JdbcClient jdbc;

    ListingThumbnails(ObjectStorage storage, Thumbnailer thumbnailer, JdbcClient jdbc) {
        this.storage = storage;
        this.thumbnailer = thumbnailer;
        this.jdbc = jdbc;
    }

    /** Storage problems throw, so the message is retried. */
    public void make(UUID imageId, String objectKey) {
        byte[] photo = storage.get(objectKey).orElse(null);
        if (photo == null) {
            return; // the seller removed it meanwhile
        }
        byte[] thumb;
        try {
            thumb = thumbnailer.shrink(photo);
        } catch (Thumbnailer.UnreadableImageException e) {
            log.warn("No thumbnail for photo {}: {}", imageId, e.getMessage());
            return;
        }
        String thumbKey = ListingImage.thumbKeyFor(objectKey);
        storage.put(thumbKey, thumb, "image/jpeg");
        int rows = jdbc.sql("UPDATE listing_images SET thumb_key = :key WHERE id = :id")
                .param("key", thumbKey).param("id", imageId).update();
        if (rows == 0) {
            storage.delete(thumbKey);
        }
    }
}
