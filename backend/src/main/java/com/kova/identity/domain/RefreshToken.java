package com.kova.identity.domain;

import com.kova.shared.id.UuidV7;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** One refresh token, stored as a hash. See V2 migration for how families work. */
@Entity
@Table(name = "refresh_tokens")
public class RefreshToken {

    @Id
    private UUID id;
    private UUID userId;
    private UUID familyId;
    private String tokenHash;
    private Instant createdAt;
    private Instant expiresAt;
    private @Nullable Instant usedAt;
    private @Nullable Instant revokedAt;
    private @Nullable String revokeReason;
    private @Nullable String ip;
    private @Nullable String userAgent;

    protected RefreshToken() {
        // for JPA
    }

    public RefreshToken(UUID userId, UUID familyId, String tokenHash, Instant now, Instant expiresAt,
                        @Nullable String ip, @Nullable String userAgent) {
        this.id = UuidV7.generate();
        this.userId = userId;
        this.familyId = familyId;
        this.tokenHash = tokenHash;
        this.createdAt = now;
        this.expiresAt = expiresAt;
        this.ip = ip;
        this.userAgent = userAgent;
    }

    public void markUsed(Instant now) {
        usedAt = now;
    }

    public boolean isUsed() {
        return usedAt != null;
    }

    public boolean isRevoked() {
        return revokedAt != null;
    }

    public boolean isExpired(Instant now) {
        return !expiresAt.isAfter(now);
    }

    public UUID userId() {
        return userId;
    }

    public UUID familyId() {
        return familyId;
    }
}
