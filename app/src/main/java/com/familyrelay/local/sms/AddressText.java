package com.familyrelay.local.sms;

/**
 * MMS headers can carry a subject, an email, a phone number or just a raw
 * byte string. Only phone-number/contact-like text is safe to show as a
 * sender: anything else came from a broken charset decoding and would show
 * up as a long strip of gibberish in a conversation row.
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
        if (text.isEmpty() || text.length() > MAX_LENGTH) {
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
}
