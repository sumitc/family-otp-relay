package com.familyrelay.local.sms;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.provider.ContactsContract;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Phonebook labels for known senders. Nothing is read until the user opts in
 * from the inbox, so startup never asks for contacts access.
 */
final class ContactNames {
    private static final String PREFS = "sms_ui";
    private static final String KEY = "contact_names";
    private static final long TTL_MS = 60_000L;

    private static Map<String, String> cache = Collections.emptyMap();
    private static long cacheAt;

    private ContactNames() {
    }

    static boolean enabled(Context context) {
        if (!granted(context)) {
            return false;
        }
        // No prompt at startup. If permission is already present (user granted
        // it from the menu or system settings), show names by default.
        return prefs(context).getBoolean(KEY, true);
    }

    static void setEnabled(Context context, boolean value) {
        prefs(context).edit().putBoolean(KEY, value).apply();
        clear();
    }

    static boolean granted(Context context) {
        return context.checkSelfPermission(Manifest.permission.READ_CONTACTS)
                == PackageManager.PERMISSION_GRANTED;
    }

    /** Display label for one address, or null when it is not a saved contact. */
    static String name(Context context, String address) {
        if (!enabled(context)) {
            return null;
        }
        String key = key(address);
        return key == null ? null : all(context).get(key);
    }

    /** Keeps raw addresses for sending; only the supplied labels are replaced. */
    static List<String> apply(Context context, List<String> addresses) {
        List<String> out = new ArrayList<>();
        if (addresses == null) {
            return out;
        }
        for (String address : addresses) {
            String name = name(context, address);
            out.add(name == null ? address : name);
        }
        return out;
    }

    /** Last ten digits, so +91, 0 and formatted numbers match the same contact. */
    static String key(String address) {
        if (address == null) {
            return null;
        }
        StringBuilder digits = new StringBuilder();
        for (int i = 0; i < address.length(); i++) {
            char c = address.charAt(i);
            if (Character.isDigit(c)) {
                digits.append(c);
            }
        }
        if (digits.length() < 7) {
            return null;
        }
        String value = digits.toString();
        return value.length() > 10 ? value.substring(value.length() - 10) : value;
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, 0);
    }

    private static void clear() {
        cache = Collections.emptyMap();
        cacheAt = 0L;
    }

    private static Map<String, String> all(Context context) {
        long now = System.currentTimeMillis();
        if (!cache.isEmpty() && now - cacheAt < TTL_MS) {
            return cache;
        }
        Map<String, String> names = new HashMap<>();
        Cursor cursor = null;
        try {
            cursor = context.getContentResolver().query(
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                            ContactsContract.CommonDataKinds.Phone.NUMBER},
                    null, null, null);
            if (cursor != null) {
                while (cursor.moveToNext()) {
                    String name = cursor.getString(0);
                    String number = cursor.getString(1);
                    String key = key(number);
                    if (name != null && !name.trim().isEmpty() && key != null
                            && !names.containsKey(key)) {
                        names.put(key, name.trim());
                    }
                }
            }
        } catch (RuntimeException e) {
            // A partially available contacts provider must not blank the inbox.
            return Collections.emptyMap();
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        cache = names;
        cacheAt = now;
        return cache;
    }
}
