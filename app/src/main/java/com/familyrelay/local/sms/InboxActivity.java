package com.familyrelay.local.sms;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.database.ContentObserver;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.provider.Telephony;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.familyrelay.local.R;
import com.familyrelay.local.UiProtection;
import com.familyrelay.local.sms.SmsRepository.Conversation;

import java.util.ArrayList;
import java.util.List;

/** Launcher and read-only inbox for Improm 2.0 (M0). */
public final class InboxActivity extends Activity {
    public static final String EXTRA_OPEN_CODES = "open_codes";
    private static final int ROLE_REQUEST = 100;
    private static final int NOTIFICATION_REQUEST = 200;
    private static final int CONTACTS_REQUEST = 300;

    private enum Filter {
        ALL, PERSONAL, TRANSACTIONS, CODES
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<Conversation> all = new ArrayList<>();
    private ConversationAdapter adapter;
    private CodesPanel codesPanel;
    private View codesView;
    private LinearLayout messenger;
    private LinearLayout gate;
    private LinearLayout chips;
    private LinearLayout notificationsCard;
    private TextView status;
    private TextView heading;
    private EditText search;
    private RecyclerView list;
    private Filter filter = Filter.ALL;
    private boolean archivedMode;
    private boolean relayOnlyMode;
    private boolean loading;
    private int loadGeneration;
    private final Runnable reload = this::load;
    private final ContentObserver observer = new ContentObserver(main) {
        @Override
        public void onChange(boolean selfChange) {
            main.removeCallbacks(reload);
            main.postDelayed(reload, 250L);
        }
    };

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
        if (com.familyrelay.local.BuildConfig.DEBUG) {
            DualSim.probe(this);
        }
        MessageNotifications.ensureChannels(this);
        setContentView(build());
        if (state != null && state.getString("inbox_filter") != null) {
            try {
                filter = Filter.valueOf(state.getString("inbox_filter"));
            } catch (IllegalArgumentException ignored) {
                filter = Filter.ALL;
            }
            relayOnlyMode = state.getBoolean("relay_only", false);
            buildChips();
        }
        handleIntent(getIntent());
        Diagnostics.record("inbox ready in "
                + (android.os.SystemClock.uptimeMillis() - started) + "ms");
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
        refresh();
        if (filter == Filter.CODES) {
            codesPanel.loadFresh();
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        outState.putString("inbox_filter", filter.name());
        outState.putBoolean("relay_only", relayOnlyMode);
        super.onSaveInstanceState(outState);
    }

