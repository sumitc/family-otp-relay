package com.familyrelay.local.sms;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.familyrelay.local.OtpDetector;
import com.familyrelay.local.sms.MessageClassifier.Category;
import com.familyrelay.local.sms.MessageClassifier.Result;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Golden set gate for M4.d. Every line in the fixture is an anonymised real
 * SMS; the classifier must agree with the expected category and OTP flag.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class ClassifierGoldenTest {
    private static final String FIXTURE = "/sms-classifier-samples.txt";
    private static final int MINIMUM_SAMPLES = 30;

    @Test
    public void goldenSetAgreesWithExpectations() throws Exception {
        List<String> failures = new ArrayList<>();
        int samples = 0;
        for (String line : fixture()) {
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            String[] fields = line.split("\\|", 4);
            assertEquals("bad fixture line: " + line, 4, fields.length);
            Category expected = Category.valueOf(
                    fields[0].trim().toUpperCase(Locale.ROOT));
            boolean otp = "1".equals(fields[1].trim());
            String address = fields[2].trim();
            String body = fields[3].trim();
            samples++;

            Result result = MessageClassifier.classify(address, body);
            if (result.category != expected || result.otp != otp) {
                failures.add(expected + (otp ? "+otp" : "")
                        + " expected, got " + result.category
                        + (result.otp ? "+otp" : "")
                        + " (" + result.reason + "): " + body);
            }
            if (otp) {
                assertNotNull("expected a code in: " + body,
                        OtpDetector.findCode(body));
            } else if (expected == Category.PERSONAL
                    || expected == Category.PROMOTIONAL) {
                assertEquals("unexpected code in: " + body,
                        null, OtpDetector.findCode(body));
            }
        }
        assertTrue("fixture needs at least " + MINIMUM_SAMPLES + " samples, found "
                + samples, samples >= MINIMUM_SAMPLES);
        assertTrue("golden set failures:\n" + String.join("\n", failures),
                failures.isEmpty());
    }

    private static List<String> fixture() throws Exception {
        InputStream stream = ClassifierGoldenTest.class.getResourceAsStream(FIXTURE);
        assertNotNull("missing " + FIXTURE, stream);
        List<String> lines = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                lines.add(line.trim());
            }
        }
        return lines;
    }
}
