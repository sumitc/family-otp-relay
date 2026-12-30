package com.familyrelay.local.sms;

import static org.junit.Assert.assertEquals;

import android.content.Context;
import android.content.res.Configuration;

import com.familyrelay.local.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.Locale;

/**
 * Guards concatenated string prefixes/suffixes against aapt2 stripping
 * unquoted edge whitespace (e.g. "Authorize " + name becoming "AuthorizeRavi").
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class ResourceSpacingTest {
    private Context localized(String language) {
        Context app = RuntimeEnvironment.getApplication();
        Configuration cfg = new Configuration(app.getResources().getConfiguration());
        cfg.setLocale(new Locale(language));
        return app.createConfigurationContext(cfg);
    }

    @Test
    public void englishConcatenatedPrefixesAndSuffixesKeepSpaces() {
        Context c = localized("en");
        assertEquals("Authorize ", c.getString(R.string.authorize_prefix));
        assertEquals("Phone: ", c.getString(R.string.phone_prefix));
        assertEquals("Full OTPs to: ", c.getString(R.string.forward_full_otp_prefix));
        assertEquals("Remove ", c.getString(R.string.remove_contact_question));
        assertEquals("Forwarding to ", c.getString(R.string.forwarding_to));
        assertEquals(" unread", c.getString(R.string.row_unread_suffix));
        assertEquals("Sent: ", c.getString(R.string.sent_label));
        assertEquals("Received: ", c.getString(R.string.received_label));
        assertEquals("picture, ", c.getString(R.string.picture_label));
        assertEquals(" \u00b7 Sent", c.getString(R.string.sent_suffix));
        assertEquals(" \u00b7 Delivered", c.getString(R.string.delivered_suffix));
        assertEquals(" \u00b7 Not sent", c.getString(R.string.not_sent_suffix));
        assertEquals(" \u00b7 Not downloaded", c.getString(R.string.not_downloaded_suffix));
    }

    @Test
    public void hindiConcatenatedPrefixesAndSuffixesKeepSpaces() {
        Context c = localized("hi");
        assertEquals("अधिकृत करें ", c.getString(R.string.authorize_prefix));
        assertEquals("फ़ोन: ", c.getString(R.string.phone_prefix));
        assertEquals("पूर्ण OTP भेजें: ", c.getString(R.string.forward_full_otp_prefix));
        assertEquals("हटाएँ ", c.getString(R.string.remove_contact_question));
        assertEquals("फ़ॉरवर्डिंग: ", c.getString(R.string.forwarding_to));
        assertEquals(" अपठित", c.getString(R.string.row_unread_suffix));
        assertEquals("भेजा: ", c.getString(R.string.sent_label));
        assertEquals("मिला: ", c.getString(R.string.received_label));
        assertEquals("तस्वीर, ", c.getString(R.string.picture_label));
        assertEquals(" \u00b7 भेजा गया", c.getString(R.string.sent_suffix));
        assertEquals(" \u00b7 पहुँच गया", c.getString(R.string.delivered_suffix));
        assertEquals(" \u00b7 नहीं भेजा गया", c.getString(R.string.not_sent_suffix));
        assertEquals(" \u00b7 डाउनलोड नहीं हुआ", c.getString(R.string.not_downloaded_suffix));
    }
}
