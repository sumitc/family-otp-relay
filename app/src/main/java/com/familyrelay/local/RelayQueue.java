package com.familyrelay.local;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.provider.Telephony;
import android.telephony.SmsManager;
import android.telephony.SubscriptionManager;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import com.familyrelay.local.sms.SmsSender;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Durable outbox for relay forwards.
 *
 * <p>A receive path can be killed at any moment, so the intent to forward is
 * written to disk before the radio is touched. Jobs stay {@code pending} until
 * the carrier accepts the parts, then {@code submitted} until the sent
 * callbacks confirm them. Pending jobs are retried with a backoff, and a
 * submitted job is never sent again, so a restart cannot duplicate a forward.
 */
public final class RelayQueue {
    /** Job waiting for the radio. */
    static final String PENDING = "pending";
    /** Radio accepted the parts; waiting for the sent callbacks. */
    static final String SUBMITTED = "submitted";

    /** Self-broadcast that drains due jobs after a backoff. */
    static final String ACTION_DRAIN = "com.familyrelay.local.DRAIN";

    private static final String PREFS = "relay_queue";
    private static final String JOBS = "jobs";
    private static final String TAG = "Improm";
    private static final int LIMIT = 20;
    private static final int MAX_ATTEMPTS = 3;
    /** Waits before retry 1, 2 and 3. */
    private static final long[] BACKOFF_MILLIS = {30_000L, 120_000L, 600_000L};
    /** A submitted job whose callback never arrives must not block a slot. */
    private static final long STALE_SUBMITTED_MILLIS = 15L * 60_000L;
    private static final int ALARM_REQUEST = 7;
    private static final String SUBMITTED_ACTION = "com.familyrelay.local.SMS_SENT";
    private static final Object LOCK = new Object();

    static final class Job {
        final String id;
        final String sender;
        final String body;
        final String code;
        final String recipient;
        final int subscription;
        final long consent;
        int attempts;
        String state;
        String event;
        /** Provider row of the sent relay message, reused across retries. */
        long rowId;
        long created;
        long nextAttempt;
        int parts;
        final List<Integer> done;

        Job(String id, String sender, String body, String code, String recipient,
            int subscription, long consent, int attempts, String state,
            String event, long rowId, long created, long nextAttempt, int parts,
            List<Integer> done) {
            this.id = id;
            this.sender = sender;
            this.body = body;
            this.code = code;
            this.recipient = recipient;
            this.subscription = subscription;
            this.consent = consent;
            this.attempts = attempts;
            this.state = state;
            this.event = event;
            this.rowId = rowId;
            this.created = created;
            this.nextAttempt = nextAttempt;
            this.parts = parts;
            this.done = done;
        }

        JSONObject toJson() throws JSONException {
            JSONArray finished = new JSONArray();
            for (Integer part : done) {
                finished.put(part);
            }
            return new JSONObject()
                    .put("id", id)
                    .put("sender", sender)
                    .put("body", body)
                    .put("code", code == null ? JSONObject.NULL : code)
                    .put("recipient", recipient)
                    .put("sub", subscription)
                    .put("consent", consent)
                    .put("attempts", attempts)
                    .put("state", state)
                    .put("event", event == null ? JSONObject.NULL : event)
                    .put("row", rowId)
                    .put("created", created)
                    .put("next", nextAttempt)
                    .put("parts", parts)
                    .put("done", finished);
        }

        static Job from(JSONObject object) {
            List<Integer> done = new ArrayList<>();
            JSONArray finished = object.optJSONArray("done");
            if (finished != null) {
                for (int i = 0; i < finished.length(); i++) {
                    done.add(finished.optInt(i));
                }
            }
            return new Job(
                    object.optString("id", ""),
                    object.optString("sender", ""),
                    object.optString("body", ""),
                    object.isNull("code") ? null : object.optString("code", null),
                    object.optString("recipient", ""),
                    object.optInt("sub", -1),
                    object.optLong("consent", 0L),
                    object.optInt("attempts", 0),
                    object.optString("state", PENDING),
                    object.isNull("event") ? null : object.optString("event", null),
                    object.optLong("row", -1L),
                    object.optLong("created", System.currentTimeMillis()),
                    object.optLong("next", 0L),
                    object.optInt("parts", 1),
                    done);
        }
    }

