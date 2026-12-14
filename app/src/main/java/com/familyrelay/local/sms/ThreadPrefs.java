package com.familyrelay.local.sms;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.HashSet;
import java.util.Set;

/**
 * Thread-level preferences the Telephony provider has no column for.
 *
 * <p>Only mute lives here for now: messages themselves stay in the provider,
 * so muting never hides a conversation or changes its unread count.
 */
public final class ThreadPrefs {
    private static final String PREFS = "sms_threads";
    private static final String MUTED = "muted";

    private ThreadPrefs() {
    }

    public static boolean isMuted(Context context, long threadId) {
        if (threadId <= 0) {
            return false;
        }
        return muted(context).contains(Long.toString(threadId));
    }

    public static void setMuted(Context context, long threadId, boolean muted) {
        if (threadId <= 0) {
            return;
        }
        Set<String> next = muted(context);
        String key = Long.toString(threadId);
        if (muted) {
            next.add(key);
        } else {
            next.remove(key);
        }
        context.getSharedPreferences(PREFS, 0)
                .edit().putStringSet(MUTED, next).apply();
    }

    /** Returns a copy: SharedPreferences forbids mutating its stored set. */
    private static Set<String> muted(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, 0);
        Set<String> stored = prefs.getStringSet(MUTED, null);
        return stored == null ? new HashSet<>() : new HashSet<>(stored);
    }
}
