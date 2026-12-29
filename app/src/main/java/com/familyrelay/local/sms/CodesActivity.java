package com.familyrelay.local.sms;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

/**
 * Compatibility entry point for old shortcuts and deep links. Codes now lives
 * inside InboxActivity as the selected Codes filter bubble, not a separate page.
 */
public final class CodesActivity extends Activity {
    static Intent intent(Context context) {
        return intent(context, false);
    }

    public static Intent intent(Context context, boolean newest) {
        Intent open = new Intent(context, InboxActivity.class);
        open.putExtra(InboxActivity.EXTRA_OPEN_CODES, true);
        if (newest) {
            open.putExtra("focus_newest", true);
        }
        open.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return open;
    }

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(AppLocale.wrap(newBase));
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Intent open = new Intent(this, InboxActivity.class);
        open.putExtra(InboxActivity.EXTRA_OPEN_CODES, true);
        open.putExtra("focus_newest", getIntent().getBooleanExtra("focus_newest", false));
        open.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(open);
        finish();
    }

    static int section(long date, long today, long yesterday) {
        if (date >= today) {
            return com.familyrelay.local.R.string.today;
        }
        return date >= yesterday
                ? com.familyrelay.local.R.string.yesterday
                : com.familyrelay.local.R.string.earlier;
    }
}
