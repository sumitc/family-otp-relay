package com.familyrelay.local.sms;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.database.ContentObserver;
import android.graphics.Insets;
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
import android.view.WindowInsets;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.familyrelay.local.MainActivity;
import com.familyrelay.local.sms.SmsRepository.Conversation;

import java.util.ArrayList;
import java.util.List;

/** Launcher and read-only inbox for Improm 2.0 (M0). */
public final class InboxActivity extends Activity {
    private static final int ROLE_REQUEST = 100;
    private static final int NOTIFICATION_REQUEST = 200;

    private enum Filter {
        ALL, PERSONAL, TRANSACTIONS, CODES
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<Conversation> all = new ArrayList<>();
    private ConversationAdapter adapter;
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
        Diagnostics.record("inbox ready in "
                + (android.os.SystemClock.uptimeMillis() - started) + "ms");
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    @Override
    protected void onStart() {
        super.onStart();
        getContentResolver().registerContentObserver(
                Telephony.Sms.CONTENT_URI, true, observer);
    }

    @Override
    protected void onStop() {
        getContentResolver().unregisterContentObserver(observer);
        main.removeCallbacks(reload);
        super.onStop();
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
        search.setHint("Search messages");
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
        list = new RecyclerView(this);
        list.setLayoutManager(new LinearLayoutManager(this));
        list.setAdapter(adapter);
        list.setClipToPadding(false);
        messenger.addView(list, new LinearLayout.LayoutParams(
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
        heading.setText("Messages");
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
        compose.setContentDescription("New message");
        compose.setOnClickListener(v ->
                startActivity(new Intent(this, ComposeActivity.class)));
        bar.addView(compose, new LinearLayout.LayoutParams(
                Tokens.dp(this, 48), Tokens.dp(this, 48)));

        TextView overflow = new TextView(this);
        overflow.setText("\u22ee");
        overflow.setTextSize(22);
        overflow.setTextColor(Tokens.TEXT);
        overflow.setGravity(Gravity.CENTER);
        overflow.setContentDescription("More options");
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
        text.setText("Notifications are off. Codes and messages stay unseen.");
        text.setTextSize(13);
        text.setTextColor(Tokens.TEXT);
        card.addView(text, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView action = new TextView(this);
        action.setText("Turn on");
        action.setTextSize(13);
        action.setTextColor(Tokens.PRIMARY);
        action.setTypeface(Typeface.create("sans-serif-medium", 0));
        action.setPadding(Tokens.dp(this, 12), Tokens.dp(this, 12),
                Tokens.dp(this, 12), Tokens.dp(this, 12));
        action.setMinimumHeight(Tokens.dp(this, 48));
        action.setContentDescription("Turn on notifications");
        action.setOnClickListener(v -> requestNotifications());
        card.addView(action);
        return card;
    }

    private void refresh() {
        if (!SmsRole.supported()) {
            messenger.setVisibility(View.GONE);
            showGate("Messages need Android 10",
                    "This Android version cannot hand Improm the SMS role. "
                            + "Your relay still works.",
                    null, true);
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
            String title = lost ? "Improm is not your SMS app" : "Make Improm your SMS app";
            String body = lost
                    ? "Messages that arrived while another app was the default SMS app may be missing here. "
                    + "Set Improm as default again to store new messages and keep the relay working."
                    : "Then messages open here and the relay keeps working. "
                    + "SMS and picture messages stay on this phone.";
            showGate(title, body, "Set as SMS app", false);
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
                            .setTitle("Could not open the SMS picker")
                            .setMessage("Open Android Settings, then Default apps, then SMS app.")
                            .setPositiveButton("Open settings", (d, w) ->
                                    startActivity(new Intent(Settings.ACTION_SETTINGS)))
                            .setNegativeButton("Close", null)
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
        relay.setText("Open relay settings");
        relay.setTextSize(15);
        relay.setTextColor(Tokens.PRIMARY);
        relay.setTypeface(Typeface.create("sans-serif-medium", 0));
        relay.setGravity(Gravity.CENTER);
        relay.setPadding(0, Tokens.dp(this, 14), 0, Tokens.dp(this, 14));
        relay.setMinimumHeight(Tokens.dp(this, 48));
        relay.setContentDescription("Open relay settings");
        relay.setOnClickListener(v ->
                startActivity(new Intent(this, MainActivity.class)));
        gate.addView(relay, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        if (relayOnly) {
            TextView note = new TextView(this);
            note.setText("The relay needs SMS permission but not the SMS role.");
            note.setTextSize(12);
            note.setTextColor(Tokens.TEXT_SECONDARY);
            note.setGravity(Gravity.CENTER);
            gate.addView(note);
        }
    }

    private void buildChips() {
        chips.removeAllViews();
        addChip("All", Filter.ALL);
        addChip("Personal", Filter.PERSONAL);
        addChip("Transactions", Filter.TRANSACTIONS);
        addChip("Codes", Filter.CODES);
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
            if (value == Filter.CODES) {
                startActivity(new Intent(this, CodesActivity.class));
                return;
            }
            filter = value;
            buildChips();
            applyFilter();
        });
        chips.addView(chip, params);
    }

    private void load() {
        final String query = search == null ? "" : search.getText().toString().trim();
        final int generation = ++loadGeneration;
        loading = true;
        status.setVisibility(View.VISIBLE);
        status.setText("Loading messages\u2026");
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
            if (filter == Filter.CODES && !item.otp) {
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
                status.setText("No messages match \u201c" + typed + "\u201d.");
            } else if (!all.isEmpty()) {
                status.setText("Nothing matches this filter.");
            } else if (archivedMode) {
                status.setText("No archived conversations.");
            } else {
                status.setText("No messages yet. New SMS will appear here.");
            }
        } else {
            status.setVisibility(View.GONE);
        }
    }

    private void toggleCleanup() {
        if (Cleanup.enabled(this)) {
            Cleanup.setEnabled(this, false);
            Toast.makeText(this, "Automatic cleanup is off.", Toast.LENGTH_SHORT).show();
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
                    .setTitle("Clean up old promos")
                    .setMessage("Turn on weekly cleanup? It removes "
                            + count + " promotional messages older than 30 days now, "
                            + "and checks weekly after that. Codes and other messages stay.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Turn on", (d, w) -> {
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
                    Toast.makeText(this, "No old promos to clean up.",
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                new AlertDialog.Builder(this)
                        .setTitle("Clean up old promos")
                        .setMessage("Remove " + rows.size()
                                + " promotional messages older than 30 days? "
                                + "Codes and other messages stay.")
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Remove", (d, w) -> runCleanup(rows))
                        .show();
            });
        }, "cleanup-preview").start();
    }

    private void runCleanup(List<Cleanup.Row> rows) {
        if (rows.isEmpty()) {
            Toast.makeText(this, "No old promos to clean up.", Toast.LENGTH_SHORT).show();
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
                load();
                int count = removed.size();
                Toast.makeText(this, count == 0 ? "No messages removed."
                        : "Removed " + count + " promos.", Toast.LENGTH_LONG).show();
                if (count > 0) {
                    new AlertDialog.Builder(this)
                            .setTitle("Cleanup done")
                            .setMessage("Removed " + count
                                    + " promotional messages. You can put them back now.")
                            .setNegativeButton("Keep removed", null)
                            .setPositiveButton("Undo", (d, w) -> undoCleanup(removed))
                            .show();
                }
            });
        }, "cleanup-run").start();
    }

