package com.familyrelay.local.sms;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.widget.EditText;
import android.net.Uri;
import android.os.Build;
import android.provider.ContactsContract;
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
    private String cachedQrText;
    private Bitmap cachedQr;

    public RelaySetup(Activity activity, RelayStore store, Runnable refresh) {
        this.activity = activity;
        this.store = store;
        this.refresh = refresh;
        this.contacts = new RelayContacts(activity, store, refresh,
                this::requestEnable, this::addContact, this::scanQr,
                this::pickContact, this::pasteQr);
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
        contacts.add();
    }

    public void scanQr() {
        if (store.profile() == null) {
            showError(s(R.string.create_qr_first));
            return;
        }
        activity.startActivityForResult(new Intent(activity, ScanActivity.class), 20);
    }

    public void pickContact() {
        if (store.profile() == null) {
            showError(s(R.string.create_qr_first));
            return;
        }
        Intent pick = new Intent(Intent.ACTION_PICK,
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI);
        try {
            activity.startActivityForResult(pick, 60);
        } catch (Exception e) {
            showError(s(R.string.no_contacts_app));
        }
    }

    private void importPickedContact(Uri uri) {
        if (uri == null) {
            showError(s(R.string.no_contact_selected));
            return;
        }
        String name = "";
        String phone = "";
        try (Cursor cursor = activity.getContentResolver().query(uri,
                new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                        ContactsContract.CommonDataKinds.Phone.NUMBER}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                name = cursor.getString(0);
                phone = cursor.getString(1);
            }
        } catch (Exception e) {
            showError(s(R.string.could_not_read_contact));
            return;
        }
        if (phone == null || phone.trim().isEmpty()) {
            showError(s(R.string.contact_no_number));
            return;
        }
        confirmContact(new ContactCard(
                name == null || name.trim().isEmpty() ? s(R.string.contact) : name, phone));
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

    private void confirmContact(ContactCard contact) {
        UiProtection.show(new AlertDialog.Builder(activity)
                .setTitle(s(R.string.authorize_prefix) + contact.name + "?")
                .setMessage(s(R.string.phone_prefix) + contact.phone
                        + s(R.string.authorize_consent) + s(R.string.authorize_risk))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.authorize_and_forward, (dialog, which) -> {
                    try {
                        store.addContact(contact);
                        if (store.enabled()) {
                            store.setEnabled(false);
                        }
                        if (!contact.phone.equals(store.selectedPhone())) {
                            store.select(contact.phone);
                        }
                        pendingAutoEnable = true;
                        autoEnable();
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
                    pendingAutoEnable = false;
                    autoEnable();
                }).create());
    }

    private void finishAutoEnable() {
        Context context = activity;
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

    public void showQr() {
        ContactCard me = store.profile();
        if (me == null) {
            showError(s(R.string.create_qr_first));
            return;
        }
        LinearLayout layout = OtpWorkspace.dialogLayout(activity);
        TextView label = new TextView(activity);
        label.setText(me.name + "\n" + me.phone);
        label.setTextSize(16);
        label.setTextColor(Tokens.TEXT);
        label.setTypeface(Typeface.create("sans-serif-medium", 0));
        layout.addView(label);
        layout.addView(qrImage(me), new LinearLayout.LayoutParams(-1, Tokens.dp(activity, 260)));
        TextView edit = new TextView(activity);
        edit.setText(R.string.edit_details);
        edit.setTextSize(14);
        edit.setTextColor(Tokens.PRIMARY);
        edit.setPadding(Tokens.dp(activity, 8), Tokens.dp(activity, 12),
                Tokens.dp(activity, 8), Tokens.dp(activity, 12));
        edit.setMinimumHeight(Tokens.dp(activity, 48));
        edit.setContentDescription(s(R.string.edit_qr_details));
        edit.setOnClickListener(v -> editProfile());
        layout.addView(edit);
        UiProtection.show(new AlertDialog.Builder(activity)
                .setTitle(R.string.my_contact_qr).setView(layout)
                .setPositiveButton(R.string.done, null).create());
    }

    public void editProfile() {
        if (store.enabled()) {
            showError(s(R.string.pause_forwarding_first));
            return;
        }
        LinearLayout layout = OtpWorkspace.dialogLayout(activity);
        EditText name = OtpWorkspace.input(activity, s(R.string.name_on_qr), 8193);
        EditText phone = OtpWorkspace.input(activity, s(R.string.mobile_number), 3);
        ContactCard existing = store.profile();
        name.setText(existing != null ? existing.name : PhoneProfile.deviceName(activity));
        if (existing != null) {
            phone.setText(existing.phone);
        }
        layout.addView(name);
        layout.addView(phone);
        AlertDialog edit = new AlertDialog.Builder(activity)
                .setTitle(R.string.qr_details).setView(layout)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.save_qr, null).create();
        edit.setOnShowListener(ignored -> edit.getButton(-1).setOnClickListener(v -> {
            try {
                String label = name.getText().toString().trim();
                store.saveProfile(new ContactCard(
                        label.isEmpty() ? PhoneProfile.deviceName(activity) : label,
                        phone.getText().toString()));
                edit.dismiss();
                refresh.run();
            } catch (IllegalArgumentException | IllegalStateException e) {
                phone.setError(e.getMessage());
            }
        }));
        UiProtection.show(edit);
    }

    private ImageView qrImage(ContactCard me) {
        try {
            String encoded = me.toQr();
            if (!encoded.equals(cachedQrText)) {
                HashMap<EncodeHintType, Object> hints = new HashMap<>();
                hints.put(EncodeHintType.CHARACTER_SET, "UTF-8");
                hints.put(EncodeHintType.MARGIN, 2);
                BitMatrix matrix = new QRCodeWriter().encode(
                        encoded, BarcodeFormat.QR_CODE, 600, 600, hints);
                int[] pixels = new int[360000];
                for (int y = 0; y < 600; y++) {
                    for (int x = 0; x < 600; x++) {
                        pixels[y * 600 + x] = matrix.get(x, y) ? 0xFF000000 : 0xFFFFFFFF;
                    }
                }
                cachedQr = Bitmap.createBitmap(pixels, 600, 600, Bitmap.Config.ARGB_8888);
                cachedQrText = encoded;
            }
            ImageView image = new ImageView(activity);
            image.setImageBitmap(cachedQr);
            image.setContentDescription(s(R.string.qr_content_description));
            image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            image.setAdjustViewBounds(true);
            return image;
        } catch (WriterException e) {
            throw new IllegalStateException(s(R.string.qr_generation_failed), e);
        }
    }

    private void showError(String message) {
        Toast.makeText(activity, message, Toast.LENGTH_LONG).show();
    }

    /** Registered contacts, selection and removal, moved out of the old shell. */
    public void selectContact(ContactCard contact) {
        contacts.select(contact);
    }

    public void removeContact(ContactCard contact) {
        contacts.remove(contact);
    }

    public void manageContacts() {
        contacts.manage();
    }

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
        if (requestCode == 60 && resultCode == Activity.RESULT_OK && data != null) {
            importPickedContact(data.getData());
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
