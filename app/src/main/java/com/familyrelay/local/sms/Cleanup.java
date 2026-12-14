package com.familyrelay.local.sms;

import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.provider.Telephony;
import android.util.Log;

import com.familyrelay.local.OtpDetector;

import java.util.ArrayList;
import java.util.List;

/**
 * Opt-in cleanup of old promotional SMS. Default off, and a message that
 * yields a verification code is never a candidate, so codes always survive.
 */
public final class Cleanup {
    private static final String TAG = "Improm";
    private static final String PREFS = "cleanup";
    private static final String ENABLED = "enabled";
    private static final int JOB_ID = 7301;
    static final long AGE_MILLIS = 30L * 24 * 60 * 60 * 1000;
    private static final int SCAN_LIMIT = 5000;

    private Cleanup() {
    }

    /** Enough to put a removed message back during the undo window. */
    public static final class Row {
        public final long id;
        public final String address;
        public final String body;
        public final long date;
        public final int type;
        public final int read;
        public final int seen;
        public final int status;

        Row(long id, String address, String body, long date, int type,
            int read, int seen, int status) {
            this.id = id;
            this.address = address;
            this.body = body;
            this.date = date;
            this.type = type;
            this.read = read;
            this.seen = seen;
            this.status = status;
        }
    }

    public static boolean enabled(Context context) {
        return context.getSharedPreferences(PREFS, 0).getBoolean(ENABLED, false);
    }

    /** Persists the switch and registers or cancels the weekly job. */
    public static void setEnabled(Context context, boolean enabled) {
        context.getSharedPreferences(PREFS, 0).edit()
                .putBoolean(ENABLED, enabled).apply();
        JobScheduler scheduler =
                (JobScheduler) context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (scheduler == null) {
            return;
        }
        if (!enabled) {
            scheduler.cancel(JOB_ID);
            Diagnostics.record("cleanup off");
            return;
        }
        JobInfo job = new JobInfo.Builder(JOB_ID,
                new ComponentName(context, CleanupJobService.class))
                .setPeriodic(7L * 24 * 60 * 60 * 1000)
                .setPersisted(true)
                .build();
        scheduler.schedule(job);
        Diagnostics.record("cleanup on, weekly job scheduled");
    }

    /** Promotional received messages older than the cutoff, newest first. */
    public static List<Row> preview(Context context) {
        long cutoff = System.currentTimeMillis() - AGE_MILLIS;
        List<Row> rows = new ArrayList<>();
        Cursor cursor = null;
        try {
            cursor = context.getContentResolver().query(
                    Telephony.Sms.CONTENT_URI,
                    new String[]{
                            Telephony.Sms._ID,
                            Telephony.Sms.ADDRESS,
                            Telephony.Sms.BODY,
                            Telephony.Sms.DATE,
                            Telephony.Sms.TYPE,
                            Telephony.Sms.READ,
                            Telephony.Sms.SEEN,
                            Telephony.Sms.STATUS
                    },
                    Telephony.Sms.TYPE + "=? AND " + Telephony.Sms.DATE + "<?",
                    new String[]{Integer.toString(Telephony.Sms.MESSAGE_TYPE_INBOX),
                            Long.toString(cutoff)},
                    Telephony.Sms.DATE + " DESC");
            if (cursor == null) {
                return rows;
            }
            int scanned = 0;
            while (cursor.moveToNext() && scanned < SCAN_LIMIT) {
                scanned++;
                String address = cursor.getString(1);
                String body = cursor.getString(2);
                if (!eligible(address, body, cursor.getInt(4),
                        cursor.getLong(3), cutoff)) {
                    continue;
                }
                rows.add(new Row(cursor.getLong(0), address, body,
                        cursor.getLong(3), cursor.getInt(4), cursor.getInt(5),
                        cursor.getInt(6), cursor.getInt(7)));
            }
            return rows;
        } catch (SecurityException e) {
            throw new IllegalStateException(
                    "Allow SMS access to clean up messages.", e);
        } catch (RuntimeException e) {
            Diagnostics.record("cleanup preview failed: "
                    + e.getClass().getSimpleName());
            return rows;
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
    }

    /** Deletes exactly the previewed rows and returns the rows removed. */
    public static List<Row> delete(Context context, List<Row> rows) {
        ContentResolver resolver = context.getContentResolver();
        List<Row> removed = new ArrayList<>();
        for (Row row : rows) {
            try {
                int count = resolver.delete(
                        ContentUris.withAppendedId(Telephony.Sms.CONTENT_URI, row.id),
                        null, null);
                if (count > 0) {
                    removed.add(row);
                }
            } catch (RuntimeException e) {
                Log.w(TAG, "A cleanup delete was rejected.", e);
            }
        }
        Diagnostics.record("cleanup removed " + removed.size() + " of " + rows.size());
        return removed;
    }

    /** Undo window: reinsert the removed rows; the provider re-threads them. */
    public static void restore(Context context, List<Row> rows) {
        ContentResolver resolver = context.getContentResolver();
        int restored = 0;
        for (Row row : rows) {
            ContentValues values = new ContentValues();
            values.put(Telephony.Sms.ADDRESS, row.address);
            values.put(Telephony.Sms.BODY, row.body);
            values.put(Telephony.Sms.DATE, row.date);
            values.put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_INBOX);
            values.put(Telephony.Sms.READ, row.read);
            values.put(Telephony.Sms.SEEN, row.seen);
            values.put(Telephony.Sms.STATUS, row.status);
            try {
                if (resolver.insert(Telephony.Sms.Inbox.CONTENT_URI, values) != null) {
                    restored++;
                }
            } catch (RuntimeException e) {
                Log.w(TAG, "An undo insert was rejected.", e);
            }
        }
        Diagnostics.record("cleanup restored " + restored + " of " + rows.size());
    }

    /** A row is eligible only when old, received, promotional and code-free. */
    static boolean eligible(String address, String body, int type, long date,
                            long cutoff) {
        if (type != Telephony.Sms.MESSAGE_TYPE_INBOX || date >= cutoff) {
            return false;
        }
        String text = body == null ? "" : body;
        if (OtpDetector.findCode(text) != null) {
            return false;
        }
        return MessageClassifier.classify(address, text).category
                == MessageClassifier.Category.PROMOTIONAL;
    }
}
