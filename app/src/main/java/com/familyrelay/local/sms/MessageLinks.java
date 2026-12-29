package com.familyrelay.local.sms;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.text.util.Linkify;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import com.familyrelay.local.R;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Makes message text actionable: links/emails/phones via Linkify, plain numbers copy. */
final class MessageLinks {
    private static final Pattern PLAIN_NUMBER = Pattern.compile("(?<![\\p{L}\\d+])[0-9]{4,}(?![\\p{L}\\d])");

    private MessageLinks() {
    }

    static void apply(TextView view, CharSequence text) {
        SpannableString span = new SpannableString(text == null ? "" : text);
        Linkify.addLinks(span, Linkify.WEB_URLS | Linkify.EMAIL_ADDRESSES | Linkify.PHONE_NUMBERS);
        linkPlainNumbers(view.getContext(), span);
        view.setText(span);
        view.setMovementMethod(LinkMovementMethod.getInstance());
        view.setLinksClickable(true);
        view.setLinkTextColor(Tokens.PRIMARY);
    }

    private static void linkPlainNumbers(Context context, Spannable span) {
        ClickableSpan[] existing = span.getSpans(0, span.length(), ClickableSpan.class);
        Matcher matcher = PLAIN_NUMBER.matcher(span);
        while (matcher.find()) {
            int start = matcher.start();
            int end = matcher.end();
            if (overlaps(existing, span, start, end)) {
                continue;
            }
            final String value = span.subSequence(start, end).toString();
            span.setSpan(new ClickableSpan() {
                @Override
                public void onClick(View widget) {
                    copy(context, value);
                }
            }, start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    }

    private static boolean overlaps(ClickableSpan[] spans, Spannable text, int start, int end) {
        for (ClickableSpan span : spans) {
            int s = text.getSpanStart(span);
            int e = text.getSpanEnd(span);
            if (start < e && end > s) {
                return true;
            }
        }
        return false;
    }

    private static void copy(Context context, String value) {
        ClipboardManager clipboard = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText(
                    context.getString(R.string.copy), value));
            Toast.makeText(context, R.string.number_copied, Toast.LENGTH_SHORT).show();
        }
    }
}
