package com.familyrelay.local.sms;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.familyrelay.local.ContactCard;
import com.familyrelay.local.R;
import com.familyrelay.local.RelayStore;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;

/** More settings people list: tap switches recipient, long-press removes. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class RelaySettingsPeopleTest {
    private RelayStore store;

    @Before
    public void setUp() {
        Context app = RuntimeEnvironment.getApplication();
        app.getSharedPreferences("sms_ui", Context.MODE_PRIVATE).edit().clear().commit();
        app.getSharedPreferences("family_relay", Context.MODE_PRIVATE).edit().clear().commit();
        Shadows.shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(
                "android.permission.RECEIVE_SMS", "android.permission.SEND_SMS");
        store = new RelayStore(app);
        store.saveProfile(new ContactCard("Me", "+919812345678"));
        store.addContact(new ContactCard("Ravi", "+919900000001"));
        store.addContact(new ContactCard("Anita", "+919900000002"));
        store.select("+919900000001");
    }

    @Test
    public void tappingPersonSwitchesSelectedRecipient() {
        ActivityController<RelaySettingsActivity> controller =
                Robolectric.buildActivity(RelaySettingsActivity.class).setup();
        RelaySettingsActivity activity = controller.get();

        TextView anita = findText(activity.getWindow().getDecorView(), "Anita");
        assertNotNull(anita);
        assertEquals("+919900000001", store.selectedPhone());

        View row = clickableRow(anita);
        assertTrue(row.performClick());
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        assertEquals("+919900000002", store.selectedPhone());

        assertTrue(row.performLongClick());
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        android.app.Dialog latest = ShadowDialog.getLatestDialog();
        assertTrue("long press opens remove confirmation",
                latest instanceof android.app.AlertDialog && latest.isShowing());
        assertEquals(2, store.contacts().size());
        controller.pause().stop().destroy();
    }

    private static View clickableRow(View view) {
        View current = view;
        while (current != null && !current.isClickable()) {
            if (current.getParent() instanceof View) {
                current = (View) current.getParent();
            } else {
                return view;
            }
        }
        return current;
    }

    private static TextView findText(View view, String text) {
        if (view instanceof TextView && text.contentEquals(((TextView) view).getText())) {
            return (TextView) view;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                TextView found = findText(group.getChildAt(i), text);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }
}
