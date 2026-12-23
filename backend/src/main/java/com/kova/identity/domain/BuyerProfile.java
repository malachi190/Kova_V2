package com.kova.identity.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

/** Created at a buyer's first login. Saved addresses are in {@code saved_addresses}. */
@Entity
@Table(name = "buyer_profiles")
public class BuyerProfile {

    @Id
    private UUID userId;
    private String displayName;
    private Instant createdAt;
    private Instant updatedAt;

    protected BuyerProfile() {
        // for JPA
    }

    public BuyerProfile(UUID userId, String displayName, Instant now) {
        this.userId = userId;
        this.displayName = displayName;
        this.createdAt = now;
        this.updatedAt = now;
    }

    /** {@code ada.obi_22@mail.com} → {@code Ada Obi}: a friendly default the buyer can change later. */
    public static String displayNameFromEmail(String email) {
        String local = email.substring(0, email.indexOf('@')).replaceAll("[^A-Za-z]+", " ").trim();
        if (local.isEmpty()) {
            return "Kova buyer";
        }
        StringBuilder name = new StringBuilder();
        for (String part : local.split(" ")) {
            if (!name.isEmpty()) {
                name.append(' ');
            }
            name.append(part.substring(0, 1).toUpperCase(Locale.ROOT)).append(part.substring(1).toLowerCase(Locale.ROOT));
        }
        return name.toString();
    }

    public void rename(String displayName, Instant now) {
        this.displayName = displayName;
        this.updatedAt = now;
    }

    public UUID userId() {
        return userId;
    }

    public String displayName() {
        return displayName;
    }
}
