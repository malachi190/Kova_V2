package com.kova.shared.crypto;

import java.util.Base64;

/** Decodes base64 secrets from config and refuses weak or missing ones at startup. */
public final class Keys {

    public static final int MIN_BYTES = 32;

    private Keys() {
    }

    public static byte[] decode(String name, String base64) {
        if (base64 == null || base64.isBlank()) {
            throw new IllegalStateException("Missing secret " + name + ". Set it to `openssl rand -base64 32`.");
        }
        byte[] key;
        try {
            key = Base64.getDecoder().decode(base64.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("Secret " + name + " is not valid base64.", e);
        }
        if (key.length < MIN_BYTES) {
            throw new IllegalStateException("Secret " + name + " must be at least " + MIN_BYTES + " bytes.");
        }
        return key;
    }
}
