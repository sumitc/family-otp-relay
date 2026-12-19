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

    /** Returns a displayable address, or null when the value is not an address. */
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
                    || c == ',' || c == '\'';
            if (!allowed) {
                return null;
            }
        }
        return text;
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
