/*
 * Decompiled with CFR 0.152.
 */
package com.familyrelay.local;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.Telephony;
import android.telephony.SmsManager;
import android.telephony.SmsMessage;
import android.telephony.SubscriptionManager;
import android.util.Log;
import com.familyrelay.local.ContactCard;
import com.familyrelay.local.OtpDetector;
import com.familyrelay.local.RelayNotifications;
import com.familyrelay.local.RelayStore;
import com.familyrelay.local.SendResultReceiver;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Locale;

public final class SmsReceiver
extends BroadcastReceiver {
    public static boolean hasSmsPermissions(Context context) {
        return context.checkSelfPermission("android.permission.RECEIVE_SMS") == 0 && context.checkSelfPermission("android.permission.SEND_SMS") == 0;
    }

    public void onReceive(Context context, Intent intent) {
        if (!"android.provider.Telephony.SMS_RECEIVED".equals(intent.getAction())) {
            return;
        }
        BroadcastReceiver.PendingResult result = this.goAsync();
        new Thread(() -> {
            try {
                SmsReceiver.process(context.getApplicationContext(), intent);
            }
            catch (IllegalStateException | SecurityException e) {
                Log.e((String)"Improm", (String)"SMS relay could not run. Review app permissions and local data.");
                RelayNotifications.error(context, "Forwarding could not run. Open the app to review activity.");
            }
            finally {
                result.finish();
            }
        }, "local-sms-relay").start();
    }

    public static void process(Context context, Intent intent) {
        String ownPhone;
        String original;
        SmsMessage[] messages;
        RelayStore store = new RelayStore(context);
        if (context.checkSelfPermission("android.permission.RECEIVE_SMS") != 0) {
            return;
        }
        String autoPauseReason = null;
        if (store.enabled() && !SmsReceiver.hasSmsPermissions(context)) {
            store.setEnabled(false);
            RelayNotifications.refresh(context);
            autoPauseReason = "Skipped: SMS send permission is missing";
        } else if (store.enabled() && !RelayNotifications.allowed(context)) {
            store.setEnabled(false);
            RelayNotifications.refresh(context);
            autoPauseReason = "Skipped: notifications are blocked";
        }
        if ((messages = Telephony.Sms.Intents.getMessagesFromIntent((Intent)intent)) == null || messages.length == 0) {
            return;
        }
        String sender = messages[0].getOriginatingAddress();
        if (sender == null || sender.trim().isEmpty()) {
            return;
        }
        StringBuilder text = new StringBuilder();
        for (SmsMessage part : messages) {
            if (!sender.equals(part.getOriginatingAddress()) || part.getMessageBody() == null) {
                store.newEvent(sender, "", "Skipped: inconsistent SMS parts", 0);
                return;
            }
            text.append(part.getMessageBody());
        }
        String body = text.toString();
        boolean relayed = body.trim().startsWith("[Family Relay]");
        String string2 = original = relayed ? body.trim().substring("[Family Relay]".length()) : body;
        String code = OtpDetector.findCode(original);
        if (code == null) {
            return;
        }
        String fingerprint = SmsReceiver.fingerprint(sender, messages[0].getTimestampMillis(), body);
        if (!store.claimMessage(fingerprint, System.currentTimeMillis())) {
            return;
        }
        ContactCard profile = store.profile();
        String string3 = ownPhone = profile == null ? "" : profile.phone;
        if (relayed) {
            store.newOtpEvent(sender, ownPhone, store.isRegistered(sender) ? "Received forwarded OTP from registered user; skipped forwarding to prevent a loop" : "Skipped: forward from an unregistered sender", 0, code);
            return;
        }
        if (!store.allowsSender(sender)) {
            store.newOtpEvent(sender, "", "Skipped: OTP sender is not allowed", 0, code);
            return;
        }
        long consent = store.consentVersion();
        if (!store.enabled()) {
            store.newOtpEvent(sender, "", autoPauseReason == null
                    ? "Skipped: forwarding is paused" : autoPauseReason, 0, code);
            return;
        }
        RelayNotifications.refresh(context);
        ContactCard recipient = store.recipient();
        if (recipient == null || profile == null) {
            store.setEnabled(false);
            RelayNotifications.refresh(context);
            store.newOtpEvent(sender, "", "Skipped: your profile or recipient is unavailable", 0, code);
            return;
        }
        String skip = SmsReceiver.participantSkipReason(sender, profile.phone, recipient.phone);
        if (skip != null) {
            store.newOtpEvent(sender, recipient.phone, skip, 0, code);
            return;
        }
        int subscription = intent.getIntExtra("android.telephony.extra.SUBSCRIPTION_INDEX", intent.getIntExtra("subscription", -1));
        RelayQueue.forward(context, store, sender, body, code, recipient, subscription, consent);
    }

    static String participantSkipReason(String sender, String ownPhone, String recipientPhone) {
        if (ContactCard.samePhone(sender, ownPhone)) {
            return "Skipped: OTP SMS from your own number";
        }
        if (ContactCard.samePhone(sender, recipientPhone)) {
            return "Skipped: OTP SMS from selected recipient";
        }
        return null;
    }

    private static String fingerprint(String sender, long timestamp, String body) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest((sender + "\n" + timestamp + "\n" + body).getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte value : digest) {
                hex.append(String.format(Locale.ROOT, "%02x", value & 0xFF));
            }
            return hex.toString();
        }
        catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Local duplicate protection is unavailable.", e);
        }
    }
}
