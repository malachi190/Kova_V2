package com.kova.chat.domain;

import java.text.Normalizer;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds phone numbers, account numbers and invitations to leave Kova in a message (SYSTEM.md §17).
 * <p>
 * It only leads to a warning and a flag, never to a blocked message, so it may guess: missing a clever
 * disguise is fine, and so is an occasional false alarm. Prices and dates must not set it off, though,
 * or people learn to ignore the warning.
 */
public final class ContactDetector {

    /** Between two digits of a disguised number: "0803-123 45.67". */
    private static final String GAP = "[\\s.\\-()_*/,]{0,3}";
    /** Nigerian mobile: +234 or 0, then 70, 71, 80, 81, 90 or 91, then eight digits. */
    private static final Pattern PHONE = Pattern.compile(
            "(?<!\\d)(?:\\+?2" + GAP + "3" + GAP + "4" + GAP + "(?:0" + GAP + ")?|0" + GAP + ")[789]" + GAP + "[01](?:" + GAP + "\\d){8}(?!\\d)");
    /** Ten digits: together, in groups of three or more, or one by one. Not after a currency sign. */
    private static final Pattern ACCOUNT = Pattern.compile(
            "(?<![\\d₦$£€.,])(?:\\d{10}|(?=(?:\\d[ -]?){10}(?!\\d))\\d{3,7}(?:[ -]\\d{3,7}){1,2}|\\d(?:[ .-]\\d){9})(?![\\d]|[.,]\\d)");
    private static final Pattern EMAIL = Pattern.compile(
            "[\\w.+-]+\\s?(?:@|\\(at\\)|\\[at])\\s?[\\w-]+\\s?(?:\\.|\\(dot\\)|\\bdot\\b)\\s?[a-z]{2,}|\\b(?:gmail|yahoo\\s?mail|hotmail|outlook\\.com|icloud)\\b");
    private static final Pattern LINK = Pattern.compile("(?:https?://|\\bwww\\.)\\S+|\\b(?:wa\\.me|t\\.me|bit\\.ly)\\b\\S*");
    private static final Pattern APP = Pattern.compile(
            "\\b(?:what'?s\\s?app?|wh?ats+ap+|wh?as+ap+|telegram|instagram|snap\\s?chat|facebook|messenger|tik\\s?tok)\\b"
                    + "|\\b(?:my|on|via)\\s(?:ig|wa)\\b|\\b(?:call|text|dm)\\sme\\b|(?<![\\w.])@[a-z][\\w.]{2,}");
    private static final Pattern PAYMENT = Pattern.compile(
            "\\b(?:outside|off|without)\\s(?:of\\s)?(?:kova|the app|this app|the site)\\b"
                    + "|\\bpay(?:ing|ment)?\\s(?:me\\s|you\\s|him\\s|her\\s)?direct(?:ly)?\\b|\\bdirect\\s(?:transfer|payment)\\b"
                    + "|\\b(?:account|acct|acc)\\s(?:number|no|num|details?)\\b|\\b(?:transfer|send)\\s(?:the\\s|your\\s)?(?:money|cash)?\\s?(?:straight\\s|directly\\s)?to\\smy\\s(?:account|acct|bank|opay|palmpay|kuda)\\b"
                    + "|\\bpay\\s(?:cash\\s)?on\\sdelivery\\b");
    private static final List<String> NUMBER_WORDS = List.of("zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine");
    private static final Pattern NUMBER_WORD = Pattern.compile("\\b(?:" + String.join("|", NUMBER_WORDS) + ")\\b");
    /** The letter o written for a zero, next to a digit: "o8o3". */
    private static final Pattern LETTER_O = Pattern.compile("(?<=\\d)o(?=[\\do\\s.-]|$)|(?<![a-z])o(?=\\d)");

    private ContactDetector() {
    }

    public static Set<ContactKind> find(String message) {
        String text = Normalizer.normalize(message, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT).replace('’', '\'');
        Set<ContactKind> found = EnumSet.noneOf(ContactKind.class);
        String digits = LETTER_O.matcher(NUMBER_WORD.matcher(text).replaceAll(m -> String.valueOf(NUMBER_WORDS.indexOf(m.group())))).replaceAll("0");
        String rest = digits;
        Matcher phone = PHONE.matcher(digits);
        if (phone.find()) {
            found.add(ContactKind.PHONE);
            rest = phone.replaceAll(" x ");
        }
        if (ACCOUNT.matcher(rest).find()) {
            found.add(ContactKind.ACCOUNT_NUMBER);
        }
        String noEmail = EMAIL.matcher(text).replaceAll(" x ");
        add(found, ContactKind.EMAIL, !noEmail.equals(text));
        add(found, ContactKind.LINK, LINK.matcher(text).find());
        add(found, ContactKind.OTHER_APP, APP.matcher(noEmail).find());
        add(found, ContactKind.OUTSIDE_PAYMENT, PAYMENT.matcher(text).find());
        return found;
    }

    private static void add(Set<ContactKind> found, ContactKind kind, boolean present) {
        if (present) {
            found.add(kind);
        }
    }
}
