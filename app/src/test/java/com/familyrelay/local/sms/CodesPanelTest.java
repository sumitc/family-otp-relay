package com.familyrelay.local.sms;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.text.Layout;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Switch;
import android.widget.TextView;

import com.familyrelay.local.ContactCard;
import com.familyrelay.local.R;
import com.familyrelay.local.RelayStore;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Rendered layout contract for the Codes auto-forwarding workflow header. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class CodesPanelTest {
    public static class WrappedActivity extends Activity {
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
        Locale.setDefault(Locale.ENGLISH);
    }

    @After
    public void tearDown() {
        Context app = RuntimeEnvironment.getApplication();
        app.getSharedPreferences("sms_ui", Context.MODE_PRIVATE).edit().clear().commit();
        Locale.setDefault(Locale.ENGLISH);
    }

    private void build(String lang) {
        AppLocale.set(RuntimeEnvironment.getApplication(), lang);
        ActivityController<WrappedActivity> controller =
                Robolectric.buildActivity(WrappedActivity.class).setup();
        activity = controller.get();
        store = new RelayStore(activity);
        store.saveProfile(new ContactCard("Me", "+919812345678"));
    }

    private CodesPanel mountPanel() {
        CodesPanel panel = new CodesPanel(activity);
        View root = panel.view();
        activity.setContentView(root);
        measureLayout(root, Tokens.dp(activity, 360), Tokens.dp(activity, 640));
        panel.renderRelay();
        measureLayout(root, Tokens.dp(activity, 360), Tokens.dp(activity, 640));
        return panel;
    }

    private static void measureLayout(View root, int width, int height) {
        root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, root.getMeasuredWidth(), root.getMeasuredHeight());
    }

    private static List<TextView> textsIn(ViewGroup group) {
        List<TextView> out = new ArrayList<>();
        collect(group, out);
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

    private static TextView findText(ViewGroup root, String text) {
        for (TextView view : textsIn(root)) {
            if (text.contentEquals(view.getText())) {
                return view;
            }
        }
        return null;
    }

    private static void assertNoEllipsizedOrSingleLineCutoff(ViewGroup root) {
        for (TextView tv : textsIn(root)) {
            assertNull("header text must never ellipsize: " + tv.getText(), tv.getEllipsize());
            assertFalse("header text must wrap, not single-line clip: " + tv.getText(),
                    tv.isSingleLine());
            Layout layout = tv.getLayout();
            assertNotNull(layout);
            for (int line = 0; line < layout.getLineCount(); line++) {
                assertEquals("text clipped on line " + line + ": " + tv.getText(),
                        0, layout.getEllipsisCount(line));
            }
        }
    }

    private static ViewGroup headerOf(CodesPanel panel) {
        LinearLayoutHolder holder = new LinearLayoutHolder(panel.view());
        return holder.header;
    }

    private static final class LinearLayoutHolder {
        final ViewGroup header;
        LinearLayoutHolder(View root) {
            header = (ViewGroup) ((ViewGroup) root).getChildAt(0);
        }
    }

    private void assertMinTouchHeight(View view) {
        assertTrue("touch target below 48dp: " + view,
                view.getMeasuredHeight() >= Tokens.dp(activity, 48));
    }

    @Test
    public void noRecipientShowsOnlyOneSetupButtonThatOpensWizard() {
        build("en");
        CodesPanel panel = mountPanel();
        ViewGroup header = headerOf(panel);

        assertNoEllipsizedOrSingleLineCutoff(header);
        // Literally one setup button in the inbox — zero bullets, hints, steps or switches.
        assertEquals("only the setup button belongs in unconfigured Codes header",
                1, textsIn(header).size());
        TextView setUp = findText(header, activity.getString(R.string.set_up_auto_forwarding));
        assertNotNull(setUp);
        assertEquals(Tokens.ON_PRIMARY, setUp.getCurrentTextColor());
        assertNotNull(setUp.getBackground());
        assertMinTouchHeight(setUp);

        assertNull(findText(header, activity.getString(R.string.forward_direction_hint)));
        assertNull(findText(header, activity.getString(R.string.step_scan_qr)));
        assertNull(findText(header, activity.getString(R.string.step_turn_on)));
        assertNull(findText(header, activity.getString(R.string.scan_their_qr)));
        assertNull(findText(header, activity.getString(R.string.show_my_qr_receive)));
        assertNull(findText(header, activity.getString(R.string.more_settings)));
        assertNull(findText(header, activity.getString(R.string.forwarding_off)));
        assertNull(findText(header, activity.getString(R.string.add_a_contact)));
        assertNull(findSwitch(header));

        assertTrue(setUp.performClick());
        android.content.Intent started = org.robolectric.Shadows.shadowOf(activity)
                .getNextStartedActivity();
        assertNotNull(started);
        assertEquals(ForwardSetupActivity.class.getName(), started.getComponent().getClassName());
    }

    private void assertNoSetupStepsForExistingUser(ViewGroup header) {
        assertNull("existing user is never asked to redo step 1",
                findText(header, activity.getString(R.string.step_scan_qr)));
        assertNull("existing user is never shown numbered step 2",
                findText(header, activity.getString(R.string.step_turn_on)));
        assertNull("existing user does not need the scan direction hint",
                findText(header, activity.getString(R.string.forward_direction_hint)));
        assertNull("no Scan their QR primary button once recipient exists",
                findText(header, activity.getString(R.string.scan_their_qr)));
        assertNull("old To label replaced by Sending codes to",
                findText(header, activity.getString(R.string.to_recipient, "Ravi Kumar")));
    }

    @Test
    public void configuredRecipientShowsCompactStatusWithoutSetupSteps() {
        build("en");
        store.addContact(new ContactCard("Ravi Kumar", "+919900000001"));
        store.select("+919900000001");
        CodesPanel panel = mountPanel();
        ViewGroup header = headerOf(panel);

        assertNoEllipsizedOrSingleLineCutoff(header);
        assertNoSetupStepsForExistingUser(header);
        assertNotNull(findText(header,
                activity.getString(R.string.sending_to_recipient, "Ravi Kumar")));
        assertNotNull(findText(header, activity.getString(R.string.forwarding_paused)));

        TextView settings = findText(header, activity.getString(R.string.more_settings));
        assertNotNull(settings);
        assertEquals(Tokens.PRIMARY, settings.getCurrentTextColor());
        assertNull(settings.getBackground());
        assertMinTouchHeight(settings);

        assertTrue(findSwitch(header).getMeasuredHeight() >= Tokens.dp(activity, 48));
        assertFalse(findSwitch(header).isChecked());

        // Removing the recipient brings back just the single setup button.
        store.removeContact("+919900000001");
        panel.renderRelay();
        ViewGroup afterRemove = headerOf(panel);
        assertEquals(1, textsIn(afterRemove).size());
        assertNotNull(findText(afterRemove,
                activity.getString(R.string.set_up_auto_forwarding)));
        assertNull(findText(afterRemove, activity.getString(R.string.scan_their_qr)));
        assertNull(findSwitch(afterRemove));
    }

    @Test
    public void enabledStateUsesAutoForwardingTitleAndGreenOnLabel() {
        build("en");
        store.addContact(new ContactCard("Ravi Kumar", "+919900000001"));
        store.select("+919900000001");
        store.setEnabled(true);
        CodesPanel panel = mountPanel();
        ViewGroup header = headerOf(panel);

        assertNoEllipsizedOrSingleLineCutoff(header);
        assertNoSetupStepsForExistingUser(header);
        assertNotNull(findText(header,
                activity.getString(R.string.sending_to_recipient, "Ravi Kumar")));
        TextView title = findText(header, activity.getString(R.string.auto_forwarding));
        assertNotNull(title);
        assertEquals(Tokens.TEXT, title.getCurrentTextColor());
        TextView on = findText(header, activity.getString(R.string.forwarding_on));
        assertNotNull(on);
        assertEquals(Tokens.SUCCESS, on.getCurrentTextColor());
        assertTrue(findSwitch(header).isChecked());

        TextView showQr = findText(header,
                activity.getString(R.string.show_my_qr_receive));
        assertNotNull(showQr);
        assertEquals(Tokens.PRIMARY, showQr.getCurrentTextColor());
        assertNull(showQr.getBackground());
    }

    @Test
    public void hindiExistingUserHeaderNeverTruncatesAt360dp() {
        build("hi");
        store.addContact(new ContactCard("Ravi Kumar", "+919900000001"));
        store.select("+919900000001");
        store.setEnabled(true);
        CodesPanel panel = mountPanel();
        ViewGroup header = headerOf(panel);

        assertNoEllipsizedOrSingleLineCutoff(header);
        assertNoSetupStepsForExistingUser(header);
        assertNotNull(findText(header,
                activity.getString(R.string.sending_to_recipient, "Ravi Kumar")));
        assertNotNull(findText(header, activity.getString(R.string.forwarding_on)));
        TextView showQr = findText(header, activity.getString(R.string.show_my_qr_receive));
        assertNotNull(showQr);
        assertNull(showQr.getBackground());
        assertMinTouchHeight(showQr);
        assertMinTouchHeight(findText(header, activity.getString(R.string.more_settings)));
    }

    @Test
    public void hindiHeaderNeverTruncatesAt360dp() {
        build("hi");
        CodesPanel panel = mountPanel();
        ViewGroup header = headerOf(panel);

        assertNoEllipsizedOrSingleLineCutoff(header);
        assertEquals(1, textsIn(header).size());
        TextView setUp = findText(header, activity.getString(R.string.set_up_auto_forwarding));
        assertNotNull(setUp);
        assertMinTouchHeight(setUp);
        assertNull(findText(header, activity.getString(R.string.show_my_qr_receive)));
        assertNull(findText(header, activity.getString(R.string.scan_their_qr)));
    }

    @Test
    public void switchTurnOnGatesOnConsentAndPauseIsImmediate() {
        build("en");
        store.addContact(new ContactCard("Ravi Kumar", "+919900000001"));
        store.select("+919900000001");
        CodesPanel panel = mountPanel();
        ViewGroup header = headerOf(panel);

        Switch toggle = findSwitch(header);
        assertFalse(toggle.isChecked());
        toggle.setChecked(true);

        assertFalse("forwarding must stay off until consent accepted", store.enabled());
        android.app.AlertDialog consent =
                (android.app.AlertDialog) org.robolectric.shadows.ShadowDialog.getLatestDialog();
        assertNotNull(consent);
        assertTrue(consent.isShowing());
        consent.getButton(android.app.AlertDialog.BUTTON_NEGATIVE).performClick();
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertFalse(findSwitch(headerOf(panel)).isChecked());

        // Pause path never opens a dialog and turns off immediately.
        store.setEnabled(true);
        panel.renderRelay();
        measureLayout(panel.view(), Tokens.dp(activity, 360), Tokens.dp(activity, 640));
        Switch onSwitch = findSwitch(headerOf(panel));
        assertTrue(onSwitch.isChecked());
        onSwitch.setChecked(false);
        assertFalse(store.enabled());
        assertFalse(findSwitch(headerOf(panel)).isChecked());
    }

    private static Switch findSwitch(View view) {
        if (view instanceof Switch) {
            return (Switch) view;
        }
        if (view instanceof ViewGroup) {
            ViewGroup parent = (ViewGroup) view;
            for (int i = 0; i < parent.getChildCount(); i++) {
                Switch found = findSwitch(parent.getChildAt(i));
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }
}
