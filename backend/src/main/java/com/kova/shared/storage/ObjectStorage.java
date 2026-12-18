package com.kova.shared.storage;

import java.time.Duration;
import java.util.Optional;

/**
 * Files (listing photos, dispute evidence) in S3-compatible storage: Cloudflare R2 (SYSTEM.md §2).
 * Browsers upload straight to storage with a short-lived presigned URL; the API never streams file bytes.
 */
public interface ObjectStorage {

    /** A presigned PUT. The browser must send exactly this Content-Type. */
    record Upload(String key, String url, String contentType, Duration expiresIn) {
    }

    record StoredObject(String key, long size, String contentType) {
    }

    Upload presignUpload(String key, String contentType);

    /** What was actually uploaded (size and type are checked after upload, not trusted from the client). */
    Optional<StoredObject> head(String key);

    void delete(String key);

    /** Public URL for an {@code <img>} tag. */
    String publicUrl(String key);
}
