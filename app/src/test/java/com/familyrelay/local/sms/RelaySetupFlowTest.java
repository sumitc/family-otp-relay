package com.familyrelay.local.sms;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.content.pm.PackageManager;
import android.view.View;
import android.os.Looper;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import com.familyrelay.local.ContactCard;
import com.familyrelay.local.R;
import com.familyrelay.local.RelayStore;
import com.familyrelay.local.ScanActivity;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowActivity;
import org.robolectric.shadows.ShadowDialog;

import java.util.ArrayList;
import java.util.List;

/** End-to-end control flow for step 1 scan and step 2 turn-on permission chains. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class RelaySetupFlowTest {
    public static class TestActivity extends Activity {
        @Override
        protected void attachBaseContext(Context newBase) {
            super.attachBaseContext(AppLocale.wrap(newBase));
        }
    }

    private Activity activity;
    private RelayStore store;

    @Before
    public void setUp() {
        Context app = RuntimeEnvironment.getApplication();
        app.getSharedPreferences("sms_ui", Context.MODE_PRIVATE).edit().clear().commit();
        app.getSharedPreferences("family_relay", Context.MODE_PRIVATE).edit().clear().commit();
        ActivityController<TestActivity> controller =
                Robolectric.buildActivity(TestActivity.class).setup();
        activity = controller.get();
        store = new RelayStore(activity);
    }

    @Test
    public void scanWithExistingProfileOpensScannerImmediately() {
        store.saveProfile(new ContactCard("Me", "+919812345678"));
        RelaySetup setup = new RelaySetup(activity, store, () -> { });

        setup.scanQr();

        assertNull(latestShowingDialog());
        ShadowActivity.IntentForResult started = Shadows.shadowOf(activity)
                .getNextStartedActivityForResult();
        assertNotNull(started);
        assertEquals(20, started.requestCode);
        assertEquals(ScanActivity.class.getName(), started.intent.getComponent().getClassName());
    }

    @Test
    public void firstTimeScanExplainsNumberConfirmationThenContinuesToScanner() {
        Shadows.shadowOf(RuntimeEnvironment.getApplication()).denyPermissions("android.permission.READ_PHONE_NUMBERS");
        RelaySetup setup = new RelaySetup(activity, store, () -> { });
        setup.scanQr();

        AlertDialog dialog = latestShowingDialog();
        assertNotNull(dialog);
        assertTrue(hasText(dialog, activity.getString(R.string.scan_their_qr)));
        assertTrue(hasText(dialog, activity.getString(R.string.scan_needs_number_hint)));
        assertFalse(hasText(dialog, activity.getString(R.string.create_my_qr_question)));
        assertNull("scanner must not open before number confirmation",
                Shadows.shadowOf(activity).peekNextStartedActivityForResult());

        click(dialog, AlertDialog.BUTTON_POSITIVE);
        ShadowActivity shadow = Shadows.shadowOf(activity);
        assertNotNull(shadow.getLastRequestedPermission());
        assertEquals(40, shadow.getLastRequestedPermission().requestCode);

        Shadows.shadowOf(RuntimeEnvironment.getApplication()).grantPermissions("android.permission.READ_PHONE_NUMBERS");
        setup.onRequestPermissionsResult(40,
                new String[]{"android.permission.READ_PHONE_NUMBERS"},
                new int[]{PackageManager.PERMISSION_GRANTED});

        // In Robolectric there is no SIM number, so manual entry appears once;
        // saving it must continue straight into the scanner without re-tapping.
        AlertDialog manual = latestShowingDialog();
        assertNotNull(manual);
        List<EditText> fields = new ArrayList<>();
        collectEdits(manual.getWindow().getDecorView(), fields);
        assertFalse(fields.isEmpty());
        fields.get(fields.size() - 1).setText("+919812345678");
        click(manual, AlertDialog.BUTTON_POSITIVE);
        click(manual, AlertDialog.BUTTON_POSITIVE);

        assertNotNull(store.profile());
        ShadowActivity.IntentForResult started = shadow.getNextStartedActivityForResult();
        assertNotNull("saving number after Scan their QR must open the scanner", started);
        assertEquals(20, started.requestCode);
        assertEquals(ScanActivity.class.getName(), started.intent.getComponent().getClassName());
    }

    @Test
    public void cancellingScanNumberDialogDoesNotLaterHijackProfileCreation() {
        Shadows.shadowOf(RuntimeEnvironment.getApplication()).denyPermissions("android.permission.READ_PHONE_NUMBERS");
        RelaySetup setup = new RelaySetup(activity, store, () -> { });
        setup.scanQr();
        AlertDialog dialog = latestShowingDialog();
        assertNotNull(dialog);
        click(dialog, AlertDialog.BUTTON_NEGATIVE);

        // Later, user saves their profile for another reason; must NOT open scanner.
        store.saveProfile(new ContactCard("Me", "+919812345678"));
        setup.onRequestPermissionsResult(40,
                new String[]{"android.permission.READ_PHONE_NUMBERS"},
                new int[]{PackageManager.PERMISSION_GRANTED});
        assertNull(Shadows.shadowOf(activity).peekNextStartedActivityForResult());
    }

    @Test
    public void requestEnableKeepsPendingAutoEnableAcrossPermissionRequest() {
        Shadows.shadowOf(RuntimeEnvironment.getApplication()).denyPermissions("android.permission.RECEIVE_SMS");
        store.saveProfile(new ContactCard("Me", "+919812345678"));
        store.addContact(new ContactCard("Ravi", "+919900000001"));
        store.select("+919900000001");
        RelaySetup setup = new RelaySetup(activity, store, () -> { });

        setup.requestEnable();
        AlertDialog consent = latestShowingDialog();
        assertNotNull(consent);
        assertTrue(hasText(consent, activity.getString(R.string.turn_on_forwarding_question)));
        click(consent, AlertDialog.BUTTON_POSITIVE);

        // Missing SMS permissions are requested and request 10 stays armed.
        ShadowActivity shadow = Shadows.shadowOf(activity);
        assertNotNull(shadow.getLastRequestedPermission());
        assertEquals(10, shadow.getLastRequestedPermission().requestCode);
        assertFalse(store.enabled());
    }

    private static void click(AlertDialog dialog, int which) {
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        dialog.getButton(which).performClick();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    private static AlertDialog latestShowingDialog() {
        Dialog d = ShadowDialog.getLatestDialog();
        if (d instanceof AlertDialog && d.isShowing()) {
            return (AlertDialog) d;
        }
        return null;
    }

    private static boolean hasText(View root, String text) {
        if (root instanceof TextView && text.contentEquals(((TextView) root).getText())) {
            return true;
        }
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) {
                if (hasText(group.getChildAt(i), text)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean hasText(Dialog dialog, String text) {
        return dialog.getWindow() != null
                && hasText(dialog.getWindow().getDecorView(), text);
    }

    private static void collectEdits(View view, List<EditText> out) {
        if (view instanceof EditText) {
            out.add((EditText) view);
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                collectEdits(group.getChildAt(i), out);
            }
        }
    }
}