    private void handleIntent(Intent intent) {
        if (intent == null || !intent.getBooleanExtra(EXTRA_OPEN_CODES, false)) {
            return;
        }
        filter = Filter.CODES;
        archivedMode = false;
        heading.setText(R.string.messages);
        if (!SmsRole.supported() || !SmsRole.isHeld(this)) {
            relayOnlyMode = true;
        }
        if (intent.getBooleanExtra("focus_newest", false)) {
            search.setText("");
        }
        codesPanel.setFocusNewest(intent.getBooleanExtra("focus_newest", false));
        buildChips();
        applyFilter();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
        if (filter == Filter.CODES) {
            codesPanel.loadFresh();
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        getContentResolver().registerContentObserver(
                Telephony.Sms.CONTENT_URI, true, observer);
        codesPanel.start();
    }

    @Override
    protected void onStop() {
        codesPanel.stop();
        getContentResolver().unregisterContentObserver(observer);
        main.removeCallbacks(reload);
        super.onStop();
    }

    private View build() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Tokens.BACKGROUND);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            Tokens.applyInsets(view, insets);
            return insets;
        });

        gate = new LinearLayout(this);
        gate.setOrientation(LinearLayout.VERTICAL);
        root.addView(gate, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        messenger = new LinearLayout(this);
        messenger.setOrientation(LinearLayout.VERTICAL);
        messenger.setVisibility(View.GONE);
        root.addView(messenger, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        messenger.addView(appBar());
        notificationsCard = notificationCard();
        messenger.addView(notificationsCard);

        search = new EditText(this);
        search.setHint(R.string.search_messages);
        search.setTextSize(15);
        search.setTextColor(Tokens.TEXT);
        search.setHintTextColor(Tokens.TEXT_SECONDARY);
        search.setSingleLine(true);
        search.setInputType(InputType.TYPE_CLASS_TEXT);
        search.setBackground(Tokens.rounded(this, Tokens.SURFACE_VARIANT, 24));
        search.setPadding(Tokens.dp(this, 16), 0, Tokens.dp(this, 16), 0);
        search.setMinHeight(Tokens.dp(this, 48));
        LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        searchParams.setMargins(Tokens.dp(this, 16), Tokens.dp(this, 4),
                Tokens.dp(this, 16), Tokens.dp(this, 8));
        messenger.addView(search, searchParams);
        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                applyFilter();
                main.removeCallbacks(reload);
                main.postDelayed(reload, 250L);
            }
        });

        chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        chips.setPadding(Tokens.dp(this, 12), 0, Tokens.dp(this, 12), 0);
        HorizontalScrollView chipScroll = new HorizontalScrollView(this);
        chipScroll.setHorizontalScrollBarEnabled(false);
        chipScroll.addView(chips);
        messenger.addView(chipScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        buildChips();

        adapter = new ConversationAdapter();
        FrameLayout body = new FrameLayout(this);
        list = new RecyclerView(this);
        list.setLayoutManager(new LinearLayoutManager(this));
        list.setAdapter(adapter);
        list.setClipToPadding(false);
        body.addView(list, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        codesPanel = new CodesPanel(this);
        codesView = codesPanel.view();
        codesView.setVisibility(View.GONE);
        body.addView(codesView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        messenger.addView(body, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        status = new TextView(this);
        status.setTextSize(14);
        status.setTextColor(Tokens.TEXT_SECONDARY);
        status.setGravity(Gravity.CENTER);
        status.setPadding(Tokens.dp(this, 24), Tokens.dp(this, 32),
                Tokens.dp(this, 24), Tokens.dp(this, 16));
        messenger.addView(status);
        return root;
    }

    private View appBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Tokens.dp(this, 16), 0, Tokens.dp(this, 4), 0);
        bar.setMinimumHeight(Tokens.dp(this, 56));
        bar.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        heading = new TextView(this);
        heading.setText(R.string.messages);
        heading.setTextSize(20);
        heading.setTextColor(Tokens.TEXT);
        heading.setTypeface(Typeface.create("sans-serif-medium", 0));
        heading.setOnLongClickListener(v -> {
            showDiagnostics();
            return true;
        });
        bar.addView(heading, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView compose = new TextView(this);
        compose.setText("+");
        compose.setTextSize(24);
        compose.setTextColor(Tokens.TEXT);
        compose.setGravity(Gravity.CENTER);
        compose.setContentDescription(getString(R.string.new_message));
        compose.setOnClickListener(v ->
                startActivity(new Intent(this, ComposeActivity.class)));
        bar.addView(compose, new LinearLayout.LayoutParams(
                Tokens.dp(this, 48), Tokens.dp(this, 48)));

        TextView overflow = new TextView(this);
        overflow.setText("\u22ee");
        overflow.setTextSize(22);
        overflow.setTextColor(Tokens.TEXT);
        overflow.setGravity(Gravity.CENTER);
        overflow.setContentDescription(getString(R.string.more_options));
        overflow.setOnClickListener(this::showMenu);
        bar.addView(overflow, new LinearLayout.LayoutParams(
                Tokens.dp(this, 48), Tokens.dp(this, 48)));
        return bar;
    }

    private LinearLayout notificationCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(Tokens.dp(this, 16), Tokens.dp(this, 8),
                Tokens.dp(this, 8), Tokens.dp(this, 8));
        card.setBackgroundColor(Tokens.PRIMARY_CONTAINER);
        card.setVisibility(View.GONE);
        TextView text = new TextView(this);
        text.setText(R.string.notifications_off_hint);
        text.setTextSize(13);
        text.setTextColor(Tokens.TEXT);
        card.addView(text, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView action = new TextView(this);
        action.setText(R.string.turn_on);
        action.setTextSize(13);
        action.setTextColor(Tokens.PRIMARY);
        action.setTypeface(Typeface.create("sans-serif-medium", 0));
        action.setPadding(Tokens.dp(this, 12), Tokens.dp(this, 12),
                Tokens.dp(this, 12), Tokens.dp(this, 12));
        action.setMinimumHeight(Tokens.dp(this, 48));
        action.setContentDescription(getString(R.string.turn_on_notifications));
        action.setOnClickListener(v -> requestNotifications());
        card.addView(action);
        return card;
    }

    private void refresh() {
        if (relayOnlyMode && filter == Filter.CODES) {
            gate.setVisibility(View.GONE);
            messenger.setVisibility(View.VISIBLE);
            notificationsCard.setVisibility(View.GONE);
            heading.setText(R.string.messages);
            applyFilter();
            return;
        }
        if (!SmsRole.supported()) {
            messenger.setVisibility(View.GONE);
            showGate(getString(R.string.messages_need_android_10),
                    getString(R.string.messages_need_android_10_body), null, true);
            return;
        }
        com.familyrelay.local.RelayStore store = new com.familyrelay.local.RelayStore(this);
        boolean held = SmsRole.isHeld(this);
        if (held) {
            store.setWasDefaultSms(true);
        }
        if (!held) {
            messenger.setVisibility(View.GONE);
            boolean lost = store.wasDefaultSms();
            String title = getString(lost ? R.string.improm_not_default_sms
                    : R.string.make_improm_default_sms);
            String body = getString(lost ? R.string.improm_not_default_sms_body
                    : R.string.make_improm_default_sms_body);
            showGate(title, body, getString(R.string.set_as_sms_app), false);
            return;
        }
        gate.setVisibility(View.GONE);
        messenger.setVisibility(View.VISIBLE);
        notificationsCard.setVisibility(notificationsMissing() ? View.VISIBLE : View.GONE);
        load();
    }

    private void showGate(String title, String body, String primary,
                          boolean relayOnly) {
        gate.removeAllViews();
        gate.setVisibility(View.VISIBLE);
        gate.setGravity(Gravity.CENTER_VERTICAL);
        gate.setPadding(Tokens.dp(this, 24), Tokens.dp(this, 24),
                Tokens.dp(this, 24), Tokens.dp(this, 24));

        TextView heading = new TextView(this);
        heading.setText(title);
        heading.setTextSize(24);
        heading.setTextColor(Tokens.TEXT);
        heading.setTypeface(Typeface.create("sans-serif-medium", 0));
        gate.addView(heading);

        TextView copy = new TextView(this);
        copy.setText(body);
        copy.setTextSize(15);
        copy.setTextColor(Tokens.TEXT_SECONDARY);
        copy.setLineSpacing(Tokens.dp(this, 3), 1f);
        copy.setPadding(0, Tokens.dp(this, 8), 0, Tokens.dp(this, 16));
        gate.addView(copy);

        if (primary != null) {
            TextView button = new TextView(this);
            button.setText(primary);
            button.setTextSize(15);
            button.setTextColor(Tokens.ON_PRIMARY);
            button.setTypeface(Typeface.create("sans-serif-medium", 0));
            button.setGravity(Gravity.CENTER);
            button.setBackground(Tokens.rounded(this, Tokens.PRIMARY, 24));
            button.setContentDescription(primary);
            button.setOnClickListener(v -> {
                try {
                    startActivityForResult(SmsRole.requestIntent(this), ROLE_REQUEST);
                } catch (RuntimeException e) {
                    new AlertDialog.Builder(this)
                            .setTitle(R.string.could_not_open_sms_picker)
                            .setMessage(R.string.open_sms_picker_message)
                            .setPositiveButton(R.string.open_settings, (d, w) ->
                                    startActivity(new Intent(Settings.ACTION_SETTINGS)))
                            .setNegativeButton(R.string.close, null)
                            .show();
                }
            });
            button.setMinimumHeight(Tokens.dp(this, 48));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            params.topMargin = Tokens.dp(this, 4);
            gate.addView(button, params);
        }

        TextView relay = new TextView(this);
        relay.setText(R.string.codes_and_forwarding);
        relay.setTextSize(15);
        relay.setTextColor(Tokens.PRIMARY);
        relay.setTypeface(Typeface.create("sans-serif-medium", 0));
        relay.setGravity(Gravity.CENTER);
        relay.setPadding(0, Tokens.dp(this, 14), 0, Tokens.dp(this, 14));
        relay.setMinimumHeight(Tokens.dp(this, 48));
        relay.setContentDescription(getString(R.string.codes_and_forwarding));
        relay.setOnClickListener(v -> {
            relayOnlyMode = true;
            filter = Filter.CODES;
            archivedMode = false;
            heading.setText(R.string.messages);
            gate.setVisibility(View.GONE);
            messenger.setVisibility(View.VISIBLE);
            notificationsCard.setVisibility(View.GONE);
            buildChips();
            applyFilter();
            codesPanel.loadFresh();
        });
        gate.addView(relay, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        if (relayOnly) {
            TextView note = new TextView(this);
            note.setText(R.string.relay_needs_sms_permission);
            note.setTextSize(12);
            note.setTextColor(Tokens.TEXT_SECONDARY);
            note.setGravity(Gravity.CENTER);
            gate.addView(note);
        }
    }

    private void buildChips() {
        chips.removeAllViews();
        addChip(getString(R.string.filter_all), Filter.ALL);
        addChip(getString(R.string.filter_personal), Filter.PERSONAL);
        addChip(getString(R.string.filter_transactions), Filter.TRANSACTIONS);
        addChip(getString(R.string.filter_codes), Filter.CODES);
    }

    private void addChip(String label, Filter value) {
        TextView chip = new TextView(this);
        chip.setText(label);
        chip.setTextSize(13);
        chip.setSingleLine(true);
        boolean selected = filter == value;
        chip.setTextColor(selected ? Tokens.PRIMARY : Tokens.TEXT_SECONDARY);
        chip.setTypeface(Typeface.create(
                selected ? "sans-serif-medium" : "sans-serif", 0));
        chip.setBackground(Tokens.rounded(this,
                selected ? Tokens.PRIMARY_CONTAINER : 0x00000000, 16));
        chip.setPadding(Tokens.dp(this, 12), Tokens.dp(this, 8),
                Tokens.dp(this, 12), Tokens.dp(this, 8));
        chip.setMinimumHeight(Tokens.dp(this, 48));
        chip.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.rightMargin = Tokens.dp(this, 4);
        chip.setOnClickListener(v -> {
            filter = value;
            archivedMode = false;
            heading.setText(R.string.messages);
            buildChips();
            if (relayOnlyMode && value != Filter.CODES) {
                relayOnlyMode = false;
                refresh();
                return;
            }
            applyFilter();
            if (value == Filter.CODES) {
                codesPanel.loadFresh();
            }
        });
        chips.addView(chip, params);
    }

    private static final long INBOX_CACHE_TTL_MS = 120000L;
    private static final List<Conversation> CACHE = new ArrayList<Conversation>();
    private static long cacheAt;
    private static boolean cacheArchived;

    private void load() {
        load(false);
    }

    private void load(boolean force) {
        if (filter == Filter.CODES) {
            applyFilter();
            return;
        }
        final String query = search == null ? "" : search.getText().toString().trim();
        boolean queryMode = !query.isEmpty();
        long now = System.currentTimeMillis();
        if (!force && !queryMode && !CACHE.isEmpty() && cacheArchived == archivedMode
                && now - cacheAt < INBOX_CACHE_TTL_MS) {
            all.clear();
            all.addAll(CACHE);
            status.setVisibility(View.GONE);
            applyFilter();
            refreshSilently();
            return;
        }
        final int generation = ++loadGeneration;
        loading = true;
        if (all.isEmpty()) {
            status.setVisibility(View.VISIBLE);
            status.setText(R.string.loading_messages);
        } else {
            // Keep cached rows visible; refresh in place.
            status.setVisibility(View.GONE);
        }
        new Thread(() -> {
            try {
                List<Conversation> loaded;
                if (archivedMode) {
                    loaded = query.isEmpty()
                            ? SmsRepository.conversations(this, 500, true)
                            : SmsRepository.search(this, query, 200, true);
                } else {
                    loaded = query.isEmpty()
                            ? SmsRepository.conversations(this, 500)
                            : SmsRepository.search(this, query, 200);
                }
                main.post(() -> {
                    if (generation != loadGeneration) {
                        return;
                    }
                    loading = false;
                    all.clear();
                    all.addAll(loaded);
                    if (!queryMode) {
                        CACHE.clear();
                        CACHE.addAll(loaded);
                        cacheAt = System.currentTimeMillis();
                        cacheArchived = archivedMode;
                    }
                    applyFilter();
                });
            } catch (RuntimeException e) {
                main.post(() -> {
                    if (generation != loadGeneration) {
                        return;
                    }
                    loading = false;
                    status.setVisibility(View.VISIBLE);
                    status.setText(e.getMessage());
                });
            }
        }, "inbox-load").start();
    }

    private void applyFilter() {
        if (filter == Filter.CODES) {
            codesView.setVisibility(View.VISIBLE);
            list.setVisibility(View.GONE);
            status.setVisibility(View.GONE);
            search.setHint(R.string.search_codes);
            codesPanel.setQuery(search.getText().toString());
            return;
        }
        codesView.setVisibility(View.GONE);
        list.setVisibility(View.VISIBLE);
        search.setHint(R.string.search_messages);
        String query = search.getText().toString().trim().toLowerCase(
                java.util.Locale.getDefault());
        List<Conversation> shown = new ArrayList<>();
        for (Conversation item : all) {
            if (filter == Filter.PERSONAL
                    && item.category != MessageClassifier.Category.PERSONAL) {
                continue;
            }
            if (filter == Filter.TRANSACTIONS
                    && item.category != MessageClassifier.Category.TRANSACTIONAL) {
                continue;
            }
            if (!query.isEmpty()
                    && !item.title.toLowerCase(java.util.Locale.getDefault())
                    .contains(query)
                    && !item.snippet.toLowerCase(java.util.Locale.getDefault())
                    .contains(query)) {
                continue;
            }
            shown.add(item);
        }
        adapter.set(shown);
        if (shown.isEmpty() && !loading) {
            status.setVisibility(View.VISIBLE);
            String typed = search.getText().toString().trim();
            if (!typed.isEmpty()) {
                status.setText(getString(R.string.no_messages_match, typed));
            } else if (!all.isEmpty()) {
                status.setText(R.string.nothing_matches_filter);
            } else if (archivedMode) {
                status.setText(R.string.no_archived_conversations);
            } else {
                status.setText(R.string.no_messages_yet);
            }
        } else {
            status.setVisibility(View.GONE);
        }
    }

    private void toggleCleanup() {
        if (Cleanup.enabled(this)) {
            Cleanup.setEnabled(this, false);
            Toast.makeText(this, R.string.automatic_cleanup_off, Toast.LENGTH_SHORT).show();
            return;
        }
        new Thread(() -> {
            List<Cleanup.Row> rows;
            try {
                rows = Cleanup.preview(this);
            } catch (RuntimeException e) {
                main.post(() -> Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show());
                return;
            }
            int count = rows.size();
            main.post(() -> new AlertDialog.Builder(this)
                    .setTitle(R.string.clean_up_old_promos)
                    .setMessage(getString(R.string.turn_on_weekly_cleanup, count))
                    .setNegativeButton(R.string.cancel, null)
                    .setPositiveButton(R.string.turn_on, (d, w) -> {
                        Cleanup.setEnabled(this, true);
                        runCleanup(rows);
                    })
                    .show());
        }, "cleanup-preview").start();
    }

    private void startCleanup() {
        new Thread(() -> {
            List<Cleanup.Row> rows;
            try {
                rows = Cleanup.preview(this);
            } catch (RuntimeException e) {
                main.post(() -> Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show());
                return;
            }
            main.post(() -> {
                if (rows.isEmpty()) {
                    Toast.makeText(this, R.string.no_old_promos,
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                new AlertDialog.Builder(this)
                        .setTitle(R.string.clean_up_old_promos)
                        .setMessage(getString(R.string.remove_old_promos_confirm, rows.size()))
                        .setNegativeButton(R.string.cancel, null)
                        .setPositiveButton(R.string.remove, (d, w) -> runCleanup(rows))
                        .show();
            });
        }, "cleanup-preview").start();
    }

    private void runCleanup(List<Cleanup.Row> rows) {
        if (rows.isEmpty()) {
            Toast.makeText(this, R.string.no_old_promos, Toast.LENGTH_SHORT).show();
            return;
        }
        new Thread(() -> {
            List<Cleanup.Row> removed;
            try {
                removed = Cleanup.delete(this, rows);
            } catch (RuntimeException e) {
                main.post(() -> Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show());
                return;
            }
            main.post(() -> {
                load(true);
                int count = removed.size();
                Toast.makeText(this, count == 0
                        ? getString(R.string.no_messages_removed)
                        : getString(R.string.removed_promos_short, count),
                        Toast.LENGTH_LONG).show();
                if (count > 0) {
                    new AlertDialog.Builder(this)
                            .setTitle(R.string.cleanup_done)
                            .setMessage(getString(R.string.removed_promos_long, count))
                            .setNegativeButton(R.string.keep_removed, null)
                            .setPositiveButton(R.string.undo, (d, w) -> undoCleanup(removed))
                            .show();
                }
            });
        }, "cleanup-run").start();
    }

    private void undoCleanup(List<Cleanup.Row> rows) {
        new Thread(() -> {
            Cleanup.restore(this, rows);
            main.post(() -> {
                load(true);
                Toast.makeText(this, R.string.messages_restored, Toast.LENGTH_SHORT).show();
            });
        }, "cleanup-undo").start();
    }

    private void showMenu(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add(getString(archivedMode
                ? R.string.inbox : R.string.archived));
        menu.getMenu().add(contactNamesLabel());
        menu.getMenu().add(getString(R.string.auto_download_pictures,
                getString(MmsPending.auto(this) ? R.string.on : R.string.off)));
        menu.getMenu().add(getString(R.string.auto_clean_promos,
                getString(Cleanup.enabled(this) ? R.string.on : R.string.off)));
        menu.getMenu().add(getString(R.string.clean_up_old_promos));
        menu.getMenu().add(getString(R.string.theme, AppTheme.label(this)));
        menu.getMenu().add(getString(R.string.language, AppLocale.label(this)));
        menu.getMenu().add(getString(R.string.about_improm));
        menu.setOnMenuItemClickListener(item -> {
            CharSequence title = item.getTitle();
            if (getString(R.string.archived).contentEquals(title)) {
                setArchivedMode(true);
                return true;
            }
            if (getString(R.string.inbox).contentEquals(title)) {
                setArchivedMode(false);
                return true;
            }
            if (contactNamesLabel().contentEquals(title)) {
                toggleContactNames();
                return true;
            }
            if (title != null && title.toString().startsWith(
                    getString(R.string.auto_download_pictures_prefix))) {
                MmsPending.setAuto(this, !MmsPending.auto(this));
                Toast.makeText(this, MmsPending.auto(this)
                        ? R.string.pictures_download_automatically
                        : R.string.pictures_wait_for_tap, Toast.LENGTH_SHORT).show();
                return true;
            }
            if (getString(R.string.clean_up_old_promos).contentEquals(title)) {
                startCleanup();
                return true;
            }
            if (title != null && title.toString().startsWith(
                    getString(R.string.auto_clean_promos_prefix))) {
                toggleCleanup();
                return true;
            }
            if (getString(R.string.theme, AppTheme.label(this)).contentEquals(title)) {
                showThemePicker();
                return true;
            }
            if (getString(R.string.language, AppLocale.label(this)).contentEquals(title)) {
                AppLocale.toggle(this);
                return true;
            }
            showAbout();
            return true;
        });
        menu.show();
    }

    private void showThemePicker() {
        final String[] values = {AppTheme.SYSTEM, AppTheme.LIGHT, AppTheme.DARK};
        String[] labels = {
                getString(R.string.theme_system),
                getString(R.string.theme_light),
                getString(R.string.theme_dark)
        };
        String current = AppTheme.get(this);
        int checked = 0;
        for (int i = 0; i < values.length; i++) {
            if (values[i].equals(current)) {
                checked = i;
                break;
            }
        }
        UiProtection.show(new android.app.AlertDialog.Builder(this)
                .setTitle(R.string.choose_theme)
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    if (which >= 0 && which < values.length) {
                        String next = values[which];
                        if (!next.equals(AppTheme.get(this))) {
                            AppLocale.setTheme(this, next);
                            d.dismiss();
                            recreate();
                            return;
                        }
                    }
                    d.dismiss();
                })
                .setNegativeButton(R.string.cancel, null)
                .create());
    }

    private String contactNamesLabel() {
        return getString(R.string.show_contact_names_state,
                getString(ContactNames.enabled(this) ? R.string.on : R.string.off));
    }

    /** Contacts are opt-in: the first tap explains why, then asks permission. */
    private void toggleContactNames() {
        if (!ContactNames.granted(this)) {
            UiProtection.show(new AlertDialog.Builder(this)
                    .setTitle(R.string.show_contact_names)
                    .setMessage(R.string.contact_names_prompt)
                    .setNegativeButton(R.string.cancel, null)
                    .setPositiveButton(R.string.continue_action, (dialog, which) ->
                            requestPermissions(
                                    new String[]{Manifest.permission.READ_CONTACTS},
                                    CONTACTS_REQUEST))
                    .create());
            return;
        }
        ContactNames.setEnabled(this, !ContactNames.enabled(this));
        load(true);
    }

    private void showAbout() {
        String version;
        try {
            version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            version = "";
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.about_title)
                .setMessage(getString(R.string.version_label, version))
                .setPositiveButton(R.string.close, null)
                .show();
    }

    private void showDiagnostics() {
        String text = String.join("\n", Diagnostics.recent(30));
        if (text.isEmpty()) {
            text = getString(R.string.no_events);
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.diagnostics)
                .setMessage(text)
                .setPositiveButton(R.string.close, null)
                .setNeutralButton(R.string.share, (d, w) -> {
                    Intent share = new Intent(Intent.ACTION_SEND)
                            .setType("text/plain")
                            .putExtra(Intent.EXTRA_TEXT, Diagnostics.export());
                    startActivity(Intent.createChooser(share, getString(R.string.share_diagnostics)));
                })
                .show();
    }

    private boolean notificationsMissing() {
        if (Build.VERSION.SDK_INT < 33) {
            return false;
        }
        return checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != 0;
    }

    private void requestNotifications() {
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},
                    NOTIFICATION_REQUEST);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (codesPanel != null) {
            codesPanel.onRequestPermissionsResult(requestCode, permissions, grantResults);
        }
        if (requestCode == NOTIFICATION_REQUEST) {
            notificationsCard.setVisibility(notificationsMissing() ? View.VISIBLE : View.GONE);
        }
        if (requestCode == CONTACTS_REQUEST) {
            if (ContactNames.granted(this)) {
                ContactNames.setEnabled(this, true);
                load(true);
                Toast.makeText(this, R.string.contact_names_on, Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, R.string.contact_names_denied, Toast.LENGTH_SHORT).show();
            }
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (codesPanel != null) {
            codesPanel.onActivityResult(requestCode, resultCode, data);
        }
        if (requestCode == ROLE_REQUEST) {
            if (SmsRole.isHeld(this)) {
                Diagnostics.record("SMS role granted");
                refresh();
            } else {
                Diagnostics.record("SMS role not granted");
            }
        }
    }

    private void open(Conversation conversation) {
        startActivity(ThreadActivity.intent(this, conversation.threadId,
                conversation.address));
    }

    private void setArchivedMode(boolean archived) {
        archivedMode = archived;
        filter = Filter.ALL;
        buildChips();
        heading.setText(archived ? R.string.archived : R.string.messages);
        load(true);
    }

    private void showActions(Conversation conversation) {
        String read = getString(conversation.unread > 0
                ? R.string.mark_read : R.string.mark_unread);
        String archive = getString(archivedMode ? R.string.unarchive : R.string.archive);
        boolean muted = ThreadPrefs.isMuted(this, conversation.threadId);
        String mute = getString(muted ? R.string.unmute : R.string.mute);
        new AlertDialog.Builder(this)
                .setTitle(SmsRepository.title(this, conversation.title))
                .setItems(new CharSequence[]{archive, read, mute,
                        getString(R.string.delete_conversation)},
                        (dialog, which) -> {
                    if (which == 0) {
                        toggleArchive(conversation);
                    } else if (which == 1) {
                        new Thread(() -> {
                            if (conversation.unread > 0) {
                                SmsRepository.markRead(this, conversation.threadId);
                            } else {
                                SmsRepository.markUnread(this, conversation.threadId);
                            }
                            main.post(this::load);
                        }, "thread-read").start();
                    } else if (which == 2) {
                        toggleMute(conversation, !muted);
                    } else {
                        confirmDelete(conversation);
                    }
                })
                .show();
    }

    private void toggleMute(Conversation conversation, boolean muted) {
        ThreadPrefs.setMuted(this, conversation.threadId, muted);
        if (muted) {
            MessageNotifications.clearThread(this, conversation.threadId);
        }
        Toast.makeText(this, muted
                ? R.string.conversation_muted_short : R.string.conversation_unmuted_short,
                Toast.LENGTH_SHORT).show();
        load(true);
    }

    private void toggleArchive(Conversation conversation) {
        boolean target = !archivedMode;
        new Thread(() -> {
            boolean done = SmsRepository.setArchived(
                    this, conversation.threadId, target);
            main.post(() -> {
                if (!done) {
                    Toast.makeText(this, target
                            ? R.string.archive_failed : R.string.inbox_failed,
                            Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(this, target
                            ? R.string.conversation_archived : R.string.moved_to_inbox,
                            Toast.LENGTH_SHORT).show();
                }
                load(true);
            });
        }, "thread-archive").start();
    }

    private void confirmDelete(Conversation conversation) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.delete_conversation_title)
                .setMessage(getString(R.string.delete_conversation_message,
                        SmsRepository.title(this, conversation.title)))
                .setPositiveButton(R.string.delete, (dialog, which) -> new Thread(() -> {
                    boolean removed = SmsRepository.deleteThread(this, conversation.threadId);
                    main.post(() -> {
                        if (!removed) {
                            Toast.makeText(this, R.string.conversation_not_deleted,
                                    Toast.LENGTH_LONG).show();
                        }
                        load(true);
                    });
                }, "thread-delete").start())
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void refreshSilently() {
        final boolean mode = archivedMode;
        final int generation = loadGeneration;
        new Thread(() -> {
            try {
                List<Conversation> loaded = SmsRepository.conversations(this, 500, mode);
                main.post(() -> {
                    if (generation != loadGeneration || archivedMode != mode) {
                        return;
                    }
                    if (search != null && !search.getText().toString().trim().isEmpty()) {
                        return;
                    }
                    CACHE.clear();
                    CACHE.addAll(loaded);
                    cacheAt = System.currentTimeMillis();
                    cacheArchived = mode;
                    if (!sameConversationList(all, loaded)) {
                        all.clear();
                        all.addAll(loaded);
                        applyFilter();
                    }
                });
            } catch (RuntimeException ignored) {
                // Cached rows stay on screen.
            }
        }, "inbox-refresh").start();
    }

    private static boolean sameConversationList(List<Conversation> a, List<Conversation> b) {
        if (a.size() != b.size()) {
            return false;
        }
        for (int i = 0; i < a.size(); i++) {
            Conversation x = a.get(i);
            Conversation y = b.get(i);
            if (x.threadId != y.threadId || x.date != y.date || x.unread != y.unread
                    || !String.valueOf(x.snippet).equals(String.valueOf(y.snippet))
                    || !String.valueOf(x.address).equals(String.valueOf(y.address))
                    || !String.valueOf(x.title).equals(String.valueOf(y.title))) {
                return false;
            }
        }
        return true;
    }

    private final class ConversationAdapter
            extends RecyclerView.Adapter<ConversationAdapter.Holder> {
        private final List<Conversation> items = new ArrayList<>();

        void set(List<Conversation> conversations) {
            items.clear();
            items.addAll(conversations);
            notifyDataSetChanged();
        }

        @Override
        public Holder onCreateViewHolder(ViewGroup parent, int viewType) {
            LinearLayout wrapper = new LinearLayout(InboxActivity.this);
            wrapper.setOrientation(LinearLayout.VERTICAL);
            return new Holder(wrapper);
        }

        @Override
        public void onBindViewHolder(Holder holder, int position) {
            holder.bind(items.get(position), position == items.size() - 1);
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        final class Holder extends RecyclerView.ViewHolder {
            private final LinearLayout wrapper;
            private final LinearLayout row;
            private final TextView avatar;
            private final TextView name;
            private final TextView snippet;
            private final TextView time;
            private final TextView unread;

            Holder(LinearLayout wrapper) {
                super(wrapper);
                this.wrapper = wrapper;
                row = new LinearLayout(InboxActivity.this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(Tokens.dp(InboxActivity.this, 16),
                        Tokens.dp(InboxActivity.this, 10),
                        Tokens.dp(InboxActivity.this, 16),
                        Tokens.dp(InboxActivity.this, 10));
                TypedValue ripple = new TypedValue();
                getTheme().resolveAttribute(android.R.attr.selectableItemBackground,
                        ripple, true);
                row.setBackgroundResource(ripple.resourceId);
                wrapper.addView(row, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, Tokens.dp(
                        InboxActivity.this, 72)));

                avatar = new TextView(InboxActivity.this);
                avatar.setTextSize(14);
                avatar.setTextColor(Tokens.PRIMARY);
                avatar.setTypeface(Typeface.create("sans-serif-medium", 0));
                avatar.setGravity(Gravity.CENTER);
                avatar.setBackground(Tokens.rounded(InboxActivity.this,
                        Tokens.PRIMARY_CONTAINER, 20));
                row.addView(avatar, new LinearLayout.LayoutParams(
                        Tokens.dp(InboxActivity.this, 40),
                        Tokens.dp(InboxActivity.this, 40)));

                LinearLayout middle = new LinearLayout(InboxActivity.this);
                middle.setOrientation(LinearLayout.VERTICAL);
                middle.setPadding(Tokens.dp(InboxActivity.this, 12), 0, 0, 0);
                name = new TextView(InboxActivity.this);
                name.setTextSize(16);
                name.setTextColor(Tokens.TEXT);
                name.setTypeface(Typeface.create("sans-serif-medium", 0));
                name.setSingleLine(true);
                middle.addView(name);
                snippet = new TextView(InboxActivity.this);
                snippet.setTextSize(14);
                snippet.setTextColor(Tokens.TEXT_SECONDARY);
                snippet.setSingleLine(true);
                snippet.setPadding(0, Tokens.dp(InboxActivity.this, 2), 0, 0);
                middle.addView(snippet);
                row.addView(middle, new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                LinearLayout right = new LinearLayout(InboxActivity.this);
                right.setOrientation(LinearLayout.VERTICAL);
                right.setGravity(Gravity.END);
                right.setPadding(Tokens.dp(InboxActivity.this, 8), 0, 0, 0);
                time = new TextView(InboxActivity.this);
                time.setTextSize(12);
                time.setTextColor(Tokens.TEXT_SECONDARY);
                time.setSingleLine(true);
                time.setMaxLines(1);
                time.setIncludeFontPadding(false);
                time.setGravity(Gravity.END);
                right.addView(time, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
                unread = new TextView(InboxActivity.this);
                unread.setTextSize(11);
                unread.setTextColor(Tokens.ON_PRIMARY);
                unread.setGravity(Gravity.CENTER);
                unread.setSingleLine(true);
                unread.setMaxLines(1);
                unread.setIncludeFontPadding(false);
                unread.setMinWidth(Tokens.dp(InboxActivity.this, 20));
                unread.setPadding(Tokens.dp(InboxActivity.this, 6), 0,
                        Tokens.dp(InboxActivity.this, 6), 0);
                unread.setBackground(Tokens.rounded(InboxActivity.this,
                        Tokens.PRIMARY, 10));
                LinearLayout.LayoutParams badge = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        Tokens.dp(InboxActivity.this, 20));
                badge.topMargin = Tokens.dp(InboxActivity.this, 4);
                badge.gravity = Gravity.END;
                right.addView(unread, badge);
                // Fixed width: a visible unread badge must never squeeze the
                // time column and clip HH:mm down to just the hour.
                row.addView(right, new LinearLayout.LayoutParams(
                        Tokens.dp(InboxActivity.this, 72),
                        ViewGroup.LayoutParams.WRAP_CONTENT));

                View divider = new View(InboxActivity.this);
                divider.setBackgroundColor(Tokens.OUTLINE);
                LinearLayout.LayoutParams line = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, 1);
                line.leftMargin = Tokens.dp(InboxActivity.this, 68);
                wrapper.addView(divider, line);
            }

            void bind(Conversation conversation, boolean last) {
                String title = conversation.title;
                boolean muted = ThreadPrefs.isMuted(
                        InboxActivity.this, conversation.threadId);
                avatar.setText(SmsRepository.initials(InboxActivity.this, title));
                name.setText(SmsRepository.title(InboxActivity.this, title));
                String shortSnippet = conversation.snippet.replace('\n', ' ');
                snippet.setText(muted ? getString(R.string.muted_prefix, shortSnippet) : shortSnippet);
                time.setText(SmsRepository.time(conversation.date));
                if (conversation.unread > 0) {
                    unread.setVisibility(View.VISIBLE);
                    unread.setText(conversation.unread > 99 ? "99+" :
                            Integer.toString(conversation.unread));
                } else {
                    unread.setVisibility(View.GONE);
                }
                row.setOnClickListener(v -> open(conversation));
                row.setOnLongClickListener(v -> {
                    showActions(conversation);
                    return true;
                });
                row.setContentDescription(SmsRepository.title(InboxActivity.this, title)
                        + (muted ? getString(R.string.row_muted_suffix) : "")
                        + ", " + conversation.snippet
                        + (conversation.unread > 0
                        ? ", " + conversation.unread
                                + getString(R.string.row_unread_suffix) : ""));
                Accessibility.hideChildren(row);
                wrapper.setPadding(0, 0, 0, last ? Tokens.dp(InboxActivity.this, 16) : 0);
            }
        }
    }
}
