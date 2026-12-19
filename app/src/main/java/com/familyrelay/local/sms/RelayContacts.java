package com.familyrelay.local.sms;

import android.app.Activity;
import android.app.AlertDialog;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

import com.familyrelay.local.ContactCard;
import com.familyrelay.local.R;
import com.familyrelay.local.RelayNotifications;
import com.familyrelay.local.RelayStore;
import com.familyrelay.local.UiProtection;

/** Registered-contact actions that used to live in the retired Live/People shell. */
final class RelayContacts {
    private final Activity activity;
    private final RelayStore store;
    private final Runnable refresh;
    private final Runnable enable;
    private final Runnable add;
    private final Runnable scan;
    private final Runnable pick;
    private final Runnable paste;
    private final Runnable showQr;

    RelayContacts(Activity activity, RelayStore store, Runnable refresh,
                  Runnable enable, Runnable add, Runnable scan,
                  Runnable pick, Runnable paste, Runnable showQr) {
        this.activity = activity;
        this.store = store;
        this.refresh = refresh;
        this.enable = enable;
        this.add = add;
        this.scan = scan;
        this.pick = pick;
        this.paste = paste;
        this.showQr = showQr;
    }

    private String s(int id) {
        return activity.getString(id);
    }

    /** Pick a different registered contact as the forwarding recipient. */
    void select(ContactCard contact) {
        if (store.enabled()) {
            store.setEnabled(false);
            RelayNotifications.refresh(activity);
        }
        store.select(contact.phone);
        refresh.run();
        enable.run();
    }

    /** Remove a contact with confirmation; removing the active one pauses. */
    void remove(ContactCard contact) {
        boolean selected = contact.phone.equals(store.selectedPhone());
        UiProtection.show(new AlertDialog.Builder(activity)
                .setTitle(s(R.string.remove_contact_question) + contact.name + "?")
                .setMessage(s(selected ? R.string.remove_active_contact
                        : R.string.remove_contact_body))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.remove, (dialog, which) -> {
                    store.removeContact(contact.phone);
                    RelayNotifications.refresh(activity);
                    refresh.run();
                }).create());
    }

    /** Choose how to register a contact; all three steps stay in RelaySetup. */
    void add() {
        UiProtection.show(new AlertDialog.Builder(activity)
                .setTitle(R.string.add_a_contact)
                .setItems(new CharSequence[]{s(R.string.scan_contact_qr),
                        s(R.string.pick_from_contacts), s(R.string.paste_qr_text)},
                        (dialog, which) -> {
                            if (which == 0) {
                                scan.run();
                            } else if (which == 1) {
                                pick.run();
                            } else {
                                paste.run();
                            }
                        })
                .setNegativeButton(R.string.cancel, null).create());
    }

    /** Dialog with every registered contact and its select/remove actions. */
    void manage() {
        LinearLayout layout = new LinearLayout(activity);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(Tokens.dp(activity, 24), Tokens.dp(activity, 8),
                Tokens.dp(activity, 24), Tokens.dp(activity, 8));
        Switch names = new Switch(activity);
        names.setText(R.string.show_contact_names);
        names.setTextSize(15);
        names.setMinimumHeight(Tokens.dp(activity, 48));
        names.setChecked(store.showNames());
        names.setOnCheckedChangeListener((view, checked) -> {
            store.setShowNames(checked);
            refresh.run();
        });
        layout.addView(names);
        layout.addView(action(R.string.show_my_qr, v -> showQr.run()));
        layout.addView(action(R.string.add_a_contact, v -> add.run()));
        for (ContactCard contact : store.contacts()) {
            boolean selected = contact.phone.equals(store.selectedPhone());
            String name = store.showNames() ? contact.name : contact.phone;
            TextView person = OtpWorkspace.text(activity,
                    selected ? s(R.string.forwarding_to) + name : name,
                    15, Tokens.TEXT, true);
            person.setPadding(0, Tokens.dp(activity, 8), 0, 0);
            layout.addView(person);
            LinearLayout actions = new LinearLayout(activity);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            if (!selected) {
                actions.addView(action(R.string.forward_to_person,
                        v -> select(contact)));
            }
            actions.addView(action(R.string.remove, v -> remove(contact)));
            layout.addView(actions);
        }
        UiProtection.show(new AlertDialog.Builder(activity)
                .setTitle(R.string.registered_people).setView(layout)
                .setPositiveButton(R.string.done, null).create());
    }

    private TextView action(int label, android.view.View.OnClickListener click) {
        TextView view = OtpWorkspace.text(activity, s(label), 13, Tokens.PRIMARY, true);
        view.setMinimumHeight(Tokens.dp(activity, 48));
        view.setPadding(Tokens.dp(activity, 12), Tokens.dp(activity, 12),
                Tokens.dp(activity, 12), Tokens.dp(activity, 12));
        view.setOnClickListener(click);
        return view;
    }
}
