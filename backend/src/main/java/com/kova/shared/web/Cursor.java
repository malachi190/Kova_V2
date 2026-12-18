package com.kova.shared.web;

import com.kova.shared.error.KovaException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.jspecify.annotations.Nullable;

/**
 * Page markers for "load more" lists. A cursor is the sort values of the last item on the page,
 * joined with "|" and base64url-encoded, so it is opaque to clients and safe in a URL. The next page
 * starts right after that item ("keyset" paging): fast at any depth, and nothing is skipped or shown
 * twice when new rows arrive meanwhile.
 */
public final class Cursor {

    private Cursor() {
    }

    public static String encode(Object... parts) {
        StringBuilder s = new StringBuilder();
        for (Object p : parts) {
            if (!s.isEmpty()) {
                s.append('|');
            }
            s.append(p);
        }
        return Base64.getUrlEncoder().withoutPadding().encodeToString(s.toString().getBytes(StandardCharsets.UTF_8));
    }

    /** @return the parts, or null for no cursor (first page); {@code BAD_CURSOR} (400) if it isn't one of ours */
    public static String @Nullable [] decode(@Nullable String cursor, int parts) {
        if (cursor == null || cursor.isBlank()) {
            return null;
        }
        try {
            String[] split = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8).split("\\|", -1);
            if (split.length == parts) {
                return split;
            }
        } catch (IllegalArgumentException e) {
            // fall through
        }
        throw badCursor();
    }

    public static KovaException badCursor() {
        return KovaException.badRequest("BAD_CURSOR", "That page link is not valid. Start again from the first page.");
    }
}
