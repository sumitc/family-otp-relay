package com.familyrelay.local.sms;

import java.util.Locale;

/**
 * MMS headers can carry a subject, an email, a phone number, a contact name
 * or an opaque carrier token. Only phone-number/contact-like text is safe to
 * show as a sender: opaque IDs such as "mfyg63dmn5ptenc7g5pws3tt" belong in
 * the provider, not in a conversation title.
 */
final class AddressText {
    private static final int MAX_LENGTH = 80;

    private AddressText() {
    }

    /**
     * Validated address for storage/addressing. Never prettify here: this value
     * is also used to look up provider rows and to address a reply.
     */
    static String clean(String raw) {
        if (raw == null) {
            return null;
        }
        String text = raw.trim().replace("\u0000", "").replace("\uFFFD", "").trim();
        if (text.isEmpty() || text.length() > MAX_LENGTH || opaque(text)) {
            return null;
        }
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            boolean script = Character.UnicodeScript.of(c) == Character.UnicodeScript.LATIN
                    || Character.UnicodeScript.of(c) == Character.UnicodeScript.DEVANAGARI;
            boolean allowed = script || Character.isDigit(c)
                    || c == '+' || c == '@' || c == '.' || c == '_' || c == '-'
                    || c == '(' || c == ')' || c == '/' || c == ' '
                    || c == ',' || c == '\'' || c == '&';
            if (!allowed) {
                return null;
            }
        }
        return text;
    }

    /**
     * Display form only. RBM business MMS use an agent address such as
     * {@code licious_lcb9r7m6_agent@rbm.google.com}; render the brand instead of
     * the opaque token. Normal phone numbers and emails are left untouched.
     */
    static String display(String raw) {
        String text = clean(raw);
        if (text == null) {
            return null;
        }
        int at = text.indexOf('@');
        if (at <= 0) {
            return text;
        }
        String domain = text.substring(at + 1).toLowerCase(Locale.US);
        if (!domain.startsWith("rbm.") && !domain.contains(".rbm.")) {
            return text;
        }
        StringBuilder brand = new StringBuilder();
        for (String part : text.substring(0, at).split("[._\\-]+")) {
            if (!brandWord(part)) {
                continue;
            }
            if (brand.length() > 0) {
                brand.append(' ');
            }
            brand.append(Character.toUpperCase(part.charAt(0)))
                    .append(part.substring(1).toLowerCase(Locale.US));
        }
        return brand.length() == 0 ? null : brand.toString();
    }

    private static boolean brandWord(String part) {
        if (part.isEmpty() || generic(part.toLowerCase(Locale.US))) {
            return false;
        }
        for (int i = 0; i < part.length(); i++) {
            if (!Character.isLetter(part.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    private static boolean generic(String word) {
        switch (word) {
            case "agent":
            case "bot":
            case "rbm":
            case "service":
            case "notify":
            case "noreply":
            case "reply":
                return true;
            default:
                return false;
        }
    }

    /**
     * Carrier/group MMS rows sometimes use a random lowercase token where a
     * sender address should be. A phone is digits only; a name is words; an
     * email has "@". A single long mixed letter/digit token is neither.
     */
    private static boolean opaque(String text) {
        if (text.indexOf('@') >= 0 || text.indexOf(' ') >= 0
                || text.length() < 10) {
            return false;
        }
        boolean letter = false;
        boolean digit = false;
        boolean upper = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            letter |= Character.isLetter(c);
            digit |= Character.isDigit(c);
            upper |= Character.isUpperCase(c);
        }
        if (letter && digit) {
            return true;
        }
        return digit && text.length() > 15
                || letter && !upper && text.length() >= 16;
    }
}
