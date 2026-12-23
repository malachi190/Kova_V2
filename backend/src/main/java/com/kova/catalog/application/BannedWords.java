package com.kova.catalog.application;

import com.kova.shared.audit.AuditTrail;
import com.kova.shared.error.KovaException;
import com.kova.shared.id.UuidV7;
import java.text.Normalizer;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Words and phrases that may not appear in a listing, managed by admins. Matching ignores case, accents
 * and punctuation and looks at <b>whole words</b>, so banning "gun" would not hit "begun" (but would hit
 * "glue gun": prefer precise phrases). Checked when a seller creates, edits or publishes; adding a word
 * does not touch listings that are already live.
 */
@Service
public class BannedWords {

    public record Phrase(UUID id, String phrase) {
    }

    private final JdbcClient jdbc;
    private final AuditTrail audit;
    private final Clock clock;

    BannedWords(JdbcClient jdbc, AuditTrail audit, Clock clock) {
        this.jdbc = jdbc;
        this.audit = audit;
        this.clock = clock;
    }

    /** {@code BANNED_WORDS} (422) naming the first match, so an honest seller knows what to change. */
    void check(String title, String description) {
        // Joined with a bar so a phrase can't match across the end of one and the start of the other.
        String text = " " + normalize(title) + " | " + normalize(description) + " ";
        for (Phrase p : all()) {
            if (text.contains(" " + p.phrase() + " ")) {
                throw KovaException.unprocessable("BANNED_WORDS", "\"" + p.phrase()
                        + "\" isn't allowed in listings on Kova. Remove it and try again.");
            }
        }
    }

    public List<Phrase> all() {
        return jdbc.sql("SELECT id, phrase FROM banned_words ORDER BY phrase").query(Phrase.class).list();
    }

    @Transactional
    public Phrase add(String input) {
        String phrase = normalize(input);
        if (phrase.length() < 2) {
            throw KovaException.badRequest("BAD_PHRASE", "Use at least two letters or digits.");
        }
        Phrase added = new Phrase(UuidV7.generate(), phrase);
        int rows = jdbc.sql("""
                        INSERT INTO banned_words (id, phrase, created_at, created_by) VALUES (:id, :phrase, :now, :by)
                        ON CONFLICT (phrase) DO NOTHING
                        """)
                .param("id", added.id())
                .param("phrase", phrase)
                .param("now", clock.instant().atOffset(ZoneOffset.UTC))
                .param("by", com.kova.shared.security.CurrentUser.id())
                .update();
        if (rows == 0) {
            throw KovaException.conflict("ALREADY_BANNED", "\"" + phrase + "\" is already on the list.");
        }
        audit.record("catalog.banned-word-added", "banned_word", added.id(), null, Map.of("phrase", phrase));
        return added;
    }

    @Transactional
    public void delete(UUID id) {
        String phrase = jdbc.sql("DELETE FROM banned_words WHERE id = :id RETURNING phrase").param("id", id)
                .query(String.class).optional()
                .orElseThrow(() -> KovaException.notFound("PHRASE_NOT_FOUND", "That phrase is not on the list."));
        audit.record("catalog.banned-word-deleted", "banned_word", id, Map.of("phrase", phrase), null);
    }

    /** "Fàke—NAIRA!!" → "fake naira" */
    static String normalize(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFKD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }
}
