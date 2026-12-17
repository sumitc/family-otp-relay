package com.familyrelay.local.sms;

import android.view.View;
import android.view.ViewGroup;

/** Small helpers for TalkBack-friendly programmatic views. */
public final class Accessibility {
    private Accessibility() {
    }

    /**
     * Hide a row's children when the row itself carries one combined
     * content description. TalkBack then announces the row once instead of
     * reading every avatar, timestamp and badge separately.
     */
    public static void hideChildren(ViewGroup row) {
        for (int i = 0; i < row.getChildCount(); i++) {
            row.getChildAt(i).setImportantForAccessibility(
                    View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
    }
}