    private RelayQueue() {
    }

    /** Writes the forward to disk, then tries to send it right away. */
    static void forward(Context context, RelayStore store, String sender, String body,
                        String code, ContactCard recipient, int subscription, long consent) {
        if (body.length() > 1600) {
            store.newOtpEvent(sender, recipient.phone,
                    "Skipped: message exceeds the 1,600-character limit", 0, code);
            RelayNotifications.error(context,
                    "A long OTP message was not forwarded. See Live activity.");
            return;
        }
        Job job = new Job(UUID.randomUUID().toString(), sender, body, code,
                recipient.phone, subscription, consent, 0, PENDING, null, -1L,
                System.currentTimeMillis(), 0L, 1, new ArrayList<>());
        if (!enqueue(context, job)) {
            store.newOtpEvent(sender, recipient.phone,
                    "Skipped: forwarding queue is full", 0, code);
            RelayNotifications.error(context,
                    "The forwarding queue is full. See Live activity.");
            return;
        }
        drain(context, store);
    }

    /**
     * Sends every job that is due. Called on receive, boot, package replace,
     * when forwarding is turned back on, and from the backoff alarm.
     */
    public static void drain(Context context, RelayStore store) {
        if (!store.enabled()) {
            return;
        }
        long now = System.currentTimeMillis();
        List<Job> jobs = load(context);
        boolean changed = false;
        for (int i = 0; i < jobs.size(); i++) {
            Job job = jobs.get(i);
            if (SUBMITTED.equals(job.state)
                    && now - job.created >= STALE_SUBMITTED_MILLIS) {
                jobs.remove(i--);
                changed = true;
                store.newOtpEvent(job.sender, job.recipient,
                        "Skipped: the carrier never confirmed this forward", 0, job.code);
            }
        }
        if (changed) {
            synchronized (LOCK) {
                save(context, jobs);
            }
            RelayNotifications.error(context,
                    "An OTP forward was not confirmed. See Live activity.");
            jobs = load(context);
        }
        // Dispatch one at a time; each dispatch mutates disk state.
        while (true) {
            Job due = null;
            long nowMs = System.currentTimeMillis();
            for (Job job : load(context)) {
                if (PENDING.equals(job.state) && nowMs >= job.nextAttempt) {
                    due = job;
                    break;
                }
            }
            if (due == null) {
                break;
            }
            dispatch(context, store, due);
        }
        schedule(context, load(context));
    }

