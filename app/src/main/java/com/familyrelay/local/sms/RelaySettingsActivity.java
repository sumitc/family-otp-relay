package com.familyrelay.local.sms;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import com.familyrelay.local.ContactCard;
import com.familyrelay.local.R;
import com.familyrelay.local.RelayNotifications;
import com.familyrelay.local.RelayStore;

import java.util.List;

/** Forwarding settings page: recipients, QR, and add/remove. */
public final class RelaySettingsActivity extends Activity {
    private RelayStore store;
    private RelaySetup setup;
    private LinearLayout list;

    public static Intent intent(Context context) {
        return new Intent(context, RelaySettingsActivity.class);
    }

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(AppLocale.wrap(newBase));
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Tokens.apply(this);
        store = new RelayStore((Context) this);
        setup = new RelaySetup(this, store, this::render);
        setContentView(build());
        render();
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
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
        bar.setPadding(Tokens.dp(this, 4), Tokens.dp(this, 2), Tokens.dp(this, 16), Tokens.dp(this, 2));
        TextView back = new TextView(this);
        back.setText("\u2039");
        back.setTextSize(30);
        back.setTextColor(Tokens.TEXT);
        back.setGravity(Gravity.CENTER);
        back.setContentDescription(getString(R.string.back));
        back.setOnClickListener(v -> finish());
        bar.addView(back, new LinearLayout.LayoutParams(Tokens.dp(this, 48), Tokens.dp(this, 48)));
        TextView title = new TextView(this);
        title.setText(R.string.forwarding_settings);
        title.setTextSize(20);
        title.setTextColor(Tokens.TEXT);
        title.setTypeface(Typeface.create("sans-serif-medium", 0));
        bar.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        root.addView(bar);

        View divider = new View(this);
        divider.setBackgroundColor(Tokens.OUTLINE);
        root.addView(divider, new LinearLayout.LayoutParams(-1, 1));

        ScrollView scroll = new ScrollView(this);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(Tokens.dp(this, 16), Tokens.dp(this, 12), Tokens.dp(this, 16), Tokens.dp(this, 24));
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        return root;
    }

    private void render() {
        list.removeAllViews();
        list.addView(OtpWorkspace.text(this, getString(R.string.registered_people), 13, Tokens.TEXT_SECONDARY, true));

        List<ContactCard> contacts = store.contacts();
        String selected = store.selectedPhone();
        if (contacts.isEmpty()) {
            TextView empty = OtpWorkspace.text(this, getString(R.string.no_contacts_yet), 14, Tokens.TEXT_SECONDARY, false);
            empty.setPadding(0, Tokens.dp(this, 12), 0, Tokens.dp(this, 12));
            list.addView(empty);
        } else {
            TextView hint = OtpWorkspace.text(this, getString(R.string.settings_switch_hint), 13,
                    Tokens.TEXT_SECONDARY, false);
            hint.setPadding(0, Tokens.dp(this, 4), 0, Tokens.dp(this, 8));
            list.addView(hint);
        }
        for (ContactCard contact : contacts) {
            boolean isSelected = contact.phone.equals(selected);
            boolean names = store.showNames();
            String label = names ? contact.name : contact.phone;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(0, Tokens.dp(this, 10), 0, Tokens.dp(this, 10));
            row.setMinimumHeight(Tokens.dp(this, 56));

            // A plain list: name + number. The selected recipient is shown by
            // the blue label only; tap switches recipient, long-press removes.
            TextView name = OtpWorkspace.text(this, label, 15,
                    isSelected ? Tokens.PRIMARY : Tokens.TEXT, isSelected);
            row.addView(name);
            if (names) {
                TextView phone = OtpWorkspace.text(this, contact.phone, 12,
                        Tokens.TEXT_SECONDARY, false);
                LinearLayout.LayoutParams number = new LinearLayout.LayoutParams(-2, -2);
                number.topMargin = Tokens.dp(this, 2);
                row.addView(phone, number);
            }
            row.setContentDescription(label + (names ? ", " + contact.phone : "")
                    + (isSelected ? ", " + getString(R.string.forwarding_to_short)
                            : ", " + getString(R.string.forward_to_person))
                    + ", " + getString(R.string.remove_contact_hint));
            row.setOnClickListener(v -> {
                if (!contact.phone.equals(store.selectedPhone())) {
                    setup.selectContact(contact);
                    render();
                }
            });
            row.setOnLongClickListener(v -> {
                confirmRemove(contact, isSelected);
                return true;
            });
            list.addView(row);
            View line = new View(this);
            line.setBackgroundColor(Tokens.OUTLINE);
            list.addView(line, new LinearLayout.LayoutParams(-1, 1));
        }

        TextView add = action("+ " + getString(R.string.add_a_contact), v -> {
            // QR-only add flow
            setup.addContact();
        });
        add.setPadding(0, Tokens.dp(this, 14), 0, Tokens.dp(this, 14));
        list.addView(add);

        TextView showQr = action(getString(R.string.show_my_qr), v -> {
            setup.showOrCreateQr();
        });
        showQr.setPadding(0, Tokens.dp(this, 14), 0, Tokens.dp(this, 14));
        list.addView(showQr);
    }

    private TextView action(String label, View.OnClickListener click) {
        TextView view = OtpWorkspace.text(this, label, 14, Tokens.PRIMARY, false);
        view.setMinHeight(Tokens.dp(this, 48));
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setPadding(Tokens.dp(this, 10), Tokens.dp(this, 8), Tokens.dp(this, 10), Tokens.dp(this, 8));
        view.setOnClickListener(click);
        return view;
    }

    private void confirmRemove(ContactCard contact, boolean selected) {
        com.familyrelay.local.UiProtection.show(new android.app.AlertDialog.Builder(this)
                .setTitle(getString(R.string.remove_contact_question) + contact.name + "?")
                .setMessage(getString(selected ? R.string.remove_active_contact : R.string.remove_contact_body))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.remove, (d, w) -> {
                    store.removeContact(contact.phone);
                    RelayNotifications.refresh(this);
                    render();
                }).create());
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        // RelaySetup handles QR scan results when launched from this activity.
        setup.onActivityResult(requestCode, resultCode, data);
        render();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        setup.onRequestPermissionsResult(requestCode, permissions, results);
        render();
    }
}
