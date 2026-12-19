package com.familyrelay.local.sms;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.familyrelay.local.ContactCard;
import com.familyrelay.local.PhoneProfile;
import com.familyrelay.local.R;
import com.familyrelay.local.RelayStore;
import com.familyrelay.local.UiProtection;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;

import java.util.HashMap;

/** QR generation/edit dialogs for the local profile. */
final class RelayQr {
    private static String cachedQrText;
    private static Bitmap cachedQr;

    private RelayQr() {
    }

    static void show(Activity activity, RelayStore store, Runnable edit) {
        ContactCard me = store.profile();
        if (me == null) {
            return;
        }
        LinearLayout layout = OtpWorkspace.dialogLayout(activity);
        TextView label = new TextView(activity);
        label.setText(me.name + "\n" + me.phone);
        label.setTextSize(16);
        label.setTextColor(Tokens.TEXT);
        label.setTypeface(Typeface.create("sans-serif-medium", 0));
        layout.addView(label);
        layout.addView(image(activity, me), new LinearLayout.LayoutParams(-1, Tokens.dp(activity, 260)));
        TextView editAction = new TextView(activity);
        editAction.setText(R.string.edit_details);
        editAction.setTextSize(14);
        editAction.setTextColor(Tokens.PRIMARY);
        editAction.setPadding(Tokens.dp(activity, 8), Tokens.dp(activity, 12),
                Tokens.dp(activity, 8), Tokens.dp(activity, 12));
        editAction.setMinimumHeight(Tokens.dp(activity, 48));
        editAction.setContentDescription(activity.getString(R.string.edit_qr_details));
        editAction.setOnClickListener(v -> edit.run());
        layout.addView(editAction);
        UiProtection.show(new AlertDialog.Builder(activity)
                .setTitle(R.string.my_contact_qr).setView(layout)
                .setPositiveButton(R.string.done, null).create());
    }

    static void edit(Activity activity, RelayStore store, Runnable refresh) {
        edit(activity, store, refresh, null);
    }

    static void edit(Activity activity, RelayStore store, Runnable refresh, Runnable cancel) {
        LinearLayout layout = OtpWorkspace.dialogLayout(activity);
        EditText name = OtpWorkspace.input(activity, activity.getString(R.string.name_on_qr), 8193);
        EditText phone = OtpWorkspace.input(activity, activity.getString(R.string.mobile_number), 3);
        ContactCard existing = store.profile();
        name.setText(existing != null ? existing.name : PhoneProfile.deviceName(activity));
        if (existing != null) {
            phone.setText(existing.phone);
        }
        layout.addView(name);
        layout.addView(phone);
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle(R.string.qr_details).setView(layout)
                .setNegativeButton(R.string.cancel, (d, w) -> { if (cancel != null) cancel.run(); })
                .setPositiveButton(R.string.save_qr, null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(-1).setOnClickListener(v -> {
            try {
                String label = name.getText().toString().trim();
                store.saveProfile(new ContactCard(
                        label.isEmpty() ? PhoneProfile.deviceName(activity) : label,
                        phone.getText().toString()));
                dialog.dismiss();
                refresh.run();
            } catch (IllegalArgumentException | IllegalStateException e) {
                phone.setError(e.getMessage());
            }
        }));
        UiProtection.show(dialog);
    }

    private static ImageView image(Activity activity, ContactCard me) {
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
            image.setContentDescription(activity.getString(R.string.qr_content_description));
            image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            image.setAdjustViewBounds(true);
            return image;
        } catch (WriterException e) {
            throw new IllegalStateException(activity.getString(R.string.qr_generation_failed), e);
        }
    }
}
