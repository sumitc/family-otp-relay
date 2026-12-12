package com.familyrelay.local.sms;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;

/** Shared light + blue tokens for the messenger surfaces. */
public final class Tokens {
    public static final int BACKGROUND = 0xFFFFFFFF;
    public static final int SURFACE = 0xFFFFFFFF;
    public static final int SURFACE_VARIANT = 0xFFF7FAFD;
    public static final int OUTLINE = 0xFFE3E8EF;
    public static final int PRIMARY = 0xFF1A73E8;
    public static final int PRIMARY_CONTAINER = 0xFFE8F0FE;
    public static final int TEXT = 0xFF1F2933;
    public static final int TEXT_SECONDARY = 0xFF5F6B7A;
    public static final int SUCCESS = 0xFF1E8E3E;

    private Tokens() {
    }

    public static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    public static GradientDrawable rounded(Context context, int color, int radiusDp) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(context, radiusDp));
        return shape;
    }
}