    private void undoCleanup(List<Cleanup.Row> rows) {
        new Thread(() -> {
            Cleanup.restore(this, rows);
            main.post(() -> {
                load();
                Toast.makeText(this, "Messages restored.", Toast.LENGTH_SHORT).show();
            });
        }, "cleanup-undo").start();
    }

    private void showMenu(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add(archivedMode ? "Inbox" : "Archived");
        menu.getMenu().add("New message");
        menu.getMenu().add("Codes");
        menu.getMenu().add(MmsPending.auto(this)
                ? "Auto-download pictures: On" : "Auto-download pictures: Off");
        menu.getMenu().add(Cleanup.enabled(this)
                ? "Auto-clean promos: On" : "Auto-clean promos: Off");
        menu.getMenu().add("Clean up old promos");
        menu.getMenu().add("Improm relay");
        menu.getMenu().add("Show my QR");
        menu.getMenu().add("Refresh");
        menu.getMenu().add("About Improm");
        menu.setOnMenuItemClickListener(item -> {
            CharSequence title = item.getTitle();
            if ("Archived".contentEquals(title)) {
                setArchivedMode(true);
                return true;
            }
            if ("Inbox".contentEquals(title)) {
                setArchivedMode(false);
                return true;
            }
            if ("New message".contentEquals(title)) {
                startActivity(new Intent(this, ComposeActivity.class));
                return true;
            }
            if ("Codes".contentEquals(title)) {
                startActivity(new Intent(this, CodesActivity.class));
                return true;
            }
            if (title != null && title.toString().startsWith("Auto-download pictures:")) {
                MmsPending.setAuto(this, !MmsPending.auto(this));
                Toast.makeText(this, MmsPending.auto(this)
                        ? "Pictures download automatically."
                        : "Pictures wait for a tap.", Toast.LENGTH_SHORT).show();
                return true;
            }
            if ("Improm relay".contentEquals(title)) {
                Intent i = new Intent(this, MainActivity.class);
                i.putExtra("tab", "Live");
                startActivity(i);
                return true;
            }
            if ("Show my QR".contentEquals(title)) {
                Intent i = new Intent(this, MainActivity.class);
                i.putExtra("tab", "People");
                startActivity(i);
                return true;
            }
            if ("Refresh".contentEquals(title)) {
                load();
                return true;
            }
            if ("Clean up old promos".contentEquals(title)) {
                startCleanup();
                return true;
            }
            if (title != null && title.toString().startsWith("Auto-clean promos:")) {
                toggleCleanup();
                return true;
            }
            showAbout();
            return true;
        });
        menu.show();
    }

