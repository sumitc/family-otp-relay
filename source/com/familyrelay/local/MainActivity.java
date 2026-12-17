/*
 * Decompiled with CFR 0.152.
 */
package com.familyrelay.local;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import com.familyrelay.local.ContactCard;
import com.familyrelay.local.OtpDetector;
import com.familyrelay.local.PhoneProfile;
import com.familyrelay.local.RelayNotifications;
import com.familyrelay.local.RelayStore;
import com.familyrelay.local.ScanActivity;
import com.familyrelay.local.SmsReceiver;
import com.familyrelay.local.UiProtection;
import com.familyrelay.local.sms.SmsRole;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

public final class MainActivity
extends Activity {
    private static int ACCENT = Color.rgb((int)26, (int)115, (int)232);
    private static int ACCENT_SOFT = Color.rgb((int)232, (int)240, (int)254);
    private static int INK = Color.rgb((int)31, (int)41, (int)51);
    private static int MUTED = Color.rgb((int)95, (int)107, (int)122);
    private static int LINK_BLUE = Color.rgb((int)26, (int)115, (int)232);
    private static int BACKGROUND = Color.rgb((int)255, (int)255, (int)255);
    private static int SURFACE = Color.rgb((int)255, (int)255, (int)255);
    private static int ON_PRIMARY = Color.rgb((int)255, (int)255, (int)255);
    private static int ERROR = Color.rgb((int)167, (int)51, (int)37);
    private static final int SMS_PERMISSION_REQUEST = 10;
    private static final int SCAN_REQUEST = 20;
    private static final int DETECTION_PERMISSION_REQUEST = 30;
    private static final int PHONE_PERMISSION_REQUEST = 40;
    private RelayStore store;
    private boolean dark;
    private LinearLayout content;
    private String tab = "Live";
    private ScrollView pageScroll;
    private boolean automaticProfileAttempted;
    private boolean pendingAutoEnable;
    private String profileStatus = "QR from your SMS SIM.";
    private String cachedQrText;
    private Bitmap cachedQr;
    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private final Runnable refreshActivity = () -> {
        if ("Live".equals(this.tab) && !this.isFinishing()) {
            this.render(true);
        }
    };
    private final SharedPreferences.OnSharedPreferenceChangeListener activityListener = (prefs, key) -> {
        if ("events".equals(key) || "enabled".equals(key) || "selected".equals(key)) {
            this.uiHandler.removeCallbacks(this.refreshActivity);
            this.uiHandler.postDelayed(this.refreshActivity, 200L);
        }
    };

    public void onCreate(Bundle state) {
        super.onCreate(state);
        int mask = this.getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
        this.dark = mask == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        ACCENT = this.dark ? Color.rgb((int)138, (int)180, (int)248) : Color.rgb((int)26, (int)115, (int)232);
        ACCENT_SOFT = this.dark ? Color.rgb((int)27, (int)43, (int)64) : Color.rgb((int)232, (int)240, (int)254);
        INK = this.dark ? Color.rgb((int)232, (int)234, (int)237) : Color.rgb((int)31, (int)41, (int)51);
        MUTED = this.dark ? Color.rgb((int)154, (int)165, (int)177) : Color.rgb((int)95, (int)107, (int)122);
        LINK_BLUE = ACCENT;
        BACKGROUND = this.dark ? Color.rgb((int)15, (int)20, (int)27) : Color.rgb((int)255, (int)255, (int)255);
        SURFACE = this.dark ? Color.rgb((int)22, (int)30, (int)39) : Color.rgb((int)255, (int)255, (int)255);
        ON_PRIMARY = this.dark ? BACKGROUND : Color.rgb((int)255, (int)255, (int)255);
        ERROR = this.dark ? Color.rgb((int)255, (int)138, (int)128) : Color.rgb((int)167, (int)51, (int)37);
        this.getWindow().getDecorView().setSystemUiVisibility(this.dark ? 0 : 8208);
        this.store = new RelayStore((Context)this);
        if (state != null) {
            this.tab = "People".equals(state.getString("tab")) ? "People" : "Live";
        } else {
            this.tab = this.store.contacts().isEmpty() ? "People" : "Live";
        }
        this.render();
    }

    protected void onResume() {
        super.onResume();
        this.store.registerListener(this.activityListener);
        try {
            RelayNotifications.refresh((Context)this);
            if (this.store.profile() == null && !this.automaticProfileAttempted && !this.store.enabled() && this.checkSelfPermission("android.permission.READ_PHONE_NUMBERS") == 0) {
                this.detectProfile();
            }
            this.render();
        }
        catch (IllegalStateException e) {
            this.showError(e.getMessage());
        }
    }

    protected void onPause() {
        this.store.unregisterListener(this.activityListener);
        this.uiHandler.removeCallbacks(this.refreshActivity);
        super.onPause();
    }

    protected void onSaveInstanceState(Bundle state) {
        state.putString("tab", this.tab);
        super.onSaveInstanceState(state);
    }

    private int dp(int value) {
        return Math.round((float)value * this.getResources().getDisplayMetrics().density);
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView((Context)this);
        view.setText((CharSequence)value);
        view.setTextSize((float)size);
        view.setTextColor(color);
        view.setLineSpacing((float)this.dp(3), 1.0f);
        if (bold) {
            view.setTypeface(Typeface.create("sans-serif-medium", 0));
        }
        view.setPadding(0, this.dp(2), 0, this.dp(4));
        return view;
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout((Context)this);
        layout.setOrientation(1);
        return layout;
    }

    private GradientDrawable background(int color, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius((float)this.dp(radius));
        return shape;
    }

    private LinearLayout card() {
        LinearLayout card = this.column();
        card.setPadding(this.dp(16), this.dp(12), this.dp(16), this.dp(12));
        card.setBackground((Drawable)this.background(SURFACE, 20));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.setMargins(0, this.dp(8), 0, 0);
        this.content.addView((View)card, (ViewGroup.LayoutParams)params);
        return card;
    }

    private Button button(String label, boolean primary, Runnable action) {
        Button button = new Button((Context)this);
        button.setText((CharSequence)label);
        button.setAllCaps(false);
        button.setTextSize(15.0f);
        button.setTextColor(primary ? ON_PRIMARY : ACCENT);
        button.setBackground((Drawable)this.background(primary ? ACCENT : ACCENT_SOFT, 16));
        button.setPadding(this.dp(14), this.dp(12), this.dp(14), this.dp(12));
        button.setMinimumHeight(this.dp(48));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = this.dp(8);
        button.setLayoutParams((ViewGroup.LayoutParams)params);
        button.setOnClickListener(v -> {
            try {
                action.run();
            }
            catch (IllegalArgumentException | IllegalStateException e) {
                this.showError(e.getMessage());
            }
        });
        return button;
    }

    /** Compact icon action: single glyph, theme colours, 48dp target. */
    private TextView actionButton(String glyph, String description, boolean primary, int topMargin, Runnable action) {
        TextView view = this.text(glyph, 20, primary ? ON_PRIMARY : ACCENT, true);
        view.setGravity(17);
        view.setPadding(this.dp(4), this.dp(4), this.dp(4), this.dp(4));
        view.setBackground((Drawable)this.background(primary ? ACCENT : ACCENT_SOFT, 12));
        view.setMinimumWidth(this.dp(48));
        view.setMinimumHeight(this.dp(48));
        view.setContentDescription((CharSequence)description);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(this.dp(48), this.dp(48));
        params.setMargins(0, topMargin, 0, 0);
        view.setLayoutParams((ViewGroup.LayoutParams)params);
        view.setOnClickListener(v -> {
            try {
                action.run();
            }
            catch (IllegalArgumentException | IllegalStateException e) {
                this.showError(e.getMessage());
            }
        });
        return view;
    }

    /** Small underlined link used for in-row navigation. */
    private TextView link(String label, Runnable action) {
        TextView view = this.text(label, 12, LINK_BLUE, true);
        view.setPaintFlags(view.getPaintFlags() | Paint.UNDERLINE_TEXT_FLAG);
        view.setPadding(this.dp(4), this.dp(2), 0, this.dp(2));
        view.setOnClickListener(v -> action.run());
        return view;
    }

    /** Thin separator before secondary and testing tools. */
    private View divider() {
        View line = new View((Context)this);
        line.setBackgroundColor(MUTED);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, 1);
        params.setMargins(0, this.dp(16), 0, this.dp(4));
        line.setLayoutParams((ViewGroup.LayoutParams)params);
        return line;
    }

    /** Small inline info icon with a comfortable touch target. */
    private TextView infoIcon(String explanation) {
        TextView view = this.text("\u24d8", 13, MUTED, false);
        view.setPadding(this.dp(4), this.dp(2), this.dp(4), this.dp(2));
        view.setContentDescription((CharSequence)"More info");
        view.setOnClickListener(v -> UiProtection.show(new AlertDialog.Builder((Context)this)
            .setTitle((CharSequence)"Info")
            .setMessage((CharSequence)explanation)
            .setPositiveButton((CharSequence)"Got it", null)
            .create()));
        return view;
    }

    /** Put content and an info icon on the same line. */
    private LinearLayout inlineInfo(View content, String explanation, boolean stretch) {
        LinearLayout row = new LinearLayout((Context)this);
        row.setOrientation(0);
        row.setGravity(16);
        LinearLayout.LayoutParams cp = stretch
            ? new LinearLayout.LayoutParams(0, -2, 1.0f)
            : new LinearLayout.LayoutParams(-2, -2);
        row.addView(content, (ViewGroup.LayoutParams)cp);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(-2, -2);
        ip.setMargins(this.dp(2), 0, 0, 0);
        row.addView((View)this.infoIcon(explanation), (ViewGroup.LayoutParams)ip);
        return row;
    }

    /** Bold header with an inline info icon. */
    private LinearLayout infoRow(String title, int size, int color, String explanation) {
        TextView label = this.text(title, size, color, true);
        label.setPadding(0, this.dp(2), 0, this.dp(2));
        return this.inlineInfo((View)label, explanation, true);
    }

    private void render() {
        this.render(false);
    }

    private void render(boolean preserveScroll) {
        ScrollView scroll;
        int scrollY = preserveScroll && this.pageScroll != null ? this.pageScroll.getScrollY() : 0;
        LinearLayout root = this.column();
        root.setBackgroundColor(BACKGROUND);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            } else {
                view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(), insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            }
            return insets;
        });
        this.pageScroll = scroll = new ScrollView((Context)this);
        scroll.setFillViewport(true);
        this.content = this.column();
        this.content.setPadding(this.dp(16), this.dp(12), this.dp(16), this.dp(20));
        scroll.addView((View)this.content);
        root.addView((View)scroll, (ViewGroup.LayoutParams)new LinearLayout.LayoutParams(-1, 0, 1.0f));
        TextView brand = this.text("Improm / always local", 12, ACCENT, true);
        this.content.addView((View)brand);
        if ("People".equals(this.tab)) {
            this.people();
        } else {
            this.live();
        }
        LinearLayout navigation = new LinearLayout((Context)this);
        navigation.setBackgroundColor(SURFACE);
        navigation.setPadding(this.dp(8), this.dp(6), this.dp(8), this.dp(6));
        for (String name : new String[]{"Live", "People"}) {
            TextView item = this.text("Live".equals(name) ? "Live" : "People", 14, this.tab.equals(name) ? ACCENT : MUTED, this.tab.equals(name));
            item.setGravity(17);
            item.setPadding(this.dp(6), this.dp(10), this.dp(6), this.dp(10));
            item.setBackground((Drawable)this.background(this.tab.equals(name) ? ACCENT_SOFT : Color.TRANSPARENT, 16));
            item.setOnClickListener(v -> {
                this.tab = name;
                this.render();
            });
            navigation.addView((View)item, (ViewGroup.LayoutParams)new LinearLayout.LayoutParams(0, -2, 1.0f));
        }
        root.addView((View)navigation);
        this.setContentView((View)root);
        UiProtection.protect(this.getWindow());
        root.requestApplyInsets();
        if (preserveScroll) {
            scroll.post(() -> scroll.scrollTo(0, scrollY));
        }
    }

    private void live() {
        ContactCard recipient = this.store.recipient();
        boolean ready = this.store.profile() != null && recipient != null;
        if (SmsRole.supported() && !SmsRole.isHeld(this)) {
            LinearLayout warn = this.card();
            warn.setBackground((Drawable)this.background(this.dark ? Color.rgb((int)60, (int)44, (int)30) : Color.rgb((int)255, (int)247, (int)237), 24));
            boolean lost = this.store.wasDefaultSms();
            warn.addView((View)this.text(lost ? "Default SMS app changed" : "Default SMS app needed", 16, INK, true));
            warn.addView((View)this.text(lost
                    ? "Improm can only receive and store new messages while it is the default SMS app. "
                    + "Messages that arrived while another app was default may be missing. "
                    + "Forwarding still works when SMS permission is allowed."
                    : "Improm needs the default SMS role to receive and store new messages. "
                    + "Forwarding still needs SMS permission.", 13, MUTED, false));
            warn.addView((View)this.button("Make Improm default", false, () -> {
                if (SmsRole.isHeld(this)) {
                    this.render();
                    return;
                }
                Intent request = SmsRole.requestIntent(this);
                if (request != null) {
                    this.startActivityForResult(request, 50);
                } else {
                    this.startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS));
                }
            }));
            this.content.addView((View)warn);
        } else if (SmsRole.isHeld(this)) {
            this.store.setWasDefaultSms(true);
        }
        LinearLayout status = this.card();
        status.setBackground((Drawable)this.background(ACCENT_SOFT, 24));
        LinearLayout heading = this.inlineInfo(
            this.text(this.store.enabled() ? "Forwarding on" : "Forwarding paused", 13, ACCENT, true),
            "New OTPs only. Manage in People.", true);
        if (ready) {
            TextView change = this.link("change setting", () -> {
                this.tab = "People";
                this.render();
            });
            LinearLayout.LayoutParams linkParams = new LinearLayout.LayoutParams(-2, -2);
            linkParams.setMargins(this.dp(6), 0, 0, 0);
            heading.addView((View)change, (ViewGroup.LayoutParams)linkParams);
        }
        status.addView((View)heading);

        if (ready) {
            boolean showName = this.store.showNames();
            status.addView((View)this.text("To " + (showName ? recipient.name : recipient.phone), 17, INK, true));
            status.addView((View)this.text(showName ? recipient.phone : "Contact name hidden", 13, MUTED, false));
            status.addView((View)this.button("Show my QR", false, this::showQr));
        } else if (this.store.profile() == null) {
            status.addView((View)this.text("Next: create your QR", 16, INK, true));
            status.addView((View)this.button("Create my QR", true, () -> {
                this.requestAutomaticProfile();
                this.render();
            }));
            if (this.automaticProfileAttempted) {
                status.addView((View)this.button("Enter number instead", false, this::editProfile));
            }
        } else {
            status.addView((View)this.text("Next: add a contact", 16, INK, true));
            status.addView((View)this.button("Scan contact QR", true, () ->
                this.startActivityForResult(new Intent((Context)this, ScanActivity.class), 20)));
            status.addView((View)this.button("Paste QR text", false, this::pasteQr));
        }
        this.activity();
    }

    private void people() {
        ContactCard me = this.store.profile();
        LinearLayout choices = new LinearLayout((Context)this);
        choices.setOrientation(0);
        LinearLayout.LayoutParams showParams = new LinearLayout.LayoutParams(0, -2, 1.0f);
        showParams.setMargins(0, this.dp(8), this.dp(4), 0);
        LinearLayout.LayoutParams scanParams = new LinearLayout.LayoutParams(0, -1, 1.0f);
        scanParams.setMargins(this.dp(4), this.dp(8), 0, 0);

        LinearLayout show = this.column();
        show.setPadding(this.dp(10), this.dp(10), this.dp(10), this.dp(10));
        show.setBackground((Drawable)this.background(SURFACE, 20));
        show.addView((View)this.text("SHOW QR", 15, INK, true));
        TextView showSub = this.text("to receive OTPs", 10, MUTED, false);
        showSub.setPadding(0, 0, 0, 0);
        show.addView((View)showSub);
        if (me == null) {
            show.addView((View)this.button("Create my QR", true, () -> {
                this.requestAutomaticProfile();
                this.render();
            }));
        } else {
            ImageView qr = this.qrImage(me);
            qr.setContentDescription((CharSequence)"My contact QR");
            qr.setOnClickListener(v -> this.showQr());
            show.addView((View)qr, (ViewGroup.LayoutParams)new LinearLayout.LayoutParams(-1, this.dp(120)));
            TextView enlarge = this.text("Enlarge", 11, ACCENT, true);
            enlarge.setPadding(0, this.dp(12), 0, this.dp(12));
            enlarge.setMinimumHeight(this.dp(48));
            enlarge.setContentDescription((CharSequence)"Enlarge my QR");
            enlarge.setOnClickListener(v -> this.showQr());
            show.addView((View)enlarge);
        }
        choices.addView((View)show, (ViewGroup.LayoutParams)showParams);

        LinearLayout scan = this.column();
        scan.setPadding(this.dp(10), this.dp(10), this.dp(10), this.dp(10));
        scan.setBackground((Drawable)this.background(SURFACE, 20));
        scan.setContentDescription((CharSequence)"Scan a contact QR");
        scan.addView((View)this.text("SCAN QR", 15, INK, true));
        TextView scanSub = this.text("to forward OTPs", 10, MUTED, false);
        scanSub.setPadding(0, 0, 0, 0);
        scan.addView((View)scanSub);
        TextView camera = this.text("\uD83D\uDCF7", 26, INK, false);
        camera.setGravity(17);
        camera.setPadding(0, this.dp(12), 0, this.dp(12));
        camera.setMinimumHeight(this.dp(48));
        camera.setContentDescription((CharSequence)"Scan a contact QR");
        scan.addView((View)camera);
        scan.setOnClickListener(v -> {
            if (me == null) {
                this.showError("Create your QR first.");
            } else {
                this.startActivityForResult(new Intent((Context)this, ScanActivity.class), 20);
            }
        });
        choices.addView((View)scan, (ViewGroup.LayoutParams)scanParams);
        this.content.addView((View)choices);
        if (me == null) {
            this.content.addView((View)this.text(this.profileStatus, 13, MUTED, false));
            this.content.addView((View)this.button("Enter number instead", false, this::editProfile));
        } else {
            this.content.addView((View)this.button("Pick from contacts", false, this::pickContact));
        }
        this.registeredPeople();
    }

    private void registeredPeople() {
        TextView heading = this.text("Registered people  /  " + this.store.contacts().size(), 18, INK, true);
        heading.setPadding(0, this.dp(14), 0, this.dp(4));
        this.content.addView((View)heading);
        if (this.store.contacts().isEmpty()) {
            this.content.addView((View)this.text("No contacts yet.", 14, MUTED, false));
        }
        for (ContactCard contact : this.store.contacts()) {
            LinearLayout person = this.card();
            person.setOrientation(0);
            person.setGravity(16);
            person.setPadding(this.dp(12), this.dp(8), this.dp(8), this.dp(8));
            boolean selected = contact.phone.equals(this.store.selectedPhone());

            LinearLayout identity = this.column();
            boolean showName = this.store.showNames();
            TextView name = this.text(showName ? contact.name : contact.phone, 15, INK, true);
            name.setPadding(0, 0, 0, 0);
            TextView phone = this.text(showName ? contact.phone : "Name hidden", 11, MUTED, false);
            phone.setPadding(0, 0, 0, 0);
            identity.addView((View)name);
            identity.addView((View)phone);
            person.addView((View)identity, (ViewGroup.LayoutParams)new LinearLayout.LayoutParams(0, -2, 1.0f));

            LinearLayout actions = new LinearLayout((Context)this);
            actions.setOrientation(0);
            actions.setGravity(16);
            if (selected) {
                if (this.store.enabled()) {
                    actions.addView((View)this.actionButton("\u23F8", "Pause forwarding", false, 0, () -> {
                        this.store.setEnabled(false);
                        RelayNotifications.refresh((Context)this);
                        this.render();
                    }));
                } else {
                    actions.addView((View)this.actionButton("\u25B6", "Turn on forwarding", true, 0, this::requestEnable));
                }
            } else {
                actions.addView((View)this.actionButton("\u25B6", "Forward to this person", false, 0, () -> {
                    this.store.select(contact.phone);
                    RelayNotifications.refresh((Context)this);
                    if (!this.store.enabled()) {
                        this.requestEnable();
                    } else {
                        this.render();
                    }
                }));
            }
            LinearLayout.LayoutParams removeParams = new LinearLayout.LayoutParams(this.dp(48), this.dp(48));
            removeParams.setMargins(this.dp(6), 0, 0, 0);
            actions.addView((View)this.actionButton("\uD83D\uDDD1", "Remove " + contact.name, false, 0, () -> UiProtection.show(new AlertDialog.Builder((Context)this).setTitle((CharSequence)("Remove " + contact.name + "?")).setMessage((CharSequence)(selected ? "Pauses forwarding too." : "Removes local access.")).setNegativeButton((CharSequence)"Cancel", null).setPositiveButton((CharSequence)"Remove", (dialog, which) -> {
                this.store.removeContact(contact.phone);
                RelayNotifications.refresh((Context)this);
                this.render();
            }).create())), (ViewGroup.LayoutParams)removeParams);
            person.addView((View)actions, (ViewGroup.LayoutParams)new LinearLayout.LayoutParams(-2, -2));
        }

        Switch names = new Switch((Context)this);
        names.setText((CharSequence)"Show contact names");
        names.setTextColor(INK);
        names.setChecked(this.store.showNames());
        names.setOnCheckedChangeListener((button, checked) -> {
            this.store.setShowNames(checked);
            this.render();
        });
        LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(-1, -2);
        nameParams.setMargins(0, this.dp(10), 0, 0);
        this.content.addView((View)names, (ViewGroup.LayoutParams)nameParams);

        this.content.addView((View)this.divider());
        this.content.addView((View)this.button("Try offline detector", false, this::testDetector));
    }

    private void activity() {
        LinearLayout heading = this.infoRow("OTP activity", 21, INK, "OTPs only. Codes never saved.");
        heading.setPadding(0, this.dp(14), 0, this.dp(4));
        this.content.addView((View)heading);
        JSONArray events = this.store.otpEvents();
        if (events.length() == 0) {
            LinearLayout empty = this.card();
            empty.addView((View)this.infoRow("All quiet for now.", 22, INK, "New OTPs will appear here."));
        }
        try {
            for (int i = 0; i < events.length(); ++i) {
                JSONObject event = events.getJSONObject(i);
                LinearLayout item = this.card();
                long timestamp = event.getLong("time");
                String status = event.getString("status");
                if (status.startsWith("Sending:") && System.currentTimeMillis() - timestamp > 120000L) {
                    status = "Carrier result unknown";
                }
                item.addView((View)this.text(event.getString("source") + "  /  " + DateFormat.getDateTimeInstance(2, 3).format(new Date(timestamp)), 11, MUTED, true));
                item.addView((View)this.text(status, 16, status.startsWith("Failed") ? ERROR : ACCENT, true));
                item.addView((View)this.text("From " + event.getString("sender"), 14, INK, false));
                String recipient = event.getString("recipient");
                if (recipient.isEmpty()) continue;
                item.addView((View)this.text("To " + recipient, 14, MUTED, false));
            }
        }
        catch (JSONException e) {
            throw new IllegalStateException("Could not read the local activity log.", e);
        }
        if (events.length() > 0) {
            this.content.addView((View)this.button("Clear activity log", false, () -> UiProtection.show(new AlertDialog.Builder((Context)this).setTitle((CharSequence)"Clear activity?").setMessage((CharSequence)"Deletes log only. Contacts stay.").setNegativeButton((CharSequence)"Cancel", null).setPositiveButton((CharSequence)"Clear", (dialog, which) -> {
                this.store.clearEvents();
                this.render();
            }).create())));
        }
    }

    private LinearLayout dialogLayout() {
        LinearLayout layout = this.column();
        layout.setPadding(this.dp(24), this.dp(8), this.dp(24), this.dp(8));
        return layout;
    }

    private EditText input(String hint, int inputType) {
        EditText field = new EditText((Context)this);
        field.setHint((CharSequence)hint);
        field.setTextSize(16.0f);
        field.setInputType(inputType);
        field.setPadding(this.dp(4), this.dp(12), this.dp(4), this.dp(12));
        return field;
    }

    private void editProfile() {
        if (this.store.enabled()) {
            this.showError("Pause forwarding first.");
            return;
        }
        LinearLayout layout = this.dialogLayout();
        EditText name = this.input("Name on your QR", 8193);
        EditText phone = this.input("Mobile number", 3);
        ContactCard existing = this.store.profile();
        name.setText((CharSequence)PhoneProfile.deviceName((Context)this));
        if (existing != null) {
            name.setText((CharSequence)existing.name);
            phone.setText((CharSequence)existing.phone);
        }
        layout.addView((View)name);
        layout.addView((View)phone);
        layout.addView((View)this.infoRow("VISIBLE", 13, MUTED, "Others see this name on your QR."));
        layout.addView((View)this.infoRow("PRIVATE", 13, MUTED, "Your number is never uploaded."));
        AlertDialog dialog = new AlertDialog.Builder((Context)this).setTitle((CharSequence)"QR details").setView((View)layout).setNegativeButton((CharSequence)"Cancel", null).setPositiveButton((CharSequence)"Save QR", null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(-1).setOnClickListener(v -> {
            try {
                String label = name.getText().toString().trim();
                this.store.saveProfile(new ContactCard(label.isEmpty() ? PhoneProfile.deviceName((Context)this) : label, phone.getText().toString()));
                dialog.dismiss();
                this.render();
            }
            catch (IllegalArgumentException | IllegalStateException e) {
                phone.setError((CharSequence)e.getMessage());
            }
        }));
        UiProtection.show(dialog);
    }

    private ImageView qrImage(ContactCard me) {
        try {
            String encoded = me.toQr();
            if (!encoded.equals(this.cachedQrText)) {
                HashMap<EncodeHintType, Object> hints = new HashMap<EncodeHintType, Object>();
                hints.put(EncodeHintType.CHARACTER_SET, "UTF-8");
                hints.put(EncodeHintType.MARGIN, 2);
                BitMatrix matrix = new QRCodeWriter().encode(encoded, BarcodeFormat.QR_CODE, 600, 600, hints);
                int[] pixels = new int[360000];
                for (int y = 0; y < 600; ++y) {
                    for (int x = 0; x < 600; ++x) {
                        pixels[y * 600 + x] = matrix.get(x, y) ? -16777216 : -1;
                    }
                }
                this.cachedQr = Bitmap.createBitmap((int[])pixels, (int)600, (int)600, (Bitmap.Config)Bitmap.Config.ARGB_8888);
                this.cachedQrText = encoded;
            }
            ImageView image = new ImageView((Context)this);
            image.setImageBitmap(this.cachedQr);
            image.setContentDescription((CharSequence)"Your contact registration QR code");
            image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            image.setAdjustViewBounds(true);
            return image;
        }
        catch (WriterException e) {
            throw new IllegalStateException("Could not generate the contact QR. Check your profile details.", e);
        }
    }

    private void showQr() {
        ContactCard me = this.store.profile();
        if (me != null) {
            LinearLayout layout = this.dialogLayout();
            layout.addView((View)this.infoRow(me.name + "\n" + me.phone, 16, INK, "Share only with people you trust."));
            layout.addView((View)this.qrImage(me), (ViewGroup.LayoutParams)new LinearLayout.LayoutParams(-1, this.dp(260)));
            layout.addView((View)this.button("Edit details", false, this::editProfile));
            UiProtection.show(new AlertDialog.Builder((Context)this).setTitle((CharSequence)"My contact QR").setView((View)layout).setPositiveButton((CharSequence)"Done", null).create());
        }
    }

    private void requestAutomaticProfile() {
        if (this.store.enabled()) {
            this.showError("Pause forwarding first.");
            return;
        }
        if (this.checkSelfPermission("android.permission.READ_PHONE_NUMBERS") != 0) {
            UiProtection.show(new AlertDialog.Builder((Context)this).setTitle((CharSequence)"Create my QR?").setMessage((CharSequence)"Uses SMS SIM. Nothing uploaded.").setNegativeButton((CharSequence)"Cancel", null).setPositiveButton((CharSequence)"Continue", (dialog, which) -> this.requestPermissions(new String[]{"android.permission.READ_PHONE_NUMBERS"}, 40)).create());
        } else {
            this.detectProfile();
            this.render();
        }
    }

    private void detectProfile() {
        this.automaticProfileAttempted = true;
        if (this.store.profile() != null || this.store.enabled()) {
            return;
        }
        try {
            this.store.saveProfile(PhoneProfile.read((Context)this));
        }
        catch (IllegalArgumentException | IllegalStateException e) {
            this.profileStatus = e.getMessage();
        }
    }

    private void pasteQr() {
        if (this.store.profile() == null) {
            this.showError("Create your own contact QR first.");
            return;
        }
        LinearLayout layout = this.dialogLayout();
        EditText value = this.input("Paste Improm contact QR text", 131073);
        layout.addView((View)value);
        AlertDialog dialog = new AlertDialog.Builder((Context)this).setTitle((CharSequence)"Register from QR text").setView((View)layout).setNegativeButton((CharSequence)"Cancel", null).setPositiveButton((CharSequence)"Review contact", null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(-1).setOnClickListener(v -> {
            try {
                ContactCard contact = ContactCard.fromQr(value.getText().toString());
                dialog.dismiss();
                this.confirmContact(contact);
            }
            catch (IllegalArgumentException e) {
                value.setError((CharSequence)e.getMessage());
            }
        }));
        UiProtection.show(dialog);
    }

    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == 50) {
            this.render();
            return;
        }
        if (requestCode == 60 && resultCode == -1 && data != null) {
            this.importPickedContact(data.getData());
            return;
        }
        if (requestCode == 20 && resultCode == -1 && data != null) {
            try {
                this.confirmContact(ContactCard.fromQr(data.getStringExtra("qr")));
            }
            catch (IllegalArgumentException e) {
                this.showError(e.getMessage());
            }
        }
    }

    private void pickContact() {
        if (this.store.profile() == null) {
            this.showError("Create your QR first.");
            return;
        }
        Intent pick = new Intent(Intent.ACTION_PICK, android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI);
        try {
            this.startActivityForResult(pick, 60);
        } catch (Exception e) {
            this.showError("No contacts app found.");
        }
    }

    private void importPickedContact(android.net.Uri uri) {
        if (uri == null) {
            this.showError("No contact was selected.");
            return;
        }
        String name = "";
        String phone = "";
        try (android.database.Cursor cursor = this.getContentResolver().query(uri,
                new String[]{android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                        android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER},
                null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                name = cursor.getString(0);
                phone = cursor.getString(1);
            }
        } catch (Exception e) {
            this.showError("Could not read that contact.");
            return;
        }
        if (phone == null || phone.trim().isEmpty()) {
            this.showError("That contact has no phone number.");
            return;
        }
        if (name == null || name.trim().isEmpty()) {
            name = "Contact";
        }
        try {
            this.confirmContact(new ContactCard(name, phone));
        } catch (IllegalArgumentException e) {
            this.showError(e.getMessage());
        }
    }

    private void confirmContact(ContactCard contact) {
        UiProtection.show(new AlertDialog.Builder((Context)this).setTitle((CharSequence)("Authorize " + contact.name + "?")).setMessage((CharSequence)("Phone: " + contact.phone + "\n\nConfirm in person. Turns on forwarding to this person.\n\nFull OTPs, including bank and sign-in codes. Carrier charges apply.")).setNegativeButton((CharSequence)"Cancel", null).setPositiveButton((CharSequence)"Authorize and forward", (dialog, which) -> {
            try {
                this.store.addContact(contact);
                if (this.store.enabled()) {
                    this.store.setEnabled(false);
                }
                if (!contact.phone.equals(this.store.selectedPhone())) {
                    this.store.select(contact.phone);
                }
                this.tab = "People";
                this.autoEnable();
                this.render();
                Toast.makeText((Context)this, (CharSequence)"Contact registered", (int)0).show();
            }
            catch (IllegalArgumentException | IllegalStateException e) {
                this.showError(e.getMessage());
            }
        }).create());
    }

    /** Turn forwarding on as part of registration, without an extra tap. */
    private void autoEnable() {
        if (this.store.profile() == null || this.store.recipient() == null) {
            return;
        }
        if (!this.getPackageManager().hasSystemFeature("android.hardware.telephony")) {
            this.showError("No carrier SMS support.");
            return;
        }
        ArrayList<String> missing = new ArrayList<String>();
        for (String permission : new String[]{"android.permission.RECEIVE_SMS", "android.permission.SEND_SMS"}) {
            if (this.checkSelfPermission(permission) == 0) continue;
            missing.add(permission);
        }
        if (Build.VERSION.SDK_INT >= 33 && this.checkSelfPermission("android.permission.POST_NOTIFICATIONS") != 0) {
            missing.add("android.permission.POST_NOTIFICATIONS");
        }
        if (!missing.isEmpty()) {
            this.pendingAutoEnable = true;
            UiProtection.show(new AlertDialog.Builder((Context)this).setTitle((CharSequence)"Allow SMS forwarding").setMessage((CharSequence)"Receive: detect OTPs locally.\nSend: forward to your contact.\nNotifications: status and pause.\nNo internet. Old SMS unread.").setNegativeButton((CharSequence)"Cancel", (dialog, which) -> this.pendingAutoEnable = false).setPositiveButton((CharSequence)"Continue", (dialog, which) -> this.requestPermissions(missing.toArray(new String[0]), 10)).create());
            return;
        }
        this.finishAutoEnable();
    }

    private void finishAutoEnable() {
        if (!RelayNotifications.allowed((Context)this)) {
            RelayNotifications.refresh((Context)this);
            if (!RelayNotifications.allowed((Context)this)) {
                this.showError("Allow Improm alerts, then forwarding can start.");
                return;
            }
        }
        this.store.setEnabled(true);
        RelayQueue.drain((Context)this, this.store);
        RelayNotifications.refresh((Context)this);
    }

    private void testDetector() {
        LinearLayout layout = this.dialogLayout();
        layout.addView((View)this.infoRow("OFFLINE ONLY", 13, MUTED, "On-device only. Nothing sent."));
        EditText sample = this.input("Sample SMS", 131073);
        sample.setMinLines(3);
        sample.setText((CharSequence)"Your verification code is 482915. Do not share it.");
        layout.addView((View)sample);
        TextView result = this.text("", 15, ACCENT, true);
        layout.addView((View)result);
        AlertDialog dialog = new AlertDialog.Builder((Context)this).setTitle((CharSequence)"Offline OTP detector").setView((View)layout).setNegativeButton((CharSequence)"Close", null).setPositiveButton((CharSequence)"Check locally", null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(-1).setOnClickListener(v -> result.setText((CharSequence)(OtpDetector.isOtp(sample.getText().toString()) ? "OTP pattern found. Nothing sent." : "No OTP pattern. Nothing sent."))));
        UiProtection.show(dialog);
        dialog.getWindow().addFlags(8192);
    }

    private void requestEnable() {
        ContactCard recipient = this.store.recipient();
        if (this.store.profile() == null || recipient == null) {
            this.showError("Finish setup in People first.");
            return;
        }
        if (!this.getPackageManager().hasSystemFeature("android.hardware.telephony")) {
            this.showError("No carrier SMS support.");
            return;
        }
        ArrayList<String> missing = new ArrayList<String>();
        for (String permission2 : new String[]{"android.permission.RECEIVE_SMS", "android.permission.SEND_SMS"}) {
            if (this.checkSelfPermission(permission2) == 0) continue;
            missing.add(permission2);
        }
        if (Build.VERSION.SDK_INT >= 33 && this.checkSelfPermission("android.permission.POST_NOTIFICATIONS") != 0) {
            missing.add("android.permission.POST_NOTIFICATIONS");
        }
        if (!missing.isEmpty()) {
            UiProtection.show(new AlertDialog.Builder((Context)this).setTitle((CharSequence)"Allow SMS forwarding").setMessage((CharSequence)"Receive: detect OTPs locally.\nSend: forward to your contact.\nNotifications: status and pause.\nNo internet. Old SMS unread.").setNegativeButton((CharSequence)"Cancel", null).setPositiveButton((CharSequence)"Continue", (dialog, which) -> this.requestPermissions(missing.toArray(new String[0]), 10)).create());
            return;
        }
        if (!RelayNotifications.allowed((Context)this)) {
            UiProtection.show(new AlertDialog.Builder((Context)this).setTitle((CharSequence)"Enable notifications").setMessage((CharSequence)"Needed for status and pause.").setNegativeButton((CharSequence)"Cancel", null).setPositiveButton((CharSequence)"Open settings", (dialog, which) -> this.startActivity(new Intent("android.settings.APP_NOTIFICATION_SETTINGS").putExtra("android.provider.extra.APP_PACKAGE", this.getPackageName()))).create());
            return;
        }
        this.showEnableConsent();
    }

    private void showEnableConsent() {
        ContactCard recipient = this.store.recipient();
        if (recipient == null) {
            this.showError("Finish setup in People first.");
            return;
        }
        UiProtection.show(new AlertDialog.Builder((Context)this).setTitle((CharSequence)"Turn on forwarding?").setMessage((CharSequence)("Full OTPs to:\n" + recipient.name + "\n" + recipient.phone + "\n\nIncludes bank and sign-in codes. Others with these codes can access accounts. Carrier charges apply.\n\nWorks when closed. Pause anytime.")).setNegativeButton((CharSequence)"Cancel", null).setPositiveButton((CharSequence)"Turn on forwarding", (dialog, which) -> {
            this.store.setEnabled(true);
            RelayQueue.drain((Context)this, this.store);
            RelayNotifications.refresh((Context)this);
            this.render();
        }).create());
    }

    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == 10) {
            if (!SmsReceiver.hasSmsPermissions((Context)this)) {
                this.pendingAutoEnable = false;
                this.showError("SMS permission not granted. Allow it in App info.");
                return;
            }
            if (!RelayNotifications.allowed((Context)this)) {
                this.pendingAutoEnable = false;
                UiProtection.show(new AlertDialog.Builder((Context)this).setTitle((CharSequence)"Alerts blocked").setMessage((CharSequence)"Allow Improm alerts, then tap Turn on forwarding again.").setNegativeButton((CharSequence)"Cancel", null).setPositiveButton((CharSequence)"Open settings", (dialog, which) -> this.startActivity(new Intent("android.settings.APP_NOTIFICATION_SETTINGS").putExtra("android.provider.extra.APP_PACKAGE", this.getPackageName()).putExtra("android.provider.extra.CHANNEL_ID", "relay_status"))).create());
                return;
            }
            if (this.pendingAutoEnable) {
                this.pendingAutoEnable = false;
                this.finishAutoEnable();
                this.render();
                return;
            }
            this.showEnableConsent();
        } else if (requestCode == 30) {
            this.render();
            if (this.checkSelfPermission("android.permission.RECEIVE_SMS") != 0) {
                this.showError("SMS detection off. Allow it in App info.");
            }
        } else if (requestCode == 40) {
            this.detectProfile();
            this.render();
        }
    }

    private void showError(String message) {
        UiProtection.show(new AlertDialog.Builder((Context)this).setTitle((CharSequence)"Improm").setMessage((CharSequence)message).setPositiveButton((CharSequence)"OK", null).create());
    }
}

