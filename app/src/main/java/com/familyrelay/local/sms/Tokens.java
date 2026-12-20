package com.familyrelay.local.sms;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Insets;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.View;
import android.view.WindowInsets;

/**
 * Light + blue tokens for the messenger surfaces, with a system dark variant.
 * Call {@link #apply(Context)} at the start of every screen's onCreate so the
 * fields match the current UI mode before any view is built.
 */
public final class Tokens {
    public static int BACKGROUND = 0xFFFFFFFF;
    public static int SURFACE = 0xFFFFFFFF;
    public static int SURFACE_VARIANT = 0xFFF7FAFD;
    public static int OUTLINE = 0xFFE3E8EF;
    public static int PRIMARY = 0xFF1A73E8;
    public static int PRIMARY_CONTAINER = 0xFFE8F0FE;
    public static int ON_PRIMARY = 0xFFFFFFFF;
    public static int TEXT = 0xFF1F2933;
    public static int TEXT_SECONDARY = 0xFF5F6B7A;
    public static int SUCCESS = 0xFF1E8E3E;
    public static boolean dark = false;

    private Tokens() {
    }

    /** Refresh tokens for the current UI mode. Safe to call on every onCreate. */
    public static void apply(Context context) {
        int mask = context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK;
        dark = mask == Configuration.UI_MODE_NIGHT_YES;
        if (dark) {
            BACKGROUND = 0xFF0F141B;
            SURFACE = 0xFF161E27;
            SURFACE_VARIANT = 0xFF1B242F;
            OUTLINE = 0xFF2C3743;
            PRIMARY = 0xFF8AB4F8;
            PRIMARY_CONTAINER = 0xFF1B2B40;
            ON_PRIMARY = 0xFF0F141B;
            TEXT = 0xFFE8EAED;
            TEXT_SECONDARY = 0xFF9AA5B1;
            SUCCESS = 0xFF81C995;
        } else {
            BACKGROUND = 0xFFFFFFFF;
            SURFACE = 0xFFFFFFFF;
            SURFACE_VARIANT = 0xFFF7FAFD;
            OUTLINE = 0xFFE3E8EF;
            PRIMARY = 0xFF1A73E8;
            PRIMARY_CONTAINER = 0xFFE8F0FE;
            ON_PRIMARY = 0xFFFFFFFF;
            TEXT = 0xFF1F2933;
            TEXT_SECONDARY = 0xFF5F6B7A;
            SUCCESS = 0xFF1E8E3E;
        }
    }

    public static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    /**
     * System bars plus the IME. Activities use {@code adjustResize}; this keeps
     * the reply/compose bar above the keyboard instead of hiding it behind it.
     */
    public static void applyInsets(View view, WindowInsets insets) {
        if (Build.VERSION.SDK_INT >= 30) {
            Insets bars = insets.getInsets(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            Insets ime = insets.getInsets(WindowInsets.Type.ime());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom + ime.bottom);
        } else {
            view.setPadding(insets.getSystemWindowInsetLeft(),
                    insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(),
                    insets.getSystemWindowInsetBottom());
        }
    }

    public static GradientDrawable rounded(Context context, int color, int radiusDp) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(context, radiusDp));
        return shape;
    }
}
