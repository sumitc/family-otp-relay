package com.familyrelay.local.sms;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.provider.Telephony;
import android.util.Log;

import com.familyrelay.local.mms.ContentType;
import com.familyrelay.local.mms.pdu.EncodedStringValue;
import com.familyrelay.local.mms.pdu.PduBody;
import com.familyrelay.local.mms.pdu.PduHeaders;
import com.familyrelay.local.mms.pdu.PduPart;
import com.familyrelay.local.mms.pdu.RetrieveConf;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Writes a downloaded MMS into the system Telephony provider, which stays
 * the single source of truth for every message.
 */
public final class MmsStore {
    private static final String TAG = "Improm";
    private static final int MAX_PICTURE_BYTES = 8 * 1024 * 1024;
    private static final int MAX_PICTURE_EDGE = 1080;

    private MmsStore() {
    }

    public static final class Content {
        public final String text;
        public final Bitmap picture;
        public final int pictureCount;

        Content(String text, Bitmap picture, int pictureCount) {
            this.text = text;
            this.picture = picture;
            this.pictureCount = pictureCount;
        }
    }

    /** Persists a retrieved message and returns its provider row id, or -1. */
    public static long persist(Context context, RetrieveConf pdu, int subId) {
        if (pdu == null) {
            return -1L;
        }
        String from = string(pdu.getFrom());
        String to = first(pdu.getTo());
        String threadAddress = from != null ? from : to;
        if (threadAddress == null) {
            Diagnostics.record("mms skipped: no sender address");
            return -1L;
        }

        ContentResolver resolver = context.getContentResolver();
        long threadId;
        try {
            threadId = Telephony.Threads.getOrCreateThreadId(context, threadAddress);
        } catch (RuntimeException e) {
            threadId = 0L;
        }

        long date = pdu.getDate();
        if (date <= 0) {
            date = System.currentTimeMillis() / 1000L;
        }

        ContentValues values = new ContentValues();
        values.put(Telephony.Mms.DATE, date);
        values.put(Telephony.Mms.MESSAGE_BOX, Telephony.Mms.MESSAGE_BOX_INBOX);
        values.put(Telephony.Mms.MESSAGE_TYPE, pdu.getMessageType());
        values.put(Telephony.Mms.READ, 0);
        values.put(Telephony.Mms.SEEN, 0);
        if (threadId > 0) {
            values.put(Telephony.Mms.THREAD_ID, threadId);
        }
        if (subId >= 0) {
            values.put(Telephony.Mms.SUBSCRIPTION_ID, subId);
        }
        byte[] contentType = pdu.getContentType();
        if (contentType != null) {
            values.put(Telephony.Mms.CONTENT_TYPE,
                    new String(contentType, StandardCharsets.UTF_8));
        }
        String subject = string(pdu.getSubject());
        if (subject != null) {
            values.put(Telephony.Mms.SUBJECT, subject);
        }

        Uri inserted;
        try {
            inserted = resolver.insert(Telephony.Mms.Inbox.CONTENT_URI, values);
        } catch (RuntimeException e) {
            Log.e(TAG, "The provider rejected the downloaded picture message.", e);
            Diagnostics.record("mms insert failed: " + e.getClass().getSimpleName());
            return -1L;
        }
        if (inserted == null) {
            Diagnostics.record("mms insert returned null");
            return -1L;
        }
        long id = ContentUris.parseId(inserted);

        persistAddresses(context, id, pdu);
        persistParts(context, id, pdu.getBody());
        Diagnostics.record("mms stored as #" + id);
        return id;
    }

    /** Fills a pending notification row in place, keeping its thread. */
    public static boolean update(Context context, long messageId, RetrieveConf pdu,
                                 int subId) {
        if (pdu == null) {
            return false;
        }
        ContentValues values = new ContentValues();
        values.put(Telephony.Mms.MESSAGE_BOX, Telephony.Mms.MESSAGE_BOX_INBOX);
        values.put(Telephony.Mms.MESSAGE_TYPE, pdu.getMessageType());
        long date = pdu.getDate();
        values.put(Telephony.Mms.DATE,
                date > 0 ? date : System.currentTimeMillis() / 1000L);
        values.put(Telephony.Mms.READ, 0);
        values.put(Telephony.Mms.SEEN, 0);
        byte[] contentType = pdu.getContentType();
        if (contentType != null) {
            values.put(Telephony.Mms.CONTENT_TYPE,
                    new String(contentType, StandardCharsets.UTF_8));
        }
        String subject = string(pdu.getSubject());
        if (subject != null) {
            values.put(Telephony.Mms.SUBJECT, subject);
        }
        if (subId >= 0) {
            values.put(Telephony.Mms.SUBSCRIPTION_ID, subId);
        }
        int updated;
        try {
            updated = context.getContentResolver().update(
                    ContentUris.withAppendedId(Telephony.Mms.CONTENT_URI, messageId),
                    values, null, null);
        } catch (RuntimeException e) {
            Log.e(TAG, "The provider rejected the downloaded picture message.", e);
            Diagnostics.record("mms update failed: " + e.getClass().getSimpleName());
            return false;
        }
        if (updated <= 0) {
            return false;
        }
        persistAddresses(context, messageId, pdu);
        persistParts(context, messageId, pdu.getBody());
        Diagnostics.record("mms pending filled as #" + messageId);
        return true;
    }

