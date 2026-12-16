package com.kova.vendor.domain;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * Does a bank account name belong to the person KYC verified? Banks write names in any order
 * ({@code OBI ADA CHIOMA}, {@code ADA C. OBI}) and drop or abbreviate middle names, so we require the
 * first and last names as whole words, in any order, and ignore the middle name, case, accents and
 * punctuation.
 */
public final class NameMatcher {

    private NameMatcher() {
    }

    public static boolean matches(String accountName, String firstName, String lastName, @Nullable String middleName) {
        Set<String> words = words(accountName);
        return words.containsAll(words(firstName)) && words.containsAll(words(lastName));
    }

    static Set<String> words(String name) {
        String plain = Normalizer.normalize(name, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return Arrays.stream(plain.toUpperCase(Locale.ROOT).split("[^A-Z]+"))
                .filter(w -> !w.isEmpty())
                .collect(Collectors.toSet());
    }
}