    private static void dispatch(Context context, RelayStore store, Job job) {
        ContactCard recipient = store.recipient();
        if (recipient == null || !ContactCard.samePhone(recipient.phone, job.recipient)) {
            remove(context, job.id);
            store.newOtpEvent(job.sender, job.recipient,
                    "Skipped: recipient changed before forwarding", 0, job.code);
            return;
        }
        int subscription = store.incomingSim() && job.subscription >= 0
                ? job.subscription : SubscriptionManager.getDefaultSmsSubscriptionId();
        if (subscription < 0) {
            markFailure(context, store, job, null,
                    "choose a default SMS SIM in Android settings");
            return;
        }
        SmsManager manager = Build.VERSION.SDK_INT >= 31
                ? ((SmsManager) context.getSystemService(SmsManager.class))
                        .createForSubscriptionId(subscription)
                : SmsManager.getSmsManagerForSubscriptionId(subscription);
        String forwarded = "[Family Relay]\nFrom: " + job.sender + "\n" + job.body;
        // Persist the relay message as a real sent SMS so the sender can see it
        // in the recipient's conversation, reusing the row across retries.
        long rowId = job.rowId > 0 ? job.rowId
                : SmsSender.writeRelay(context, recipient.phone, forwarded);
        ArrayList<String> parts = manager.divideMessage(forwarded);
        String eventId = store.newOtpEvent(job.sender, job.recipient,
                "Sending: awaiting carrier result", parts.size(), job.code);
        ArrayList<PendingIntent> sent = new ArrayList<>();
        for (int i = 0; i < parts.size(); i++) {
            Intent callback = new Intent(context, SendResultReceiver.class)
                    .setAction(SUBMITTED_ACTION)
                    .setData(Uri.parse("familyrelay://sent/" + eventId + "/" + i))
                    .putExtra("event", eventId)
                    .putExtra("part", i)
                    .putExtra(SmsSender.EXTRA_ROW, rowId);
            sent.add(PendingIntent.getBroadcast(context, 0, callback, 0x44000000));
        }
        try {
            boolean accepted = store.submitIfEnabled(recipient.phone, job.consent,
                    () -> manager.sendMultipartTextMessage(
                            recipient.phone, null, parts, sent, null));
            if (accepted) {
                markSubmitted(context, job.id, eventId, parts.size(), rowId);
            } else {
                if (rowId > 0) {
                    SmsSender.mark(context, rowId, Telephony.Sms.MESSAGE_TYPE_FAILED);
                }
                // Consent only moves forward, so this can never succeed later.
                store.markSentResult(eventId, 0, false,
                        "forwarding was paused before sending");
                remove(context, job.id);
            }
        } catch (IllegalArgumentException | SecurityException
                 | UnsupportedOperationException e) {
            if (rowId > 0) {
                SmsSender.mark(context, rowId, Telephony.Sms.MESSAGE_TYPE_FAILED);
            }
            Log.e(TAG, "Carrier SMS submission failed. Check SIM and permissions.");
            markFailure(context, store, job, eventId,
                    "SMS submission was rejected; check SIM and permissions");
        }
    }

    /**
     * Counts a failed attempt and waits before the next one. The user sees one
     * notification only when the attempts run out, plus a Live row per try.
     */
    private static void markFailure(Context context, RelayStore store, Job job,
                                    String eventId, String reason) {
        if (eventId != null) {
            store.markSentResult(eventId, 0, false, reason);
        }
        int attempts;
        synchronized (LOCK) {
            List<Job> jobs = load(context);
            Job found = find(jobs, job.id);
            if (found == null) {
                return;
            }
            found.attempts++;
            found.event = null;
            found.state = PENDING;
            found.parts = 1;
            found.done.clear();
            attempts = found.attempts;
            if (attempts >= MAX_ATTEMPTS) {
                jobs.remove(found);
                found.nextAttempt = 0L;
            } else {
                found.nextAttempt = System.currentTimeMillis()
                        + BACKOFF_MILLIS[Math.min(attempts - 1, BACKOFF_MILLIS.length - 1)];
            }
            save(context, jobs);
            schedule(context, jobs);
        }
        if (attempts >= MAX_ATTEMPTS) {
            store.newOtpEvent(job.sender, job.recipient,
                    "Failed: gave up after 3 forwarding attempts. " + reason, 0);
            RelayNotifications.error(context,
                    "An OTP could not be forwarded: " + reason + ".");
        }
    }

    /**
     * Handles a sent callback. Success drops the job once every part is
     * confirmed. A failed part is retried only when no part was delivered;
     * otherwise the job is dropped so nothing is sent twice.
     */
    static void onResult(Context context, RelayStore store, String eventId,
                         int part, boolean success) {
        Job exhausted = null;
        boolean partial = false;
        synchronized (LOCK) {
            List<Job> jobs = load(context);
            Job found = null;
            for (Job job : jobs) {
                if (eventId.equals(job.event)) {
                    found = job;
                    break;
                }
            }
            if (found == null) {
                return;
            }
            if (success) {
                if (!found.done.contains(part)) {
                    found.done.add(part);
                }
                if (found.done.size() >= Math.max(1, found.parts)) {
                    jobs.remove(found);
                }
            } else if (!found.done.isEmpty()) {
                // Partly delivered already; resending would duplicate a part.
                jobs.remove(found);
                exhausted = found;
                partial = true;
            } else {
                found.attempts++;
                found.event = null;
                found.state = PENDING;
                found.parts = 1;
                if (found.attempts >= MAX_ATTEMPTS) {
                    jobs.remove(found);
                    exhausted = found;
                } else {
                    found.nextAttempt = System.currentTimeMillis()
                            + BACKOFF_MILLIS[Math.min(found.attempts - 1,
                                    BACKOFF_MILLIS.length - 1)];
                }
            }
            save(context, jobs);
            schedule(context, jobs);
        }
        if (exhausted != null) {
            store.newOtpEvent(exhausted.sender, exhausted.recipient, partial
                            ? "Failed: a message part was rejected after delivery started"
                            : "Failed: gave up after 3 forwarding attempts",
                    0);
            RelayNotifications.error(context, partial
                    ? "An OTP was partly forwarded; it was not sent again."
                    : "An OTP could not be forwarded after three attempts.");
        }
    }

