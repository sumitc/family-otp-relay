package com.familyrelay.local.sms;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.ContentObserver;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Telephony;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.familyrelay.local.R;

import com.familyrelay.local.ContactCard;
import com.familyrelay.local.OtpDetector;
import com.familyrelay.local.RelayNotifications;
import com.familyrelay.local.RelayStore;

import java.util.Calendar;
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
    private LinearLayout secondaryRow;
    private LinearLayout list;
    private TextView status;
    private ScrollView scroll;
    private boolean focusNewest;
    private final Runnable reload = () -> {
        renderRelay();
        load(true);
    };
    private final ContentObserver smsObserver = new ContentObserver(main) {
        @Override
        public void onChange(boolean selfChange) {
            main.removeCallbacks(reload);
            main.postDelayed(reload, 250L);
        }
    };
    private final SharedPreferences.OnSharedPreferenceChangeListener storeListener =
            (prefs, key) -> {
                main.removeCallbacks(reload);
                main.postDelayed(reload, 150L);
            };

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(AppLocale.wrap(newBase));
    }

    /** Used by OTP notifications and the status notification. */
    static Intent intent(Context context) {
        return intent(context, false);
    }

    public static Intent intent(Context context, boolean newest) {
        Intent open = new Intent(context, CodesActivity.class);
        if (newest) {
            open.putExtra("focus_newest", true);
        }
        return open;
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Tokens.apply(this);
        long started = SystemClock.uptimeMillis();
        Diagnostics.markProcessStart();
        store = new RelayStore((Context) this);
        setup = new RelaySetup(this, store, this::renderRelay);
        focusNewest = getIntent().getBooleanExtra("focus_newest", false);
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
            Tokens.applyInsets(view, insets);
            return insets;
        });

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Tokens.dp(this, 4), Tokens.dp(this, 2),
                Tokens.dp(this, 16), Tokens.dp(this, 2));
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
        LinearLayout heading = new LinearLayout(this);
        heading.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(this);
        title.setText(R.string.codes_and_forwarding);
        title.setTextSize(20);
        title.setMaxLines(1);
        title.setTextColor(Tokens.TEXT);
        title.setTypeface(Typeface.create("sans-serif-medium", 0));
        heading.addView(title);
        TextView note = new TextView(this);
        note.setText(R.string.never_deleted);
        note.setTextSize(12);
        note.setTextColor(Tokens.TEXT_SECONDARY);
        note.setMaxLines(1);
        heading.addView(note);
        bar.addView(heading, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(bar);

        View divider = new View(this);
        divider.setBackgroundColor(Tokens.OUTLINE);
        root.addView(divider, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1));

        relayCard = card();
        root.addView(relayCard);

        scroll = new ScrollView(this);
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
        card.setPadding(Tokens.dp(this, 14), Tokens.dp(this, 10),
                Tokens.dp(this, 14), Tokens.dp(this, 10));
        card.setBackground(Tokens.rounded(this, Tokens.PRIMARY_CONTAINER, 16));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.setMargins(Tokens.dp(this, 12), Tokens.dp(this, 4),
                Tokens.dp(this, 12), Tokens.dp(this, 4));
        card.setLayoutParams(params);
        return card;
    }


    /** Rebuild the compact status strip from the current store state. */
    private void renderRelay() {
        relayCard.removeAllViews();
        ContactCard recipient = store.recipient();
        if (store.profile() == null || recipient == null) {
            relayCard.addView(OtpWorkspace.status(this,
                    getString(R.string.forwarding_off),
                    getString(R.string.setup_scan_hint),
                    getString(R.string.scan_contact_qr), true,
                    v -> setup.scanQr()));
            secondaryRow = new LinearLayout(this);
            secondaryRow.setOrientation(LinearLayout.HORIZONTAL);
            secondaryRow.setPadding(Tokens.dp(this, 4), 0, Tokens.dp(this, 4), 0);
            addSecondaryAction(R.string.show_my_qr, v -> setup.showOrCreateQr());
            addSecondaryAction(R.string.more_add_options, v -> setup.addContact());
            if (secondaryRow.getChildCount() > 0) {
                LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
                rowParams.topMargin = Tokens.dp(this, 2);
                relayCard.addView(secondaryRow, rowParams);
            }
            return;
        }

        // Line 1: forwarding status + toggle + settings.
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        boolean on = store.enabled();
        TextView label = OtpWorkspace.text(this, getString(R.string.forwarding) + " ", 14, Tokens.TEXT_SECONDARY, false);
        top.addView(label, new LinearLayout.LayoutParams(-2, -2));
        TextView toggle = OtpWorkspace.text(this,
                on ? getString(R.string.on) : getString(R.string.off),
                13, on ? Tokens.ON_PRIMARY : Tokens.PRIMARY, true);
        toggle.setMinHeight(Tokens.dp(this, 48));
        toggle.setMinWidth(Tokens.dp(this, 64));
        toggle.setGravity(Gravity.CENTER);
        toggle.setPadding(Tokens.dp(this, 12), Tokens.dp(this, 6),
                Tokens.dp(this, 12), Tokens.dp(this, 6));
        toggle.setBackground(Tokens.rounded(this, on ? Tokens.SUCCESS : Tokens.SURFACE, 14));
        toggle.setContentDescription(on ? getString(R.string.pause_forwarding) : getString(R.string.turn_on_forwarding_action));
        toggle.setOnClickListener(v -> {
            if (store.enabled()) {
                store.setEnabled(false);
                RelayNotifications.refresh((Context) this);
                renderRelay();
            } else {
                setup.requestEnable();
            }
        });
        top.addView(toggle, new LinearLayout.LayoutParams(-2, -2));

        View spacer = new View(this);
        top.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        TextView settings = OtpWorkspace.text(this, getString(R.string.more_settings), 13,
                Tokens.PRIMARY, false);
        settings.setMinHeight(Tokens.dp(this, 48));
        settings.setGravity(Gravity.CENTER_VERTICAL);
        settings.setPadding(Tokens.dp(this, 10), Tokens.dp(this, 6), 0, Tokens.dp(this, 6));
        settings.setOnClickListener(v -> startActivity(RelaySettingsActivity.intent(this)));
        top.addView(settings, new LinearLayout.LayoutParams(-2, -2));
        relayCard.addView(top);

        // Line 2: recipients as small chips; edit in More settings.
        android.widget.HorizontalScrollView peopleScroll = new android.widget.HorizontalScrollView(this);
        peopleScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout people = new LinearLayout(this);
        people.setOrientation(LinearLayout.HORIZONTAL);
        people.setGravity(Gravity.CENTER_VERTICAL);
        for (ContactCard contact : store.contacts()) {
            boolean selected = contact.phone.equals(recipient.phone);
            String name = store.showNames() ? contact.name : contact.phone;
            TextView chip = OtpWorkspace.text(this, name, 12,
                    selected ? Tokens.PRIMARY : Tokens.TEXT_SECONDARY, selected);
            chip.setMinHeight(Tokens.dp(this, 36));
            chip.setGravity(Gravity.CENTER_VERTICAL);
            chip.setPadding(Tokens.dp(this, 10), Tokens.dp(this, 4),
                    Tokens.dp(this, 10), Tokens.dp(this, 4));
            chip.setBackground(Tokens.rounded(this,
                    selected ? Tokens.PRIMARY_CONTAINER : Tokens.SURFACE, 14));
            chip.setOnClickListener(v -> {
                if (!contact.phone.equals(store.selectedPhone())) {
                    setup.selectContact(contact);
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.rightMargin = Tokens.dp(this, 6);
            people.addView(chip, lp);
        }
        peopleScroll.addView(people);
        LinearLayout.LayoutParams ps = new LinearLayout.LayoutParams(-1, -2);
        ps.topMargin = Tokens.dp(this, 2);
        relayCard.addView(peopleScroll, ps);
        if (currentCodes != null) {
            render(currentCodes);
        }
    }

    private void addSecondaryAction(int label, View.OnClickListener click) {
        TextView action = OtpWorkspace.text(this, getString(label), 13, Tokens.PRIMARY, true);
        action.setMinimumHeight(Tokens.dp(this, 48));
        action.setGravity(Gravity.CENTER);
        action.setPadding(Tokens.dp(this, 8), Tokens.dp(this, 4),
                Tokens.dp(this, 8), Tokens.dp(this, 4));
        action.setBackground(Tokens.rounded(this, Tokens.SURFACE, 12));
        action.setOnClickListener(click);
        if (secondaryRow.getChildCount() > 0) {
            View separator = new View(this);
            separator.setBackgroundColor(Tokens.OUTLINE);
            LinearLayout.LayoutParams separatorParams = new LinearLayout.LayoutParams(
                    Tokens.dp(this, 1), Tokens.dp(this, 28));
            separatorParams.gravity = android.view.Gravity.CENTER_VERTICAL;
            secondaryRow.addView(separator, separatorParams);
        }
        secondaryRow.addView(action, new LinearLayout.LayoutParams(0, -2, 1f));
    }

    @Override
    protected void onStart() {
        super.onStart();
        getContentResolver().registerContentObserver(
                Telephony.Sms.CONTENT_URI, true, smsObserver);
        store.registerListener(storeListener);
    }

    @Override
    protected void onStop() {
        getContentResolver().unregisterContentObserver(smsObserver);
        store.unregisterListener(storeListener);
        main.removeCallbacks(reload);
        super.onStop();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (store != null) {
            renderRelay();
            load(true);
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

    private static final long CACHE_TTL_MS = 120000L;
    private static List<SmsRepository.Code> cache;
    private static long cacheAt;
    private List<SmsRepository.Code> currentCodes;

    private void load() {
        load(false);
    }

    private void load(boolean force) {
        long now = System.currentTimeMillis();
        if (!force && cache != null && now - cacheAt < CACHE_TTL_MS) {
            render(cache);
            refreshSilently();
            return;
        }
        if (cache != null && !cache.isEmpty()) {
            // Show stale cache immediately, then refresh.
            render(cache);
        }
        new Thread(() -> {
            List<SmsRepository.Code> codes;
            try {
                codes = SmsRepository.codes(this, 200);
            } catch (RuntimeException e) {
                main.post(() -> {
                    if (cache == null || cache.isEmpty()) showEmpty(e.getMessage());
                });
                return;
            }
            main.post(() -> {
                cache = codes;
                cacheAt = System.currentTimeMillis();
                render(codes);
            });
        }, "codes-load").start();
    }

    private void refreshSilently() {
        new Thread(() -> {
            try {
                List<SmsRepository.Code> codes = SmsRepository.codes(this, 200);
                main.post(() -> {
                    cache = codes;
                    cacheAt = System.currentTimeMillis();
                    if (!isFinishing()) {
                        render(codes);
                    }
                });
            } catch (RuntimeException ignored) {
                // Cached rows stay on screen.
            }
        }, "codes-refresh").start();
    }

    private void showEmpty(String message) {
        list.removeAllViews();
        status.setVisibility(View.VISIBLE);
        status.setText(message == null ? getString(R.string.no_codes_yet_short) : message);
    }

    private void render(List<SmsRepository.Code> codes) {
        currentCodes = codes;
        list.removeAllViews();
        if (codes.isEmpty()) {
            showEmpty(getString(R.string.no_codes_yet));
            return;
        }
        status.setVisibility(View.GONE);
        boolean highlight = focusNewest;
        focusNewest = false;
        if (highlight) {
            scroll.post(() -> scroll.scrollTo(0, 0));
        }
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
            list.addView(row(code, highlight && list.getChildCount() == 0));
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

    private View row(SmsRepository.Code code, boolean primaryCopy) {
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
        OtpWorkspace.CodeState relay = OtpWorkspace.state(this, store,
                code.code, code.address, code.date);
        if (relay != null) {
            TextView flag = OtpWorkspace.text(this, relay.label, 11,
                    relay.failed ? (Tokens.dark ? 0xFFFF8A80 : 0xFFB3261E)
                            : Tokens.SUCCESS, false);
            flag.setPadding(0, Tokens.dp(this, 2), 0, 0);
            middle.addView(flag);
        }
        row.addView(middle, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        row.addView(OtpWorkspace.copyButton(this, code.code, primaryCopy,
                v -> copy(code.code)));

        row.setOnClickListener(v -> openMessage(code));
        row.setContentDescription(getString(R.string.copy_row_description,
                code.code, SmsRepository.title(code.address),
                SmsRepository.fullTime(code.date))
                + (relay == null ? "" : ", " + relay.label)
                + ". " + getString(R.string.open_message));
        // Keep copy chip reachable for TalkBack; row itself opens the thread.
        return row;
    }

    private void openMessage(SmsRepository.Code code) {
        OtpWorkspace.CodeState relay = OtpWorkspace.state(this, store,
                code.code, code.address, code.date);
        if (relay != null && relay.relayed && relay.recipient != null) {
            // Show the exact [Family Relay] SMS so the sender can confirm it.
            String forwarded = OtpDetector.RELAY_PREFIX + "\nFrom: "
                    + code.address + "\n" + code.body;
            OtpWorkspace.showRelayMessage(this, relay.label, forwarded,
                    () -> openConversation(relay.recipient));
            return;
        }
        if (code.threadId <= 0) {
            Toast.makeText(this, R.string.conversation_not_found, Toast.LENGTH_SHORT).show();
            return;
        }
        startActivity(ThreadActivity.intent(this, code.threadId, code.address));
    }

    private void openConversation(String address) {
        long threadId = SmsRepository.threadIdFor(this, address);
        startActivity(ThreadActivity.intent(this, threadId, address));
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
