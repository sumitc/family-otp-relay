package com.familyrelay.local.sms;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.os.Build;

import java.util.Locale;

/** In-app language choice (English/Hindi) without AppCompat. */
public final class AppLocale {
    private static final String PREFS = "sms_ui";
    private static final String KEY = "lang";

    private AppLocale() {
    }

    public static String get(Context context) {
        String value = prefs(context).getString(KEY, "en");
        return "hi".equals(value) ? "hi" : "en";
    }

    public static void set(Context context, String lang) {
        prefs(context).edit()
                .putString(KEY, "hi".equals(lang) ? "hi" : "en")
                .apply();
    }

    public static void toggle(Activity activity) {
        set(activity, "hi".equals(get(activity)) ? "en" : "hi");
        activity.recreate();
    }

    public static String label(Context context) {
        return "hi".equals(get(context)) ? "हिन्दी" : "English";
    }

    /** Wrap an Activity base context so resources and getString use this locale. */
    public static Context wrap(Context context) {
        String lang = get(context);
        Locale locale = "hi".equals(lang) ? new Locale("hi") : Locale.ENGLISH;
        Locale.setDefault(locale);
        Configuration config = new Configuration(context.getResources().getConfiguration());
        config.setLocale(locale);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            return context.createConfigurationContext(config);
        }
        context.getResources().updateConfiguration(
                config, context.getResources().getDisplayMetrics());
        return context;
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
