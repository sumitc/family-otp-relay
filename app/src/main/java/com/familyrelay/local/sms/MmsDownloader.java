package com.familyrelay.local.sms;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.net.Uri;
import android.telephony.SmsManager;
import android.telephony.SubscriptionManager;
import android.util.Log;

import androidx.core.content.FileProvider;

import com.familyrelay.local.R;
import com.familyrelay.local.mms.pdu.GenericPdu;
import com.familyrelay.local.mms.pdu.NotificationInd;
import com.familyrelay.local.mms.pdu.RetrieveConf;
import com.familyrelay.local.mms.pdu.SendReq;

import org.json.JSONArray;
import org.json.JSONException;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;

/**
 * Turns a WAP push into a platform download request. The platform MMS
 * service does the HTTP work, so Improm never needs the INTERNET permission.
 */
final class MmsDownloader {
    private static final String TAG = "Improm";
    private static final String PREFS = "mms_delivery";
    private static final String SEEN = "seen";
    private static final int SEEN_LIMIT = 100;
    private static final Object LOCK = new Object();

    static final String EXTRA_FILE = "mms_file";
    static final String EXTRA_LOCATION = "mms_location";

    private MmsDownloader() {
    }

    static int subscription(Intent intent) {
        int sub = intent.getIntExtra("subscription", intent.getIntExtra(
                "android.telephony.extra.SUBSCRIPTION_INDEX",
                SubscriptionManager.getDefaultSmsSubscriptionId()));
        return sub;
    }

