package com.kova.shared.contact;

import java.util.Locale;
import java.util.regex.Pattern;

/** Emails are compared and stored trimmed and lower-cased, so {@code Ada@Mail.com} and {@code ada@mail.com} are one account. */
public final class EmailAddress {

    private static final Pattern SHAPE = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    private EmailAddress() {
    }

    public static String normalize(String email) {
        String normalized = email.trim().toLowerCase(Locale.ROOT);
        if (normalized.length() > 254 || !SHAPE.matcher(normalized).matches()) {
            throw new IllegalArgumentException("Invalid email");
        }
        return normalized;
    }

    /** {@code ada.obi@mail.com} → {@code a***@mail.com}, for logs and messages. */
    public static String mask(String email) {
        int at = email.indexOf('@');
        return at <= 0 ? "***" : email.charAt(0) + "***" + email.substring(at);
    }
}