    private static void persistAddresses(Context context, long messageId,
                                         RetrieveConf pdu) {
        ContentResolver resolver = context.getContentResolver();
        Uri base = ContentUris.withAppendedId(Telephony.Mms.CONTENT_URI, messageId);
        Uri uri = Uri.withAppendedPath(base, "addr");
        addAddress(resolver, uri, pdu.getFrom(), PduHeaders.FROM);
        addAddresses(resolver, uri, pdu.getTo(), PduHeaders.TO);
        addAddresses(resolver, uri, pdu.getCc(), PduHeaders.CC);
    }

    private static void addAddresses(ContentResolver resolver, Uri uri,
                                     EncodedStringValue[] values, int type) {
        if (values == null) {
            return;
        }
        for (EncodedStringValue value : values) {
            addAddress(resolver, uri, value, type);
        }
    }

    private static void addAddress(ContentResolver resolver, Uri uri,
                                   EncodedStringValue value, int type) {
        String address = string(value);
        if (address == null) {
            return;
        }
        ContentValues values = new ContentValues();
        values.put(Telephony.Mms.Addr.ADDRESS, address);
        values.put(Telephony.Mms.Addr.TYPE, type);
        values.put(Telephony.Mms.Addr.CHARSET, value.getCharacterSet());
        try {
            resolver.insert(uri, values);
        } catch (RuntimeException e) {
            Diagnostics.record("mms address not stored");
        }
    }

    private static void persistParts(Context context, long messageId, PduBody body) {
        if (body == null || body.getPartsNum() == 0) {
            return;
        }
        ContentResolver resolver = context.getContentResolver();
        Uri base = ContentUris.withAppendedId(Telephony.Mms.CONTENT_URI, messageId);
        Uri parts = Uri.withAppendedPath(base, "part");
        for (int i = 0; i < body.getPartsNum(); i++) {
            PduPart part = body.getPart(i);
            byte[] type = part.getContentType();
            String contentType = type == null
                    ? "application/octet-stream"
                    : new String(type, StandardCharsets.UTF_8);
            byte[] data = part.getData();
            if (data == null && part.getDataUri() != null) {
                data = read(resolver, part.getDataUri());
            }

            ContentValues values = new ContentValues();
            values.put(Telephony.Mms.Part.CONTENT_TYPE, contentType);
            putBytes(values, Telephony.Mms.Part.CONTENT_ID, part.getContentId());
            putBytes(values, Telephony.Mms.Part.CONTENT_LOCATION,
                    part.getContentLocation());
            putBytes(values, Telephony.Mms.Part.CONTENT_DISPOSITION,
                    part.getContentDisposition());
            putBytes(values, Telephony.Mms.Part.FILENAME, part.getFilename());
            putBytes(values, Telephony.Mms.Part.NAME, part.getName());
            if (part.getCharset() != 0) {
                values.put(Telephony.Mms.Part.CHARSET, part.getCharset());
            }

            boolean inline = ContentType.TEXT_PLAIN.equals(contentType)
                    || "application/smil".equals(contentType);
            if (inline) {
                values.put(Telephony.Mms.Part.TEXT,
                        data == null ? "" : MmsPdu.text(part));
                insertPart(resolver, parts, values);
                continue;
            }
            if (data == null || data.length == 0) {
                continue;
            }
            Uri partUri = insertPart(resolver, parts, values);
            if (partUri == null) {
                continue;
            }
            try (OutputStream out = resolver.openOutputStream(partUri)) {
                if (out != null) {
                    out.write(data);
                }
            } catch (IOException e) {
                Diagnostics.record("mms part write failed");
            }
        }
    }

    private static Uri insertPart(ContentResolver resolver, Uri uri,
                                  ContentValues values) {
        try {
            return resolver.insert(uri, values);
        } catch (RuntimeException e) {
            Diagnostics.record("mms part insert failed");
            return null;
        }
    }

    private static final class Scan {
        String text;
        long pictureId = -1L;
        int pictures;
    }

