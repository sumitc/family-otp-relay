package com.familyrelay.local.sms;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.provider.Telephony;

import com.familyrelay.local.R;
import com.familyrelay.local.sms.MessageClassifier.Category;

/** Message notifications: one per conversation group, with promo silence. */
public final class MessageNotifications {
    private static final String MESSAGES = "messages";
    private static final String CODES = "codes";
    private static final String PROMOTIONS = "promotions";

    private MessageNotifications() {
    }

    public static void ensureChannels(Context context) {
        if (Build.VERSION.SDK_INT < 26) {
            return;
        }
        NotificationManager manager =
                (NotificationManager) context.getSystemService(NotificationManager.class);
        if (manager == null) {
            return;
        }
        manager.createNotificationChannel(new NotificationChannel(
                MESSAGES, "Messages", NotificationManager.IMPORTANCE_DEFAULT));
        manager.createNotificationChannel(new NotificationChannel(
                CODES, "Verification codes", NotificationManager.IMPORTANCE_HIGH));
        NotificationChannel promotions = new NotificationChannel(
                PROMOTIONS, "Promotions", NotificationManager.IMPORTANCE_LOW);
        promotions.setSound(null, null);
        promotions.setShowBadge(false);
        manager.createNotificationChannel(promotions);
    }

    public static void post(Context context, long messageId, long threadId,
                            String address, String body, long date,
                            MessageClassifier.Result classification) {
        if (Build.VERSION.SDK_INT >= 33
                && context.checkSelfPermission("android.permission.POST_NOTIFICATIONS") != 0) {
            Diagnostics.record("notification skipped: permission missing");
            return;
        }
        ensureChannels(context);
        NotificationManager manager =
                (NotificationManager) context.getSystemService(NotificationManager.class);
        if (manager == null) {
            return;
        }

        String channel = classification.otp ? CODES
                : classification.category == Category.PROMOTIONAL ? PROMOTIONS : MESSAGES;
        Intent open = ThreadActivity.intent(context, threadId, address);
        PendingIntent content = PendingIntent.getActivity(context,
                (int) (threadId & 0x7fffffff), open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification.Builder builder = new Notification.Builder(context, channel)
                .setSmallIcon(R.drawable.ic_message)
                .setContentTitle(SmsRepository.title(address))
                .setContentText(body)
                .setStyle(new Notification.BigTextStyle().bigText(body))
                .setWhen(date)
                .setShowWhen(true)
                .setCategory(Notification.CATEGORY_MESSAGE)
                .setAutoCancel(true)
                .setContentIntent(content)
                .setGroup("sms:" + threadId);

        if (classification.otp) {
            builder.setSubText("Verification code");
        }
        if (classification.category == Category.TRANSACTIONAL
                && !classification.otp) {
            builder.setSubText("Transaction");
        }

        try {
            manager.notify((int) (messageId & 0x7fffffff), builder.build());
        } catch (SecurityException e) {
            Diagnostics.record("notification rejected by system");
        }
    }

    public static void clear(Context context) {
        NotificationManager manager =
                (NotificationManager) context.getSystemService(NotificationManager.class);
        if (manager != null) {
            manager.cancelAll();
        }
    }

    /** Opening a conversation dismisses only that conversation's alerts. */
    public static void clearThread(Context context,
                                   java.util.List<SmsRepository.Message> messages) {
        NotificationManager manager =
                (NotificationManager) context.getSystemService(NotificationManager.class);
        if (manager == null) {
            return;
        }
        for (SmsRepository.Message message : messages) {
            if (message.outgoing()) {
                continue;
            }
            long id = message.mms ? 1_000_000_000L + message.id : message.id;
            manager.cancel((int) (id & 0x7fffffff));
        }
    }

    static boolean isInboxType(int type) {
        return type == Telephony.Sms.MESSAGE_TYPE_INBOX;
    }
}
