package com.familyrelay.local.sms;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.widget.EditText;
import android.os.Build;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.familyrelay.local.ContactCard;
import com.familyrelay.local.PhoneProfile;
import com.familyrelay.local.R;
import com.familyrelay.local.RelayNotifications;
import com.familyrelay.local.RelayQueue;
import com.familyrelay.local.RelayStore;
import com.familyrelay.local.ScanActivity;
import com.familyrelay.local.SmsReceiver;
import com.familyrelay.local.UiProtection;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;

import java.util.ArrayList;
import java.util.HashMap;

/**
 * Relay setup steps shared by the Codes OTP hub: QR creation, contact
 * registration, consent, permissions and forwarding state. Keeps the activity
 * small and makes the setup contract testable in one place.
 */
public final class RelaySetup {
    private final Activity activity;
    private final RelayStore store;
    private final Runnable refresh;
    private final RelayContacts contacts;
    private boolean pendingAutoEnable;
    private boolean pendingShowQr;
    private boolean pendingScan;
    private boolean autoEnableOnAuthorize = true;
    private String cachedQrText;
    private Bitmap cachedQr;

    public RelaySetup(Activity activity, RelayStore store, Runnable refresh) {
        this.activity = activity;
        this.store = store;
        this.refresh = refresh;
        this.contacts = new RelayContacts(activity, store, refresh,
                this::requestEnable, this::addContact, this::scanQr,
                this::pasteQr, this::showOrCreateQr);
    }

    private String s(int id) {
        return activity.getString(id);
    }

    public void createProfile() {
        if (store.enabled()) {
            showError(s(R.string.pause_forwarding_first));
            return;
        }
        if (activity.checkSelfPermission("android.permission.READ_PHONE_NUMBERS") != 0) {
            UiProtection.show(new AlertDialog.Builder(activity)
                    .setTitle(R.string.create_my_qr_question)
                    .setMessage(R.string.uses_sms_sim)
                    .setNegativeButton(R.string.cancel, null)
                    .setPositiveButton(R.string.continue_action, (dialog, which) ->
                            activity.requestPermissions(
                                    new String[]{"android.permission.READ_PHONE_NUMBERS"}, 40))
                    .create());
        } else {
            detectProfile();
            refresh.run();
            if (store.profile() == null) {
                editProfile();
            }
        }
    }

    /** Create the local profile if needed, then show its QR for receiving. */
    public void showOrCreateQr() {
        if (store.profile() != null) {
            showQr();
            return;
        }
        pendingShowQr = true;
        if (activity.checkSelfPermission("android.permission.READ_PHONE_NUMBERS") != 0) {
            UiProtection.show(new AlertDialog.Builder(activity)
                    .setTitle(R.string.create_my_qr_question)
                    .setMessage(R.string.uses_sms_sim)
                    .setNegativeButton(R.string.cancel, (d, w) -> {
                        pendingShowQr = false;
                        editProfile();
                    })
                    .setPositiveButton(R.string.continue_action, (dialog, which) ->
                            activity.requestPermissions(
                                    new String[]{"android.permission.READ_PHONE_NUMBERS"}, 40))
                    .create());
            return;
        }
        detectProfile();
        refresh.run();
        if (store.profile() != null) {
            pendingShowQr = false;
            showQr();
        } else {
            // No SIM number available; let the user enter details manually.
            editProfile();
        }
    }

    private void detectProfile() {
        if (store.profile() != null || store.enabled()) {
            return;
        }
        try {
            store.saveProfile(PhoneProfile.read(activity));
        } catch (IllegalArgumentException | IllegalStateException e) {
            showError(e.getMessage());
        }
    }

    /** One entry point for registering a contact via scan, picker or pasted QR. */
    public void addContact() {
        if (store.profile() == null) {
            createProfile();
            if (store.profile() == null) {
                return;
            }
        }
        contacts.add();
    }

    /**
     * Step 1 of auto-forwarding: land in the QR scanner. A local number is
     * only needed to block adding yourself, so confirm it inline if missing
     * and then continue straight to the camera without another tap.
     */
    public void scanQr() {
        if (store.profile() != null) {
            openScanner();
            return;
        }
        pendingShowQr = false;
        pendingScan = true;
        if (activity.checkSelfPermission("android.permission.READ_PHONE_NUMBERS") != 0) {
            UiProtection.show(new AlertDialog.Builder(activity)
                    .setTitle(R.string.scan_their_qr)
                    .setMessage(R.string.scan_needs_number_hint)
                    .setOnCancelListener(d -> pendingScan = false)
                    .setNegativeButton(R.string.cancel, (d, w) -> pendingScan = false)
                    .setPositiveButton(R.string.continue_action, (dialog, which) ->
                            activity.requestPermissions(
                                    new String[]{"android.permission.READ_PHONE_NUMBERS"}, 40))
                    .create());
            return;
        }
        detectProfile();
        refresh.run();
        continuePendingScan();
    }

    private void openScanner() {
        activity.startActivityForResult(new Intent(activity, ScanActivity.class), 20);
    }

    private void continuePendingScan() {
        if (!pendingScan) {
            return;
        }
        if (store.profile() != null) {
            pendingScan = false;
            openScanner();
        } else {
            editProfile();
        }
    }

