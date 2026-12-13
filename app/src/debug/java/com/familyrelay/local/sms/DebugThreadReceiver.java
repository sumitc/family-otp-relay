package com.familyrelay.local.sms;

import android.content.BroadcastReceiver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.provider.Telephony;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** Debug builds only: seeds a two-recipient thread for group reply checks. */
public final class DebugThreadReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        Context app = context.getApplicationContext();
        String from = intent.getStringExtra("number");
        String text = intent.getStringExtra("text");
        new Thread(() -> {
            try {
                Set<String> people = new HashSet<>(
                        Arrays.asList("+919812345678", "+919900112233"));
                long threadId = Telephony.Threads.getOrCreateThreadId(app, people);
                ContentValues values = new ContentValues();
                values.put(Telephony.Sms.ADDRESS,
                        from == null ? "+919812345678" : from);
                values.put(Telephony.Sms.BODY,
                        text == null ? "Group hello" : text);
                values.put(Telephony.Sms.DATE, System.currentTimeMillis());
                values.put(Telephony.Sms.READ, 0);
                values.put(Telephony.Sms.SEEN, 0);
                values.put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_INBOX);
                values.put(Telephony.Sms.THREAD_ID, threadId);
                app.getContentResolver().insert(
                        Telephony.Sms.Inbox.CONTENT_URI, values);
                Diagnostics.record("debug group thread " + threadId);
            } catch (RuntimeException e) {
                Diagnostics.record("debug group failed: "
                        + e.getClass().getSimpleName());
            }
        }, "debug-group").start();
    }
}