    static void handlePush(Context context, Intent intent, byte[] data) {
        NotificationInd ind = MmsPdu.notification(data);
        if (ind == null) {
            record("mms push ignored: unreadable notification");
            return;
        }
        if (intent.getBooleanExtra("improm.fixture", false) && debuggable(context)) {
            fixture(context, subscription(intent), intent.getStringExtra("number"));
            return;
        }
        byte[] location = ind.getContentLocation();
        if (location == null || location.length == 0) {
            record("mms push ignored: no location");
            return;
        }
        String url = new String(location, StandardCharsets.UTF_8);
        describe(ind, url, subscription(intent));
        String transaction = transactionId(ind);
        if (!claim(context, url)) {
            record("mms push skipped: duplicate");
            return;
        }
        File file = file(context, transaction);
        Uri target = FileProvider.getUriForFile(context,
                context.getPackageName() + ".mmsfiles", file);
        int subId = subscription(intent);
        Intent done = new Intent(context, MmsDownloadReceiver.class)
                .putExtra(EXTRA_FILE, file.getAbsolutePath())
                .putExtra(EXTRA_LOCATION, url)
                .putExtra("subscription", subId);
        PendingIntent pending = PendingIntent.getBroadcast(context,
                transaction.hashCode(), done,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        try {
            context.grantUriPermission("com.android.mms.service", target,
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                            | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (RuntimeException e) {
            record("mms grant failed: " + e.getClass().getSimpleName());
        }
        try {
            SmsManager manager = subId >= 0
                    ? SmsManager.getSmsManagerForSubscriptionId(subId)
                    : SmsManager.getDefault();
            manager.downloadMultimediaMessage(context, url, target, null, pending);
            record("mms download requested");
        } catch (RuntimeException e) {
            Log.e(TAG, "The platform MMS service rejected the download.", e);
            record("mms download failed: " + e.getClass().getSimpleName());
            problem(context);
        }
    }

    static void downloadFinished(Context context, Intent intent, boolean success) {
        String path = intent.getStringExtra(EXTRA_FILE);
        if (path == null) {
            return;
        }
        File file = new File(path);
        Uri target = FileProvider.getUriForFile(context,
                context.getPackageName() + ".mmsfiles", file);
        try {
            context.revokeUriPermission(target,
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                            | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (RuntimeException e) {
            record("mms revoke failed");
        }
        if (!success) {
            record("mms download rejected by the network");
            problem(context);
            delete(file);
            return;
        }
        byte[] pdu = read(file);
        delete(file);
        GenericPdu parsed = MmsPdu.parse(pdu);
        if (!(parsed instanceof RetrieveConf)) {
            record("mms download unreadable");
            problem(context);
            return;
        }
        persistAndNotify(context, (RetrieveConf) parsed,
                intent.getIntExtra("subscription",
                        SubscriptionManager.getDefaultSmsSubscriptionId()));
    }

    static void persistAndNotify(Context context, RetrieveConf pdu, int subId) {
        long id = MmsStore.persist(context, pdu, subId);
        if (id <= 0) {
            problem(context);
            return;
        }
        long threadId = MmsStore.threadId(context, id);
        String address = MmsStore.fromAddress(context, id);
        if (address == null) {
            address = pdu.getFrom() == null ? null : pdu.getFrom().getString();
        }
        if (threadId <= 0 || address == null) {
            return;
        }
        MmsStore.Content preview = MmsStore.preview(context, id);
        String caption = preview.text == null ? "" : preview.text.trim();
        String body = caption.isEmpty()
                ? (preview.pictureCount > 0 ? "Picture message" : "Message")
                : caption;
        long date = pdu.getDate() > 0
                ? pdu.getDate() * 1000L : System.currentTimeMillis();
        MessageClassifier.Result result = MessageClassifier.classify(address, caption);
        MessageNotifications.post(context, 1_000_000_000L + id, threadId, address,
                body, date, result);
    }

    /** Logs the push fields so a pending store can be sized before it ships. */
    private static void describe(NotificationInd ind, String url, int subId) {
        long now = System.currentTimeMillis() / 1000L;
        long expiry = ind.getExpiry();
        String subject = ind.getSubject() == null ? null : ind.getSubject().getString();
        record("mms push: location=" + url
                + " size=" + ind.getMessageSize()
                + " expiry=" + expiry + " in " + (expiry - now) + "s"
                + " subject=" + subject
                + " transaction=" + MmsPending.text(ind.getTransactionId())
                + " sub=" + subId);
    }

    private static String transactionId(NotificationInd ind) {
        byte[] value = ind.getTransactionId();
        String raw = value == null
                ? null : new String(value, StandardCharsets.UTF_8);
        if (raw == null || raw.trim().isEmpty()) {
            raw = "mms-" + System.currentTimeMillis();
        }
        StringBuilder clean = new StringBuilder();
        for (int i = 0; i < raw.length() && clean.length() < 40; i++) {
            char c = raw.charAt(i);
            clean.append(Character.isLetterOrDigit(c) || c == '-' || c == '_' ? c : '_');
        }
        return clean.toString();
    }

    private static File file(Context context, String transaction) {
        File dir = new File(context.getFilesDir(), "mms");
        if (!dir.exists() && !dir.mkdirs()) {
            Log.e(TAG, "Could not create the MMS download directory.");
        }
        return new File(dir, transaction + ".dat");
    }

    static String fingerprint(String url) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(url.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (int i = 0; i < 12 && i < hash.length; i++) {
                hex.append(String.format(Locale.ROOT, "%02x", hash[i]));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            return Integer.toHexString(url.hashCode());
        }
    }

    private static boolean claim(Context context, String url) {
        String key = fingerprint(url);
        synchronized (LOCK) {
            SharedPreferences prefs = context.getSharedPreferences(PREFS, 0);
            JSONArray seen;
            try {
                seen = new JSONArray(prefs.getString(SEEN, "[]"));
            } catch (JSONException e) {
                seen = new JSONArray();
            }
            for (int i = 0; i < seen.length(); i++) {
                if (key.equals(seen.optString(i))) {
                    return false;
                }
            }
            JSONArray next = new JSONArray();
            int start = Math.max(0, seen.length() - SEEN_LIMIT + 1);
            for (int i = start; i < seen.length(); i++) {
                next.put(seen.optString(i));
            }
            next.put(key);
            prefs.edit().putString(SEEN, next.toString()).apply();
            return true;
        }
    }

    private static boolean debuggable(Context context) {
        return (context.getApplicationInfo().flags
                & ApplicationInfo.FLAG_DEBUGGABLE) != 0;
    }

    /** Emulator-only: exercises the push log and pending row without a carrier. */
    static void debugPush(Context context, String from) {
        try {
            String url = "http://mms.test/improm/push-" + System.currentTimeMillis();
            NotificationInd ind = new NotificationInd();
            ind.setContentLocation(url.getBytes(StandardCharsets.UTF_8));
            ind.setMessageSize(41820);
            ind.setExpiry(System.currentTimeMillis() / 1000L + 7200);
            ind.setSubject(new com.familyrelay.local.mms.pdu.EncodedStringValue(
                    "Pending check"));
            ind.setTransactionId(("spike-" + System.currentTimeMillis())
                    .getBytes(StandardCharsets.UTF_8));
            int subId = SubscriptionManager.getDefaultSmsSubscriptionId();
            describe(ind, url, subId);
            MmsPending.insert(context, from == null ? "+919900112233" : from, url,
                    ind.getMessageSize(), ind.getExpiry(),
                    ind.getSubject().getString(),
                    MmsPending.text(ind.getTransactionId()), subId);
        } catch (Exception e) {
            record("mms debug push failed: " + e.getClass().getSimpleName());
        }
    }

    /** Emulator-only: proves store and render without a carrier MMSC. */
    static void fixture(Context context, int subId, String from) {
        Bitmap bitmap = Bitmap.createBitmap(480, 320, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(Color.rgb(26, 115, 232));
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(Color.WHITE);
        paint.setTextSize(34);
        paint.setTypeface(android.graphics.Typeface.create("sans-serif-medium", 0));
        canvas.drawText("Improm", 32, 120, paint);
        paint.setTextSize(22);
        canvas.drawText("Picture message", 32, 170, paint);
        ByteArrayOutputStream jpeg = new ByteArrayOutputStream();
        bitmap.compress(Bitmap.CompressFormat.JPEG, 85, jpeg);

        try {
            SendReq request = MmsPdu.sendRequest(
                    from == null ? "+919812345678" : from, "+919876543210",
                    "Sunrise over the lake", jpeg.toByteArray(), "image/jpeg");
            request.setDate(System.currentTimeMillis() / 1000L);
            byte[] pdu = MmsPdu.compose(context, request);
            if (pdu == null || pdu.length < 2) {
                record("mms fixture could not compose");
                return;
            }
            pdu[1] = (byte) 0x84;
            GenericPdu parsed = MmsPdu.parse(pdu);
            if (!(parsed instanceof RetrieveConf)) {
                record("mms fixture could not parse");
                return;
            }
            persistAndNotify(context, (RetrieveConf) parsed, subId);
        } catch (Exception e) {
            record("mms fixture failed: " + e.getClass().getSimpleName());
        }
    }

    private static byte[] read(File file) {
        try (InputStream in = new java.io.FileInputStream(file)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }
            return out.toByteArray();
        } catch (java.io.IOException e) {
            return null;
        }
    }

    private static void delete(File file) {
        if (file.exists() && !file.delete()) {
            Log.w(TAG, "Could not remove a finished MMS download.");
        }
    }

    private static void problem(Context context) {
        if (android.os.Build.VERSION.SDK_INT >= 33
                && context.checkSelfPermission("android.permission.POST_NOTIFICATIONS") != 0) {
            return;
        }
        MessageNotifications.ensureChannels(context);
        NotificationManager manager =
                (NotificationManager) context.getSystemService(NotificationManager.class);
        if (manager == null) {
            return;
        }
        PendingIntent open = PendingIntent.getActivity(context, 9002,
                new Intent(context, InboxActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification notification = new Notification.Builder(context, "messages")
                .setSmallIcon(R.drawable.ic_message)
                .setContentTitle("Picture message not downloaded")
                .setContentText("Check your mobile data and try again.")
                .setAutoCancel(true)
                .setContentIntent(open)
                .build();
        try {
            manager.notify(9002, notification);
        } catch (SecurityException e) {
            record("mms problem notification rejected");
        }
    }

    private static void record(String event) {
        Diagnostics.record(event);
    }
}
