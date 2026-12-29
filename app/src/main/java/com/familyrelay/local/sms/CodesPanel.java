package com.familyrelay.local.sms;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.ContentObserver;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.provider.Telephony;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.familyrelay.local.ContactCard;
import com.familyrelay.local.OtpDetector;
import com.familyrelay.local.R;
import com.familyrelay.local.RelayNotifications;
import com.familyrelay.local.RelayStore;

import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * Codes filter content hosted inside InboxActivity so Codes behaves like any
 * other home filter bubble. Keeps the auto-forwarding workflow and code rows
 * in one place and leaves every OTP message in the system provider.
 */
final class CodesPanel {
    private static final long CACHE_TTL_MS = 120000L;
    private static List<SmsRepository.Code> cache;
    private static long cacheAt;

    private final Activity activity;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final RelayStore store;
    private final RelaySetup setup;
    private final LinearLayout root;
    private final LinearLayout relaySection;
    private final ScrollView scroll;
    private final LinearLayout list;
    private final TextView status;

    private List<SmsRepository.Code> currentCodes;
    private String query = "";
    private boolean focusNewest;
    private boolean scrollToTop;
    private String highlightCode;
    private boolean started;
    private int loadGeneration;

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

    CodesPanel(Activity activity) {
        this.activity = activity;
        store = new RelayStore(activity);
        setup = new RelaySetup(activity, store, this::renderRelay);

        root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Tokens.BACKGROUND);

        relaySection = new LinearLayout(activity);
        relaySection.setOrientation(LinearLayout.VERTICAL);
        relaySection.setPadding(Tokens.dp(activity, 16), Tokens.dp(activity, 4),
                Tokens.dp(activity, 16), Tokens.dp(activity, 8));
        root.addView(relaySection);

