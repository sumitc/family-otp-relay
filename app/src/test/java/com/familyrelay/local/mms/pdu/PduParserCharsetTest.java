package com.familyrelay.local.mms.pdu;

import static org.junit.Assert.assertEquals;

import java.io.ByteArrayInputStream;

import org.junit.Test;

/** Regression for MMS senders decoded with a bogus MIB charset number. */
public class PduParserCharsetTest {

    @Test
    public void unknownCharsetFallsBackToUtf8Text() {
        // Value-length 3, charset 200 (unassigned), quoted text "abc".
        byte[] bytes = new byte[] {3, (byte) 200, 0x7F, 'a', 'b', 'c', 0x00};
        EncodedStringValue value = PduParser.parseEncodedStringValue(
                new ByteArrayInputStream(bytes));
        assertEquals("abc", value.getString());
        assertEquals(CharacterSets.DEFAULT_CHARSET, value.getCharacterSet());
    }

    @Test
    public void validCharsetStillDecodesText() throws Exception {
        byte[] text = "+919876543210".getBytes("UTF-8");
        byte[] bytes = new byte[text.length + 3];
        bytes[0] = (byte) (text.length + 1);
        bytes[1] = 106; // utf-8 MIB enum
        System.arraycopy(text, 0, bytes, 2, text.length);
        EncodedStringValue value = PduParser.parseEncodedStringValue(
                new ByteArrayInputStream(bytes));
        assertEquals("+919876543210", value.getString());
    }
}