    public void pasteQr() {
        LinearLayout layout = OtpWorkspace.dialogLayout(activity);
        EditText value = OtpWorkspace.input(activity, s(R.string.paste_improm_qr), 131073);
        layout.addView(value);
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle(R.string.register_from_qr).setView(layout)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.review_contact, null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(-1).setOnClickListener(v -> {
            try {
                ContactCard contact = ContactCard.fromQr(value.getText().toString());
                dialog.dismiss();
                confirmContact(contact);
            } catch (IllegalArgumentException e) {
                value.setError(e.getMessage());
            }
        }));
        UiProtection.show(dialog);
    }

    /** Guided wizards pair in step 1 and turn on in step 2 instead of auto-enabling. */
    public void setAutoEnableOnAuthorize(boolean value) {
        this.autoEnableOnAuthorize = value;
    }

    private void confirmContact(ContactCard contact) {
        UiProtection.show(new AlertDialog.Builder(activity)
                .setTitle(s(R.string.authorize_prefix) + contact.name + "?")
                .setMessage(s(R.string.phone_prefix) + contact.phone
                        + (autoEnableOnAuthorize
                            ? s(R.string.authorize_consent)
                            : s(R.string.authorize_next_step_message))
                        + s(R.string.authorize_risk))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(autoEnableOnAuthorize
                        ? R.string.authorize_and_forward
                        : R.string.authorize_and_continue, (dialog, which) -> {
                    try {
                        if (!autoEnableOnAuthorize && store.isRegistered(contact.phone)) {
                            // Re-scanning an already registered QR selects them.
                        } else {
                            store.addContact(contact);
                        }
                        if (store.enabled()) {
                            store.setEnabled(false);
                        }
                        if (!contact.phone.equals(store.selectedPhone())) {
                            store.select(contact.phone);
                        }
                        if (autoEnableOnAuthorize) {
                            pendingAutoEnable = true;
                            autoEnable();
                        }
                        refresh.run();
                        Toast.makeText(activity, R.string.contact_registered, Toast.LENGTH_SHORT).show();
                    } catch (IllegalArgumentException | IllegalStateException e) {
                        showError(e.getMessage());
                    }
                }).create());
    }

    /** Consent is already given in the authorize dialog, so just check access. */
    private void autoEnable() {
        if (store.profile() == null || store.recipient() == null) {
            return;
        }
        ArrayList<String> missing = new ArrayList<>();
        for (String permission : new String[]{"android.permission.RECEIVE_SMS",
                "android.permission.SEND_SMS"}) {
            if (activity.checkSelfPermission(permission) != 0) {
                missing.add(permission);
            }
        }
        if (Build.VERSION.SDK_INT >= 33
                && activity.checkSelfPermission("android.permission.POST_NOTIFICATIONS") != 0) {
            missing.add("android.permission.POST_NOTIFICATIONS");
        }
        if (!missing.isEmpty()) {
            activity.requestPermissions(missing.toArray(new String[0]), 10);
            return;
        }
        finishAutoEnable();
    }

    public void requestEnable() {
        if (store.profile() == null || store.recipient() == null) {
            showError(s(R.string.finish_setup_first));
            return;
        }
        UiProtection.show(new AlertDialog.Builder(activity)
                .setTitle(R.string.turn_on_forwarding_question)
                .setMessage(s(R.string.forward_full_otp_prefix)
                        + store.recipient().name + "\n" + store.recipient().phone
                        + s(R.string.forward_risk))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.turn_on_forwarding, (dialog, which) -> {
                    pendingAutoEnable = true;
                    autoEnable();
                }).create());
    }

    private void finishAutoEnable() {
        Context context = activity;
        pendingAutoEnable = false;
        if (!RelayNotifications.allowed(context)) {
            RelayNotifications.refresh(context);
            if (!RelayNotifications.allowed(context)) {
                showError(s(R.string.allow_alerts_hint));
                return;
            }
        }
        store.setEnabled(true);
        RelayQueue.drain(context, store);
        RelayNotifications.refresh(context);
        refresh.run();
    }

    public void showQr() { RelayQr.show(activity, store, this::editProfile); }

    public void editProfile() {
        if (store.enabled()) { showError(s(R.string.pause_forwarding_first)); return; }
        RelayQr.edit(activity, store, () -> {
            refresh.run();
            if (pendingScan) {
                continuePendingScan();
            } else if (pendingShowQr && store.profile() != null) {
                pendingShowQr = false;
                showQr();
            }
        }, () -> { pendingShowQr = false; pendingScan = false; });
    }

    private void showError(String message) {
        Toast.makeText(activity, message, Toast.LENGTH_LONG).show();
    }

    /** Registered contacts, selection and removal, moved out of the old shell. */
    public void selectContact(ContactCard contact) { contacts.select(contact); }
    public void removeContact(ContactCard contact) { contacts.remove(contact); }

    public void manageContacts() { contacts.manage(); }

    /** @return true when the result was handled by the relay setup flow. */
    public boolean onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == 20 && resultCode == Activity.RESULT_OK && data != null) {
            try {
                confirmContact(ContactCard.fromQr(data.getStringExtra("qr")));
            } catch (IllegalArgumentException e) {
                showError(e.getMessage());
            }
            return true;
        }
        return false;
    }

    /** @return true when the permission result was handled by the relay setup flow. */
    public boolean onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        Context context = activity;
        if (requestCode == 40) {
            detectProfile();
            refresh.run();
            if (pendingScan) {
                continuePendingScan();
            } else if (pendingShowQr) {
                pendingShowQr = false;
                if (store.profile() != null) {
                    showQr();
                } else {
                    editProfile();
                }
            }
            return true;
        }
        if (requestCode == 10) {
            if (!SmsReceiver.hasSmsPermissions(context)) {
                pendingAutoEnable = false;
                showError(s(R.string.sms_permission_missing));
                return true;
            }
            if (!RelayNotifications.allowed(context)) {
                RelayNotifications.refresh(context);
            }
            if (pendingAutoEnable) {
                pendingAutoEnable = false;
                finishAutoEnable();
            }
            return true;
        }
        return false;
    }
}
