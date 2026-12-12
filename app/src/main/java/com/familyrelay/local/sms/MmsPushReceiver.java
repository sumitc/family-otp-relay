package com.familyrelay.local.sms;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import com.familyrelay.local.MainActivity;
import com.familyrelay.local.R;

/**
 * TEMPORARY: Android requires this receiver to qualify for ROLE_SMS.
 * A production SMS-only app must not silently consume MMS pushes.
 */
public final class MmsPushReceiver extends BroadcastReceiver {
    private static final String CHANNEL = "mms_unsupported";

    @Override
    public void onReceive(Context context, Intent intent) {
        Diagnostics.record("MMS push received; MMS is not supported");
        if (Build.VERSION.SDK_INT >= 33
                && context.checkSelfPermission("android.permission.POST_NOTIFICATIONS") != 0) {
            return;
        }
        NotificationManager manager =
                (NotificationManager) context.getSystemService(NotificationManager.class);
        if (manager == null) {
            return;
        }
        manager.createNotificationChannel(new NotificationChannel(
                CHANNEL, "Picture messages", NotificationManager.IMPORTANCE_DEFAULT));
        PendingIntent open = PendingIntent.getActivity(context, 0,
                new Intent(context, MainActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification notification = new Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_message)
                .setContentTitle("Picture message not supported")
                .setContentText("Improm is SMS-only. Switch SMS app to keep picture messages.")
                .setStyle(new Notification.BigTextStyle().bigText(
                        "Improm is SMS-only. Switch your SMS app to keep picture messages."))
                .setAutoCancel(true)
                .setContentIntent(open)
                .build();
        manager.notify(9001, notification);
    }
}
