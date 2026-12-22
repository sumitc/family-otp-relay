package com.familyrelay.local.sms;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.os.Build;

import com.familyrelay.local.R;

/**
 * User-selected light/dark/system mode. Stored in the same local prefs used
 * by the language picker; applied through AppLocale.wrap() so every Activity
 * gets a consistent uiMode before resources are resolved.
 */
public final class AppTheme {
    static final String KEY = "theme";
    public static final String SYSTEM = "system";
    public static final String LIGHT = "light";
    public static final String DARK = "dark";

    private AppTheme() {
    }

    public static String get(Context context) {
        return AppLocale.getTheme(context);
    }

    public static void cycle(Activity activity) {
        String next;
        String current = get(activity);
        if (SYSTEM.equals(current)) {
            next = LIGHT;
        } else if (LIGHT.equals(current)) {
            next = DARK;
        } else {
            next = SYSTEM;
        }
        AppLocale.setTheme(activity, next);
        activity.recreate();
    }

    public static String label(Context context) {
        String value = get(context);
        if (LIGHT.equals(value)) {
            return context.getString(R.string.theme_light);
        }
        if (DARK.equals(value)) {
            return context.getString(R.string.theme_dark);
        }
        return context.getString(R.string.theme_system);
    }

    /** Called from AppLocale.wrap before createConfigurationContext. */
    static void applyToConfig(Configuration config, String value) {
        int mode;
        if (LIGHT.equals(value)) {
            mode = Configuration.UI_MODE_NIGHT_NO;
        } else if (DARK.equals(value)) {
            mode = Configuration.UI_MODE_NIGHT_YES;
        } else {
            mode = systemMode(config);
        }
        config.uiMode = (config.uiMode & ~Configuration.UI_MODE_NIGHT_MASK) | mode;
    }

    private static int systemMode(Configuration config) {
        int current = android.content.res.Resources.getSystem().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK;
        if (current == Configuration.UI_MODE_NIGHT_YES
                || current == Configuration.UI_MODE_NIGHT_NO) {
            return current;
        }
        current = config.uiMode & Configuration.UI_MODE_NIGHT_MASK;
        if (current == Configuration.UI_MODE_NIGHT_YES
                || current == Configuration.UI_MODE_NIGHT_NO) {
            return current;
        }
        return Configuration.UI_MODE_NIGHT_NO;
    }
}
