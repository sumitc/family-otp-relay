package com.familyrelay.local.sms;

import android.app.role.RoleManager;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.provider.Telephony;

/** Default-SMS role helpers. The messenger needs Android 10+ (API 29). */
public final class SmsRole {
    private SmsRole() {
    }

    public static boolean supported() {
        return Build.VERSION.SDK_INT >= 29;
    }

    public static boolean isHeld(Context context) {
        if (Build.VERSION.SDK_INT >= 29) {
            RoleManager manager = context.getSystemService(RoleManager.class);
            return manager != null && manager.isRoleHeld(RoleManager.ROLE_SMS);
        }
        return context.getPackageName().equals(Telephony.Sms.getDefaultSmsPackage(context));
    }

    public static Intent requestIntent(Context context) {
        if (Build.VERSION.SDK_INT >= 29) {
            RoleManager manager = context.getSystemService(RoleManager.class);
            if (manager != null) {
                return manager.createRequestRoleIntent(RoleManager.ROLE_SMS);
            }
        }
        return new Intent(Telephony.Sms.Intents.ACTION_CHANGE_DEFAULT)
                .putExtra(Telephony.Sms.Intents.EXTRA_PACKAGE_NAME, context.getPackageName());
    }
}
