package com.familyrelay.local.sms;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import com.familyrelay.local.ContactCard;
import com.familyrelay.local.R;
import com.familyrelay.local.RelayStore;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** Contract for the small per-code lookup used by the single OTP workspace. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class OtpWorkspaceTest {
    private static final String SENDER = "+919810000111";
    private static final String RECIPIENT = "+919900000001";

    private Context app;
    private RelayStore store;
    private long now;

    @Before
    public void setUp() {
        app = RuntimeEnvironment.getApplication();
        store = new RelayStore(app);
        store.saveProfile(new ContactCard("Me", "+919812345678"));
        now = System.currentTimeMillis();
    }

    @Test
    public void exactCodeShowsTheChosenContactName() {
        store.addContact(new ContactCard("Anita", RECIPIENT));
        store.select(RECIPIENT);
        store.newOtpEvent(SENDER, RECIPIENT, "Forwarded", 1, "482915");

        OtpWorkspace.CodeState state = OtpWorkspace.state(app, store,
                "482915", SENDER, now);
        assertTrue(state.relayed);
        assertFalse(state.failed);
        assertTrue(state.label.contains("Anita"));
        assertEquals(RECIPIENT, state.recipient);
    }

    @Test
    public void oldEventFallsBackToSenderAndTime() {
        store.newOtpEvent(SENDER, RECIPIENT, "Forwarded", 1);

        OtpWorkspace.CodeState state = OtpWorkspace.state(app, store,
                "000000", SENDER, now);
        assertTrue(state.relayed);
        assertFalse(state.failed);
        assertTrue(state.label.contains(RECIPIENT));
    }

    @Test
    public void skippedEventShowsTheActualReason() {
        store.newOtpEvent(SENDER, "", "Skipped: forwarding is paused", 0, "482915");

        OtpWorkspace.CodeState state = OtpWorkspace.state(app, store,
                "482915", SENDER, now);
        assertFalse(state.relayed);
        assertTrue(state.failed);
        assertEquals("Skipped: forwarding is paused", state.label);
    }

    @Test
    public void unrelatedSenderStaysOnThePhone() {
        store.newOtpEvent(SENDER, RECIPIENT, "Forwarded", 1, "482915");

        OtpWorkspace.CodeState state = OtpWorkspace.state(app, store,
                "482915", "+919810000999", now);
        assertFalse(state.relayed);
        assertFalse(state.failed);
        assertEquals(app.getString(R.string.stayed_on_phone), state.label);
    }

    @Test
    public void senderFormatMismatchStillShowsForwardedState() {
        store.newOtpEvent("+91 98100-00111", RECIPIENT, "Forwarded", 1, "482915");

        OtpWorkspace.CodeState state = OtpWorkspace.state(app, store,
                "482915", "+919810000111", now);
        assertTrue(state.relayed);
        assertFalse(state.failed);
        assertTrue(state.label.contains(RECIPIENT));
    }

    @Test
    public void receivedForwardedOtpNamesThePairedSender() {
        store.addContact(new ContactCard("Ravi Kumar", SENDER));
        store.newOtpEvent(SENDER, "+919812345678",
                "Received forwarded OTP from registered user; skipped forwarding to prevent a loop",
                0, "482915");

        OtpWorkspace.CodeState state = OtpWorkspace.state(app, store,
                "482915", SENDER, now);
        assertFalse(state.relayed);
        assertFalse(state.failed);
        assertEquals(app.getString(R.string.received_from, "Ravi Kumar"), state.label);
    }

    @Test
    public void receivedForwardedOtpMatchesFormattedPairedNumber() {
        store.addContact(new ContactCard("Ravi Kumar", SENDER));
        store.newOtpEvent("+91 98100-00111", "+919812345678",
                "Received forwarded OTP from registered user; skipped forwarding to prevent a loop",
                0, "482915");

        OtpWorkspace.CodeState state = OtpWorkspace.state(app, store,
                "482915", SENDER, now);
        assertFalse(state.relayed);
        assertFalse(state.failed);
        assertEquals(app.getString(R.string.received_from, "Ravi Kumar"), state.label);
    }

    @Test
    public void forwardedOtpFromUnregisteredPersonShowsTheNumber() {
        store.newOtpEvent(SENDER, "",
                "Skipped: forward from an unregistered sender", 0, "482915");

        OtpWorkspace.CodeState state = OtpWorkspace.state(app, store,
                "482915", SENDER, now);
        assertFalse(state.relayed);
        assertFalse(state.failed);
        assertEquals(app.getString(R.string.received_from, SENDER), state.label);
    }
}
