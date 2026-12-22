package com.familyrelay.local;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowSubscriptionManager;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class RelayQueueTest {
    private static final String ME = "+919812345678";
    private static final String RECIPIENT = "+919900000001";

    private Context app;
    private RelayStore store;

    private static Context app() {
        return RuntimeEnvironment.getApplication();
    }

    private static String longBody() {
        StringBuilder body = new StringBuilder();
        while (body.length() < 400) {
            body.append("Your verification code is 482915. ");
        }
        return body.toString();
    }

    private RelayQueue.Job job(String id, String body) {
        return new RelayQueue.Job(id, ME, body, "482915", RECIPIENT, 1,
                store.consentVersion(), 0, RelayQueue.PENDING, null, -1L,
                System.currentTimeMillis(), 0L, 1, new java.util.ArrayList<>());
    }

    @Before
    public void setUp() {
        app = app();
        ShadowSubscriptionManager.setDefaultSmsSubscriptionId(1);
        store = new RelayStore(app);
        store.saveProfile(new ContactCard("Me", ME));
        store.addContact(new ContactCard("Mum", RECIPIENT));
        store.select(RECIPIENT);
        store.setEnabled(true);
    }

    private int sendingRows() {
        int count = 0;
        JSONArray events = store.events();
        for (int i = 0; i < events.length(); i++) {
            JSONObject event = events.optJSONObject(i);
            if (event != null && event.optString("status", "").startsWith("Sending:")) {
                count++;
            }
        }
        return count;
    }

    private RelayQueue.Job onlyJob() {
        assertEquals(1, RelayQueue.size(app));
        return RelayQueue.load(app).get(0);
    }

    private void makeDue() {
        RelayQueue.Job job = onlyJob();
        job.nextAttempt = 0L;
        java.util.List<RelayQueue.Job> jobs = new java.util.ArrayList<>();
        jobs.add(job);
        RelayQueue.save(app, jobs);
    }

    @Test
    public void jobSurvivesAReloadWithItsFields() {
        assertTrue(RelayQueue.enqueue(app, job("one", "Your OTP is 1234")));
        RelayQueue.Job stored = onlyJob();
        assertEquals("one", stored.id);
        assertEquals(ME, stored.sender);
        assertEquals("Your OTP is 1234", stored.body);
        assertEquals("482915", stored.code);
        assertEquals(RECIPIENT, stored.recipient);
        assertEquals(1, stored.subscription);
        assertEquals(store.consentVersion(), stored.consent);
        assertEquals(RelayQueue.PENDING, stored.state);
    }

    @Test
    public void eventsRememberTheDetectedCodeAndOldOnesDoNot() {
        String id = store.newOtpEvent(ME, RECIPIENT,
                "Sending: awaiting carrier result", 1, "482915");
        store.newOtpEvent(ME, RECIPIENT, "Forwarded", 1);

        JSONArray events = store.otpEvents();
        assertEquals(2, events.length());
        JSONObject withCode = null;
        JSONObject withoutCode = null;
        for (int i = 0; i < events.length(); i++) {
            JSONObject event = events.optJSONObject(i);
            assertNotNull(event);
            if (event.isNull("code")) {
                withoutCode = event;
            } else if ("482915".equals(event.optString("code"))) {
                withCode = event;
            }
        }
        assertNotNull(withCode);
        assertNotNull(withoutCode);
        assertEquals(id, withCode.optString("id"));
    }

    @Test
    public void drainSubmitsOnceAndSurvivesARestart() {
        RelayQueue.enqueue(app, job("one", "Your OTP is 1234"));
        RelayQueue.drain(app, store);

        RelayQueue.Job submitted = onlyJob();
        assertEquals(RelayQueue.SUBMITTED, submitted.state);
        assertNotNull(submitted.event);
        assertEquals(1, sendingRows());

        // A restart rereads the same disk state; a submitted job is not resent.
        RelayQueue.drain(app, store);
        assertEquals(RelayQueue.SUBMITTED, onlyJob().state);
        assertEquals(1, sendingRows());
    }

    @Test
    public void failureWaitsForTheBackoffBeforeRetrying() {
        RelayQueue.enqueue(app, job("one", "Your OTP is 1234"));
        RelayQueue.drain(app, store);
        RelayQueue.Job submitted = onlyJob();

        RelayQueue.onResult(app, store, submitted.event, 0, false);

        RelayQueue.Job waiting = onlyJob();
        assertEquals(RelayQueue.PENDING, waiting.state);
        assertEquals(1, waiting.attempts);
        assertTrue(waiting.nextAttempt > System.currentTimeMillis());

        RelayQueue.drain(app, store);
        assertEquals(1, sendingRows());
        assertEquals(1, onlyJob().attempts);

        makeDue();
        RelayQueue.drain(app, store);
        assertEquals(2, sendingRows());
        assertEquals(RelayQueue.SUBMITTED, onlyJob().state);
    }

    @Test
    public void aPartlyDeliveredMessageIsNeverResent() {
        RelayQueue.enqueue(app, job("one", longBody()));
        RelayQueue.drain(app, store);
        RelayQueue.Job submitted = onlyJob();
        assertEquals(RelayQueue.SUBMITTED, submitted.state);
        assertTrue(submitted.parts > 1);

        RelayQueue.onResult(app, store, submitted.event, 0, true);
        assertEquals(RelayQueue.SUBMITTED, onlyJob().state);

        RelayQueue.onResult(app, store, submitted.event, 1, false);
        assertEquals(0, RelayQueue.size(app));
        assertEquals(1, sendingRows());
    }

    @Test
    public void aStaleSubmittedJobIsDropped() {
        RelayQueue.enqueue(app, job("one", "Your OTP is 1234"));
        RelayQueue.drain(app, store);

        RelayQueue.Job stale = onlyJob();
        stale.created = System.currentTimeMillis() - 16L * 60_000L;
        java.util.List<RelayQueue.Job> jobs = new java.util.ArrayList<>();
        jobs.add(stale);
        RelayQueue.save(app, jobs);

        RelayQueue.drain(app, store);
        assertEquals(0, RelayQueue.size(app));
    }

    @Test
    public void removeDropsOnlyThatJob() {
        RelayQueue.enqueue(app, job("a", "one"));
        RelayQueue.enqueue(app, job("b", "two"));
        RelayQueue.remove(app, "a");
        assertEquals(1, RelayQueue.size(app));
        assertEquals("b", RelayQueue.load(app).get(0).id);
    }

    @Test
    public void queueStopsAtTwentyJobs() {
        for (int i = 0; i < 20; i++) {
            assertTrue(RelayQueue.enqueue(app, job("j" + i, "one")));
        }
        assertFalse(RelayQueue.enqueue(app, job("overflow", "one")));
        assertEquals(20, RelayQueue.size(app));
    }
}
