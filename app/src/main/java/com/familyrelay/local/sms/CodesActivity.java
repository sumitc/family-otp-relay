package com.familyrelay.local.sms;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Calendar;
import java.util.List;

/**
 * Verification codes found in received messages. Read-only: a code is copied
 * on tap and never deleted from the provider.
 */
public final class CodesActivity extends Activity {
    private final Handler main = new Handler(Looper.getMainLooper());
    private LinearLayout list;
    private TextView status;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Tokens.apply(this);
        long started = SystemClock.uptimeMillis();
        Diagnostics.markProcessStart();
        setContentView(build());
        load();
        Diagnostics.record("codes ready in " + (SystemClock.uptimeMillis() - started) + "ms");
    }

    private View build() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Tokens.BACKGROUND);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                Insets bars = insets.getInsets(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            } else {
                view.setPadding(insets.getSystemWindowInsetLeft(),
                        insets.getSystemWindowInsetTop(),
                        insets.getSystemWindowInsetRight(),
                        insets.getSystemWindowInsetBottom());
            }
            return insets;
        });

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Tokens.dp(this, 4), 0, Tokens.dp(this, 16), 0);
        bar.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Tokens.dp(this, 56)));
        TextView back = new TextView(this);
        back.setText("\u2039");
        back.setTextSize(30);
        back.setTextColor(Tokens.TEXT);
        back.setGravity(Gravity.CENTER);
        back.setContentDescription("Back");
        back.setOnClickListener(v -> finish());
        bar.addView(back, new LinearLayout.LayoutParams(
                Tokens.dp(this, 48), Tokens.dp(this, 48)));
        TextView title = new TextView(this);
        title.setText("Codes");
        title.setTextSize(20);
        title.setTextColor(Tokens.TEXT);
        title.setTypeface(Typeface.create("sans-serif-medium", 0));
        bar.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView note = new TextView(this);
        note.setText("Never deleted");
        note.setTextSize(12);
        note.setTextColor(Tokens.TEXT_SECONDARY);
        bar.addView(note);
        root.addView(bar);

        View divider = new View(this);
        divider.setBackgroundColor(Tokens.OUTLINE);
        root.addView(divider, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1));

        status = new TextView(this);
        status.setTextSize(14);
        status.setTextColor(Tokens.TEXT_SECONDARY);
        status.setGravity(Gravity.CENTER);
        status.setPadding(Tokens.dp(this, 24), Tokens.dp(this, 24),
                Tokens.dp(this, 24), Tokens.dp(this, 24));
        status.setText("Loading codes\u2026");
        root.addView(status);

        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return root;
    }

    private void load() {
        new Thread(() -> {
            List<SmsRepository.Code> codes;
            try {
                codes = SmsRepository.codes(this, 200);
            } catch (RuntimeException e) {
                main.post(() -> showEmpty(e.getMessage()));
                return;
            }
            main.post(() -> render(codes));
        }, "codes-load").start();
    }

    private void showEmpty(String message) {
        list.removeAllViews();
        status.setVisibility(View.VISIBLE);
        status.setText(message == null ? "No codes yet." : message);
    }

    private void render(List<SmsRepository.Code> codes) {
        list.removeAllViews();
        if (codes.isEmpty()) {
            showEmpty("No codes yet. Verification messages will appear here.");
            return;
        }
        status.setVisibility(View.GONE);
        Calendar now = Calendar.getInstance();
        long today = startOfDay(now);
        now.add(Calendar.DAY_OF_YEAR, -1);
        long yesterday = startOfDay(now);
        String section = null;
        for (SmsRepository.Code code : codes) {
            String label = section(code.date, today, yesterday);
            if (!label.equals(section)) {
                section = label;
                list.addView(header(label));
            }
            list.addView(row(code));
        }
    }

    private TextView header(String label) {
        TextView header = new TextView(this);
        header.setText(label);
        header.setTextSize(12);
        header.setTextColor(Tokens.TEXT_SECONDARY);
        header.setTypeface(Typeface.create("sans-serif-medium", 0));
        header.setPadding(Tokens.dp(this, 16), Tokens.dp(this, 16),
                Tokens.dp(this, 16), Tokens.dp(this, 6));
        return header;
    }

    private View row(SmsRepository.Code code) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Tokens.dp(this, 16), Tokens.dp(this, 10),
                Tokens.dp(this, 16), Tokens.dp(this, 10));
        row.setOnClickListener(v -> copy(code.code));

        LinearLayout middle = new LinearLayout(this);
        middle.setOrientation(LinearLayout.VERTICAL);
        TextView value = new TextView(this);
        value.setText(code.code);
        value.setTextSize(22);
        value.setTextColor(Tokens.PRIMARY);
        value.setTypeface(Typeface.create("sans-serif-medium", 0));
        middle.addView(value);
        TextView from = new TextView(this);
        from.setText(SmsRepository.title(code.address) + " \u00b7 "
                + SmsRepository.time(code.date));
        from.setTextSize(13);
        from.setTextColor(Tokens.TEXT_SECONDARY);
        from.setPadding(0, Tokens.dp(this, 2), 0, 0);
        middle.addView(from);
        row.addView(middle, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView copy = new TextView(this);
        copy.setText("Copy");
        copy.setTextSize(13);
        copy.setTextColor(Tokens.PRIMARY);
        copy.setTypeface(Typeface.create("sans-serif-medium", 0));
        copy.setGravity(Gravity.CENTER);
        copy.setBackground(Tokens.rounded(this, Tokens.PRIMARY_CONTAINER, 16));
        copy.setPadding(Tokens.dp(this, 16), Tokens.dp(this, 8),
                Tokens.dp(this, 16), Tokens.dp(this, 8));
        copy.setContentDescription("Copy code " + code.code);
        copy.setOnClickListener(v -> copy(code.code));
        row.addView(copy);

        row.setContentDescription(code.code + " from "
                + SmsRepository.title(code.address) + ", "
                + SmsRepository.fullTime(code.date));
        return row;
    }

    private void copy(String code) {
        ClipboardManager clipboard =
                (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText("Verification code", code));
        }
        Toast.makeText(this, "Code copied", Toast.LENGTH_SHORT).show();
    }

    private static long startOfDay(Calendar day) {
        Calendar copy = (Calendar) day.clone();
        copy.set(Calendar.HOUR_OF_DAY, 0);
        copy.set(Calendar.MINUTE, 0);
        copy.set(Calendar.SECOND, 0);
        copy.set(Calendar.MILLISECOND, 0);
        return copy.getTimeInMillis();
    }

    static String section(long date, long today, long yesterday) {
        if (date >= today) {
            return "Today";
        }
        return date >= yesterday ? "Yesterday" : "Earlier";
    }
}
