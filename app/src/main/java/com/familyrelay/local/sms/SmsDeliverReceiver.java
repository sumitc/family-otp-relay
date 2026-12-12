package com.familyrelay.local.sms;

import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.SystemClock;
import android.provider.Telephony;
import android.telephony.SmsMessage;
import android.telephony.SubscriptionManager;
import android.util.Log;

import com.familyrelay.local.SmsReceiver;

import org.json.JSONArray;
import org.json.JSONException;

/** Default-SMS receive path: persist once, classify, notify, then relay. */
public final class SmsDeliverReceiver extends BroadcastReceiver {
    private static final String TAG = "Improm";
    private static final String PREFS = "sms_delivery";
    private static final String SEEN = "seen";
    private static final int SEEN_LIMIT = 200;
    private static final Object LOCK = new Object();

    @Override
    public void onReceive(Context context, Intent intent) {
        if (!Telephony.Sms.Intents.SMS_DELIVER_ACTION.equals(intent.getAction())) {
            return;
        }
        Context app = context.getApplicationContext();
        PendingResult pending = goAsync();
        new Thread(() -> {
            long started = SystemClock.uptimeMillis();
            try {
                handle(app, intent);
            } catch (RuntimeException e) {
                Log.e(TAG, "Incoming SMS could not be stored; the provider rejected it.");
                Diagnostics.record("receive failed: " + e.getClass().getSimpleName());
            } finally {
                Diagnostics.record("receive handled in "
                        + (SystemClock.uptimeMillis() - started) + "ms");
                pending.finish();
            }
        }, "sms-deliver").start();
    }

    static void handle(Context context, Intent intent) {
        SmsMessage[] parts = Telephony.Sms.Intents.getMessagesFromIntent(intent);
        if (parts == null || parts.length == 0) {
            return;
        }
        String address = parts[0].getDisplayOriginatingAddress();
        if (address == null) {
            address = parts[0].getOriginatingAddress();
        }
        if (address == null || address.trim().isEmpty()) {
            Diagnostics.record("receive skipped: no sender");
            return;
        }
        long timestamp = parts[0].getTimestampMillis();
        StringBuilder body = new StringBuilder();
        for (SmsMessage part : parts) {
            if (part.getMessageBody() != null) {
                body.append(part.getMessageBody());
            }
        }
        String text = body.toString();
        int subscription = intent.getIntExtra("subscription", intent.getIntExtra(
                "android.telephony.extra.SUBSCRIPTION_INDEX",
                SubscriptionManager.getDefaultSmsSubscriptionId()));
        String key = address + "|" + timestamp + "|" + text + "|" + subscription;
        if (!claim(context, key)) {
            Diagnostics.record("receive skipped: duplicate");
            return;
        }

        long messageId = insert(context, address, text, timestamp, subscription);
        MessageClassifier.Result classification =
                MessageClassifier.classify(address, text);
        Diagnostics.record("classified " + classification.category
                + (classification.otp ? " otp" : ""));

        if (messageId > 0) {
            long threadId = SmsRepository.threadIdFor(context, address);
            MessageNotifications.post(context, messageId, threadId, address,
                    text, timestamp, classification);
        }

        try {
            SmsReceiver.process(context, intent);
        } catch (RuntimeException e) {
            Log.e(TAG, "Relay step failed after the message was stored.");
            Diagnostics.record("relay failed: " + e.getClass().getSimpleName());
        }
    }

    private static long insert(Context context, String address, String body,
                               long timestamp, int subscription) {
        ContentResolver resolver = context.getContentResolver();
        ContentValues values = new ContentValues();
        values.put(Telephony.Sms.ADDRESS, address);
        values.put(Telephony.Sms.BODY, body);
        values.put(Telephony.Sms.DATE, timestamp);
        values.put(Telephony.Sms.DATE_SENT, timestamp);
        values.put(Telephony.Sms.READ, 0);
        values.put(Telephony.Sms.SEEN, 0);
        values.put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_INBOX);
        if (subscription >= 0) {
            values.put(Telephony.Sms.SUBSCRIPTION_ID, subscription);
        }
        try {
            Uri inserted = resolver.insert(Telephony.Sms.Inbox.CONTENT_URI, values);
            if (inserted == null) {
                Diagnostics.record("provider insert returned null");
                return -1L;
            }
            return ContentUris.parseId(inserted);
        } catch (RuntimeException e) {
            Log.e(TAG, "The SMS provider rejected the incoming message.");
            Diagnostics.record("provider insert failed: " + e.getClass().getSimpleName());
            return -1L;
        }
    }

    /** Bounded cross-process duplicate guard for the provider insert. */
    static boolean claim(Context context, String key) {
        synchronized (LOCK) {
            SharedPreferences prefs = context.getSharedPreferences(PREFS, 0);
            JSONArray seen;
            try {
                seen = new JSONArray(prefs.getString(SEEN, "[]"));
            } catch (JSONException e) {
                seen = new JSONArray();
            }
            for (int i = 0; i < seen.length(); i++) {
                if (key.equals(seen.optString(i))) {
                    return false;
                }
            }
            JSONArray next = new JSONArray();
            int start = Math.max(0, seen.length() - SEEN_LIMIT + 1);
            for (int i = start; i < seen.length(); i++) {
                next.put(seen.optString(i));
            }
            next.put(key);
            if (!prefs.edit().putString(SEEN, next.toString()).commit()) {
                Diagnostics.record("duplicate guard could not persist");
            }
            return true;
        }
    }
}
