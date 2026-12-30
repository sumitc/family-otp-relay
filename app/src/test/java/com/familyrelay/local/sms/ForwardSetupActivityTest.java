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
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Looper;
import android.text.Layout;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Switch;
import android.widget.TextView;

import com.familyrelay.local.ContactCard;
import com.familyrelay.local.R;
import com.familyrelay.local.RelayStore;
import com.familyrelay.local.ScanActivity;

import org.junit.After;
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
import java.util.Locale;

/** Layout and step-by-step contract for the guided auto-forwarding wizard. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class ForwardSetupActivityTest {
    private ActivityController<ForwardSetupActivity> controller;
    private ForwardSetupActivity activity;
    private RelayStore store;

    @Before
    public void setUp() {
        Context app = RuntimeEnvironment.getApplication();
        app.getSharedPreferences("sms_ui", Context.MODE_PRIVATE).edit().clear().commit();
        app.getSharedPreferences("family_relay", Context.MODE_PRIVATE).edit().clear().commit();
        Locale.setDefault(Locale.ENGLISH);
        Shadows.shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(
                "android.permission.RECEIVE_SMS", "android.permission.SEND_SMS",
                "android.permission.POST_NOTIFICATIONS");
    }

    @After
    public void tearDown() {
        if (controller != null) {
            controller.pause().stop().destroy();
            controller = null;
        }
        Context app = RuntimeEnvironment.getApplication();
        app.getSharedPreferences("sms_ui", Context.MODE_PRIVATE).edit().clear().commit();
        Locale.setDefault(Locale.ENGLISH);
    }

    private void launch(String lang) {
        AppLocale.set(RuntimeEnvironment.getApplication(), lang);
        store = new RelayStore(RuntimeEnvironment.getApplication());
        controller = Robolectric.buildActivity(ForwardSetupActivity.class).setup();
        activity = controller.get();
        measure(activity.getWindow().getDecorView());
    }

    private static void measure(View root) {
        root.measure(View.MeasureSpec.makeMeasureSpec(Tokens.dp(root.getContext(), 360),
                        View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(Tokens.dp(root.getContext(), 800),
                        View.MeasureSpec.EXACTLY));
        root.layout(0, 0, root.getMeasuredWidth(), root.getMeasuredHeight());
    }

    private ViewGroup decor() {
        return (ViewGroup) activity.getWindow().getDecorView();
    }

    private static List<TextView> textsIn(View root) {
        List<TextView> out = new ArrayList<>();
        collect(root, out);
        return out;
    }

    private static void collect(View view, List<TextView> out) {
        if (view instanceof TextView) {
            out.add((TextView) view);
        }
        if (view instanceof ViewGroup) {
            ViewGroup parent = (ViewGroup) view;
            for (int i = 0; i < parent.getChildCount(); i++) {
                collect(parent.getChildAt(i), out);
            }
        }
    }

    private static TextView findText(View root, String text) {
        for (TextView tv : textsIn(root)) {
            if (text.contentEquals(tv.getText())) {
                return tv;
            }
        }
        return null;
    }

    private static Switch findSwitch(View root) {
        if (root instanceof Switch) {
            return (Switch) root;
        }
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) {
                Switch found = findSwitch(group.getChildAt(i));
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private void assertCleanLayout(ViewGroup root) {
        for (TextView tv : textsIn(root)) {
            assertNull("text must never ellipsize: " + tv.getText(), tv.getEllipsize());
            assertFalse("text must wrap: " + tv.getText(), tv.isSingleLine());
            Layout layout = tv.getLayout();
            assertNotNull(layout);
            for (int line = 0; line < layout.getLineCount(); line++) {
                assertEquals("clipped text: " + tv.getText(), 0, layout.getEllipsisCount(line));
            }
            if (tv.isClickable()) {
                assertTrue("click target below 48dp: " + tv.getText(),
                        tv.getMeasuredHeight() >= Tokens.dp(activity, 48));
            }
        }
    }

    private static void clickDialog(AlertDialog dialog, int which) {
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        dialog.getButton(which).performClick();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    private static AlertDialog latestShowingDialog() {
        Dialog d = ShadowDialog.getLatestDialog();
        return d instanceof AlertDialog && d.isShowing() ? (AlertDialog) d : null;
    }

    @Test
    public void stepOneShowsOnlyScanActionAndSecondaryShowQrLink() {
        launch("en");
        ViewGroup root = decor();

        assertCleanLayout(root);
        assertNotNull(findText(root, activity.getString(R.string.setup_step_1_of_2)));
        assertNotNull(findText(root, activity.getString(R.string.wizard_scan_hint)));
        assertNotNull(findText(root, activity.getString(R.string.set_up_auto_forwarding)));

        // One blue primary button: Scan their QR.
        TextView scan = findPrimaryButton(root, activity.getString(R.string.scan_their_qr));
        assertNotNull(scan);

        // Secondary blue text link only — no background box.
        TextView showQr = findText(root, activity.getString(R.string.show_my_qr_receive));
        assertNotNull(showQr);
        assertEquals(Tokens.PRIMARY, showQr.getCurrentTextColor());
        assertNull(showQr.getBackground());

        // Step 2 and inline checklist items are NOT shown on step 1.
        assertNull(findText(root, activity.getString(R.string.setup_step_2_of_2)));
        assertNull(findText(root, activity.getString(R.string.step_scan_qr)));
        assertNull(findText(root, activity.getString(R.string.step_turn_on)));
        assertNull(findText(root, activity.getString(R.string.forward_direction_hint)));
        assertNull(findText(root, activity.getString(R.string.more_settings)));
        assertNull(findSwitch(root));
    }

    @Test
    public void scanThenAuthorizeAdvancesToStepTwoWithoutAutoEnabling() {
        launch("en");
        store.saveProfile(new ContactCard("Me", "+919812345678"));

        TextView scan = findPrimaryButton(decor(), activity.getString(R.string.scan_their_qr));
        assertTrue(scan.performClick());
        ShadowActivity.IntentForResult started =
                Shadows.shadowOf(activity).getNextStartedActivityForResult();
        assertNotNull(started);
        assertEquals(20, started.requestCode);
        assertEquals(ScanActivity.class.getName(), started.intent.getComponent().getClassName());

        // Deliver scanned QR from the scanner.
        Intent data = new Intent();
        ContactCard ravi = new ContactCard("Ravi Kumar", "+919900000001");
        data.putExtra("qr", ravi.toQr());
        activity.onActivityResult(20, Activity.RESULT_OK, data);

        AlertDialog authorize = latestShowingDialog();
        assertNotNull(authorize);
        assertNotNull("dialog title keeps space after Authorize",
                findText(authorize.getWindow().getDecorView(), "Authorize Ravi Kumar?"));
        String message = authorizeMessage(authorize);
        assertTrue("phone label keeps trailing space: " + message,
                message.startsWith("Phone: +919900000001"));
        assertTrue(message.contains(activity.getString(R.string.authorize_next_step_message).trim()));
        assertTrue(message.contains(activity.getString(R.string.authorize_risk).trim()));
        assertFalse(store.enabled());

        clickDialog(authorize, AlertDialog.BUTTON_POSITIVE);
        measure(decor());

        assertEquals("+919900000001", store.selectedPhone());
        assertNotNull("pairing selects recipient", store.recipient());
        assertFalse("forwarding must stay off until step 2 explicit turn-on", store.enabled());

        // Step 2 only — step 1 content is gone.
        ViewGroup root = decor();
        assertCleanLayout(root);
        assertNotNull(findText(root, activity.getString(R.string.setup_step_2_of_2)));
        assertNull(findText(root, activity.getString(R.string.setup_step_1_of_2)));
        assertNull(findText(root, activity.getString(R.string.wizard_scan_hint)));
        assertNull(findPrimaryButton(root, activity.getString(R.string.scan_their_qr)));
        assertNotNull(findText(root,
                activity.getString(R.string.sending_to_recipient, "Ravi Kumar")));
        Switch toggle = findSwitch(root);
        assertNotNull(toggle);
        assertFalse(toggle.isChecked());
        assertNotNull(toggle.getContentDescription());
        assertNotNull(findPrimaryButton(root, activity.getString(R.string.turn_on_forwarding)));
        assertNull(findText(root, activity.getString(R.string.done)));
    }

    @Test
    public void stepTwoTurnOnConsentEnablesThenDoneFinishesWizard() {
        launch("en");
        store.saveProfile(new ContactCard("Me", "+919812345678"));
        store.addContact(new ContactCard("Ravi Kumar", "+919900000001"));
        store.select("+919900000001");
        activity.render();
        measure(decor());

        // Consent dialog gates enabling via Switch too.
        Switch toggle = findSwitch(decor());
        toggle.setChecked(true);
        AlertDialog consent = latestShowingDialog();
        assertNotNull(consent);
        assertFalse(store.enabled());
        clickDialog(consent, AlertDialog.BUTTON_POSITIVE);

        assertTrue("forwarding turns on after consent and granted permissions", store.enabled());
        measure(decor());
        ViewGroup root = decor();
        assertCleanLayout(root);
        assertNotNull(findText(root, activity.getString(R.string.forwarding_on)));
        assertTrue(findSwitch(root).isChecked());
        TextView done = findPrimaryButton(root, activity.getString(R.string.done));
        assertNotNull(done);
        assertNull(findPrimaryButton(root, activity.getString(R.string.turn_on_forwarding)));

        assertTrue(done.performClick());
        assertTrue(activity.isFinishing());
    }

    @Test
    public void stepTwoPauseSwitchTurnsOffImmediatelyWithoutDialog() {
        launch("en");
        store.saveProfile(new ContactCard("Me", "+919812345678"));
        store.addContact(new ContactCard("Ravi Kumar", "+919900000001"));
        store.select("+919900000001");
        store.setEnabled(true);
        activity.render();
        measure(decor());

        Switch toggle = findSwitch(decor());
        assertTrue(toggle.isChecked());
        toggle.setChecked(false);

        assertFalse(store.enabled());
        assertNull("pausing never opens a dialog", latestShowingDialog());
        assertNotNull(findText(decor(), activity.getString(R.string.forwarding_off)));
        assertNotNull(findPrimaryButton(decor(),
                activity.getString(R.string.turn_on_forwarding)));
    }

    @Test
    public void reScanningAlreadyRegisteredQrSelectsInsteadOfErroring() {
        launch("en");
        store.saveProfile(new ContactCard("Me", "+919812345678"));
        store.addContact(new ContactCard("Ravi Kumar", "+919900000001"));
        // Registered contact exists, but no selected recipient.
        RuntimeEnvironment.getApplication()
                .getSharedPreferences("family_relay", Context.MODE_PRIVATE).edit()
                .putString("selected", "").putBoolean("enabled", false).commit();
        assertNull(store.recipient());
        assertEquals(1, store.contacts().size());

        ContactCard ravi = new ContactCard("Ravi Kumar", "+919900000001");
        Intent data = new Intent().putExtra("qr", ravi.toQr());
        activity.onActivityResult(20, Activity.RESULT_OK, data);
        AlertDialog authorize = latestShowingDialog();
        assertNotNull(authorize);
        clickDialog(authorize, AlertDialog.BUTTON_POSITIVE);

        assertEquals(1, store.contacts().size());
        assertNotNull(store.recipient());
        assertNotNull(findText(decor(), activity.getString(R.string.setup_step_2_of_2)));
    }

    @Test
    public void hindiWizardBothStepsNeverTruncateAt360dp() {
        launch("hi");
        ViewGroup step1 = decor();
        measure(step1);
        assertCleanLayout(step1);
        assertNotNull(findText(step1, activity.getString(R.string.setup_step_1_of_2)));
        assertNotNull(findPrimaryButton(step1, activity.getString(R.string.scan_their_qr)));
        assertNotNull(findText(step1, activity.getString(R.string.show_my_qr_receive)));
        assertNull(findSwitch(step1));

        store.saveProfile(new ContactCard("Me", "+919812345678"));
        store.addContact(new ContactCard("Ravi Kumar", "+919900000001"));
        store.select("+919900000001");
        activity.render();
        ViewGroup step2 = decor();
        measure(step2);
        assertCleanLayout(step2);
        assertNotNull(findText(step2, activity.getString(R.string.setup_step_2_of_2)));
        assertNotNull(findText(step2, activity.getString(R.string.forwarding_off)));
        assertNotNull(findPrimaryButton(step2, activity.getString(R.string.turn_on_forwarding)));
        Switch toggle = findSwitch(step2);
        assertNotNull(toggle);
        assertTrue(toggle.getMeasuredHeight() >= Tokens.dp(activity, 48));
    }

    private static TextView findPrimaryButton(View root, String label) {
        for (TextView tv : textsIn(root)) {
            if (label.contentEquals(tv.getText()) && tv.getBackground() != null
                    && Tokens.ON_PRIMARY == tv.getCurrentTextColor()) {
                return tv;
            }
        }
        return null;
    }

    private static String authorizeMessage(AlertDialog dialog) {
        // AlertDialog message TextView has android.R.id.message.
        TextView msg = dialog.findViewById(android.R.id.message);
        return msg != null ? msg.getText().toString() : "";
    }
}
