package com.familyrelay.local.sms;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class ThreadPrefsTest {

    private static Context app() {
        return RuntimeEnvironment.getApplication();
    }

    @Test
    public void muteDefaultsToOff() {
        assertFalse(ThreadPrefs.isMuted(app(), 42L));
    }

    @Test
    public void muteRoundTripsPerThread() {
        ThreadPrefs.setMuted(app(), 42L, true);
        assertTrue(ThreadPrefs.isMuted(app(), 42L));
        assertFalse(ThreadPrefs.isMuted(app(), 43L));

        ThreadPrefs.setMuted(app(), 42L, false);
        assertFalse(ThreadPrefs.isMuted(app(), 42L));
    }

    @Test
    public void invalidThreadIsNeverMuted() {
        ThreadPrefs.setMuted(app(), 0L, true);
        ThreadPrefs.setMuted(app(), -5L, true);
        assertFalse(ThreadPrefs.isMuted(app(), 0L));
        assertFalse(ThreadPrefs.isMuted(app(), -5L));
    }
}
