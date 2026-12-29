package com.familyrelay.local.sms;

import android.app.AlertDialog;
import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.familyrelay.local.R;
import com.familyrelay.local.RelayStore;
import com.familyrelay.local.UiProtection;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.DateFormat;
import java.util.Date;

/**
 * Small helpers for the single OTP workspace. Keeps CodesActivity under the
 * 400-line stop rule and puts relay-event lookup in one testable place.
 */
final class OtpWorkspace {
    private OtpWorkspace() {
    }

    static final class CodeState {
        final boolean relayed;
        final boolean failed;
        final String label;
        /** Phone number the OTP was forwarded to, when relayed. */
        final String recipient;

        CodeState(boolean relayed, boolean failed, String label) {
            this(relayed, failed, label, null);
        }

        CodeState(boolean relayed, boolean failed, String label, String recipient) {
            this.relayed = relayed;
            this.failed = failed;
            this.label = label;
            this.recipient = recipient;
        }
    }

    /** Best effort: exact for new events, sender + one-hour window for old ones. */
    static CodeState state(Context context, RelayStore store,
                           String code, String sender, long date) {
        JSONArray events;
        try {
            events = store.otpEvents();
        } catch (RuntimeException e) {
            return null;
        }
        JSONObject exact = null;
        JSONObject recent = null;
        try {
            for (int i = 0; i < events.length(); i++) {
                JSONObject event = events.optJSONObject(i);
                if (event == null) {
                    continue;
                }
                String eventCode = event.optString("code", "");
                boolean codeMatch = code.equals(eventCode);
                boolean senderMatch = sameSender(sender, event.optString("sender", ""));
                long gap = Math.abs(date - event.optLong("time", date));
                if (codeMatch && senderMatch && gap <= 60 * 60 * 1000L) {
                    exact = event;
                    break;
                }
                if (recent == null && senderMatch && gap <= 60 * 60 * 1000L
                        && (eventCode.isEmpty() || codeMatch)) {
                    recent = event;
                }
            }
        } catch (RuntimeException ignored) {
            return null;
        }
        JSONObject event = exact != null ? exact : recent;
        if (event == null) {
            return new CodeState(false, false,
                    context.getString(R.string.stayed_on_phone));
        }
        String status = event.optString("status", "");
        // A forwarded OTP received on this phone stays here; skipping a relay
        // loop is not a forwarding failure for the person who received it.
        if (status.startsWith("Received forwarded OTP")
                || status.startsWith("Skipped: forward from an unregistered sender")) {
            String from = store.showNames() ? recipientName(store, sender) : sender;
            return new CodeState(false, false,
                    context.getString(R.string.received_from, from));
        }
        boolean failed = event.optBoolean("failed", false)
                || status.startsWith("Failed")
                || status.startsWith("Skipped");
        if (failed) {
            if (status.isEmpty()) {
                status = context.getString(R.string.forward_not_sent);
            }
            return new CodeState(false, true, status);
        }
        String recipient = event.optString("recipient", "");
        if (recipient.isEmpty()) {
            return new CodeState(false, false,
                    context.getString(R.string.stayed_on_phone));
        }
        String name = store.showNames() ? recipientName(store, recipient) : recipient;
        return new CodeState(true, false,
                context.getString(R.string.forwarded_state, name), recipient);
    }

    private static String recipientName(RelayStore store, String phone) {
        for (com.familyrelay.local.ContactCard contact : store.contacts()) {
            if (com.familyrelay.local.ContactCard.samePhone(contact.phone, phone)) {
                return contact.name;
            }
        }
        return phone;
    }

    private static boolean sameSender(String a, String b) {
        if (a == null || b == null) {
            return false;
        }
        String left = a.trim();
        String right = b.trim();
        if (left.isEmpty() || right.isEmpty()) {
            return false;
        }
        if (left.equalsIgnoreCase(right)) {
            return true;
        }
        String ld = digits(left);
        String rd = digits(right);
        return ld != null && ld.equals(rd);
    }

