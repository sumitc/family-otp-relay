package com.familyrelay.local.sms;

import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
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
        public final boolean mms;
        public final Bitmap picture;

        Message(long id, String address, String body, long date, int type) {
            this(id, address, body, date, type, false, null);
        }

        Message(long id, String address, String body, long date, int type,
                boolean mms, Bitmap picture) {
            this.id = id;
            this.address = address;
            this.body = body;
            this.date = date;
            this.type = type;
            this.mms = mms;
            this.picture = picture;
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
        final Context proxy = context;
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
            mergeMms(context, proxy, limit, byThread, unread, otpSeen);
            List<Conversation> out = new ArrayList<>();
            for (Conversation item : byThread.values()) {
                Integer count = unread.get(item.threadId);
                boolean otp = Boolean.TRUE.equals(otpSeen.get(item.threadId));
                out.add(new Conversation(item.threadId, item.address, item.snippet,
                        item.date, count == null ? 0 : count, item.category, otp));
            }
            out.sort((a, b) -> Long.compare(b.date, a.date));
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

    private static void mergeMms(Context context, Context proxy, int limit,
                                 Map<Long, Conversation> byThread,
                                 Map<Long, Integer> unread,
                                 Map<Long, Boolean> otpSeen) {
        Cursor cursor = null;
        try {
            cursor = context.getContentResolver().query(
                    Telephony.Mms.CONTENT_URI,
                    new String[]{
                            Telephony.Mms._ID,
                            Telephony.Mms.THREAD_ID,
                            Telephony.Mms.DATE,
                            Telephony.Mms.SUBJECT,
                            Telephony.Mms.MESSAGE_BOX,
                            Telephony.Mms.READ
                    },
                    Telephony.Mms.MESSAGE_BOX + " IN (" + Telephony.Mms.MESSAGE_BOX_INBOX
                            + "," + Telephony.Mms.MESSAGE_BOX_SENT + ")",
                    null, Telephony.Mms.DATE + " DESC");
            if (cursor == null) {
                return;
            }
            int scanned = 0;
            while (cursor.moveToNext() && scanned < limit) {
                scanned++;
                long id = cursor.getLong(0);
                long threadId = cursor.getLong(1);
                if (threadId <= 0) {
                    continue;
                }
                long date = cursor.getLong(2) * 1000L;
                String subject = cursor.getString(3);
                boolean read = cursor.getInt(5) == 1;
                if (!read) {
                    Integer count = unread.get(threadId);
                    unread.put(threadId, count == null ? 1 : count + 1);
                }
                Conversation existing = byThread.get(threadId);
                if (existing != null && existing.date >= date) {
                    continue;
                }
                MmsStore.Content preview = MmsStore.preview(proxy, id);
                String caption = preview.text == null ? "" : preview.text.trim();
                String snippet = !caption.isEmpty() ? caption
                        : preview.pictureCount > 0 ? "Picture message"
                        : subject != null && !subject.isEmpty() ? subject : "Message";
                MessageClassifier.Result result =
                        MessageClassifier.classify(existing == null ? null : existing.address,
                                caption);
                boolean otp = Boolean.TRUE.equals(otpSeen.get(threadId))
                        || result.otp;
                otpSeen.put(threadId, otp);
                String address = existing == null
                        ? MmsStore.fromAddress(proxy, id) : existing.address;
                byThread.put(threadId, new Conversation(threadId, address, snippet, date,
                        0, result.category, otp));
            }
        } catch (RuntimeException e) {
            // Picture messages are additive: SMS stays readable if the
            // provider refuses the MMS table.
            return;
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
            addMms(context, threadId, limit, all);
            all.sort((a, b) -> Long.compare(a.date, b.date));
            List<Message> out = new ArrayList<>(Math.min(all.size(), limit));
            int start = Math.max(0, all.size() - limit);
            for (int i = start; i < all.size(); i++) {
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

    private static void addMms(Context context, long threadId, int limit,
                               List<Message> all) {
        Cursor cursor = null;
        try {
            cursor = context.getContentResolver().query(
                    Telephony.Mms.CONTENT_URI,
                    new String[]{
                            Telephony.Mms._ID,
                            Telephony.Mms.DATE,
                            Telephony.Mms.MESSAGE_BOX
                    },
                    Telephony.Mms.THREAD_ID + "=? AND " + Telephony.Mms.MESSAGE_BOX
                            + " IN (" + Telephony.Mms.MESSAGE_BOX_INBOX
                            + "," + Telephony.Mms.MESSAGE_BOX_SENT + ")",
                    new String[]{Long.toString(threadId)},
                    Telephony.Mms.DATE + " DESC");
            if (cursor == null) {
                return;
            }
            int pictures = 0;
            while (cursor.moveToNext() && (all.size() < limit * 2 || pictures < 12)) {
                long id = cursor.getLong(0);
                long date = cursor.getLong(1) * 1000L;
                int box = cursor.getInt(2);
                MmsStore.Content content = pictures < 12
                        ? MmsStore.content(context, id)
                        : MmsStore.preview(context, id);
                if (content.picture != null) {
                    pictures++;
                }
                String caption = content.text == null ? "" : content.text.trim();
                String body = !caption.isEmpty() ? caption
                        : content.pictureCount > 0 ? "Picture message" : "Message";
                int type = box == Telephony.Mms.MESSAGE_BOX_SENT
                        ? Telephony.Sms.MESSAGE_TYPE_SENT
                        : Telephony.Sms.MESSAGE_TYPE_INBOX;
                all.add(new Message(id, null, body, date, type, true, content.picture));
            }
        } catch (RuntimeException e) {
            // Leave SMS-only threads usable.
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
