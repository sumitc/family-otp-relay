package com.familyrelay.local.sms;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.familyrelay.local.R;

/** Handles sms:/smsto: links as the default SMS app. */
public final class ComposeActivity extends Activity {
    private EditText to;
    private EditText body;
    private TextView send;
    private boolean sending;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(AppLocale.wrap(newBase));
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Tokens.apply(this);
        long started = android.os.SystemClock.uptimeMillis();
        Diagnostics.markProcessStart();
        setContentView(build());
        prefill(getIntent());
        Diagnostics.record("compose ready in "
                + (android.os.SystemClock.uptimeMillis() - started) + "ms");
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
        bar.setMinimumHeight(Tokens.dp(this, 56));
        bar.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView back = new TextView(this);
        back.setText("\u2039");
        back.setTextSize(30);
        back.setTextColor(Tokens.TEXT);
        back.setGravity(Gravity.CENTER);
        back.setContentDescription(getString(R.string.back));
        back.setOnClickListener(v -> finish());
        bar.addView(back, new LinearLayout.LayoutParams(
                Tokens.dp(this, 48), Tokens.dp(this, 48)));
        TextView title = new TextView(this);
        title.setText(R.string.new_message);
        title.setTextSize(20);
        title.setTextColor(Tokens.TEXT);
        title.setTypeface(android.graphics.Typeface.create("sans-serif-medium", 0));
        bar.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        send = new TextView(this);
        send.setText(R.string.send);
        send.setTextSize(14);
        send.setTextColor(Tokens.ON_PRIMARY);
        send.setTypeface(android.graphics.Typeface.create("sans-serif-medium", 0));
        send.setGravity(Gravity.CENTER);
        send.setBackground(Tokens.rounded(this, Tokens.PRIMARY, 20));
        send.setMinimumHeight(Tokens.dp(this, 48));
        send.setContentDescription(getString(R.string.send_message));
        send.setOnClickListener(v -> submit());
        bar.addView(send, new LinearLayout.LayoutParams(
                Tokens.dp(this, 72), Tokens.dp(this, 48)));
        root.addView(bar);

        View divider = new View(this);
        divider.setBackgroundColor(Tokens.OUTLINE);
        root.addView(divider, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1));

        to = new EditText(this);
        to.setHint(R.string.to);
        to.setSingleLine(true);
        to.setTextSize(15);
        to.setHintTextColor(Tokens.TEXT_SECONDARY);
        to.setTextColor(Tokens.TEXT);
        to.setInputType(InputType.TYPE_CLASS_PHONE);
        to.setPadding(Tokens.dp(this, 16), Tokens.dp(this, 12),
                Tokens.dp(this, 16), Tokens.dp(this, 12));
        to.setMinHeight(Tokens.dp(this, 48));
        root.addView(to, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        body = new EditText(this);
        body.setHint(R.string.message);
        body.setTextSize(16);
        body.setHintTextColor(Tokens.TEXT_SECONDARY);
        body.setTextColor(Tokens.TEXT);
        body.setGravity(Gravity.TOP);
        body.setInputType(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        body.setPadding(Tokens.dp(this, 16), Tokens.dp(this, 8),
                Tokens.dp(this, 16), Tokens.dp(this, 8));
        root.addView(body, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        TextView note = new TextView(this);
        note.setText(R.string.text_stays_on_phone);
        note.setTextSize(12);
        note.setTextColor(Tokens.TEXT_SECONDARY);
        note.setPadding(Tokens.dp(this, 16), Tokens.dp(this, 4),
                Tokens.dp(this, 16), Tokens.dp(this, 12));
        root.addView(note);
        return root;
    }

    private void prefill(Intent intent) {
        Uri data = intent == null ? null : intent.getData();
        if (data != null) {
            String scheme = data.getScheme();
            if ("sms".equals(scheme) || "smsto".equals(scheme)) {
                String target = data.getSchemeSpecificPart();
                if (target != null) {
                    int cut = target.indexOf('?');
                    String address = cut >= 0 ? target.substring(0, cut) : target;
                    to.setText(address);
                    if (cut >= 0) {
                        String preset = queryValue(target.substring(cut + 1), "body");
                        if (preset != null) {
                            body.setText(preset);
                        }
                    }
                }
            }
        }
        if (body.getText().length() == 0) {
            body.requestFocus();
        }
    }

    /**
     * sms:/smsto: URIs are opaque, so parcel-style query values are parsed by
     * hand (Uri.getQueryParameter throws for non-hierarchical URIs).
     */
    private static String queryValue(String query, String key) {
        for (String pair : query.split("&")) {
            int eq = pair.indexOf('=');
            String name = eq >= 0 ? pair.substring(0, eq) : pair;
            if (key.equals(Uri.decode(name))) {
                return eq >= 0 ? Uri.decode(pair.substring(eq + 1)) : "";
            }
        }
        return null;
    }

    private void submit() {
        if (sending) {
            return;
        }
        String address = to.getText().toString().trim();
        String text = body.getText().toString();
        if (address.isEmpty()) {
            Toast.makeText(this, R.string.add_phone_number_first, Toast.LENGTH_SHORT).show();
            return;
        }
        if (text.trim().isEmpty()) {
            Toast.makeText(this, R.string.write_message_first, Toast.LENGTH_SHORT).show();
            return;
        }
        sending = true;
        send.setAlpha(0.6f);
        new Thread(() -> {
            try {
                SmsSender.send(this, address, text);
                runOnUiThread(() -> {
                    Toast.makeText(this, R.string.message_sent, Toast.LENGTH_SHORT).show();
                    finish();
                });
            } catch (RuntimeException e) {
                runOnUiThread(() -> {
                    sending = false;
                    send.setAlpha(1f);
                    Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        }, "sms-send").start();
    }
}
