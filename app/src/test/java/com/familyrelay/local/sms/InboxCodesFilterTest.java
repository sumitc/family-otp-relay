package com.familyrelay.local.sms;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.role.RoleManager;
import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.familyrelay.local.R;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowRoleManager;

/** Codes behaves as an in-place home filter bubble, never a separate page. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class InboxCodesFilterTest {
    @Before
    public void setUp() {
        Context app = RuntimeEnvironment.getApplication();
        app.getSharedPreferences("sms_ui", Context.MODE_PRIVATE).edit().clear().commit();
        RoleManager roles = (RoleManager) app.getSystemService(RoleManager.class);
        ShadowRoleManager shadowRoles = Shadows.shadowOf(roles);
        shadowRoles.addHeldRole(RoleManager.ROLE_SMS);
    }

    @Test
    public void codesChipSwitchesInPlaceKeepingHomeBubbles() {
        ActivityController<InboxActivity> controller =
                Robolectric.buildActivity(InboxActivity.class).setup();
        InboxActivity activity = controller.get();
        controller.visible();

        TextView codesChip = chip(activity, activity.getString(R.string.filter_codes));
        assertTrue(codesChip.performClick());

        assertEquals("Codes chip stays in InboxActivity, no new activity launched",
                InboxActivity.class.getName(), activity.getClass().getName());
        assertEquals(null, Shadows.shadowOf(activity).getNextStartedActivity());
        codesChip = chip(activity, activity.getString(R.string.filter_codes));
        assertEquals(View.VISIBLE, codesChip.getVisibility());
        assertEquals(Tokens.PRIMARY, codesChip.getCurrentTextColor());

        TextView allChip = chip(activity, activity.getString(R.string.filter_all));
        assertEquals(Tokens.PRIMARY, codesChip.getCurrentTextColor());
        assertNotEquals(Tokens.PRIMARY, allChip.getCurrentTextColor());

        assertTrue(allChip.performClick());
        allChip = chip(activity, activity.getString(R.string.filter_all));
        codesChip = chip(activity, activity.getString(R.string.filter_codes));
        assertEquals(Tokens.PRIMARY, allChip.getCurrentTextColor());
        assertNotEquals(Tokens.PRIMARY, codesChip.getCurrentTextColor());
        controller.pause().stop().destroy();
    }

    @Test
    public void notificationIntentOpensInboxWithCodesBubbleSelected() {
        Intent intent = CodesActivity.intent(RuntimeEnvironment.getApplication(), true);
        assertEquals(InboxActivity.class.getName(), intent.getComponent().getClassName());
        assertTrue(intent.getBooleanExtra("open_codes", false));
        assertTrue(intent.getBooleanExtra("focus_newest", false));

        ActivityController<InboxActivity> controller =
                Robolectric.buildActivity(InboxActivity.class, intent).setup();
        InboxActivity activity = controller.get();
        TextView codesChip = chip(activity, activity.getString(R.string.filter_codes));
        assertEquals(Tokens.PRIMARY, codesChip.getCurrentTextColor());
        controller.pause().stop().destroy();
    }

    @Test
    public void searchHintFollowsCodesBubbleInPlace() {
        ActivityController<InboxActivity> controller =
                Robolectric.buildActivity(InboxActivity.class).setup();
        InboxActivity activity = controller.get();
        android.widget.EditText search = findEditText(activity.getWindow().getDecorView());
        assertEquals(activity.getString(R.string.search_messages), search.getHint().toString());

        assertTrue(chip(activity, activity.getString(R.string.filter_codes)).performClick());
        assertEquals(activity.getString(R.string.search_codes), search.getHint().toString());

        assertTrue(chip(activity, activity.getString(R.string.filter_all)).performClick());
        assertEquals(activity.getString(R.string.search_messages), search.getHint().toString());
        controller.pause().stop().destroy();
    }

    @Test
    public void gateLinkOpensCodesInPlaceWithoutSmsRole() {
        Context app = RuntimeEnvironment.getApplication();
        RoleManager roles = (RoleManager) app.getSystemService(RoleManager.class);
        Shadows.shadowOf(roles).removeHeldRole(RoleManager.ROLE_SMS);
        app.getSharedPreferences("family_relay", Context.MODE_PRIVATE).edit()
                .putBoolean("was_default_sms", false).commit();

        ActivityController<InboxActivity> controller =
                Robolectric.buildActivity(InboxActivity.class).setup();
        InboxActivity activity = controller.get();

        TextView link = findText(activity.getWindow().getDecorView(),
                activity.getString(R.string.codes_and_forwarding));
        assertTrue(link != null && link.isShown());
        assertTrue(link.performClick());

        assertEquals(null, Shadows.shadowOf(activity).getNextStartedActivity());
        TextView title = findText(activity.getWindow().getDecorView(),
                activity.getString(R.string.set_up_auto_forwarding));
        assertTrue("Codes workflow header renders from gate link", title != null && title.isShown());
        TextView codesChip = chip(activity, activity.getString(R.string.filter_codes));
        assertEquals(Tokens.PRIMARY, codesChip.getCurrentTextColor());

        assertTrue(chip(activity, activity.getString(R.string.filter_all)).performClick());
        TextView gateLink = findText(activity.getWindow().getDecorView(),
                activity.getString(R.string.codes_and_forwarding));
        assertTrue("other bubbles return non-SMS users to the gate", gateLink.isShown());
        controller.pause().stop().destroy();
    }

    private static android.widget.EditText findEditText(View view) {
        if (view instanceof android.widget.EditText) {
            return (android.widget.EditText) view;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                android.widget.EditText found = findEditText(group.getChildAt(i));
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    @Test
    public void legacyCodesActivityRedirectsToInboxCodesFilter() {
        ActivityController<CodesActivity> controller =
                Robolectric.buildActivity(CodesActivity.class).setup();
        assertTrue(controller.get().isFinishing());
        assertEquals(InboxActivity.class.getName(),
                Shadows.shadowOf(controller.get()).getNextStartedActivity()
                        .getComponent().getClassName());
        controller.pause().stop().destroy();
    }

    private static TextView chip(Activity activity, String label) {
        TextView found = findText(activity.getWindow().getDecorView(), label);
        if (found == null) {
            throw new AssertionError("chip not found: " + label);
        }
        return found;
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
