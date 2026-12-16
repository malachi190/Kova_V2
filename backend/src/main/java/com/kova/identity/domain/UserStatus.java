package com.kova.identity.domain;

public enum UserStatus {
    ACTIVE,
    /** Blocked by an admin. Cannot sign in or refresh. */
    DISABLED
}
