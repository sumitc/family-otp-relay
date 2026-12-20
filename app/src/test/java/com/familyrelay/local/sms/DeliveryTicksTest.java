package com.familyrelay.local.sms;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.provider.Telephony;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;

import com.familyrelay.local.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** One tick for sent, two green ticks for delivered, reason when not sent. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class DeliveryTicksTest {
    private final Context app = RuntimeEnvironment.getApplication();

    @Test
    public void sentShowsOneTickAndDeliveredShowsTwoGreenTicks() {
        Tokens.apply(app);
        long now = System.currentTimeMillis();
        SmsRepository.Message sent = new SmsRepository.Message(1L, "+919810000111",
                "Hello", now, Telephony.Sms.MESSAGE_TYPE_SENT, false, null,
                Telephony.Sms.STATUS_PENDING);
        CharSequence one = DeliveryTicks.stamp(app, sent);
        assertTrue(one.toString().contains("\u2713"));
        assertFalse(one.toString().contains("\u2713\u2713"));

        SmsRepository.Message delivered = new SmsRepository.Message(2L, "+919810000111",
                "Hello", now, Telephony.Sms.MESSAGE_TYPE_SENT, false, null,
                Telephony.Sms.STATUS_COMPLETE);
        Spanned two = (Spanned) DeliveryTicks.stamp(app, delivered);
        assertTrue(two.toString().contains("\u2713\u2713"));
        boolean green = false;
        for (ForegroundColorSpan span : two.getSpans(0, two.length(),
                ForegroundColorSpan.class)) {
            green |= span.getForegroundColor() == Tokens.SUCCESS;
        }
        assertTrue(green);
    }

    @Test
    public void failedMessageShowsTheStoredReason() {
        SendFailures.recordText(app, 7L, "no default SMS SIM");
        SmsRepository.Message failed = new SmsRepository.Message(7L, "+919810000111",
                "Hello", System.currentTimeMillis(), Telephony.Sms.MESSAGE_TYPE_FAILED,
                false, null, Telephony.Sms.STATUS_FAILED);
        assertTrue(DeliveryTicks.stamp(app, failed).toString()
                .contains("no default SMS SIM"));
    }

    @Test
    public void sendResultCodesBecomeReadableReasons() {
        assertEquals(app.getString(R.string.send_error_no_sim),
                SendFailures.reason(app, android.telephony.SmsManager.RESULT_NO_DEFAULT_SMS_APP));
        assertEquals(app.getString(R.string.send_error_no_service),
                SendFailures.reason(app, android.telephony.SmsManager.RESULT_ERROR_NO_SERVICE));
        assertTrue(SendFailures.reason(app, 999).contains("999"));
    }
}
