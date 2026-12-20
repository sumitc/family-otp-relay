package com.familyrelay.local.sms;

import android.content.Context;
import android.provider.Telephony;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;

import com.familyrelay.local.R;

/** Outgoing status glyphs: one tick when sent, two green ticks when delivered. */
final class DeliveryTicks {
    private DeliveryTicks() {
    }

    static CharSequence stamp(Context context, SmsRepository.Message message) {
        String time = SmsRepository.fullTime(message.date);
        if (message.type == Telephony.Sms.MESSAGE_TYPE_FAILED) {
            String reason = SendFailures.load(context, message.id);
            return time + context.getString(R.string.not_sent_suffix)
                    + (reason.isEmpty() ? "" : " \u00b7 " + reason);
        }
        boolean delivered = message.status == Telephony.Sms.STATUS_COMPLETE;
        String ticks = delivered ? "\u2713\u2713" : "\u2713";
        String suffix = context.getString(delivered
                ? R.string.delivered_suffix : R.string.sent_suffix);
        SpannableString stamp = new SpannableString(time + "  " + ticks + suffix);
        int start = time.length() + 2;
        stamp.setSpan(new ForegroundColorSpan(delivered
                        ? Tokens.SUCCESS : Tokens.TEXT_SECONDARY),
                start, start + ticks.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return stamp;
    }
}
