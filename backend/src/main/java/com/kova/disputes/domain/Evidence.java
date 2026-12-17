package com.kova.disputes.domain;

import com.kova.shared.id.UuidV7;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "dispute_evidence")
public class Evidence {

    public enum Side { BUYER, SELLER }

    @Id
    private UUID id;
    @Enumerated(EnumType.STRING)
    private Side side;
    private String objectKey;
    private String contentType;
    private long sizeBytes;
    private Instant createdAt;

    protected Evidence() {
        // for JPA
    }

    Evidence(Side side, String objectKey, String contentType, long sizeBytes, Instant now) {
        this.id = UuidV7.generate();
        this.side = side;
        this.objectKey = objectKey;
        this.contentType = contentType;
        this.sizeBytes = sizeBytes;
        this.createdAt = now;
    }

    public UUID id() { return id; }
    public Side side() { return side; }
    public String objectKey() { return objectKey; }
}
