package com.kova.shared.id;

import java.security.SecureRandom;
import java.util.regex.Pattern;

/**
 * Short, human-friendly reference shown to people: {@code KV-7F3K9Q}.
 * Used on orders, receipts and disputes next to the UUID primary key.
 * <p>
 * The alphabet leaves out 0/O, 1/I/L and U so refs are easy to read out over the phone.
 * 6 characters from 31 symbols ≈ 887 million values: a unique DB constraint catches the rare
 * collision and the caller retries with a new ref.
 */
public record PublicRef(String value) {

    public static final String PREFIX = "KV-";
    static final String ALPHABET = "23456789ABCDEFGHJKMNPQRSTVWXYZ";
    static final int LENGTH = 6;
    private static final Pattern FORMAT = Pattern.compile("KV-[" + ALPHABET + "]{" + LENGTH + "}");
    private static final SecureRandom RANDOM = new SecureRandom();

    public PublicRef {
        if (value == null || !FORMAT.matcher(value).matches()) {
            throw new IllegalArgumentException("Invalid public ref: " + value);
        }
    }

    public static PublicRef generate() {
        StringBuilder sb = new StringBuilder(PREFIX);
        for (int i = 0; i < LENGTH; i++) {
            sb.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        }
        return new PublicRef(sb.toString());
    }

    /** Accepts lower case and missing prefix from users typing a ref ("7f3k9q" → KV-7F3K9Q). */
    public static PublicRef parse(String input) {
        String normalized = input.trim().toUpperCase();
        if (!normalized.startsWith(PREFIX)) {
            normalized = PREFIX + normalized;
        }
        return new PublicRef(normalized);
    }

    @Override
    public String toString() {
        return value;
    }
}
