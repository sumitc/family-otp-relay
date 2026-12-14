package com.familyrelay.local.sms;

import android.content.BroadcastReceiver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.provider.Telephony;

/** Debug builds only: inserts an old promotional SMS for cleanup checks. */
public final class DebugCleanupReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        Context app = context.getApplicationContext();
        String mode = intent.getStringExtra("mode");
        new Thread(() -> {
            try {
                if ("code".equals(mode)) {
                    insert(app, "VM-OFFER", "Your OTP is 482915. Do not share it.",
                            System.currentTimeMillis() - Cleanup.AGE_MILLIS - 86400000L);
                    Diagnostics.record("debug cleanup seed: old otp");
                    return;
                }
                insert(app, "VM-OFFER", "Flat 50% off today. Buy now.",
                        System.currentTimeMillis() - Cleanup.AGE_MILLIS - 86400000L);
                Diagnostics.record("debug cleanup seed: old promo");
            } catch (RuntimeException e) {
                Diagnostics.record("debug cleanup seed failed: "
                        + e.getClass().getSimpleName());
            }
        }, "debug-cleanup").start();
    }

    private static void insert(Context context, String address, String body, long date) {
        ContentValues values = new ContentValues();
        values.put(Telephony.Sms.ADDRESS, address);
        values.put(Telephony.Sms.BODY, body);
        values.put(Telephony.Sms.DATE, date);
        values.put(Telephony.Sms.READ, 1);
        values.put(Telephony.Sms.SEEN, 1);
        values.put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_INBOX);
        context.getContentResolver().insert(Telephony.Sms.Inbox.CONTENT_URI, values);
    }
}
