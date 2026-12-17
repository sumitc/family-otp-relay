package com.familyrelay.local.sms;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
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
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import com.familyrelay.local.R;

import com.familyrelay.local.ContactCard;
import com.familyrelay.local.RelayNotifications;
import com.familyrelay.local.RelayStore;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.DateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;

/**
 * The OTP hub: codes found in received messages plus relay setup and state.
 * Codes stay read-only — a code is copied on tap and never deleted.
 */
public final class CodesActivity extends Activity {
    private final Handler main = new Handler(Looper.getMainLooper());
    private RelayStore store;
    private RelaySetup setup;
    private LinearLayout relayCard;
    private LinearLayout list;
    private TextView status;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(AppLocale.wrap(newBase));
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Tokens.apply(this);
        long started = SystemClock.uptimeMillis();
        Diagnostics.markProcessStart();
        store = new RelayStore((Context) this);
        setup = new RelaySetup(this, store, this::renderRelay);
        setContentView(build());
        renderRelay();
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
        title.setText(R.string.codes_and_forwarding);
        title.setTextSize(20);
        title.setTextColor(Tokens.TEXT);
        title.setTypeface(Typeface.create("sans-serif-medium", 0));
        bar.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView note = new TextView(this);
        note.setText(R.string.never_deleted);
        note.setTextSize(12);
        note.setTextColor(Tokens.TEXT_SECONDARY);
        bar.addView(note);
        root.addView(bar);

