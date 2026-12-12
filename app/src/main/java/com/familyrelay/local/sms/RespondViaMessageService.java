package com.familyrelay.local.sms;

import android.app.Service;
import android.content.Intent;
import android.net.Uri;
import android.os.IBinder;
import android.telephony.TelephonyManager;

/** Quick reply from the dialer ("respond via message"). Required for ROLE_SMS. */
public final class RespondViaMessageService extends Service {
    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null
                && "android.intent.action.RESPOND_VIA_MESSAGE".equals(intent.getAction())) {
            Uri data = intent.getData();
            CharSequence text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
            if (data != null && text != null) {
                String address = data.getSchemeSpecificPart();
                int cut = address == null ? -1 : address.indexOf('?');
                if (cut >= 0) {
                    address = address.substring(0, cut);
                }
                try {
                    SmsSender.send(this, address, text.toString());
                } catch (RuntimeException e) {
                    Diagnostics.record("quick reply failed: "
                            + e.getClass().getSimpleName());
                }
            }
        }
        stopSelf(startId);
        return START_NOT_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
