package com.kova.identity.domain;

/** What a one-time code is for. A code for one purpose never works for another. */
public enum OtpPurpose {
    /** Vendor proves the sign-up email is theirs. Subject: email. */
    VENDOR_SIGNUP("verify your email for Kova"),
    /** Buyer signs in without a password. Subject: email. */
    BUYER_LOGIN("sign in to Kova"),
    /** Someone who forgot their password proves the email is theirs. Subject: email. */
    PASSWORD_RESET("reset your Kova password"),
    /** Seller confirms a withdrawal to their bank. Subject: user id. */
    WITHDRAWAL("confirm your withdrawal"),
    /** Seller asks to be paid into another account. Subject: user id. */
    PAYOUT_CHANGE("change your payout account");

    private final String description;

    OtpPurpose(String description) {
        this.description = description;
    }

    public String description() {
        return description;
    }
}
