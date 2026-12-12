package com.familyrelay.local.sms;

import android.content.Context;

import com.familyrelay.local.mms.ContentType;
import com.familyrelay.local.mms.pdu.CharacterSets;
import com.familyrelay.local.mms.pdu.EncodedStringValue;
import com.familyrelay.local.mms.pdu.GenericPdu;
import com.familyrelay.local.mms.pdu.NotificationInd;
import com.familyrelay.local.mms.pdu.PduBody;
import com.familyrelay.local.mms.pdu.PduComposer;
import com.familyrelay.local.mms.pdu.PduParser;
import com.familyrelay.local.mms.pdu.PduPart;
import com.familyrelay.local.mms.pdu.SendReq;

import java.nio.charset.StandardCharsets;

/**
 * Thin seam over the vendored AOSP PDU code, so the MMS pieces only ever
 * touch this class. The composer needs a Context only for a data-URI part,
 * which this app never sends.
 */
public final class MmsPdu {
    private MmsPdu() {
    }

    public static GenericPdu parse(byte[] pdu) {
        if (pdu == null || pdu.length == 0) {
            return null;
        }
        return new PduParser(pdu, true).parse();
    }

    public static byte[] compose(Context context, GenericPdu pdu) {
        return new PduComposer(context, pdu).make();
    }

    public static NotificationInd notification(byte[] pushPayload) {
        GenericPdu pdu = parse(pushPayload);
        return pdu instanceof NotificationInd ? (NotificationInd) pdu : null;
    }

    public static String text(PduPart part) {
        byte[] data = part == null ? null : part.getData();
        if (data == null || data.length == 0) {
            return null;
        }
        int charset = part.getCharset();
        try {
            String name = charset == 0 ? null : CharacterSets.getMimeName(charset);
            if (name != null) {
                return new String(data, name);
            }
        } catch (java.io.UnsupportedEncodingException ignored) {
            // Fall back to UTF-8 below.
        }
        return new String(data, StandardCharsets.UTF_8);
    }

    /** Builds a one-image MMS body: caption text first, then the picture. */
    public static SendReq sendRequest(String from, String to, String caption,
            byte[] image, String imageType)
            throws com.familyrelay.local.mms.InvalidHeaderValueException {
        SendReq request = new SendReq();
        if (from != null) {
            request.setFrom(new EncodedStringValue(from));
        }
        request.addTo(new EncodedStringValue(to));
        request.setTransactionId(("T" + System.currentTimeMillis())
                .getBytes(StandardCharsets.UTF_8));
        request.setMmsVersion(com.familyrelay.local.mms.pdu.PduHeaders.MMS_VERSION_1_2);
        request.setContentType(ContentType.MULTIPART_RELATED.getBytes(
                StandardCharsets.UTF_8));

        PduBody body = new PduBody();
        if (caption != null && !caption.isEmpty()) {
            PduPart text = new PduPart();
            text.setCharset(CharacterSets.UTF_8);
            text.setContentType(ContentType.TEXT_PLAIN.getBytes(
                    StandardCharsets.UTF_8));
            text.setContentLocation("text".getBytes(StandardCharsets.UTF_8));
            text.setData(caption.getBytes(StandardCharsets.UTF_8));
            body.addPart(text);
        }
        PduPart picture = new PduPart();
        picture.setContentType(imageType.getBytes(StandardCharsets.UTF_8));
        picture.setContentId("<improb-image>".getBytes(StandardCharsets.UTF_8));
        picture.setContentLocation("improb-image".getBytes(
                StandardCharsets.UTF_8));
        picture.setData(image);
        body.addPart(picture);
        request.setBody(body);
        return request;
    }
}
