package com.familyrelay.local.sms;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Debug builds only: fixture and push checks for emulator runs.
 * `--es mode push` logs fields and stores a pending row; `--es mode clear`
 * removes them; no mode stores a generated picture message.
 */
public final class DebugMmsReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        Context app = context.getApplicationContext();
        int subId = MmsDownloader.subscription(intent);
        String from = intent.getStringExtra("number");
        String mode = intent.getStringExtra("mode");
        new Thread(() -> {
            if ("push".equals(mode)) {
                MmsDownloader.debugPush(app, from);
            } else if ("clear".equals(mode)) {
                MmsPending.clear(app);
            } else if ("complete".equals(mode)) {
                MmsDownloader.debugComplete(app, intent.getLongExtra("row", -1L), from);
            } else {
                MmsDownloader.fixture(app, subId, from);
            }
        }, "mms-fixture").start();
    }
}
