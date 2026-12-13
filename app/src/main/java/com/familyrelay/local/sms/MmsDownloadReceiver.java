package com.familyrelay.local.sms;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Receives the platform MMS service result and stores the downloaded PDU. */
public final class MmsDownloadReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        Context app = context.getApplicationContext();
        boolean success = getResultCode() == Activity.RESULT_OK;
        intent.putExtra("result_code", getResultCode());
        PendingResult pending = goAsync();
        new Thread(() -> {
            try {
                MmsDownloader.downloadFinished(app, intent, success);
            } finally {
                pending.finish();
            }
        }, "mms-download").start();
    }
}
