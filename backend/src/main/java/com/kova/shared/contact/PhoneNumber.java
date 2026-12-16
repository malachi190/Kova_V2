package com.kova.shared.contact;

import java.util.regex.Pattern;

/**
 * Nigerian mobile numbers in E.164 form, {@code +234} followed by 10 digits starting 7, 8 or 9.
 * Accepts the usual ways people type them: {@code 08031234567}, {@code 8031234567},
 * {@code 2348031234567}, {@code +234 803 123 4567}.
 */
public final class PhoneNumber {

    private static final Pattern NATIONAL = Pattern.compile("[789][01]\\d{8}");

    private PhoneNumber() {
    }

    public static String normalize(String input) {
        String digits = input.replaceAll("[\\s()-]", "");
        if (digits.startsWith("+234")) {
            digits = digits.substring(4);
        } else if (digits.startsWith("234") && digits.length() == 13) {
            digits = digits.substring(3);
        } else if (digits.startsWith("0") && digits.length() == 11) {
            digits = digits.substring(1);
        }
        if (!NATIONAL.matcher(digits).matches()) {
            throw new IllegalArgumentException("Invalid Nigerian phone number");
        }
        return "+234" + digits;
    }

    public static boolean looksLikePhone(String input) {
        try {
            normalize(input);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /** {@code +2348031234567} → {@code +234******4567}. */
    public static String mask(String e164) {
        return e164.length() < 8 ? "***" : e164.substring(0, 4) + "******" + e164.substring(e164.length() - 4);
    }
}
