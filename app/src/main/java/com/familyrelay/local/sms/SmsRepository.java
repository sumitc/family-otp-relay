package com.familyrelay.local.sms;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.graphics.Bitmap;
import android.provider.Telephony;

import com.familyrelay.local.OtpDetector;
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
        public final String title;
        public final String snippet;
        public final long date;
        public final int unread;
        public final Category category;
        public final boolean otp;

        Conversation(long threadId, String address, String title, String snippet,
                     long date, int unread, Category category, boolean otp) {
            this.threadId = threadId;
            this.address = address;
            this.title = title;
            this.snippet = snippet;
            this.date = date;
            this.unread = unread;
            this.category = category;
            this.otp = otp;
        }
    }

    public static final class Code {
        public final long id;
        public final long threadId;
        public final String address;
        public final String body;
        public final String code;
        public final long date;

        Code(long id, long threadId, String address, String body, String code,
             long date) {
            this.id = id;
            this.threadId = threadId;
            this.address = address;
            this.body = body;
            this.code = code;
            this.date = date;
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
        public final int status;
        public final boolean pending;

        Message(long id, String address, String body, long date, int type) {
            this(id, address, body, date, type, false, null, -1);
        }

        Message(long id, String address, String body, long date, int type,
                boolean mms, Bitmap picture) {
            this(id, address, body, date, type, mms, picture, -1);
        }

        Message(long id, String address, String body, long date, int type,
                boolean mms, Bitmap picture, int status) {
            this(id, address, body, date, type, mms, picture, status, false);
        }

        Message(long id, String address, String body, long date, int type,
                boolean mms, Bitmap picture, int status, boolean pending) {
            this.id = id;
            this.address = address;
            this.body = body;
            this.date = date;
            this.type = type;
            this.mms = mms;
            this.picture = picture;
            this.status = status;
            this.pending = pending;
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
        return conversations(context, limit, false);
    }

    /** Inbox list, or the archive when {@code archived} is true. */
    public static List<Conversation> conversations(Context context, int limit,
                                                   boolean archived) {
        final Context proxy = context;
        Map<Long, Conversation> byThread = new LinkedHashMap<>();
        Map<Long, Boolean> otpSeen = new LinkedHashMap<>();
        Map<Long, Integer> unread = new LinkedHashMap<>();
        Cursor cursor = null;
        try {
            cursor = context.getContentResolver().query(
                    Telephony.Sms.CONTENT_URI,
                    new String[]{
                            Telephony.Sms._ID,
                            Telephony.Sms.THREAD_ID,
                            Telephony.Sms.ADDRESS,
                            Telephony.Sms.BODY,
                            Telephony.Sms.DATE,
                            Telephony.Sms.READ,
                            Telephony.Sms.TYPE
                    },
                    Telephony.Sms.TYPE + " IN (" + Telephony.Sms.MESSAGE_TYPE_INBOX
                            + "," + Telephony.Sms.MESSAGE_TYPE_SENT
                            + "," + Telephony.Sms.MESSAGE_TYPE_OUTBOX
                            + "," + Telephony.Sms.MESSAGE_TYPE_FAILED
                            + "," + Telephony.Sms.MESSAGE_TYPE_QUEUED + ")",
                    null, Telephony.Sms.DATE + " DESC");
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
                boolean incoming = cursor.getInt(6) == Telephony.Sms.MESSAGE_TYPE_INBOX;
                MessageClassifier.Result result = MessageClassifier.classify(address, body);
                if (incoming) {
                    otpSeen.put(threadId,
                            Boolean.TRUE.equals(otpSeen.get(threadId)) || result.otp);
                    if (!read) {
                        Integer count = unread.get(threadId);
                        unread.put(threadId, count == null ? 1 : count + 1);
                    }
                }
                if (!byThread.containsKey(threadId)) {
                    byThread.put(threadId, new Conversation(threadId, address, address,
                            body, date, 0, result.category, incoming && result.otp));
                }
            }
            mergeMms(context, proxy, limit, byThread, unread, otpSeen);
            Map<Long, String> titles = threadTitles(context);
            List<Conversation> out = new ArrayList<>();
            for (Conversation item : byThread.values()) {
                Integer count = unread.get(item.threadId);
                boolean otp = Boolean.TRUE.equals(otpSeen.get(item.threadId));
                String title = titles.get(item.threadId);
                out.add(new Conversation(item.threadId, item.address,
                        title == null ? item.address : title, item.snippet,
                        item.date, count == null ? 0 : count, item.category, otp));
            }
            out.sort((a, b) -> Long.compare(b.date, a.date));
            if (archived) {
                return onlyArchived(context, out);
            }
            return withoutArchived(context, out);
        } catch (SecurityException e) {
            throw new IllegalStateException(
                    "Allow SMS access to show your messages.", e);
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
    }

    /**
     * Provider-wide message search. Matches SMS bodies and picture captions,
     * then collapses hits to one row per conversation, newest first.
     */
    public static List<Conversation> search(Context context, String query, int limit) {
        return search(context, query, limit, false);
    }

    /** Provider-wide search, optionally limited to archived conversations. */
    public static List<Conversation> search(Context context, String query, int limit,
                                            boolean archived) {
        String term = query == null ? "" : query.trim();
        if (term.isEmpty()) {
            return conversations(context, limit, archived);
        }
        String pattern = "%" + term
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_") + "%";
        Map<Long, String> titles = threadTitles(context);
        Map<Long, Conversation> byThread = new LinkedHashMap<>();
        Cursor cursor = null;
        try {
            cursor = context.getContentResolver().query(
                    Telephony.Sms.CONTENT_URI,
                    new String[]{
                            Telephony.Sms._ID,
                            Telephony.Sms.THREAD_ID,
                            Telephony.Sms.ADDRESS,
                            Telephony.Sms.BODY,
                            Telephony.Sms.DATE,
                            Telephony.Sms.TYPE
                    },
                    Telephony.Sms.BODY + " LIKE ? ESCAPE '\\' AND " + Telephony.Sms.TYPE
                            + " IN (" + Telephony.Sms.MESSAGE_TYPE_INBOX
                            + "," + Telephony.Sms.MESSAGE_TYPE_SENT
                            + "," + Telephony.Sms.MESSAGE_TYPE_OUTBOX
                            + "," + Telephony.Sms.MESSAGE_TYPE_FAILED
                            + "," + Telephony.Sms.MESSAGE_TYPE_QUEUED + ")",
                    new String[]{pattern}, Telephony.Sms.DATE + " DESC");
            if (cursor != null) {
                int scanned = 0;
                while (cursor.moveToNext() && scanned < limit * 2) {
                    scanned++;
                    long threadId = cursor.getLong(1);
                    String address = value(cursor.getString(2));
                    String body = value(cursor.getString(3));
                    long date = cursor.getLong(4);
                    boolean incoming = cursor.getInt(5) == Telephony.Sms.MESSAGE_TYPE_INBOX;
                    Conversation existing = byThread.get(threadId);
                    if (existing != null && existing.date >= date) {
                        continue;
                    }
                    MessageClassifier.Result result =
                            MessageClassifier.classify(address, body);
                    byThread.put(threadId, new Conversation(threadId, address,
                            titles.containsKey(threadId) ? titles.get(threadId) : address,
                            body, date, 0, result.category, incoming && result.otp));
                }
            }
        } catch (RuntimeException e) {
            // Fall through to picture results, then to whatever matched already.
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        searchMms(context, pattern, titles, byThread, limit);
        List<Conversation> out = new ArrayList<>(byThread.values());
        out.sort((a, b) -> Long.compare(b.date, a.date));
        if (out.size() > limit) {
            out = new ArrayList<>(out.subList(0, limit));
        }
        return archived ? onlyArchived(context, out) : withoutArchived(context, out);
    }

    /**
     * Verification codes from received messages, newest first. Read-only:
     * callers copy a code and never remove the source row.
     */
    public static List<Code> codes(Context context, int limit) {
        List<Code> out = new ArrayList<>();
        Cursor cursor = null;
        try {
            cursor = context.getContentResolver().query(
                    Telephony.Sms.CONTENT_URI,
                    new String[]{
                            Telephony.Sms._ID,
                            Telephony.Sms.THREAD_ID,
                            Telephony.Sms.ADDRESS,
                            Telephony.Sms.BODY,
                            Telephony.Sms.DATE
                    },
                    Telephony.Sms.TYPE + "=?",
                    new String[]{Integer.toString(Telephony.Sms.MESSAGE_TYPE_INBOX)},
                    Telephony.Sms.DATE + " DESC");
            if (cursor == null) {
                return out;
            }
            int scanned = 0;
            while (cursor.moveToNext() && scanned < limit * 4 && out.size() < limit) {
                scanned++;
                String body = value(cursor.getString(3));
                String code = OtpDetector.findCode(body);
                if (code == null) {
                    continue;
                }
                out.add(new Code(cursor.getLong(0), cursor.getLong(1),
                        value(cursor.getString(2)), body, code, cursor.getLong(4)));
            }
            return out;
        } catch (SecurityException e) {
            throw new IllegalStateException(
                    "Allow SMS access to show your codes.", e);
        } catch (RuntimeException e) {
            return out;
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
    }

    private static List<Conversation> onlyArchived(Context context,
                                                   List<Conversation> items) {
        Map<Long, Boolean> flags = archiveFlags(context);
        List<Conversation> out = new ArrayList<>();
        for (Conversation item : items) {
            if (Boolean.TRUE.equals(flags.get(item.threadId))) {
                out.add(item);
            }
        }
        return out;
    }

    private static List<Conversation> withoutArchived(Context context,
                                                      List<Conversation> items) {
        Map<Long, Boolean> flags = archiveFlags(context);
        if (flags.isEmpty()) {
            return items;
        }
        List<Conversation> out = new ArrayList<>();
        for (Conversation item : items) {
            if (!Boolean.TRUE.equals(flags.get(item.threadId))) {
                out.add(item);
            }
        }
        return out;
    }

    /** Thread id to archived flag, from the provider's thread table. */
    private static Map<Long, Boolean> archiveFlags(Context context) {
        Map<Long, Boolean> flags = new LinkedHashMap<>();
        Cursor cursor = null;
        try {
            cursor = context.getContentResolver().query(
                    Uri.parse("content://mms-sms/conversations?simple=true"),
                    new String[]{"_id", "archived"}, null, null, null);
            if (cursor == null) {
                return flags;
            }
            while (cursor.moveToNext()) {
                if (cursor.getInt(1) == 1) {
                    flags.put(cursor.getLong(0), Boolean.TRUE);
                }
            }
        } catch (RuntimeException e) {
            Diagnostics.record("archive flags unavailable");
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        return flags;
    }

    /**
     * Moves a conversation in or out of the archive. Only the collection URI
     * writes the thread table; the per-thread URI updates pdu and sms, which
     * have no archived column. Messages themselves are kept.
     */
    public static boolean setArchived(Context context, long threadId, boolean archived) {
        if (threadId <= 0) {
            return false;
        }
        ContentValues values = new ContentValues();
        values.put("archived", archived ? 1 : 0);
        try {
            int changed = context.getContentResolver().update(
                    Uri.parse("content://mms-sms/conversations"),
                    values, "_id=?", new String[]{Long.toString(threadId)});
            return changed > 0;
        } catch (RuntimeException e) {
            Diagnostics.record("archive failed: " + e.getClass().getSimpleName());
            return false;
        }
    }

    private static void searchMms(Context context, String pattern, Map<Long, String> titles,
                                  Map<Long, Conversation> byThread, int limit) {
        Map<Long, String> captions = new LinkedHashMap<>();
        Cursor cursor = null;
        try {
            cursor = context.getContentResolver().query(
                    Telephony.Mms.Part.CONTENT_URI,
                    new String[]{Telephony.Mms.Part.MSG_ID, Telephony.Mms.Part.TEXT},
                    Telephony.Mms.Part.TEXT + " LIKE ? ESCAPE '\\' AND "
                            + Telephony.Mms.Part.CONTENT_TYPE + "=?",
                    new String[]{pattern, "text/plain"}, null);
            if (cursor == null) {
                return;
            }
            while (cursor.moveToNext() && captions.size() < limit) {
                long mid = cursor.getLong(0);
                String text = value(cursor.getString(1)).trim();
                if (mid > 0 && !text.isEmpty() && !captions.containsKey(mid)) {
                    captions.put(mid, text);
                }
            }
        } catch (RuntimeException e) {
            return;
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        if (captions.isEmpty()) {
            return;
        }

        StringBuilder ids = new StringBuilder();
        for (Long mid : captions.keySet()) {
            if (ids.length() > 0) {
                ids.append(',');
            }
            ids.append(mid);
        }
        cursor = null;
        try {
            cursor = context.getContentResolver().query(
                    Telephony.Mms.CONTENT_URI,
                    new String[]{
                            Telephony.Mms._ID,
                            Telephony.Mms.THREAD_ID,
                            Telephony.Mms.DATE,
                            Telephony.Mms.SUBJECT,
                            Telephony.Mms.MESSAGE_BOX
                    },
                    Telephony.Mms._ID + " IN (" + ids + ")",
                    null, Telephony.Mms.DATE + " DESC");
            if (cursor == null) {
                return;
            }
            while (cursor.moveToNext()) {
                long id = cursor.getLong(0);
                long threadId = cursor.getLong(1);
                long date = cursor.getLong(2) * 1000L;
                String subject = cursor.getString(3);
                int box = cursor.getInt(4);
                if (threadId <= 0) {
                    continue;
                }
                Conversation existing = byThread.get(threadId);
                if (existing != null && existing.date >= date) {
                    continue;
                }
                String caption = captions.get(id);
                String snippet = caption != null ? caption
                        : subject != null && !subject.trim().isEmpty()
                        ? subject.trim() : "Picture message";
                String address = existing == null
                        ? MmsStore.fromAddress(context, id) : existing.address;
                MessageClassifier.Result result =
                        MessageClassifier.classify(address, snippet);
                byThread.put(threadId, new Conversation(threadId,
                        address == null ? "" : address,
                        titles.containsKey(threadId) ? titles.get(threadId)
                                : address == null ? "Unknown" : address,
                        snippet, date, 0, result.category,
                        box == Telephony.Mms.MESSAGE_BOX_INBOX && result.otp));
            }
        } catch (RuntimeException e) {
            // SMS hits remain usable.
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
                int box = cursor.getInt(4);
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
                        || (box == Telephony.Mms.MESSAGE_BOX_INBOX && result.otp);
                otpSeen.put(threadId, otp);
                String address = existing == null
                        ? MmsStore.fromAddress(proxy, id) : existing.address;
                byThread.put(threadId, new Conversation(threadId, address, address,
                        snippet, date, 0, result.category, otp));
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
                            Telephony.Sms.TYPE,
                            Telephony.Sms.STATUS
                    },
                    Telephony.Sms.THREAD_ID + "=?",
                    new String[]{Long.toString(threadId)},
                    Telephony.Sms.DATE + " DESC");
            if (cursor == null) {
                throw new IllegalStateException("The SMS provider is unavailable.");
            }
            while (cursor.moveToNext() && all.size() < limit) {
                all.add(new Message(cursor.getLong(0), value(cursor.getString(1)),
                        value(cursor.getString(2)), cursor.getLong(3),
                        cursor.getInt(4), false, null, cursor.getInt(5)));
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
                            Telephony.Mms.MESSAGE_BOX,
                            Telephony.Mms.MESSAGE_TYPE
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
                boolean pending = cursor.getInt(3) == MmsPending.NOTIFICATION_IND;
                if (pending) {
                    String failed = MmsPending.failure(context, id);
                    String body = failed == null
                            ? "Tap to download" : "Tap to download \u00b7 " + failed;
                    all.add(new Message(id, null, body, date,
                            Telephony.Sms.MESSAGE_TYPE_INBOX, true, null, -1, true));
                    continue;
                }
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

    /** Resolves participant names for every thread in one pass. */
    public static Map<Long, String> threadTitles(Context context) {
        Map<Long, String> addresses = canonicalAddresses(context);
        Map<Long, String> titles = new LinkedHashMap<>();
        if (addresses.isEmpty()) {
            return titles;
        }
        Cursor cursor = null;
        try {
            cursor = context.getContentResolver().query(
                    Uri.parse("content://mms-sms/conversations?simple=true"),
                    new String[]{"_id", "recipient_ids"}, null, null, null);
            if (cursor == null) {
                return titles;
            }
            while (cursor.moveToNext()) {
                String label = label(context, addresses, cursor.getString(1));
                if (label != null) {
                    titles.put(cursor.getLong(0), label);
                }
            }
        } catch (RuntimeException e) {
            return titles;
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        return titles;
    }

    /** One thread's participants in canonical order. */
    public static List<String> participants(Context context, long threadId) {
        Map<Long, String> addresses = canonicalAddresses(context);
        if (addresses.isEmpty()) {
            return new ArrayList<>();
        }
        Cursor cursor = null;
        try {
            cursor = context.getContentResolver().query(
                    Uri.parse("content://mms-sms/conversations?simple=true"),
                    new String[]{"recipient_ids"},
                    "_id=?", new String[]{Long.toString(threadId)}, null);
            if (cursor != null && cursor.moveToFirst()) {
                return people(addresses, cursor.getString(0));
            }
        } catch (RuntimeException e) {
            // Fall back to the address carried by the intent.
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        return new ArrayList<>();
    }

    /** One thread's participant label, used by the conversation header. */
    public static String threadTitle(Context context, long threadId, String fallback) {
        String label = participantLabel(context, participants(context, threadId));
        return label == null ? fallback : label;
    }

    private static Map<Long, String> canonicalAddresses(Context context) {
        Map<Long, String> addresses = new LinkedHashMap<>();
        Cursor cursor = null;
        try {
            cursor = context.getContentResolver().query(
                    Uri.parse("content://mms-sms/canonical-addresses"),
                    new String[]{"_id", "address"}, null, null, null);
            if (cursor == null) {
                return addresses;
            }
            while (cursor.moveToNext()) {
                addresses.put(cursor.getLong(0), cursor.getString(1));
            }
        } catch (RuntimeException e) {
            return addresses;
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        return addresses;
    }

    static String label(Map<Long, String> addresses, String ids) {
        return participantLabel(people(addresses, ids));
    }

    static String label(Context context, Map<Long, String> addresses, String ids) {
        return participantLabel(context, people(addresses, ids));
    }

    private static List<String> people(Map<Long, String> addresses, String ids) {
        List<String> people = new ArrayList<>();
        if (ids == null || ids.trim().isEmpty()) {
            return people;
        }
        for (String id : ids.trim().split("\\s+")) {
            try {
                String value = addresses.get(Long.parseLong(id));
                if (value != null && !value.trim().isEmpty() && !people.contains(value)) {
                    people.add(value);
                }
            } catch (NumberFormatException ignored) {
                // A malformed thread row should not hide the rest.
            }
        }
        return people;
    }

    static String participantLabel(Context context, List<String> people) {
        return participantLabel(ContactNames.apply(context, people));
    }

    static String participantLabel(List<String> people) {
        if (people == null) {
            return null;
        }
        List<String> clean = new ArrayList<>();
        for (String person : people) {
            String value = AddressText.display(person);
            if (value != null && !clean.contains(value)) {
                clean.add(value);
            }
        }
        if (clean.isEmpty()) {
            return null;
        }
        if (clean.size() == 1) {
            return clean.get(0);
        }
        if (clean.size() == 2) {
            return clean.get(0) + ", " + clean.get(1);
        }
        return clean.get(0) + " + " + (clean.size() - 1) + " others";
    }

    /** Marks a whole thread read; allowed only while Improm is the SMS app. */
    public static void markRead(Context context, long threadId) {
        String[] args = {Long.toString(threadId)};
        try {
            ContentValues values = new ContentValues();
            values.put(Telephony.Sms.READ, 1);
            values.put(Telephony.Sms.SEEN, 1);
            context.getContentResolver().update(Telephony.Sms.CONTENT_URI, values,
                    Telephony.Sms.THREAD_ID + "=? AND " + Telephony.Sms.READ + "=0", args);
            values.clear();
            values.put(Telephony.Mms.READ, 1);
            values.put(Telephony.Mms.SEEN, 1);
            context.getContentResolver().update(Telephony.Mms.CONTENT_URI, values,
                    Telephony.Mms.THREAD_ID + "=? AND " + Telephony.Mms.READ + "=0", args);
        } catch (RuntimeException e) {
            Diagnostics.record("mark read failed");
        }
    }

    /**
     * Clears the read flag on the newest incoming message so the thread comes
     * back with a single unread badge, not one per historical message.
     */
    public static void markUnread(Context context, long threadId) {
        String[] args = {Long.toString(threadId)};
        long smsId = -1L;
        long smsDate = -1L;
        long mmsId = -1L;
        long mmsDate = -1L;
        Cursor cursor = null;
        try {
            cursor = context.getContentResolver().query(Telephony.Sms.CONTENT_URI,
                    new String[]{Telephony.Sms._ID, Telephony.Sms.DATE},
                    Telephony.Sms.THREAD_ID + "=? AND " + Telephony.Sms.TYPE + "="
                            + Telephony.Sms.MESSAGE_TYPE_INBOX,
                    args, Telephony.Sms.DATE + " DESC");
            if (cursor != null && cursor.moveToFirst()) {
                smsId = cursor.getLong(0);
                smsDate = cursor.getLong(1);
            }
        } catch (RuntimeException e) {
            Diagnostics.record("mark unread lookup failed");
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        cursor = null;
        try {
            cursor = context.getContentResolver().query(Telephony.Mms.CONTENT_URI,
                    new String[]{Telephony.Mms._ID, Telephony.Mms.DATE},
                    Telephony.Mms.THREAD_ID + "=? AND " + Telephony.Mms.MESSAGE_BOX + "="
                            + Telephony.Mms.MESSAGE_BOX_INBOX,
                    args, Telephony.Mms.DATE + " DESC");
            if (cursor != null && cursor.moveToFirst()) {
                mmsId = cursor.getLong(0);
                mmsDate = cursor.getLong(1) * 1000L;
            }
        } catch (RuntimeException e) {
            Diagnostics.record("mark unread lookup failed");
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        try {
            ContentValues values = new ContentValues();
            values.put(Telephony.Sms.READ, 0);
            values.put(Telephony.Sms.SEEN, 0);
            values.put(Telephony.Mms.READ, 0);
            values.put(Telephony.Mms.SEEN, 0);
            ContentResolver resolver = context.getContentResolver();
            if (smsId > 0 && smsDate >= mmsDate) {
                resolver.update(ContentUris.withAppendedId(
                        Telephony.Sms.CONTENT_URI, smsId), values, null, null);
            } else if (mmsId > 0) {
                resolver.update(ContentUris.withAppendedId(
                        Telephony.Mms.CONTENT_URI, mmsId), values, null, null);
            }
        } catch (RuntimeException e) {
            Diagnostics.record("mark unread failed");
        }
    }

    /** Deletes every SMS and picture message in a thread. */
    public static boolean deleteThread(Context context, long threadId) {
        if (threadId <= 0) {
            return false;
        }
        try {
            Uri thread = Uri.parse("content://mms-sms/conversations/" + threadId);
            return context.getContentResolver().delete(thread, null, null) > 0;
        } catch (RuntimeException e) {
            Diagnostics.record("delete failed: " + e.getClass().getSimpleName());
            return false;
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
        String clean = AddressText.display(address);
        return clean == null ? "Unknown" : clean;
    }

    /** Display title with an opt-in phonebook name when one is available. */
    public static String title(Context context, String address) {
        String name = ContactNames.name(context, address);
        return name == null ? title(address) : name;
    }

    public static String initials(String address) {
        return initialsFromTitle(title(address));
    }

    public static String initials(Context context, String address) {
        return initialsFromTitle(title(context, address));
    }

    private static String initialsFromTitle(String title) {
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
