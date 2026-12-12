package com.familyrelay.local.sms;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.provider.Telephony;

import com.familyrelay.local.sms.MessageClassifier.Category;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Read-only access to the Telephony provider. The provider is the source of truth. */
public final class SmsRepository {

    public static final class Conversation {
        public final long threadId;
        public final String address;
        public final String snippet;
        public final long date;
        public final int unread;
        public final Category category;
        public final boolean otp;

        Conversation(long threadId, String address, String snippet, long date,
                     int unread, Category category, boolean otp) {
            this.threadId = threadId;
            this.address = address;
            this.snippet = snippet;
            this.date = date;
            this.unread = unread;
            this.category = category;
            this.otp = otp;
        }
    }

    public static final class Message {
        public final long id;
        public final String address;
        public final String body;
        public final long date;
        public final int type;

        Message(long id, String address, String body, long date, int type) {
            this.id = id;
            this.address = address;
            this.body = body;
            this.date = date;
            this.type = type;
        }

        public boolean outgoing() {
            return type == Telephony.Sms.MESSAGE_TYPE_SENT
                    || type == Telephony.Sms.MESSAGE_TYPE_OUTBOX
                    || type == Telephony.Sms.MESSAGE_TYPE_FAILED;
        }
    }

    private SmsRepository() {
    }

    public static List<Conversation> conversations(Context context, int limit) {
        Map<Long, Conversation> byThread = new LinkedHashMap<>();
        Map<Long, Boolean> otpSeen = new LinkedHashMap<>();
        Map<Long, Integer> unread = new LinkedHashMap<>();
        Cursor cursor = null;
        try {
            cursor = context.getContentResolver().query(
                    Telephony.Sms.Inbox.CONTENT_URI,
                    new String[]{
                            Telephony.Sms._ID,
                            Telephony.Sms.THREAD_ID,
                            Telephony.Sms.ADDRESS,
                            Telephony.Sms.BODY,
                            Telephony.Sms.DATE,
                            Telephony.Sms.READ
                    },
                    null, null, Telephony.Sms.DATE + " DESC");
            if (cursor == null) {
                throw new IllegalStateException("The SMS provider is unavailable.");
            }
            int scanned = 0;
            while (cursor.moveToNext() && scanned < limit) {
                scanned++;
                long threadId = cursor.getLong(1);
                String address = value(cursor.getString(2));
                String body = value(cursor.getString(3));
                long date = cursor.getLong(4);
                boolean read = cursor.getInt(5) == 1;
                MessageClassifier.Result result = MessageClassifier.classify(address, body);
                otpSeen.put(threadId, Boolean.TRUE.equals(otpSeen.get(threadId)) || result.otp);
                if (!read) {
                    Integer count = unread.get(threadId);
                    unread.put(threadId, count == null ? 1 : count + 1);
                }
                if (!byThread.containsKey(threadId)) {
                    byThread.put(threadId, new Conversation(
                            threadId, address, body, date, 0, result.category, result.otp));
                }
            }
            List<Conversation> out = new ArrayList<>();
            for (Conversation item : byThread.values()) {
                Integer count = unread.get(item.threadId);
                boolean otp = Boolean.TRUE.equals(otpSeen.get(item.threadId));
                out.add(new Conversation(item.threadId, item.address, item.snippet,
                        item.date, count == null ? 0 : count, item.category, otp));
            }
            return out;
        } catch (SecurityException e) {
            throw new IllegalStateException(
                    "Allow SMS access to show your messages.", e);
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
    }

    public static List<Message> thread(Context context, long threadId, int limit) {
        List<Message> all = new ArrayList<>();
        Cursor cursor = null;
        try {
            cursor = context.getContentResolver().query(
                    Telephony.Sms.CONTENT_URI,
                    new String[]{
                            Telephony.Sms._ID,
                            Telephony.Sms.ADDRESS,
                            Telephony.Sms.BODY,
                            Telephony.Sms.DATE,
                            Telephony.Sms.TYPE
                    },
                    Telephony.Sms.THREAD_ID + "=?",
                    new String[]{Long.toString(threadId)},
                    Telephony.Sms.DATE + " DESC");
            if (cursor == null) {
                throw new IllegalStateException("The SMS provider is unavailable.");
            }
            while (cursor.moveToNext() && all.size() < limit) {
                all.add(new Message(cursor.getLong(0), value(cursor.getString(1)),
                        value(cursor.getString(2)), cursor.getLong(3), cursor.getInt(4)));
            }
            List<Message> out = new ArrayList<>(all.size());
            for (int i = all.size() - 1; i >= 0; i--) {
                out.add(all.get(i));
            }
            return out;
        } catch (SecurityException e) {
            throw new IllegalStateException(
                    "Allow SMS access to show this conversation.", e);
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
    }

    public static long threadIdFor(Context context, String address) {
        try {
            return Telephony.Threads.getOrCreateThreadId(context, address);
        } catch (RuntimeException e) {
            return -1L;
        }
    }

    public static String title(String address) {
        if (address == null || address.trim().isEmpty()) {
            return "Unknown";
        }
        return address.trim();
    }

    public static String initials(String address) {
        String title = title(address);
        StringBuilder digits = new StringBuilder();
        StringBuilder letters = new StringBuilder();
        for (int i = 0; i < title.length(); i++) {
            char c = title.charAt(i);
            if (Character.isDigit(c) && digits.length() < 4) {
                digits.append(c);
            } else if (Character.isLetter(c) && letters.length() < 4) {
                letters.append(c);
            }
        }
        if (letters.length() >= 2) {
            return letters.substring(0, 2).toUpperCase(Locale.ROOT);
        }
        if (digits.length() >= 2) {
            return digits.substring(digits.length() - 2);
        }
        String clean = title.replaceAll("[^\\p{L}\\p{N}]", "");
        return clean.isEmpty() ? "#" : clean.substring(0, Math.min(2, clean.length()))
                .toUpperCase(Locale.ROOT);
    }

    public static String time(long when) {
        Calendar then = Calendar.getInstance();
        then.setTimeInMillis(when);
        Calendar now = Calendar.getInstance();
        boolean sameDay = then.get(Calendar.YEAR) == now.get(Calendar.YEAR)
                && then.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR);
        String pattern = sameDay ? "HH:mm"
                : then.get(Calendar.YEAR) == now.get(Calendar.YEAR) ? "d MMM" : "d MMM yy";
        return new SimpleDateFormat(pattern, Locale.getDefault()).format(new Date(when));
    }

    public static String fullTime(long when) {
        return new SimpleDateFormat("d MMM, HH:mm", Locale.getDefault())
                .format(new Date(when));
    }

    private static String value(String value) {
        return value == null ? "" : value;
    }
}
