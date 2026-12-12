package com.familyrelay.local.sms;

import android.os.SystemClock;
import android.util.Log;

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Local-only instrumentation: no SDK, no network, no message content.
 * Keeps the last 500 timing and state events for the hidden diagnostics view.
 */
public final class Diagnostics {
    private static final String TAG = "ImpromPerf";
    private static final int CAPACITY = 500;
    private static final Object LOCK = new Object();
    private static final ArrayDeque<String> EVENTS = new ArrayDeque<>();
    private static final SimpleDateFormat TIME =
            new SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT);
    private static long processStart = -1;

    private Diagnostics() {
    }

    public static void markProcessStart() {
        if (processStart < 0) {
            processStart = SystemClock.uptimeMillis();
            record("process start");
        }
    }

    public static void record(String event) {
        String line = TIME.format(new Date()) + "  " + event;
        synchronized (LOCK) {
            if (EVENTS.size() == CAPACITY) {
                EVENTS.removeFirst();
            }
            EVENTS.addLast(line);
        }
        Log.i(TAG, event);
    }

    public static void coldStart(String screen) {
        if (processStart < 0) {
            return;
        }
        record(screen + " ready in " + (SystemClock.uptimeMillis() - processStart) + "ms");
    }

    public static List<String> recent(int count) {
        List<String> out = new ArrayList<>();
        synchronized (LOCK) {
            int skip = Math.max(0, EVENTS.size() - count);
            int index = 0;
            for (String event : EVENTS) {
                if (index++ >= skip) {
                    out.add(event);
                }
            }
        }
        return out;
    }

    public static String export() {
        StringBuilder builder = new StringBuilder("Improm diagnostics\n");
        for (String event : recent(CAPACITY)) {
            builder.append(event).append('\n');
        }
        return builder.toString();
    }
}
