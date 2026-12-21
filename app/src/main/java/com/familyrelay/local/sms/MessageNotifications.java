package com.familyrelay.local.sms;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Build;
import android.provider.Telephony;
import android.service.notification.StatusBarNotification;

import com.familyrelay.local.R;
import com.familyrelay.local.sms.MessageClassifier.Category;

/** Message notifications: one per conversation group, with promo silence. */
public final class MessageNotifications {
    private static final String MESSAGES = "messages";
    private static final String CODES = "codes";
    private static final String PROMOTIONS = "promotions";
    /** Group key that lets the system stack every conversation together. */
    private static final String GROUP = "com.familyrelay.local.MESSAGES";
    private static final int SUMMARY_ID = 0x7F000001;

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
        post(context, messageId, threadId, address, body, date, classification, null);
    }

    /** Picture messages expand to the decoded image; text messages stay text. */
    public static void post(Context context, long messageId, long threadId,
                            String address, String body, long date,
                            MessageClassifier.Result classification, Bitmap picture) {
        if (Build.VERSION.SDK_INT >= 33
                && context.checkSelfPermission("android.permission.POST_NOTIFICATIONS") != 0) {
            Diagnostics.record("notification skipped: permission missing");
            return;
        }
        if (ThreadPrefs.isMuted(context, threadId)) {
            // Muted stays unread in the inbox; it just never reaches the shade.
            Diagnostics.record("notification skipped: thread muted");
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
        Intent open = classification.otp
                ? CodesActivity.intent(context, true)
                : ThreadActivity.intent(context, threadId, address);
        PendingIntent content = PendingIntent.getActivity(context,
                (int) (threadId & 0x7fffffff), open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        String title = SmsRepository.title(context, address);
        Notification.Builder builder = new Notification.Builder(context, channel)
                .setSmallIcon(R.drawable.ic_message)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(picture == null
                        ? new Notification.BigTextStyle().bigText(body)
                        : new Notification.BigPictureStyle()
                                .bigPicture(picture)
                                .setBigContentTitle(title)
                                .setSummaryText(body))
                .setWhen(date)
                .setShowWhen(true)
                .setCategory(Notification.CATEGORY_MESSAGE)
                .setAutoCancel(true)
                .setContentIntent(content)
                .setGroup(GROUP)
                .setGroupSummary(false)
                .setDeleteIntent(PendingIntent.getBroadcast(context,
                        (int) (threadId & 0x7fffffff),
                        new Intent(context, NotificationDismissReceiver.class)
                                .setAction(NotificationDismissReceiver.ACTION_DISMISSED),
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        if (picture != null) {
            builder.setLargeIcon(picture);
        }

        if (classification.silent()) {
            // Promotions already live on the low channel (no sound, no peek);
            // updating the collapsed child must stay quiet even if the user
            // raises that channel's importance later.
            builder.setOnlyAlertOnce(true);
        }
        if (classification.otp) {
            builder.setSubText("Verification code");
        }
        if (classification.category == Category.TRANSACTIONAL
                && !classification.otp) {
            builder.setSubText("Transaction");
        }

        try {
            // One alert per conversation: a newer message replaces the last.
            Notification child = builder.build();
            manager.notify((int) (threadId & 0x7fffffff), child);
            updateSummary(context, manager, threadId, child);
        } catch (SecurityException e) {
            Diagnostics.record("notification rejected by system");
        }
    }

    private static void updateSummary(Context context, NotificationManager manager) {
        updateSummary(context, manager, -1L, null);
    }

    /** Called when a child is swiped away, so the summary count stays right. */
    public static void refreshSummary(Context context) {
        NotificationManager manager =
                (NotificationManager) context.getSystemService(NotificationManager.class);
        if (manager != null) {
            updateSummary(context, manager);
        }
    }

    /**
     * Keeps the collapsed stack honest: one summary, or none. The newest child
     * is passed in because the manager's active list can lag one post behind.
     */
    private static void updateSummary(Context context, NotificationManager manager,
                                      long justPosted, Notification child) {
        java.util.List<Notification> found = new java.util.ArrayList<>();
        boolean freshSeen = false;
        try {
            StatusBarNotification[] active = manager.getActiveNotifications();
            for (StatusBarNotification item : active) {
                Notification shown = item.getNotification();
                if (GROUP.equals(shown.getGroup())
                        && (shown.flags & Notification.FLAG_GROUP_SUMMARY) == 0) {
                    found.add(shown);
                    if (item.getId() == (int) (justPosted & 0x7fffffff)) {
                        freshSeen = true;
                    }
                }
            }
        } catch (SecurityException e) {
            return;
        }
        if (child != null && justPosted > 0 && !freshSeen) {
            found.add(child);
        }
        Notification[] children = found.toArray(new Notification[0]);
        if (children.length == 0) {
            manager.cancel(SUMMARY_ID);
            return;
        }

        Notification.InboxStyle style = new Notification.InboxStyle();
        for (int i = 0; i < children.length && i < 5; i++) {
            CharSequence title = children[i].extras.getCharSequence(Notification.EXTRA_TITLE);
            CharSequence text = children[i].extras.getCharSequence(Notification.EXTRA_TEXT);
            if (title != null) {
                style.addLine(text == null ? title : title + ": " + text);
            }
        }
        if (children.length > 5) {
            style.setSummaryText("+" + (children.length - 5) + " more");
        }

        PendingIntent open = PendingIntent.getActivity(context, 0,
                new Intent(context, InboxActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification summary = new Notification.Builder(context, MESSAGES)
                .setSmallIcon(R.drawable.ic_message)
                .setContentTitle("Improm")
                .setContentText(children.length == 1 ? "1 conversation"
                        : children.length + " conversations")
                .setStyle(style)
                .setCategory(Notification.CATEGORY_MESSAGE)
                .setAutoCancel(true)
                .setContentIntent(open)
                .setGroup(GROUP)
                .setGroupSummary(true)
                .setOnlyAlertOnce(true)
                .setGroupAlertBehavior(Notification.GROUP_ALERT_CHILDREN)
                .build();
        try {
            manager.notify(SUMMARY_ID, summary);
        } catch (SecurityException e) {
            Diagnostics.record("summary notification rejected");
        }
    }

    public static void clear(Context context) {
        NotificationManager manager =
                (NotificationManager) context.getSystemService(NotificationManager.class);
        if (manager != null) {
            manager.cancelAll();
        }
    }

    /** Opening a conversation dismisses only that conversation's alert. */
    public static void clearThread(Context context, long threadId) {
        NotificationManager manager =
                (NotificationManager) context.getSystemService(NotificationManager.class);
        if (manager == null) {
            return;
        }
        manager.cancel((int) (threadId & 0x7fffffff));
        updateSummary(context, manager);
    }

    static boolean isInboxType(int type) {
        return type == Telephony.Sms.MESSAGE_TYPE_INBOX;
    }
}
