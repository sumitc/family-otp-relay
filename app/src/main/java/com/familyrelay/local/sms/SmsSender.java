package com.familyrelay.local.sms;

import android.app.PendingIntent;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.Telephony;
import android.telephony.SmsManager;
import android.telephony.SubscriptionManager;

import java.util.ArrayList;
import java.util.List;

/** Minimal SMS send path. Writes the provider row, then asks the radio to send. */
public final class SmsSender {
    static final String ACTION_SENT = "com.familyrelay.local.SMS_SENT";
    static final String ACTION_DELIVERED = "com.familyrelay.local.SMS_DELIVERED";
    public static final String EXTRA_ROW = "row_id";

    private SmsSender() {
    }

    public static void send(Context context, String address, String body) {
        if (address == null || address.trim().isEmpty()) {
            throw new IllegalArgumentException("Add a phone number first.");
        }
        if (body == null || body.trim().isEmpty()) {
            throw new IllegalArgumentException("Write a message first.");
        }
        Context app = context.getApplicationContext();
        SmsManager manager = manager(app);
        ArrayList<String> parts = manager.divideMessage(body);
        if (parts == null || parts.isEmpty()) {
            throw new IllegalStateException("The message could not be split for sending.");
        }

        long rowId = writeRow(app, address, body, -1L);
        ArrayList<PendingIntent> sent = new ArrayList<>();
        ArrayList<PendingIntent> delivered = new ArrayList<>();
        for (int i = 0; i < parts.size(); i++) {
            Intent callback = new Intent(app, ComposeSentReceiver.class)
                    .setAction(ACTION_SENT)
                    .putExtra(EXTRA_ROW, rowId)
                    .putExtra("part", i);
            sent.add(PendingIntent.getBroadcast(app, (int) (rowId * 200 + i), callback,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
            Intent receipt = new Intent(app, ComposeDeliveredReceiver.class)
                    .setAction(ACTION_DELIVERED)
                    .putExtra(EXTRA_ROW, rowId)
                    .putExtra("part", i);
            delivered.add(PendingIntent.getBroadcast(app, (int) (rowId * 200 + i + 100),
                    receipt, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        }
        try {
            manager.sendMultipartTextMessage(address, null, parts, sent, delivered);
            Diagnostics.record("sent " + parts.size() + " part(s)");
        } catch (RuntimeException e) {
            if (rowId > 0) {
                mark(context, rowId, Telephony.Sms.MESSAGE_TYPE_FAILED);
                SendFailures.recordText(app, rowId,
                        SendFailures.reason(app, noSmsSubscription()
                                ? android.telephony.SmsManager.RESULT_NO_DEFAULT_SMS_APP
                                : android.telephony.SmsManager.RESULT_ERROR_GENERIC_FAILURE));
            }
            Diagnostics.record("send failed: " + e.getClass().getSimpleName());
            throw new IllegalStateException(
                    "The message could not be sent. Check your SIM and signal.", e);
        }
    }

    /**
     * Group SMS: no carrier-level group send exists, so one row holds the
     * thread and each recipient gets its own radio send. Returns failures.
     */
    public static int sendGroup(Context context, long threadId, List<String> addresses,
                                String body) {
        if (threadId <= 0) {
            throw new IllegalArgumentException("This conversation is not ready yet.");
        }
        if (addresses == null || addresses.isEmpty()) {
            throw new IllegalArgumentException("This conversation has no recipients.");
        }
        if (body == null || body.trim().isEmpty()) {
            throw new IllegalArgumentException("Write a message first.");
        }
        Context app = context.getApplicationContext();
        SmsManager manager = manager(app);
        ArrayList<String> parts = manager.divideMessage(body);
        if (parts == null || parts.isEmpty()) {
            throw new IllegalStateException("The message could not be split for sending.");
        }

        long rowId = writeRow(app, addresses.get(0), body, threadId);
        int failed = 0;
        for (String address : addresses) {
            try {
                manager.sendMultipartTextMessage(address, null, parts, null, null);
            } catch (RuntimeException e) {
                failed++;
                Diagnostics.record("group send failed for one recipient: "
                        + e.getClass().getSimpleName());
            }
        }
        if (failed == addresses.size()) {
            if (rowId > 0) {
                mark(context, rowId, Telephony.Sms.MESSAGE_TYPE_FAILED);
                SendFailures.recordText(app, rowId,
                        SendFailures.reason(app, noSmsSubscription()
                                ? android.telephony.SmsManager.RESULT_NO_DEFAULT_SMS_APP
                                : android.telephony.SmsManager.RESULT_ERROR_GENERIC_FAILURE));
            }
            throw new IllegalStateException(
                    "The message reached no recipient. Check your SIM and signal.");
        }
        Diagnostics.record("group sent to " + (addresses.size() - failed)
                + "/" + addresses.size());
        return failed;
    }

    private static boolean noSmsSubscription() {
        return SubscriptionManager.getDefaultSmsSubscriptionId() < 0;
    }

    private static SmsManager manager(Context app) {
        int subscription = SubscriptionManager.getDefaultSmsSubscriptionId();
        if (Build.VERSION.SDK_INT >= 31) {
            SmsManager service = app.getSystemService(SmsManager.class);
            return service == null ? SmsManager.getDefault()
                    : subscription >= 0 ? service.createForSubscriptionId(subscription)
                    : service;
        }
        return subscription >= 0
                ? SmsManager.getSmsManagerForSubscriptionId(subscription)
                : SmsManager.getDefault();
    }

    private static long writeRow(Context context, String address, String body,
                                 long threadId) {
        ContentValues values = new ContentValues();
        values.put(Telephony.Sms.ADDRESS, address);
        values.put(Telephony.Sms.BODY, body);
        values.put(Telephony.Sms.DATE, System.currentTimeMillis());
        values.put(Telephony.Sms.READ, 1);
        values.put(Telephony.Sms.SEEN, 1);
        values.put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_SENT);
        if (threadId > 0) {
            values.put(Telephony.Sms.THREAD_ID, threadId);
        }
        try {
            ContentResolver resolver = context.getContentResolver();
            Uri row = resolver.insert(Telephony.Sms.Sent.CONTENT_URI, values);
            return row == null ? -1L : ContentUris.parseId(row);
        } catch (RuntimeException e) {
            Diagnostics.record("sent row was not stored");
            return -1L;
        }
    }

    /** Stores a forwarded relay SMS so it is visible in the recipient's thread. */
    public static long writeRelay(Context context, String address, String body) {
        long rowId = writeRow(context.getApplicationContext(), address, body, -1L);
        if (rowId > 0) {
            markStatus(context, rowId, Telephony.Sms.STATUS_PENDING);
        }
        return rowId;
    }

    public static void markStatus(Context context, long rowId, int status) {
        if (rowId <= 0) {
            return;
        }
        ContentValues values = new ContentValues();
        values.put(Telephony.Sms.STATUS, status);
        try {
            context.getContentResolver().update(
                    ContentUris.withAppendedId(Telephony.Sms.CONTENT_URI, rowId),
                    values, null, null);
        } catch (RuntimeException e) {
            Diagnostics.record("sent status was not updated");
        }
    }

    public static void mark(Context context, long rowId, int type) {
        ContentValues values = new ContentValues();
        values.put(Telephony.Sms.TYPE, type);
        try {
            context.getContentResolver().update(
                    ContentUris.withAppendedId(Telephony.Sms.CONTENT_URI, rowId),
                    values, null, null);
        } catch (RuntimeException e) {
            Diagnostics.record("sent row status was not updated");
        }
    }
}