    private static void markSubmitted(Context context, String id, String eventId,
                                      int parts, long rowId) {
        synchronized (LOCK) {
            List<Job> jobs = load(context);
            Job found = find(jobs, id);
            if (found != null) {
                found.state = SUBMITTED;
                found.event = eventId;
                if (rowId > 0) {
                    found.rowId = rowId;
                }
                found.parts = Math.max(1, parts);
                found.done.clear();
                found.nextAttempt = 0L;
                found.created = System.currentTimeMillis();
                save(context, jobs);
            }
        }
    }

    static boolean enqueue(Context context, Job job) {
        synchronized (LOCK) {
            List<Job> jobs = load(context);
            if (jobs.size() >= LIMIT) {
                return false;
            }
            jobs.add(job);
            save(context, jobs);
            return true;
        }
    }

    static void remove(Context context, String id) {
        synchronized (LOCK) {
            List<Job> jobs = load(context);
            Job found = find(jobs, id);
            if (found != null) {
                jobs.remove(found);
                save(context, jobs);
            }
        }
    }

    private static Job find(List<Job> jobs, String id) {
        for (Job job : jobs) {
            if (job.id.equals(id)) {
                return job;
            }
        }
        return null;
    }

    static List<Job> load(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, 0);
        List<Job> jobs = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(prefs.getString(JOBS, "[]"));
            for (int i = 0; i < array.length(); i++) {
                jobs.add(Job.from(array.getJSONObject(i)));
            }
        } catch (JSONException e) {
            Log.e(TAG, "Relay queue was unreadable; starting empty.");
            prefs.edit().remove(JOBS).commit();
        }
        return jobs;
    }

    static void save(Context context, List<Job> jobs) {
        JSONArray array = new JSONArray();
        for (Job job : jobs) {
            try {
                array.put(job.toJson());
            } catch (JSONException e) {
                Log.e(TAG, "Relay job could not be encoded.");
            }
        }
        boolean saved = context.getSharedPreferences(PREFS, 0)
                .edit().putString(JOBS, array.toString()).commit();
        if (!saved) {
            Log.e(TAG, "Relay queue could not be persisted.");
        }
    }

    /** Arms one alarm for the earliest retry, or clears it when idle. */
    private static void schedule(Context context, List<Job> jobs) {
        AlarmManager alarms = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarms == null) {
            return;
        }
        long due = Long.MAX_VALUE;
        for (Job job : jobs) {
            if (PENDING.equals(job.state) && job.nextAttempt > 0L) {
                due = Math.min(due, job.nextAttempt);
            }
        }
        Intent intent = new Intent(context, ControlReceiver.class).setAction(ACTION_DRAIN);
        if (due == Long.MAX_VALUE) {
            PendingIntent existing = PendingIntent.getBroadcast(context, ALARM_REQUEST,
                    intent, PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
            if (existing != null) {
                alarms.cancel(existing);
                existing.cancel();
            }
            return;
        }
        PendingIntent pending = PendingIntent.getBroadcast(context, ALARM_REQUEST, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,
                Math.max(System.currentTimeMillis(), due), pending);
    }

    static int size(Context context) {
        synchronized (LOCK) {
            return load(context).size();
        }
    }
}
