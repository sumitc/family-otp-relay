package com.familyrelay.local.sms;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Debug builds only: stores a generated picture message for emulator checks. */
public final class DebugMmsReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        Context app = context.getApplicationContext();
        int subId = MmsDownloader.subscription(intent);
        String from = intent.getStringExtra("number");
        new Thread(() -> MmsDownloader.fixture(app, subId, from), "mms-fixture").start();
    }
}
