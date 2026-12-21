package com.familyrelay.local.sms;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.content.Context;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.Arrays;
import java.util.List;

/** Phonebook labels stay opt-in and normalise Indian phone formats. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class ContactNamesTest {

    @Test
    public void phoneFormatsShareOneContactKey() {
        assertEquals("9876543210", ContactNames.key("+91 98765 43210"));
        assertEquals("9876543210", ContactNames.key("09876543210"));
        assertEquals("9876543210", ContactNames.key("98765-43210"));
        assertEquals(null, ContactNames.key("911"));
    }

    @Test
    public void namesStayOffWithoutContactsPermission() {
        Context context = RuntimeEnvironment.getApplication();
        assertFalse(ContactNames.enabled(context));
        List<String> raw = Arrays.asList("+919876543210", "+919900112233");
        assertEquals(raw, ContactNames.apply(context, raw));
    }

    @Test
    public void grantedPermissionDefaultsToOnUntilTurnedOff() {
        Context context = RuntimeEnvironment.getApplication();
        org.robolectric.shadows.ShadowApplication app =
                org.robolectric.Shadows.shadowOf(RuntimeEnvironment.getApplication());
        app.grantPermissions(Manifest.permission.READ_CONTACTS);
        assertTrue(ContactNames.enabled(context));
        ContactNames.setEnabled(context, false);
        assertFalse(ContactNames.enabled(context));
        ContactNames.setEnabled(context, true);
        assertTrue(ContactNames.enabled(context));
    }
}
