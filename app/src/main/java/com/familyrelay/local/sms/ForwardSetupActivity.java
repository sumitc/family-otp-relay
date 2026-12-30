package com.familyrelay.local.sms;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import com.familyrelay.local.ContactCard;
import com.familyrelay.local.R;
import com.familyrelay.local.RelayNotifications;
import com.familyrelay.local.RelayStore;

/**
 * Full-screen, one-step-at-a-time auto-forwarding setup wizard. Opened by the
 * single Set up auto-forwarding button on the Codes header so the inbox never
 * shows a multi-bullet checklist. The visible step is derived from persisted
 * state (recipient chosen or not), so rotation or returning from the camera,
 * QR dialog or permission prompts lands the user on the right step.
 */
public final class ForwardSetupActivity extends Activity {
    private RelayStore store;
    private RelaySetup setup;
    private LinearLayout content;

    public static Intent intent(Context context) {
        return new Intent(context, ForwardSetupActivity.class);
    }

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(AppLocale.wrap(newBase));
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Tokens.apply(this);
        store = new RelayStore(this);
        setup = new RelaySetup(this, store, this::render);
        // Pairing in step 1 selects the recipient only; forwarding is turned
        // on explicitly in step 2 after the user sees who receives their OTPs.
        setup.setAutoEnableOnAuthorize(false);
        setContentView(build());
        render();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (content != null) {
            render();
        }
    }

    private View build() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Tokens.BACKGROUND);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            Tokens.applyInsets(v, insets);
            return insets;
        });

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Tokens.dp(this, 4), Tokens.dp(this, 2),
                Tokens.dp(this, 16), Tokens.dp(this, 2));
        TextView back = new TextView(this);
        back.setText("\u2039");
        back.setTextSize(30);
        back.setTextColor(Tokens.TEXT);
        back.setGravity(Gravity.CENTER);
        back.setMaxLines(1);
        back.setContentDescription(getString(R.string.back));
        back.setOnClickListener(v -> finish());
        LinearLayout.LayoutParams backParams =
                new LinearLayout.LayoutParams(Tokens.dp(this, 48), Tokens.dp(this, 48));
        bar.addView(back, backParams);

        TextView title = OtpWorkspace.text(this, getString(R.string.set_up_auto_forwarding),
                20, Tokens.TEXT, true);
        title.setMaxLines(2);
        bar.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        root.addView(bar);

        View divider = new View(this);
        divider.setBackgroundColor(Tokens.OUTLINE);
        root.addView(divider, new LinearLayout.LayoutParams(-1, 1));

        ScrollView scroll = new ScrollView(this);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(Tokens.dp(this, 20), Tokens.dp(this, 20),
                Tokens.dp(this, 20), Tokens.dp(this, 24));
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        return root;
    }

    void render() {
        content.removeAllViews();
        ContactCard recipient = store.recipient();
        if (recipient == null) {
            renderScanStep();
        } else {
            renderEnableStep(recipient);
        }
    }

    /** Step 1 of 2: scan their QR to send codes to them (Show my QR is secondary). */
    private void renderScanStep() {
        content.addView(stepCounter(getString(R.string.setup_step_1_of_2)));
        content.addView(heading(getString(R.string.scan_their_qr)));

        TextView hint = OtpWorkspace.text(this, getString(R.string.wizard_scan_hint),
                15, Tokens.TEXT_SECONDARY, false);
        hint.setMaxLines(3);
        LinearLayout.LayoutParams hintParams = fullWidth();
        hintParams.topMargin = Tokens.dp(this, 10);
        content.addView(hint, hintParams);

        TextView scan = Tokens.primaryButton(this,
                getString(R.string.scan_their_qr), v -> setup.scanQr());
        LinearLayout.LayoutParams scanParams = fullWidth();
        scanParams.topMargin = Tokens.dp(this, 24);
        content.addView(scan, scanParams);

        TextView showQr = Tokens.textLink(this,
                getString(R.string.show_my_qr_receive), v -> setup.showOrCreateQr());
        LinearLayout.LayoutParams qrParams = new LinearLayout.LayoutParams(-2, -2);
        qrParams.topMargin = Tokens.dp(this, 12);
        content.addView(showQr, qrParams);
    }

    /** Step 2 of 2: explicit switch/consent to turn on forwarding on this phone. */
    private void renderEnableStep(ContactCard recipient) {
        boolean on = store.enabled();
        content.addView(stepCounter(getString(R.string.setup_step_2_of_2)));
        content.addView(heading(getString(R.string.turn_on_forwarding)));

        String name = store.showNames() ? recipient.name : recipient.phone;
        TextView to = OtpWorkspace.text(this, getString(R.string.sending_to_recipient, name),
                15, Tokens.TEXT, false);
        to.setMaxLines(2);
        LinearLayout.LayoutParams toParams = fullWidth();
        toParams.topMargin = Tokens.dp(this, 10);
        content.addView(to, toParams);

        TextView risk = OtpWorkspace.text(this, getString(R.string.wizard_enable_hint),
                13, Tokens.TEXT_SECONDARY, false);
        risk.setMaxLines(3);
        LinearLayout.LayoutParams riskParams = fullWidth();
        riskParams.topMargin = Tokens.dp(this, 4);
        content.addView(risk, riskParams);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(Tokens.dp(this, 48));
        TextView state = OtpWorkspace.text(this, getString(on
                ? R.string.forwarding_on : R.string.forwarding_off),
                15, on ? Tokens.SUCCESS : Tokens.TEXT_SECONDARY, false);
        state.setMaxLines(2);
        row.addView(state, new LinearLayout.LayoutParams(0, -2, 1f));

        Switch toggle = new Switch(this);
        toggle.setChecked(on);
        toggle.setMinHeight(Tokens.dp(this, 48));
        toggle.setMinWidth(Tokens.dp(this, 48));
        toggle.setShowText(false);
        toggle.setText("");
        toggle.setContentDescription(getString(on
                ? R.string.pause_forwarding : R.string.turn_on_forwarding_action));
        toggle.setOnCheckedChangeListener((button, checked) -> {
            if (checked == store.enabled()) {
                return;
            }
            if (!checked) {
                store.setEnabled(false);
                RelayNotifications.refresh(this);
                render();
            } else {
                button.setChecked(false);
                setup.requestEnable();
            }
        });
        row.addView(toggle, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout.LayoutParams rowParams = fullWidth();
        rowParams.topMargin = Tokens.dp(this, 16);
        content.addView(row, rowParams);

        TextView primary = Tokens.primaryButton(this,
                getString(on ? R.string.done : R.string.turn_on_forwarding),
                v -> {
                    if (store.enabled()) {
                        finish();
                    } else {
                        setup.requestEnable();
                    }
                });
        LinearLayout.LayoutParams primaryParams = fullWidth();
        primaryParams.topMargin = Tokens.dp(this, 24);
        content.addView(primary, primaryParams);
    }

    private TextView stepCounter(String value) {
        TextView label = OtpWorkspace.text(this, value, 13, Tokens.PRIMARY, true);
        label.setMaxLines(2);
        label.setPadding(0, 0, 0, Tokens.dp(this, 4));
        return label;
    }

    private TextView heading(String value) {
        TextView title = OtpWorkspace.text(this, value, 22, Tokens.TEXT, true);
        title.setMaxLines(2);
        LinearLayout.LayoutParams params = fullWidth();
        params.topMargin = Tokens.dp(this, 6);
        title.setLayoutParams(params);
        return title;
    }

    private static LinearLayout.LayoutParams fullWidth() {
        return new LinearLayout.LayoutParams(-1, -2);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (setup != null) {
            setup.onActivityResult(requestCode, resultCode, data);
            render();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (setup != null) {
            setup.onRequestPermissionsResult(requestCode, permissions, grantResults);
            render();
        }
    }
}
