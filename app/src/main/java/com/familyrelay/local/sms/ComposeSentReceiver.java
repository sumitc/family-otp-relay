package com.familyrelay.local.sms;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.provider.Telephony;

/** Marks the optimistic sent row as failed, with the carrier reason. */
public final class ComposeSentReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (!SmsSender.ACTION_SENT.equals(intent.getAction())) {
            return;
        }
        long rowId = intent.getLongExtra(SmsSender.EXTRA_ROW, -1L);
        if (getResultCode() == Activity.RESULT_OK) {
            SmsSender.markStatus(context, rowId, Telephony.Sms.STATUS_PENDING);
            return;
        }
        if (rowId > 0) {
            SmsSender.mark(context, rowId, Telephony.Sms.MESSAGE_TYPE_FAILED);
            SmsSender.markStatus(context, rowId, Telephony.Sms.STATUS_FAILED);
            SendFailures.record(context, rowId, getResultCode());
        }
        Diagnostics.record("carrier rejected a message part: " + getResultCode());
    }
}
