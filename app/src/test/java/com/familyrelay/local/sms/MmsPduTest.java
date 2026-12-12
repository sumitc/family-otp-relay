package com.familyrelay.local.sms;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import com.familyrelay.local.mms.ContentType;
import com.familyrelay.local.mms.pdu.EncodedStringValue;
import com.familyrelay.local.mms.pdu.GenericPdu;
import com.familyrelay.local.mms.pdu.PduPart;
import com.familyrelay.local.mms.pdu.RetrieveConf;
import com.familyrelay.local.mms.pdu.SendReq;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.nio.charset.StandardCharsets;

/** Round-trips the vendored AOSP PDU code so MMS work cannot regress it. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class MmsPduTest {
    private static final Context CONTEXT = RuntimeEnvironment.getApplication();

    @Test
    public void sendRequestRoundTripsTextAndPicture() throws Exception {
        byte[] image = new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF,
                (byte) 0xD9};
        SendReq request = MmsPdu.sendRequest("+919876543210",
                "+919812345678", "Dinner at 8?", image, ContentType.IMAGE_JPEG);

        byte[] bytes = MmsPdu.compose(CONTEXT, request);
        assertNotNull(bytes);
        assertTrue(bytes.length > 100);

        GenericPdu decoded = MmsPdu.parse(bytes);
        assertTrue("expected SendReq, got " + decoded,
                decoded instanceof SendReq);
        SendReq back = (SendReq) decoded;
        assertEquals(2, back.getBody().getPartsNum());
        assertEquals("Dinner at 8?", MmsPdu.text(back.getBody().getPart(0)));
        assertEquals(ContentType.IMAGE_JPEG,
                new String(back.getBody().getPart(1).getContentType(),
                        StandardCharsets.UTF_8));
        assertEquals(1, back.getTo().length);
        assertEquals("+919812345678", back.getTo()[0].getString());
    }

    @Test
    public void malformedPushIsRejectedWithoutThrowing() {
        assertNull(MmsPdu.notification(null));
        assertNull(MmsPdu.notification(new byte[0]));
        assertNull(MmsPdu.notification(new byte[] {0x01, 0x02, 0x03}));
        assertNull(MmsPdu.notification(new byte[] {(byte) 0x8C, (byte) 0x82}));
    }

    @Test
    public void retrievedMessageExposesParts() throws Exception {
        SendReq request = MmsPdu.sendRequest("+919876543210",
                "+919812345678", "see you", new byte[] {1, 2, 3},
                ContentType.IMAGE_JPEG);
        request.setDate(System.currentTimeMillis() / 1000L);
        byte[] bytes = MmsPdu.compose(CONTEXT, request);
        assertNotNull(bytes);
        // A retrieval PDU has the same shape as a send request with a
        // different message type, which is the only difference we need to
        // exercise the retrieve branch of the parser.
        assertEquals(0x8C, bytes[0] & 0xFF);
        assertEquals(0x80, bytes[1] & 0xFF);
        bytes[1] = (byte) 0x84;

        GenericPdu parsed = MmsPdu.parse(bytes);
        assertTrue("expected RetrieveConf, got " + parsed,
                parsed instanceof RetrieveConf);
        RetrieveConf back = (RetrieveConf) parsed;
        assertEquals(2, back.getBody().getPartsNum());
        assertEquals("see you", MmsPdu.text(back.getBody().getPart(0)));
    }
}