        View divider = new View(activity);
        divider.setBackgroundColor(Tokens.OUTLINE);
        root.addView(divider, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Tokens.dp(activity, 1)));

        scroll = new ScrollView(activity);
        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        status = new TextView(activity);
        status.setTextSize(14);
        status.setTextColor(Tokens.TEXT_SECONDARY);
        status.setGravity(Gravity.CENTER);
        status.setPadding(Tokens.dp(activity, 24), Tokens.dp(activity, 24),
                Tokens.dp(activity, 24), Tokens.dp(activity, 12));
        status.setText(R.string.loading_codes);
        content.addView(status);
        list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        content.addView(list);
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
    }

    View view() {
        return root;
    }

    void setFocusNewest(boolean focus) {
        focusNewest = focus;
        if (focus) {
            highlightCode = null;
            scrollToTop = true;
        }
    }

    void setQuery(String rawQuery) {
        String next = rawQuery == null ? ""
                : rawQuery.trim().toLowerCase(Locale.getDefault());
        if (!next.equals(query)) {
            query = next;
            if (!next.isEmpty()) {
                highlightCode = null;
            }
            if (currentCodes != null) {
                render(currentCodes);
            }
        }
    }

    /** Observers live for the hosting Activity's STARTED lifetime. */
    void start() {
        if (started) {
            return;
        }
        started = true;
        activity.getContentResolver().registerContentObserver(
                Telephony.Sms.CONTENT_URI, true, smsObserver);
        store.registerListener(storeListener);
    }

    /** Called on resume and when the Codes bubble is selected. */
    void loadFresh() {
        renderRelay();
        load(true);
    }

    void stop() {
        if (!started) {
            return;
        }
        started = false;
        activity.getContentResolver().unregisterContentObserver(smsObserver);
        store.unregisterListener(storeListener);
        main.removeCallbacks(reload);
    }

    boolean onActivityResult(int requestCode, int resultCode, Intent data) {
        return setup.onActivityResult(requestCode, resultCode, data);
    }

    void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        setup.onRequestPermissionsResult(requestCode, permissions, results);
    }

    /**
     * Auto-forwarding header with fixed component guardrails:
     * - No recipient yet (new or reset setup): Set up auto-forwarding ->
     *   1. Scan their QR (one Tokens.primaryButton) -> 2. Turn on forwarding
     *   on this phone (Switch) -> Show my QR text link.
     * - Recipient already chosen (all existing setup users, and new users once
     *   their first QR is authorized): Auto-forwarding + More settings link,
     *   Sending codes to <name>, plain state label + Switch, Show my QR link.
     *   Never shows numbered onboarding steps to someone already set up.
     */
    void renderRelay() {
        relaySection.removeAllViews();
        ContactCard recipient = store.recipient();
        boolean on = store.enabled();

        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = OtpWorkspace.text(activity, activity.getString(recipient != null
                ? R.string.auto_forwarding : R.string.set_up_auto_forwarding),
                16, Tokens.TEXT, true);
        title.setMaxLines(2);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        if (!store.contacts().isEmpty()) {
            TextView settings = Tokens.textLink(activity,
                    activity.getString(R.string.more_settings),
                    v -> activity.startActivity(RelaySettingsActivity.intent(activity)));
            header.addView(settings, new LinearLayout.LayoutParams(-2, -2));
        }
        relaySection.addView(header);

        if (recipient == null) {
            TextView direction = OtpWorkspace.text(activity,
                    activity.getString(R.string.forward_direction_hint),
                    13, Tokens.TEXT_SECONDARY, false);
            direction.setMaxLines(2);
            relaySection.addView(direction);

            TextView step1Label = OtpWorkspace.text(activity,
                    activity.getString(R.string.step_scan_qr), 14, Tokens.TEXT, true);
            step1Label.setMaxLines(2);
            LinearLayout.LayoutParams step1Params = new LinearLayout.LayoutParams(-1, -2);
            step1Params.topMargin = Tokens.dp(activity, 8);
            relaySection.addView(step1Label, step1Params);

            TextView scan = Tokens.primaryButton(activity,
                    activity.getString(R.string.scan_their_qr), v -> setup.scanQr());
            LinearLayout.LayoutParams scanParams = new LinearLayout.LayoutParams(-1, -2);
            scanParams.topMargin = Tokens.dp(activity, 6);
            relaySection.addView(scan, scanParams);
        } else {
            String name = store.showNames() ? recipient.name : recipient.phone;
            TextView to = OtpWorkspace.text(activity,
                    activity.getString(R.string.sending_to_recipient, name), 14,
                    Tokens.TEXT, false);
            to.setMaxLines(2);
            LinearLayout.LayoutParams toParams = new LinearLayout.LayoutParams(-1, -2);
            toParams.topMargin = Tokens.dp(activity, 6);
            relaySection.addView(to, toParams);
        }

        // Standard Switch: numbered step prompt only before recipient exists.
        LinearLayout step2 = new LinearLayout(activity);
        step2.setOrientation(LinearLayout.HORIZONTAL);
        step2.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout step2Text = new LinearLayout(activity);
        step2Text.setOrientation(LinearLayout.VERTICAL);
        if (recipient == null) {
            TextView step2Label = OtpWorkspace.text(activity,
                    activity.getString(R.string.step_turn_on), 14, Tokens.TEXT, true);
            step2Label.setMaxLines(2);
            step2Text.addView(step2Label);
        }
        int stateRes = on ? R.string.forwarding_on
                : (recipient == null ? R.string.forwarding_off : R.string.forwarding_paused);
        TextView stateLabel = OtpWorkspace.text(activity, activity.getString(stateRes),
                recipient == null ? 12 : 14,
                on ? Tokens.SUCCESS : Tokens.TEXT_SECONDARY, false);
        stateLabel.setMaxLines(2);
        step2Text.addView(stateLabel);
        step2.addView(step2Text, new LinearLayout.LayoutParams(0, -2, 1f));

        android.widget.Switch toggle = new android.widget.Switch(activity);
        toggle.setChecked(on);
        toggle.setMinHeight(Tokens.dp(activity, 48));
        toggle.setMinWidth(Tokens.dp(activity, 48));
        toggle.setShowText(false);
        toggle.setText("");
        toggle.setContentDescription(activity.getString(on ? R.string.pause_forwarding
                : R.string.turn_on_forwarding_action));
        toggle.setOnCheckedChangeListener((button, checked) -> {
            if (checked == store.enabled()) {
                return;
            }
            if (!checked) {
                store.setEnabled(false);
                RelayNotifications.refresh(activity);
                renderRelay();
            } else {
                button.setChecked(false);
                if (store.recipient() == null) {
                    Toast.makeText(activity, R.string.scan_qr_first, Toast.LENGTH_SHORT).show();
                    return;
                }
                setup.requestEnable();
            }
        });
        step2.addView(toggle, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout.LayoutParams step2Params = new LinearLayout.LayoutParams(-1, -2);
        step2Params.topMargin = Tokens.dp(activity, 8);
        relaySection.addView(step2, step2Params);

        // Secondary receiving path is a blue text link, never a button box.
        TextView showQr = Tokens.textLink(activity,
                activity.getString(R.string.show_my_qr_receive),
                v -> setup.showOrCreateQr());
        LinearLayout.LayoutParams qrParams = new LinearLayout.LayoutParams(-2, -2);
        qrParams.topMargin = Tokens.dp(activity, 4);
        relaySection.addView(showQr, qrParams);

        if (currentCodes != null) {
            render(currentCodes);
        }
    }

    private void load(boolean force) {
        final int generation = ++loadGeneration;
        long now = System.currentTimeMillis();
        if (!force && cache != null && now - cacheAt < CACHE_TTL_MS) {
            render(cache);
            refreshSilently(generation);
            return;
        }
        if (cache != null) {
            render(cache);
        }
        new Thread(() -> {
            List<SmsRepository.Code> codes;
            try {
                codes = SmsRepository.codes(activity, 200);
            } catch (RuntimeException e) {
                main.post(() -> {
                    if (generation == loadGeneration
                            && (cache == null || cache.isEmpty())) {
                        showEmpty(e.getMessage());
                    }
                });
                return;
            }
            main.post(() -> {
                if (generation != loadGeneration) {
                    return;
                }
                cache = codes;
                cacheAt = System.currentTimeMillis();
                if (focusNewest) {
                    highlightCode = codes.isEmpty() ? null : codes.get(0).code;
                    focusNewest = false;
                    scrollToTop = true;
                }
                render(codes);
            });
        }, "codes-load").start();
    }

    private void refreshSilently(int generation) {
        new Thread(() -> {
            try {
                List<SmsRepository.Code> codes = SmsRepository.codes(activity, 200);
                main.post(() -> {
                    if (generation != loadGeneration) {
                        return;
                    }
                    cache = codes;
                    cacheAt = System.currentTimeMillis();
                    render(codes);
                });
            } catch (RuntimeException ignored) {
                // Cached rows stay on screen.
            }
        }, "codes-refresh").start();
    }

    private void showEmpty(String message) {
        list.removeAllViews();
        status.setVisibility(View.VISIBLE);
        status.setText(message == null ? activity.getString(R.string.no_codes_yet_short) : message);
    }

    private List<SmsRepository.Code> filtered(List<SmsRepository.Code> codes) {
        if (query.isEmpty()) {
            return codes;
        }
        List<SmsRepository.Code> out = new java.util.ArrayList<>();
        for (SmsRepository.Code code : codes) {
            String title = SmsRepository.title(code.address);
            if (code.code.toLowerCase(Locale.getDefault()).contains(query)
                    || code.body.toLowerCase(Locale.getDefault()).contains(query)
                    || code.address.toLowerCase(Locale.getDefault()).contains(query)
                    || (title != null && title.toLowerCase(Locale.getDefault()).contains(query))) {
                out.add(code);
            }
        }
        return out;
    }

    private void render(List<SmsRepository.Code> allCodes) {
        currentCodes = allCodes;
        list.removeAllViews();
        List<SmsRepository.Code> codes = filtered(allCodes);
        if (codes.isEmpty()) {
            showEmpty(activity.getString(query.isEmpty()
                    ? R.string.no_codes_yet : R.string.nothing_matches_filter));
            return;
        }
        status.setVisibility(View.GONE);
        boolean highlight = highlightCode != null;
        if (scrollToTop) {
            scrollToTop = false;
            scroll.post(() -> scroll.scrollTo(0, 0));
        }
        Calendar now = Calendar.getInstance();
        long today = startOfDay(now);
        now.add(Calendar.DAY_OF_YEAR, -1);
        long yesterday = startOfDay(now);
        String section = null;
        boolean firstRow = true;
        for (SmsRepository.Code code : codes) {
            String label = activity.getString(CodesActivity.section(code.date, today, yesterday));
            if (!label.equals(section)) {
                section = label;
                list.addView(header(label));
            }
            boolean primaryCopy = highlight && firstRow
                    && highlightCode.equals(code.code);
            list.addView(row(code, primaryCopy));
            firstRow = false;
        }
    }

    private TextView header(String label) {
        TextView header = new TextView(activity);
        header.setText(label);
        header.setTextSize(12);
        header.setTextColor(Tokens.TEXT_SECONDARY);
        header.setTypeface(Typeface.create("sans-serif-medium", 0));
        header.setPadding(Tokens.dp(activity, 16), Tokens.dp(activity, 16),
                Tokens.dp(activity, 16), Tokens.dp(activity, 6));
        return header;
    }

    private View row(SmsRepository.Code code, boolean primaryCopy) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Tokens.dp(activity, 16), Tokens.dp(activity, 10),
                Tokens.dp(activity, 16), Tokens.dp(activity, 10));
        row.setMinimumHeight(Tokens.dp(activity, 48));

        LinearLayout middle = new LinearLayout(activity);
        middle.setOrientation(LinearLayout.VERTICAL);
        TextView value = new TextView(activity);
        value.setText(code.code);
        value.setTextSize(22);
        value.setTextColor(Tokens.PRIMARY);
        value.setTypeface(Typeface.create("sans-serif-medium", 0));
        middle.addView(value);
        TextView from = new TextView(activity);
        from.setText(SmsRepository.title(code.address) + " · "
                + SmsRepository.time(code.date));
        from.setTextSize(13);
        from.setTextColor(Tokens.TEXT_SECONDARY);
        from.setPadding(0, Tokens.dp(activity, 2), 0, 0);
        middle.addView(from);
        OtpWorkspace.CodeState relay = OtpWorkspace.state(activity, store,
                code.code, code.address, code.date);
        if (relay != null) {
            TextView flag = OtpWorkspace.text(activity, relay.label, 11,
                    relay.failed ? (Tokens.dark ? 0xFFFF8A80 : 0xFFB3261E)
                            : Tokens.SUCCESS, false);
            flag.setPadding(0, Tokens.dp(activity, 2), 0, 0);
            flag.setMaxLines(2);
            middle.addView(flag);
        }
        row.addView(middle, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        row.addView(OtpWorkspace.copyButton(activity, code.code, primaryCopy,
                v -> copy(code.code)));

        row.setOnClickListener(v -> openMessage(code));
        row.setContentDescription(activity.getString(R.string.copy_row_description,
                code.code, SmsRepository.title(code.address),
                SmsRepository.fullTime(code.date))
                + (relay == null ? "" : ", " + relay.label)
                + ". " + activity.getString(R.string.open_message));
        return row;
    }

    private void openMessage(SmsRepository.Code code) {
        OtpWorkspace.CodeState relay = OtpWorkspace.state(activity, store,
                code.code, code.address, code.date);
        if (relay != null && relay.relayed && relay.recipient != null) {
            String forwarded = OtpDetector.RELAY_PREFIX + "\nFrom: "
                    + code.address + "\n" + code.body;
            OtpWorkspace.showRelayMessage(activity, relay.label, forwarded,
                    () -> openConversation(relay.recipient));
            return;
        }
        if (code.threadId <= 0) {
            Toast.makeText(activity, R.string.conversation_not_found, Toast.LENGTH_SHORT).show();
            return;
        }
        activity.startActivity(ThreadActivity.intent(activity, code.threadId, code.address));
    }

    private void openConversation(String address) {
        long threadId = SmsRepository.threadIdFor(activity, address);
        activity.startActivity(ThreadActivity.intent(activity, threadId, address));
    }

    private void copy(String code) {
        ClipboardManager clipboard =
                (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText(
                    activity.getString(R.string.verification_code), code));
        }
        Toast.makeText(activity, R.string.code_copied, Toast.LENGTH_SHORT).show();
    }

    private static long startOfDay(Calendar day) {
        Calendar copy = (Calendar) day.clone();
        copy.set(Calendar.HOUR_OF_DAY, 0);
        copy.set(Calendar.MINUTE, 0);
        copy.set(Calendar.SECOND, 0);
        copy.set(Calendar.MILLISECOND, 0);
        return copy.getTimeInMillis();
    }
}
