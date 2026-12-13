package com.familyrelay.local.sms;

import android.Manifest;
import android.content.Context;
import android.os.Build;
import android.telephony.SmsManager;
import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.telephony.TelephonyManager;
import android.util.Log;

import java.util.List;

/** Spike only: records what subscription data an unprivileged default SMS app can read. */
public final class DualSim {
    private static final String TAG = "ImpromDualSim";

    private DualSim() {
    }

    public static void probe(Context context) {
        StringBuilder out = new StringBuilder();
        out.append("read_phone_state=")
                .append(context.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == 0);
        SubscriptionManager manager = SubscriptionManager.from(context);
        try {
            List<SubscriptionInfo> list = manager.getActiveSubscriptionInfoList();
            out.append(" active=").append(list == null ? 0 : list.size());
            if (list != null) {
                for (SubscriptionInfo info : list) {
                    out.append(" [").append(info.getSubscriptionId()).append('/')
                            .append(info.getSimSlotIndex()).append(':')
                            .append(info.getDisplayName()).append(']');
                }
            }
        } catch (SecurityException e) {
            out.append(" active=denied");
        }
        try {
            int count = manager.getActiveSubscriptionInfoCount();
            out.append(" subCount=").append(count);
        } catch (SecurityException e) {
            out.append(" subCount=denied");
        }
        out.append(" defaultSms=").append(SubscriptionManager.getDefaultSmsSubscriptionId());
        TelephonyManager telephony = context.getSystemService(TelephonyManager.class);
        if (telephony != null) {
            out.append(" modems=").append(telephony.getActiveModemCount());
            try {
                out.append(" carrierPriv=").append(telephony.hasCarrierPrivileges());
            } catch (SecurityException e) {
                out.append(" carrierPriv=denied");
            }
        }
        if (Build.VERSION.SDK_INT >= 31) {
            SmsManager service = context.getSystemService(SmsManager.class);
            out.append(" manager=").append(service != null);
            if (service != null) {
                out.append(" defaultBind=")
                        .append(service.createForSubscriptionId(
                                SubscriptionManager.getDefaultSmsSubscriptionId()) != null);
            }
        }
        Log.i(TAG, out.toString());
        Diagnostics.record("SIM probe: " + out);
    }
}