    private static String digits(String value) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (Character.isDigit(c)) {
                out.append(c);
            }
        }
        if (out.length() < 7) {
            return null;
        }
        String s = out.toString();
        return s.length() > 10 ? s.substring(s.length() - 10) : s;
    }

    /** Compact mobile status card: one state/detail row and one 48dp action. */
    static LinearLayout status(Context context, String state, String detail,
                               String action, boolean primary, View.OnClickListener click) {
        LinearLayout strip = new LinearLayout(context);
        strip.setOrientation(LinearLayout.VERTICAL);
        strip.setBackground(Tokens.rounded(context, Tokens.PRIMARY_CONTAINER, 16));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.setMargins(Tokens.dp(context, 12), Tokens.dp(context, 6),
                Tokens.dp(context, 12), Tokens.dp(context, 2));
        strip.setLayoutParams(params);
        strip.setPadding(Tokens.dp(context, 12), Tokens.dp(context, 8),
                Tokens.dp(context, 12), Tokens.dp(context, 8));

        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView stateView = text(context, state, 11, Tokens.PRIMARY, true);
        stateView.setMaxLines(1);
        stateView.setSingleLine(true);
        stateView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        stateView.setBackground(Tokens.rounded(context, Tokens.SURFACE, 10));
        stateView.setPadding(Tokens.dp(context, 8), Tokens.dp(context, 4),
                Tokens.dp(context, 8), Tokens.dp(context, 4));
        row.addView(stateView, new LinearLayout.LayoutParams(-2, -2));
        if (detail != null) {
            TextView detailView = text(context, detail, 13, Tokens.TEXT, true);
            detailView.setMaxLines(1);
            detailView.setSingleLine(true);
            detailView.setEllipsize(android.text.TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams detailParams = new LinearLayout.LayoutParams(
                    0, -2, 1f);
            detailParams.leftMargin = Tokens.dp(context, 8);
            row.addView(detailView, detailParams);
        }
        strip.addView(row);

        TextView button = text(context, action, 13,
                primary ? Tokens.ON_PRIMARY : Tokens.PRIMARY, true);
        button.setGravity(Gravity.CENTER);
        button.setMinimumHeight(Tokens.dp(context, 48));
        button.setBackground(Tokens.rounded(context,
                primary ? Tokens.PRIMARY : Tokens.SURFACE, 12));
        button.setContentDescription(action);
        button.setOnClickListener(click);
        LinearLayout.LayoutParams buttonParams = new LinearLayout.LayoutParams(-1, -2);
        buttonParams.topMargin = Tokens.dp(context, 6);
        strip.addView(button, buttonParams);
        return strip;
    }

    /** Copy stays the only code-row action; it turns primary on a notification tap. */
    static TextView copyButton(Context context, String code, boolean primary,
                               View.OnClickListener click) {
        TextView copy = text(context, context.getString(R.string.copy), 13,
                primary ? Tokens.ON_PRIMARY : Tokens.PRIMARY, true);
        copy.setGravity(Gravity.CENTER);
        copy.setBackground(Tokens.rounded(context,
                primary ? Tokens.PRIMARY : Tokens.PRIMARY_CONTAINER, 16));
        copy.setPadding(Tokens.dp(context, 16), Tokens.dp(context, 12),
                Tokens.dp(context, 16), Tokens.dp(context, 12));
        copy.setMinimumHeight(Tokens.dp(context, 48));
        copy.setContentDescription(context.getString(R.string.copy_code_action, code));
        copy.setOnClickListener(click);
        return copy;
    }

    /** Confirmation for a forwarded code: shows the exact relay SMS and its thread. */
    static void showRelayMessage(Context context, String label, String message,
                                Runnable openConversation) {
        LinearLayout layout = dialogLayout(context);
        TextView subtitle = text(context, label, 13, Tokens.PRIMARY, true);
        subtitle.setPadding(0, Tokens.dp(context, 4), 0, Tokens.dp(context, 8));
        layout.addView(subtitle);
        TextView body = text(context, message, 14, Tokens.TEXT, false);
        MessageLinks.apply(body, message);
        body.setTextIsSelectable(true);
        ScrollView scroller = new ScrollView(context);
        scroller.addView(body);
        layout.addView(scroller, new LinearLayout.LayoutParams(-1, -2));

        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(R.string.relay_message_title)
                .setView(layout)
                .setPositiveButton(R.string.open_conversation,
                        (ignore, which) -> openConversation.run())
                .setNegativeButton(R.string.close, null)
                .create();
        UiProtection.show(dialog);
    }

    static LinearLayout dialogLayout(Context context) {
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(Tokens.dp(context, 24), Tokens.dp(context, 8),
                Tokens.dp(context, 24), Tokens.dp(context, 8));
        return layout;
    }

    static android.widget.EditText input(Context context, String hint, int inputType) {
        android.widget.EditText field = new android.widget.EditText(context);
        field.setHint(hint);
        field.setTextSize(16);
        field.setInputType(inputType);
        field.setPadding(Tokens.dp(context, 4), Tokens.dp(context, 12),
                Tokens.dp(context, 4), Tokens.dp(context, 12));
        return field;
    }

    static TextView text(Context context, String value, int size, int color,
                         boolean medium) {
        TextView view = new TextView(context);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (medium) {
            view.setTypeface(android.graphics.Typeface.create("sans-serif-medium", 0));
        }
        return view;
    }

    static String time(Context context, long when) {
        return DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                .format(new Date(when));
    }
}
