package com.familyrelay.local.sms;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;
import android.provider.Telephony;

/** WAP push entry point: parses the notification and asks the platform to download. */
public final class MmsPushReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (!Telephony.Sms.Intents.WAP_PUSH_DELIVER_ACTION.equals(intent.getAction())) {
            return;
        }
        byte[] data = intent.getByteArrayExtra("data");
        if (data == null || data.length == 0) {
            Diagnostics.record("mms push ignored: no payload");
            return;
        }
        Context app = context.getApplicationContext();
        PendingResult pending = goAsync();
        new Thread(() -> {
            long started = SystemClock.uptimeMillis();
            try {
                MmsDownloader.handlePush(app, intent, data);
            } catch (RuntimeException e) {
                Diagnostics.record("mms push failed: " + e.getClass().getSimpleName());
            } finally {
                Diagnostics.record("mms push handled in "
                        + (SystemClock.uptimeMillis() - started) + "ms");
                pending.finish();
            }
        }, "mms-push").start();
    }
}