    private void showAbout() {
        String version;
        try {
            version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            version = "";
        }
        new AlertDialog.Builder(this)
                .setTitle("Improm")
                .setMessage("Version " + version
                        + "\n\nSMS stays on this phone. No internet permission, "
                        + "no cloud models, no uploaded messages."
                        + "\n\nThe relay is one-way and can be paused any time.")
                .setPositiveButton("Close", null)
                .show();
    }

    private void showDiagnostics() {
        String text = String.join("\n", Diagnostics.recent(30));
        if (text.isEmpty()) {
            text = "No events recorded yet.";
        }
        new AlertDialog.Builder(this)
                .setTitle("Diagnostics")
                .setMessage(text)
                .setPositiveButton("Close", null)
                .setNeutralButton("Share", (d, w) -> {
                    Intent share = new Intent(Intent.ACTION_SEND)
                            .setType("text/plain")
                            .putExtra(Intent.EXTRA_TEXT, Diagnostics.export());
                    startActivity(Intent.createChooser(share, "Share diagnostics"));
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
        if (requestCode == NOTIFICATION_REQUEST) {
            notificationsCard.setVisibility(notificationsMissing() ? View.VISIBLE : View.GONE);
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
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
        heading.setText(archived ? "Archived" : "Messages");
        load();
    }

    private void showActions(Conversation conversation) {
        String read = conversation.unread > 0 ? "Mark read" : "Mark unread";
        String archive = archivedMode ? "Unarchive" : "Archive";
        boolean muted = ThreadPrefs.isMuted(this, conversation.threadId);
        String mute = muted ? "Unmute" : "Mute";
        new AlertDialog.Builder(this)
                .setTitle(SmsRepository.title(conversation.title))
                .setItems(new CharSequence[]{archive, read, mute, "Delete conversation"},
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
                ? "Conversation muted"
                : "Conversation unmuted", Toast.LENGTH_SHORT).show();
        load();
    }

    private void toggleArchive(Conversation conversation) {
        boolean target = !archivedMode;
        new Thread(() -> {
            boolean done = SmsRepository.setArchived(
                    this, conversation.threadId, target);
            main.post(() -> {
                if (!done) {
                    Toast.makeText(this, target
                            ? "The conversation could not be archived."
                            : "The conversation could not be moved to the inbox.",
                            Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(this, target
                            ? "Conversation archived"
                            : "Moved to inbox", Toast.LENGTH_SHORT).show();
                }
                load();
            });
        }, "thread-archive").start();
    }

    private void confirmDelete(Conversation conversation) {
        new AlertDialog.Builder(this)
                .setTitle("Delete conversation?")
                .setMessage("Every message with "
                        + SmsRepository.title(conversation.title)
                        + " will be removed from this phone.")
                .setPositiveButton("Delete", (dialog, which) -> new Thread(() -> {
                    boolean removed = SmsRepository.deleteThread(this, conversation.threadId);
                    main.post(() -> {
                        if (!removed) {
                            Toast.makeText(this, "The conversation could not be deleted.",
                                    Toast.LENGTH_LONG).show();
                        }
                        load();
                    });
                }, "thread-delete").start())
                .setNegativeButton("Cancel", null)
                .show();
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
                right.addView(time);
                unread = new TextView(InboxActivity.this);
                unread.setTextSize(11);
                unread.setTextColor(Tokens.ON_PRIMARY);
                unread.setGravity(Gravity.CENTER);
                unread.setBackground(Tokens.rounded(InboxActivity.this,
                        Tokens.PRIMARY, 10));
                LinearLayout.LayoutParams badge = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        Tokens.dp(InboxActivity.this, 20));
                badge.topMargin = Tokens.dp(InboxActivity.this, 4);
                badge.gravity = Gravity.END;
                right.addView(unread, badge);
                row.addView(right, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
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
                avatar.setText(SmsRepository.initials(title));
                name.setText(SmsRepository.title(title));
                String shortSnippet = conversation.snippet.replace('\n', ' ');
                snippet.setText(muted ? "Muted \u00b7 " + shortSnippet : shortSnippet);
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
                row.setContentDescription(SmsRepository.title(title)
                        + (muted ? ", muted" : "")
                        + ", " + conversation.snippet
                        + (conversation.unread > 0
                        ? ", " + conversation.unread + " unread" : ""));
                Accessibility.hideChildren(row);
                wrapper.setPadding(0, 0, 0, last ? Tokens.dp(InboxActivity.this, 16) : 0);
            }
        }
    }
}
