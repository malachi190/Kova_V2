package com.kova.shared.storage;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** {@code kova.storage.*}. R2 values come from env vars ({@code KOVA_R2_*}). */
@ConfigurationProperties("kova.storage")
public record StorageProperties(String provider, String endpoint, String bucket, String accessKeyId,
                                String secretAccessKey, String publicUrl) {
}
