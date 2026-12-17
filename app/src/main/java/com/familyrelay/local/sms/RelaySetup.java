package com.familyrelay.local.sms;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.provider.ContactsContract;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.familyrelay.local.ContactCard;
import com.familyrelay.local.PhoneProfile;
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
    private boolean pendingAutoEnable;
    private String cachedQrText;
    private Bitmap cachedQr;

    public RelaySetup(Activity activity, RelayStore store, Runnable refresh) {
        this.activity = activity;
        this.store = store;
        this.refresh = refresh;
    }

    public void createProfile() {
        if (store.enabled()) {
            showError("Pause forwarding first.");
            return;
        }
        if (activity.checkSelfPermission("android.permission.READ_PHONE_NUMBERS") != 0) {
            UiProtection.show(new AlertDialog.Builder(activity)
                    .setTitle("Create my QR?").setMessage("Uses SMS SIM. Nothing uploaded.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Continue", (dialog, which) ->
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

    public void scanQr() {
        if (store.profile() == null) {
            showError("Create your QR first.");
            return;
        }
        activity.startActivityForResult(new Intent(activity, ScanActivity.class), 20);
    }

    public void pickContact() {
        if (store.profile() == null) {
            showError("Create your QR first.");
            return;
        }
        Intent pick = new Intent(Intent.ACTION_PICK,
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI);
        try {
            activity.startActivityForResult(pick, 60);
        } catch (Exception e) {
            showError("No contacts app found.");
        }
    }

    private void importPickedContact(Uri uri) {
        if (uri == null) {
            showError("No contact was selected.");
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
            showError("Could not read that contact.");
            return;
        }
        if (phone == null || phone.trim().isEmpty()) {
            showError("That contact has no phone number.");
            return;
        }
        confirmContact(new ContactCard(
                name == null || name.trim().isEmpty() ? "Contact" : name, phone));
    }

    public void pasteQr() {
        LinearLayout layout = dialogLayout();
        EditText value = input("Paste Improm contact QR text", 131073);
        layout.addView(value);
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle("Register from QR text").setView(layout)
                .setNegativeButton("Cancel", null).setPositiveButton("Review contact", null).create();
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
                .setTitle("Authorize " + contact.name + "?")
                .setMessage("Phone: " + contact.phone
                        + "\n\nConfirm in person. Turns on forwarding to this person."
                        + "\n\nFull OTPs, including bank and sign-in codes. Carrier charges apply.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Authorize and forward", (dialog, which) -> {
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
                        Toast.makeText(activity, "Contact registered", Toast.LENGTH_SHORT).show();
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
            showError("Finish setup above first.");
            return;
        }
        UiProtection.show(new AlertDialog.Builder(activity)
                .setTitle("Turn on forwarding?")
                .setMessage("Full OTPs to: " + store.recipient().name + "\n"
                        + store.recipient().phone
                        + "\n\nIncludes bank and sign-in codes. Others with these codes can access accounts. Carrier charges apply.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Turn on forwarding", (dialog, which) -> {
                    pendingAutoEnable = false;
                    autoEnable();
                }).create());
    }

    private void finishAutoEnable() {
        Context context = activity;
        if (!RelayNotifications.allowed(context)) {
            RelayNotifications.refresh(context);
            if (!RelayNotifications.allowed(context)) {
                showError("Allow Improm alerts, then forwarding can start.");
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
            showError("Create your QR first.");
            return;
        }
        LinearLayout layout = dialogLayout();
        TextView label = new TextView(activity);
        label.setText(me.name + "\n" + me.phone);
        label.setTextSize(16);
        label.setTextColor(Tokens.TEXT);
        label.setTypeface(Typeface.create("sans-serif-medium", 0));
        layout.addView(label);
        layout.addView(qrImage(me), new LinearLayout.LayoutParams(-1, Tokens.dp(activity, 260)));
        TextView edit = new TextView(activity);
        edit.setText("Edit details");
        edit.setTextSize(14);
        edit.setTextColor(Tokens.PRIMARY);
        edit.setPadding(Tokens.dp(activity, 8), Tokens.dp(activity, 12),
                Tokens.dp(activity, 8), Tokens.dp(activity, 12));
        edit.setMinimumHeight(Tokens.dp(activity, 48));
        edit.setContentDescription("Edit QR details");
        edit.setOnClickListener(v -> editProfile());
        layout.addView(edit);
        UiProtection.show(new AlertDialog.Builder(activity)
                .setTitle("My contact QR").setView(layout)
                .setPositiveButton("Done", null).create());
    }

    public void editProfile() {
        if (store.enabled()) {
            showError("Pause forwarding first.");
            return;
        }
        LinearLayout layout = dialogLayout();
        EditText name = input("Name on your QR", 8193);
        EditText phone = input("Mobile number", 3);
        ContactCard existing = store.profile();
        name.setText(existing != null ? existing.name : PhoneProfile.deviceName(activity));
        if (existing != null) {
            phone.setText(existing.phone);
        }
        layout.addView(name);
        layout.addView(phone);
        AlertDialog edit = new AlertDialog.Builder(activity)
                .setTitle("QR details").setView(layout)
                .setNegativeButton("Cancel", null).setPositiveButton("Save QR", null).create();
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
            image.setContentDescription("Your contact registration QR code");
            image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            image.setAdjustViewBounds(true);
            return image;
        } catch (WriterException e) {
            throw new IllegalStateException("Could not generate the QR code.", e);
        }
    }

    private LinearLayout dialogLayout() {
        LinearLayout layout = new LinearLayout(activity);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(Tokens.dp(activity, 24), Tokens.dp(activity, 8),
                Tokens.dp(activity, 24), Tokens.dp(activity, 8));
        return layout;
    }

    private EditText input(String hint, int inputType) {
        EditText field = new EditText(activity);
        field.setHint(hint);
        field.setTextSize(16);
        field.setInputType(inputType);
        field.setPadding(Tokens.dp(activity, 4), Tokens.dp(activity, 12),
                Tokens.dp(activity, 4), Tokens.dp(activity, 12));
        return field;
    }

    private void showError(String message) {
        Toast.makeText(activity, message, Toast.LENGTH_LONG).show();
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
                showError("SMS permission not granted. Allow it in App info.");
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
