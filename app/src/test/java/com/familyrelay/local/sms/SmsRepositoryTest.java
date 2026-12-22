package com.familyrelay.local.sms;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.LinkedHashMap;
import java.util.Map;

/** Thread participant labels, including group picture messages. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class SmsRepositoryTest {

    private static Map<Long, String> people() {
        Map<Long, String> addresses = new LinkedHashMap<>();
        addresses.put(1L, "+919876543210");
        addresses.put(2L, "+919812345678");
        addresses.put(3L, "+919900112233");
        return addresses;
    }

    @Test
    public void singleRecipientUsesTheNumber() {
        assertEquals("+919876543210", SmsRepository.label(people(), "1"));
    }

    @Test
    public void twoRecipientsAreListedTogether() {
        assertEquals("+919876543210, +919812345678",
                SmsRepository.label(people(), "1 2"));
    }

    @Test
    public void groupRecipientsCollapseForMobile() {
        assertEquals("+919876543210 + 2 others",
                SmsRepository.label(people(), "1 2 3"));
    }

    @Test
    public void codeSectionsMatchDayBoundaries() {
        long today = 1_000L;
        long yesterday = 0L;
        assertEquals(com.familyrelay.local.R.string.today,
                CodesActivity.section(today, today, yesterday));
        assertEquals(com.familyrelay.local.R.string.yesterday,
                CodesActivity.section(500L, today, yesterday));
        assertEquals(com.familyrelay.local.R.string.earlier,
                CodesActivity.section(-1L, today, yesterday));
    }

    @Test
    public void brokenMmsAddressDoesNotBecomeTheSenderLabel() {
        assertEquals("Unknown", SmsRepository.title(
                "䰀awan䘀砀礀䘀稀欀䘀䌀 debit card"));
        assertEquals("+91 98765 43210", SmsRepository.title(
                "\u0000+91 98765 43210\uFFFD"));
        assertEquals("Unknown", SmsRepository.title(
                "mfyg63dmn5ptenc7g5pws3tt"));
        assertEquals("Ravi Kumar", SmsRepository.title("Ravi Kumar"));
        assertEquals("ravi@example.com", SmsRepository.title("ravi@example.com"));
        assertEquals("Licious", SmsRepository.title(
                "licious_lcb9r7m6_agent@rbm.google.com"));
        assertEquals("Licious", SmsRepository.title(
                "licious_lcb9r7m6_agent@rbm.goog"));
        assertEquals("Food Express", SmsRepository.title(
                "food_express_a1b2c3_agent@rbm.google.com"));
        assertEquals("Unknown", SmsRepository.title(
                "agent_a1b2c3@rbm.google.com"));
        assertNull(SmsRepository.label(new java.util.LinkedHashMap<Long, String>() {{
            put(1L, "䰀awan䘀砀礀䘀稀欀䘀䌀");
        }}, "1"));
    }

    @Test
    public void rbmAddressIsPrettifiedOnlyForDisplay() {
        String raw = "licious_lcb9r7m6_agent@rbm.google.com";
        assertEquals(raw, AddressText.clean(raw));
        assertEquals("Licious", AddressText.display(raw));
    }

    @Test
    public void sameDayRowTimeAlwaysKeepsTheMinutes() {
        String stamp = SmsRepository.time(System.currentTimeMillis());
        assertTrue("same-day row time lost its minutes: " + stamp,
                stamp.matches("\\d{1,2}:\\d{2}"));
    }

    @Test
    public void singleDigitMinutesKeepTheirLeadingZero() {
        java.util.Calendar when = java.util.Calendar.getInstance();
        when.set(java.util.Calendar.HOUR_OF_DAY, 9);
        when.set(java.util.Calendar.MINUTE, 5);
        String stamp = SmsRepository.time(when.getTimeInMillis());
        assertTrue("leading zero lost: " + stamp, stamp.endsWith(":05"));
        assertTrue("full timestamp lost minutes: "
                        + SmsRepository.fullTime(when.getTimeInMillis()),
                SmsRepository.fullTime(when.getTimeInMillis()).contains(":05"));
    }

    @Test
    public void unknownOrEmptyIdsFallBack() {
        assertNull(SmsRepository.label(people(), null));
        assertNull(SmsRepository.label(people(), ""));
        assertNull(SmsRepository.label(people(), "9"));
    }

    @Test
    public void codesIncludesForwardedRelaySmsWithTheRealCode() {
        android.content.Context app = org.robolectric.RuntimeEnvironment.getApplication();
        long now = System.currentTimeMillis();
        android.database.MatrixCursor rows = new android.database.MatrixCursor(
                new String[]{"_id", "thread_id", "address", "body", "date"});
        addInboxRow(rows, 3, 7, "+919812345678",
                "[Family Relay]\nFrom: 51234\nYour OTP is 777888. Do not share it.",
                now);
        addInboxRow(rows, 2, 2, "VM-HDFCBK",
                "Your OTP is 482915. Do not share it.", now - 1000L);
        addInboxRow(rows, 1, 7, "+919812345678", "Dinner at 8?", now - 2000L);
        org.robolectric.Shadows.shadowOf(app.getContentResolver()).setCursor(
                android.provider.Telephony.Sms.CONTENT_URI,
                new InMemoryCursor(rows));

        java.util.List<SmsRepository.Code> codes = SmsRepository.codes(app, 20);
        assertEquals(2, codes.size());
        assertEquals("777888", codes.get(0).code);
        assertEquals("+919812345678", codes.get(0).address);
        assertEquals("482915", codes.get(1).code);
    }

    /** Minimal BaseCursor adapter so ShadowContentResolver can serve SMS rows. */
    private static final class InMemoryCursor
            extends org.robolectric.fakes.BaseCursor {
        private final android.database.MatrixCursor rows;

        InMemoryCursor(android.database.MatrixCursor rows) {
            this.rows = rows;
        }

        @Override
        public int getCount() {
            return rows.getCount();
        }

        @Override
        public int getPosition() {
            return rows.getPosition();
        }

        @Override
        public boolean moveToPosition(int position) {
            return rows.moveToPosition(position);
        }

        @Override
        public boolean moveToNext() {
            return rows.moveToNext();
        }

        @Override
        public int getColumnIndex(String columnName) {
            return rows.getColumnIndex(columnName);
        }

        @Override
        public String[] getColumnNames() {
            return rows.getColumnNames();
        }

        @Override
        public String getString(int index) {
            return rows.getString(index);
        }

        @Override
        public long getLong(int index) {
            return rows.getLong(index);
        }

        @Override
        public void close() {
            rows.close();
        }
    }

    private static void addInboxRow(android.database.MatrixCursor rows, long id,
                                    long threadId, String address, String body,
                                    long date) {
        rows.addRow(new Object[]{id, threadId, address, body, date});
    }
}
