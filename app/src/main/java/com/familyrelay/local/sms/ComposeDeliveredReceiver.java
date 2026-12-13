package com.familyrelay.local.sms;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.provider.Telephony;

/** Turns a carrier delivery report into the Delivered state on a sent row. */
public final class ComposeDeliveredReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (!SmsSender.ACTION_DELIVERED.equals(intent.getAction())) {
            return;
        }
        long rowId = intent.getLongExtra(SmsSender.EXTRA_ROW, -1L);
        if (getResultCode() == Activity.RESULT_OK) {
            SmsSender.markStatus(context, rowId, Telephony.Sms.STATUS_COMPLETE);
        } else {
            SmsSender.markStatus(context, rowId, Telephony.Sms.STATUS_FAILED);
        }
    }
}