        View divider = new View(this);
        divider.setBackgroundColor(Tokens.OUTLINE);
        root.addView(divider, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1));

        relayCard = card();
        root.addView(relayCard);

        ScrollView scroll = new ScrollView(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        status = new TextView(this);
        status.setTextSize(14);
        status.setTextColor(Tokens.TEXT_SECONDARY);
        status.setGravity(Gravity.CENTER);
        status.setPadding(Tokens.dp(this, 24), Tokens.dp(this, 24),
                Tokens.dp(this, 24), Tokens.dp(this, 12));
        status.setText(R.string.loading_codes);
        content.addView(status);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        content.addView(list);
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return root;
    }

    private LinearLayout card() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(Tokens.dp(this, 16), Tokens.dp(this, 12),
                Tokens.dp(this, 16), Tokens.dp(this, 12));
        card.setBackground(Tokens.rounded(this, Tokens.PRIMARY_CONTAINER, 20));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.setMargins(Tokens.dp(this, 16), Tokens.dp(this, 12),
                Tokens.dp(this, 16), Tokens.dp(this, 8));
        card.setLayoutParams(params);
        return card;
    }

    private TextView line(String text, int size, int color, boolean medium) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(color);
        if (medium) {
            view.setTypeface(Typeface.create("sans-serif-medium", 0));
        }
        return view;
    }

    private TextView action(String label, boolean primary, Runnable run) {
        TextView view = line(label, 14, primary ? Tokens.ON_PRIMARY : Tokens.PRIMARY, true);
        view.setGravity(Gravity.CENTER);
        view.setBackground(Tokens.rounded(this,
                primary ? Tokens.PRIMARY : Tokens.PRIMARY_CONTAINER, 16));
        view.setPadding(Tokens.dp(this, 14), Tokens.dp(this, 12),
                Tokens.dp(this, 14), Tokens.dp(this, 12));
        view.setMinimumHeight(Tokens.dp(this, 48));
        view.setContentDescription(label);
        view.setOnClickListener(v -> run.run());
        return view;
    }

    private TextView glyph(String icon, String description, boolean primary, Runnable run) {
        TextView view = line(icon, 20, primary ? Tokens.ON_PRIMARY : Tokens.PRIMARY, true);
        view.setGravity(Gravity.CENTER);
        view.setBackground(Tokens.rounded(this,
                primary ? Tokens.PRIMARY : Tokens.PRIMARY_CONTAINER, 12));
        view.setMinimumWidth(Tokens.dp(this, 48));
        view.setMinimumHeight(Tokens.dp(this, 48));
        view.setContentDescription(description);
        view.setOnClickListener(v -> run.run());
        return view;
    }

    /** Rebuild the relay card from the current store state. */
    private void renderRelay() {
        relayCard.removeAllViews();
        ContactCard recipient = store.recipient();
        boolean ready = store.profile() != null && recipient != null;
        relayCard.addView(line(getString(store.enabled()
                ? R.string.forwarding_on : R.string.forwarding_paused),
                13, Tokens.PRIMARY, true));
        if (ready) {
            boolean showName = store.showNames();
            relayCard.addView(line(getString(R.string.to_recipient,
                    showName ? recipient.name : recipient.phone), 17, Tokens.TEXT, true));
            relayCard.addView(line(showName ? recipient.phone : getString(R.string.contact_name_hidden),
                    12, Tokens.TEXT_SECONDARY, false));
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.addView(action(getString(R.string.show_my_qr), false, setup::showQr),
                    new LinearLayout.LayoutParams(0, -2, 1f));
            if (store.enabled()) {
                row.addView(glyph("\u23F8", getString(R.string.pause_forwarding), false, () -> {
                    store.setEnabled(false);
                    RelayNotifications.refresh((Context) this);
                    renderRelay();
                }), new LinearLayout.LayoutParams(Tokens.dp(this, 48), Tokens.dp(this, 48)));
            } else {
                row.addView(glyph("\u25B6", getString(R.string.turn_on_forwarding), true, setup::requestEnable),
                        new LinearLayout.LayoutParams(Tokens.dp(this, 48), Tokens.dp(this, 48)));
            }
            relayCard.addView(row);
        } else if (store.profile() == null) {
            relayCard.addView(line(getString(R.string.next_create_your_qr), 16, Tokens.TEXT, true));
            relayCard.addView(action(getString(R.string.create_my_qr), true, setup::createProfile));
            relayCard.addView(action(getString(R.string.enter_number_instead), false, setup::editProfile));
        } else {
            relayCard.addView(line(getString(R.string.next_add_a_contact), 16, Tokens.TEXT, true));
            relayCard.addView(action(getString(R.string.scan_contact_qr), true, setup::scanQr));
            relayCard.addView(action(getString(R.string.pick_from_contacts), false, setup::pickContact));
            relayCard.addView(action(getString(R.string.paste_qr_text), false, setup::pasteQr));
        }
        if (!store.contacts().isEmpty()) {
            Switch names = new Switch(this);
            names.setText(R.string.show_contact_names);
            names.setTextColor(Tokens.TEXT);
            names.setChecked(store.showNames());
            names.setOnCheckedChangeListener((button, checked) -> {
                store.setShowNames(checked);
                renderRelay();
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
            params.topMargin = Tokens.dp(this, 8);
            relayCard.addView(names, params);
        }

        relayCard.addView(line(getString(R.string.otp_activity), 12, Tokens.TEXT_SECONDARY, true));
        JSONArray events = store.otpEvents();
        if (events.length() == 0) {
            relayCard.addView(line(getString(R.string.all_quiet_for_now), 13, Tokens.TEXT_SECONDARY, false));
        } else {
            try {
                int shown = Math.min(3, events.length());
                for (int i = events.length() - 1, n = 0; i >= 0 && n < shown; i--, n++) {
                    JSONObject event = events.getJSONObject(i);
                    String status = event.getString("status");
                    relayCard.addView(line(event.getString("source") + "  /  "
                            + DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                                    .format(new Date(event.getLong("time"))),
                            11, Tokens.TEXT_SECONDARY, false));
                    relayCard.addView(line(status, 13,
                            status.startsWith("Failed")
                                    ? (Tokens.dark ? 0xFFFF8A80 : 0xFFB3261E)
                                    : Tokens.PRIMARY, true));
                }
            } catch (JSONException ignored) {
                // Skip a malformed event; never show raw JSON in the UI.
            }
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        setup.onActivityResult(requestCode, resultCode, data);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        setup.onRequestPermissionsResult(requestCode, permissions, results);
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
        status.setText(message == null ? getString(R.string.no_codes_yet_short) : message);
    }

    private void render(List<SmsRepository.Code> codes) {
        list.removeAllViews();
        if (codes.isEmpty()) {
            showEmpty(getString(R.string.no_codes_yet));
            return;
        }
        status.setVisibility(View.GONE);
        Calendar now = Calendar.getInstance();
        long today = startOfDay(now);
        now.add(Calendar.DAY_OF_YEAR, -1);
        long yesterday = startOfDay(now);
        String section = null;
        for (SmsRepository.Code code : codes) {
            String label = getString(section(code.date, today, yesterday));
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
        copy.setText(R.string.copy);
        copy.setTextSize(13);
        copy.setTextColor(Tokens.PRIMARY);
        copy.setTypeface(Typeface.create("sans-serif-medium", 0));
        copy.setGravity(Gravity.CENTER);
        copy.setBackground(Tokens.rounded(this, Tokens.PRIMARY_CONTAINER, 16));
        copy.setPadding(Tokens.dp(this, 16), Tokens.dp(this, 12),
                Tokens.dp(this, 16), Tokens.dp(this, 12));
        copy.setMinimumHeight(Tokens.dp(this, 48));
        copy.setContentDescription(getString(R.string.copy_code_action, code.code));
        copy.setOnClickListener(v -> copy(code.code));
        row.addView(copy);

        row.setContentDescription(getString(R.string.copy_row_description,
                code.code, SmsRepository.title(code.address),
                SmsRepository.fullTime(code.date)));
        Accessibility.hideChildren(row);
        return row;
    }

    private void copy(String code) {
        ClipboardManager clipboard =
                (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText(
                getString(R.string.verification_code), code));
        }
        Toast.makeText(this, R.string.code_copied, Toast.LENGTH_SHORT).show();
    }

    private static long startOfDay(Calendar day) {
        Calendar copy = (Calendar) day.clone();
        copy.set(Calendar.HOUR_OF_DAY, 0);
        copy.set(Calendar.MINUTE, 0);
        copy.set(Calendar.SECOND, 0);
        copy.set(Calendar.MILLISECOND, 0);
        return copy.getTimeInMillis();
    }

    static int section(long date, long today, long yesterday) {
        if (date >= today) {
            return R.string.today;
        }
        return date >= yesterday ? R.string.yesterday : R.string.earlier;
    }
}
