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

/** Minimal SMS send path. Writes the provider row, then asks the radio to send. */
public final class SmsSender {
    static final String ACTION_SENT = "com.familyrelay.local.SMS_SENT";
    static final String ACTION_DELIVERED = "com.familyrelay.local.SMS_DELIVERED";
    static final String EXTRA_ROW = "row_id";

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
        int subscription = SubscriptionManager.getDefaultSmsSubscriptionId();
        SmsManager manager;
        if (Build.VERSION.SDK_INT >= 31) {
            SmsManager service = app.getSystemService(SmsManager.class);
            manager = service == null ? SmsManager.getDefault()
                    : subscription >= 0 ? service.createForSubscriptionId(subscription)
                    : service;
        } else {
            manager = subscription >= 0
                    ? SmsManager.getSmsManagerForSubscriptionId(subscription)
                    : SmsManager.getDefault();
        }
        ArrayList<String> parts = manager.divideMessage(body);
        if (parts == null || parts.isEmpty()) {
            throw new IllegalStateException("The message could not be split for sending.");
        }

        long rowId = writeRow(app, address, body);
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
            }
            Diagnostics.record("send failed: " + e.getClass().getSimpleName());
            throw new IllegalStateException(
                    "The message could not be sent. Check your SIM and signal.", e);
        }
    }

    private static long writeRow(Context context, String address, String body) {
        ContentValues values = new ContentValues();
        values.put(Telephony.Sms.ADDRESS, address);
        values.put(Telephony.Sms.BODY, body);
        values.put(Telephony.Sms.DATE, System.currentTimeMillis());
        values.put(Telephony.Sms.READ, 1);
        values.put(Telephony.Sms.SEEN, 1);
        values.put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_SENT);
        try {
            ContentResolver resolver = context.getContentResolver();
            Uri row = resolver.insert(Telephony.Sms.Sent.CONTENT_URI, values);
            return row == null ? -1L : ContentUris.parseId(row);
        } catch (RuntimeException e) {
            Diagnostics.record("sent row was not stored");
            return -1L;
        }
    }

    static void markStatus(Context context, long rowId, int status) {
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

    static void mark(Context context, long rowId, int type) {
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
