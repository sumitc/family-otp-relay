package com.familyrelay.local;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

import java.util.ArrayList;

/**
 * Debug builds only: seeds relay state and queue jobs for device drills.
 *
 * <pre>
 * adb shell am broadcast -n com.familyrelay.local/DebugRelayReceiver --es mode setup
 * adb shell am broadcast -n com.familyrelay.local/DebugRelayReceiver --es mode queue
 * adb shell am broadcast -n com.familyrelay.local/DebugRelayReceiver --es mode drain
 * </pre>
 */
public final class DebugRelayReceiver extends BroadcastReceiver {
    private static final String TAG = "Improm";

    @Override
    public void onReceive(Context context, Intent intent) {
        Context app = context.getApplicationContext();
        String mode = intent.getStringExtra("mode");
        new Thread(() -> {
            try {
                RelayStore store = new RelayStore(app);
                if ("setup".equals(mode)) {
                    if (store.enabled()) {
                        store.setEnabled(false);
                    }
                    store.saveProfile(new ContactCard("Emulator", "+919812345678"));
                    if (!store.isRegistered("+919900000001")) {
                        store.addContact(new ContactCard("Mum", "+919900000001"));
                    }
                    store.select("+919900000001");
                    store.setEnabled(true);
                    Log.i(TAG, "debug relay: forwarding on");
                    return;
                }
                if ("queue".equals(mode)) {
                    ContactCard recipient = store.recipient();
                    boolean queued = RelayQueue.enqueue(app, new RelayQueue.Job(
                            "debug-" + System.currentTimeMillis(), "51234",
                            "Your OTP is 555111. Do not share.",
                            recipient == null ? "+919900000001" : recipient.phone,
                            1, store.consentVersion(), 0, RelayQueue.PENDING, null,
                            System.currentTimeMillis(), 0L, 1, new ArrayList<>()));
                    Log.i(TAG, "debug relay: queued=" + queued
                            + " size=" + RelayQueue.size(app));
                    return;
                }
                if ("drain".equals(mode)) {
                    RelayQueue.drain(app, store);
                    Log.i(TAG, "debug relay: drained, size=" + RelayQueue.size(app));
                }
            } catch (RuntimeException e) {
                Log.e(TAG, "debug relay failed: " + e.getClass().getSimpleName());
            }
        }, "debug-relay").start();
    }
}
