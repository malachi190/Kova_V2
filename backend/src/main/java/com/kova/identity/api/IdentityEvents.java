package com.kova.identity.api;

/** Events from the identity module. Payload: {@code userId}, {@code changedAt}. */
public final class IdentityEvents {

    /** The password was changed through forgot password. The owner is emailed, in case it wasn't them. */
    public static final String PASSWORD_CHANGED = "identity.password-changed";

    private IdentityEvents() {
    }
}
