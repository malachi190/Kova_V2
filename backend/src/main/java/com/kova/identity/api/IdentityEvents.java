package com.kova.identity.api;

/** Events from the identity module. Payload: {@code userId}, {@code changedAt}. */
public final class IdentityEvents {

    /** The password was changed through forgot password. The owner is emailed, in case it wasn't them. */
    public static final String PASSWORD_CHANGED = "identity.password-changed";

    /** An admin suspended the account. Payload: {@code userId}, {@code reason}. Their listings are paused. */
    public static final String SUSPENDED = "identity.suspended";
    /** The suspension was lifted. Payload: {@code userId}. */
    public static final String REINSTATED = "identity.reinstated";

    private IdentityEvents() {
    }
}
