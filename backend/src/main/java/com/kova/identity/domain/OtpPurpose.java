package com.kova.identity.domain;

/** What a one-time code is for. A code for one purpose never works for another. */
public enum OtpPurpose {
    /** Vendor proves the sign-up email is theirs. Subject: email. */
    VENDOR_SIGNUP("verify your email for Kova"),
    /** Buyer signs in without a password. Subject: email. */
    BUYER_LOGIN("sign in to Kova"),
    /** User proves the phone number is theirs. Subject: user id. */
    PHONE_VERIFY("verify your phone number");

    private final String description;

    OtpPurpose(String description) {
        this.description = description;
    }

    public String description() {
        return description;
    }
}
