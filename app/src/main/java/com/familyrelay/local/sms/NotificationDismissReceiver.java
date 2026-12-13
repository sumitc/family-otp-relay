package com.familyrelay.local.sms;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Rebuilds the group summary when a conversation alert is swiped away. */
public final class NotificationDismissReceiver extends BroadcastReceiver {
    static final String ACTION_DISMISSED = "com.familyrelay.local.NOTIFICATION_DISMISSED";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (ACTION_DISMISSED.equals(intent.getAction())) {
            MessageNotifications.refreshSummary(context);
        }
    }
}