    private static Scan scanParts(Context context, long messageId) {
        ContentResolver resolver = context.getContentResolver();
        Uri base = ContentUris.withAppendedId(Telephony.Mms.CONTENT_URI, messageId);
        Uri parts = Uri.withAppendedPath(base, "part");
        Scan scan = new Scan();
        Cursor cursor = null;
        try {
            cursor = resolver.query(parts, new String[]{
                    Telephony.Mms.Part._ID,
                    Telephony.Mms.Part.CONTENT_TYPE,
                    Telephony.Mms.Part.TEXT
            }, null, null, Telephony.Mms.Part._ID + " ASC");
            if (cursor == null) {
                return scan;
            }
            while (cursor.moveToNext()) {
                String type = cursor.getString(1);
                if (ContentType.TEXT_PLAIN.equals(type) && scan.text == null) {
                    String value = cursor.getString(2);
                    scan.text = value == null ? "" : value;
                } else if (type != null && type.startsWith("image/")) {
                    scan.pictures++;
                    if (scan.pictureId < 0) {
                        scan.pictureId = cursor.getLong(0);
                    }
                }
            }
        } catch (RuntimeException e) {
            return scan;
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        return scan;
    }

    /** Reads caption and first picture for one stored message. */
    public static Content content(Context context, long messageId) {
        Scan scan = scanParts(context, messageId);
        Bitmap picture = scan.pictureId < 0 ? null : picture(context, scan.pictureId);
        return new Content(scan.text, picture, scan.pictures);
    }

    /** Reads caption and picture count without decoding any bitmap. */
    public static Content preview(Context context, long messageId) {
        Scan scan = scanParts(context, messageId);
        return new Content(scan.text, null, scan.pictures);
    }

    private static Bitmap picture(Context context, long partId) {
        Uri uri = Uri.parse(Telephony.Mms.CONTENT_URI + "/part/" + partId);
        try (InputStream in = context.getContentResolver().openInputStream(uri)) {
            if (in == null) {
                return null;
            }
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            byte[] data = readAll(in, MAX_PICTURE_BYTES);
            if (data == null) {
                return null;
            }
            BitmapFactory.decodeByteArray(data, 0, data.length, bounds);
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight);
            return BitmapFactory.decodeByteArray(data, 0, data.length, options);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static int sampleSize(int width, int height) {
        int sample = 1;
        while (width / sample > MAX_PICTURE_EDGE || height / sample > MAX_PICTURE_EDGE) {
            sample *= 2;
        }
        return sample;
    }

    static String fromAddress(Context context, long messageId) {
        Uri uri = Uri.withAppendedPath(
                ContentUris.withAppendedId(Telephony.Mms.CONTENT_URI, messageId), "addr");
        Cursor cursor = null;
        try {
            cursor = context.getContentResolver().query(uri,
                    new String[]{Telephony.Mms.Addr.ADDRESS},
                    Telephony.Mms.Addr.TYPE + "=?",
                    new String[]{Integer.toString(PduHeaders.FROM)}, null);
            if (cursor != null && cursor.moveToFirst()) {
                return cursor.getString(0);
            }
        } catch (RuntimeException e) {
            return null;
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        return null;
    }

    static long threadId(Context context, long messageId) {
        Cursor cursor = null;
        try {
            cursor = context.getContentResolver().query(
                    ContentUris.withAppendedId(Telephony.Mms.CONTENT_URI, messageId),
                    new String[]{Telephony.Mms.THREAD_ID}, null, null, null);
            if (cursor != null && cursor.moveToFirst()) {
                return cursor.getLong(0);
            }
        } catch (RuntimeException e) {
            return -1L;
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        return -1L;
    }

    private static byte[] read(ContentResolver resolver, Uri uri) {
        try (InputStream in = resolver.openInputStream(uri)) {
            return in == null ? null : readAll(in, MAX_PICTURE_BYTES);
        } catch (IOException e) {
            return null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static byte[] readAll(InputStream in, int max) throws IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int total = 0;
        int read;
        while ((read = in.read(buffer)) > 0) {
            total += read;
            if (total > max) {
                return null;
            }
            out.write(buffer, 0, read);
        }
        return out.toByteArray();
    }

    private static void putBytes(ContentValues values, String key, byte[] value) {
        if (value != null && value.length > 0) {
            values.put(key, new String(value, StandardCharsets.UTF_8));
        }
    }

    private static String string(EncodedStringValue value) {
        if (value == null) {
            return null;
        }
        String text = value.getString();
        return text == null || text.trim().isEmpty() ? null : text.trim();
    }

    private static String first(EncodedStringValue[] values) {
        if (values == null) {
            return null;
        }
        for (EncodedStringValue value : values) {
            String text = string(value);
            if (text != null) {
                return text;
            }
        }
        return null;
    }
}
