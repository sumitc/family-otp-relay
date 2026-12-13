package com.familyrelay.local.sms;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.provider.Telephony;
import android.util.Log;

import java.nio.charset.StandardCharsets;

/**
 * A push is a parts-less inbox row until download, so the thread can offer a
 * retry without a parallel message store. Settings and failures stay in prefs.
 */
final class MmsPending {
    private static final String TAG = "Improm";
    /** `PduHeaders.MESSAGE_TYPE_NOTIFICATION_IND`, absent from Telephony.Mms. */
    static final int NOTIFICATION_IND = 0x82;
    private static final String PREFS = "mms_delivery";
    private static final String AUTO = "auto";
    private static final String FAILURE = "failure_";

    private MmsPending() {
    }

    static boolean auto(Context context) {
        return prefs(context).getBoolean(AUTO, true);
    }

    static void setAuto(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(AUTO, enabled).apply();
        Diagnostics.record("mms auto download " + (enabled ? "on" : "off"));
    }

    static void failed(Context context, long rowId, String reason) {
        prefs(context).edit().putString(FAILURE + rowId, reason).apply();
        Diagnostics.record("mms download failed: " + reason);
    }

    static String failure(Context context, long rowId) {
        return prefs(context).getString(FAILURE + rowId, null);
    }

    static void clearFailure(Context context, long rowId) {
        prefs(context).edit().remove(FAILURE + rowId).apply();
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, 0);
    }

    /** Stores a notification as an inbox row and returns its id, or -1. */
    static long insert(Context context, String from, String url, long size,
                       long expiry, String subject, String transaction, int subId) {
        if (from == null || url == null) {
            Diagnostics.record("mms pending skipped: no sender or location");
            return -1L;
        }
        long threadId;
        try {
            threadId = Telephony.Threads.getOrCreateThreadId(context, from);
        } catch (RuntimeException e) {
            Diagnostics.record("mms pending skipped: no thread");
            return -1L;
        }
        ContentValues values = new ContentValues();
        values.put(Telephony.Mms.THREAD_ID, threadId);
        values.put(Telephony.Mms.DATE, System.currentTimeMillis() / 1000L);
        values.put(Telephony.Mms.MESSAGE_BOX, Telephony.Mms.MESSAGE_BOX_INBOX);
        values.put(Telephony.Mms.MESSAGE_TYPE, NOTIFICATION_IND);
        values.put(Telephony.Mms.READ, 0);
        values.put(Telephony.Mms.SEEN, 0);
        values.put(Telephony.Mms.CONTENT_TYPE, "application/vnd.wap.mms-message");
        values.put(Telephony.Mms.CONTENT_LOCATION, url);
        if (size > 0) {
            values.put(Telephony.Mms.MESSAGE_SIZE, size);
        }
        if (expiry > 0) {
            values.put(Telephony.Mms.EXPIRY, expiry);
        }
        if (subject != null && !subject.trim().isEmpty()) {
            values.put(Telephony.Mms.SUBJECT, subject);
        }
        if (transaction != null) {
            values.put(Telephony.Mms.TRANSACTION_ID, transaction);
        }
        if (subId >= 0) {
            values.put(Telephony.Mms.SUBSCRIPTION_ID, subId);
        }
        try {
            Uri inserted = context.getContentResolver()
                    .insert(Telephony.Mms.Inbox.CONTENT_URI, values);
            if (inserted == null) {
                Diagnostics.record("mms pending insert returned null");
                return -1L;
            }
            long id = ContentUris.parseId(inserted);
            Diagnostics.record("mms pending stored as #" + id + " thread " + threadId);
            return id;
        } catch (RuntimeException e) {
            Log.e(TAG, "The provider rejected the pending picture message.", e);
            Diagnostics.record("mms pending insert failed: " + e.getClass().getSimpleName());
            return -1L;
        }
    }

    static void drop(Context context, long id) {
        try {
            context.getContentResolver().delete(
                    ContentUris.withAppendedId(Telephony.Mms.CONTENT_URI, id),
                    null, null);
        } catch (RuntimeException e) {
            Diagnostics.record("mms pending drop failed");
        }
    }

    /** Debug only: removes every pending notification row. */
    static void clear(Context context) {
        Uri uri = Telephony.Mms.CONTENT_URI;
        int removed;
        try {
            removed = context.getContentResolver().delete(uri,
                    Telephony.Mms.MESSAGE_TYPE + "=?",
                    new String[]{Integer.toString(NOTIFICATION_IND)});
        } catch (RuntimeException e) {
            Diagnostics.record("mms pending clear failed");
            return;
        }
        Diagnostics.record("mms pending cleared " + removed);
    }

    static String text(byte[] value) {
        return value == null ? null : new String(value, StandardCharsets.UTF_8);
    }
}
