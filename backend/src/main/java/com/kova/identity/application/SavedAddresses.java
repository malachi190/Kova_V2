package com.kova.identity.application;

import com.kova.shared.error.KovaException;
import com.kova.shared.id.UuidV7;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A user's saved delivery addresses. As long as there is any, exactly one is the default: the first one
 * saved, then whichever the user picks. Every query is scoped to the owner.
 */
@Service
public class SavedAddresses {

    public static final int MAX = 10;

    public record Details(String name, String phone, String address, String city, String state) {
    }

    public record Saved(UUID id, Details details, boolean isDefault) {
    }

    private final JdbcClient jdbc;
    private final Clock clock;

    SavedAddresses(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** Default first, then newest. */
    @Transactional(readOnly = true)
    public List<Saved> of(UUID userId) {
        return jdbc.sql("""
                        SELECT id, name, phone, address, city, state, is_default FROM saved_addresses
                        WHERE user_id = :user ORDER BY is_default DESC, created_at DESC
                        """)
                .param("user", userId)
                .query((rs, i) -> new Saved(rs.getObject(1, UUID.class), new Details(rs.getString(2), rs.getString(3),
                        rs.getString(4), rs.getString(5), rs.getString(6)), rs.getBoolean(7)))
                .list();
    }

    @Transactional
    public void add(UUID userId, Details d, boolean makeDefault) {
        lock(userId);
        int count = of(userId).size();
        if (count >= MAX) {
            throw KovaException.conflict("TOO_MANY_ADDRESSES", "You can save up to " + MAX + " addresses. Delete one first.");
        }
        UUID id = UuidV7.generate(clock);
        jdbc.sql("""
                        INSERT INTO saved_addresses (id, user_id, name, phone, address, city, state, is_default, created_at, updated_at)
                        VALUES (:id, :user, :name, :phone, :address, :city, :state, false, :now, :now)
                        """)
                .param("id", id).param("user", userId).param("name", d.name()).param("phone", d.phone())
                .param("address", d.address()).param("city", d.city()).param("state", d.state())
                .param("now", Timestamp.from(clock.instant())).update();
        if (count == 0 || makeDefault) {
            setDefault(userId, id);
        }
    }

    @Transactional
    public void change(UUID userId, UUID id, Details d) {
        int changed = jdbc.sql("""
                        UPDATE saved_addresses SET name = :name, phone = :phone, address = :address, city = :city,
                               state = :state, updated_at = :now
                        WHERE id = :id AND user_id = :user
                        """)
                .param("id", id).param("user", userId).param("name", d.name()).param("phone", d.phone())
                .param("address", d.address()).param("city", d.city()).param("state", d.state())
                .param("now", Timestamp.from(clock.instant())).update();
        if (changed == 0) {
            throw notFound();
        }
    }

    @Transactional
    public void makeDefault(UUID userId, UUID id) {
        lock(userId);
        setDefault(userId, id);
    }

    /** Deleting the default makes the newest one left the default. */
    @Transactional
    public void delete(UUID userId, UUID id) {
        lock(userId);
        if (jdbc.sql("DELETE FROM saved_addresses WHERE id = :id AND user_id = :user")
                .param("id", id).param("user", userId).update() == 0) {
            throw notFound();
        }
        List<Saved> left = of(userId);
        if (!left.isEmpty() && !left.getFirst().isDefault()) {
            setDefault(userId, left.getFirst().id());
        }
    }

    private void setDefault(UUID userId, UUID id) {
        jdbc.sql("UPDATE saved_addresses SET is_default = false WHERE user_id = :user AND is_default")
                .param("user", userId).update();
        if (jdbc.sql("UPDATE saved_addresses SET is_default = true WHERE id = :id AND user_id = :user")
                .param("id", id).param("user", userId).update() == 0) {
            throw notFound(); // rolls back, so the old default stays
        }
    }

    /** One change at a time per user, so the limit and the single default always hold. */
    private void lock(UUID userId) {
        jdbc.sql("SELECT id FROM users WHERE id = :id FOR UPDATE").param("id", userId).query(UUID.class).single();
    }

    private static KovaException notFound() {
        return KovaException.notFound("ADDRESS_NOT_FOUND", "That address does not exist.");
    }
}
