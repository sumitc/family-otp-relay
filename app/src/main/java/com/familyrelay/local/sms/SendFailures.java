package com.familyrelay.local.sms;

import android.content.Context;
import android.content.SharedPreferences;
import android.telephony.SmsManager;

import com.familyrelay.local.R;

/** Records why an outgoing row failed, keyed by its provider row id. */
final class SendFailures {
    private static final String PREFS = "send_failures";

    private SendFailures() {
    }

    static void record(Context context, long rowId, int resultCode) {
        if (rowId > 0) {
            recordText(context, rowId, reason(context, resultCode));
        }
    }

    static void recordText(Context context, long rowId, String reason) {
        if (rowId <= 0 || reason == null || reason.isEmpty()) {
            return;
        }
        context.getSharedPreferences(PREFS, 0).edit()
                .putString(Long.toString(rowId), reason).apply();
    }

    static String load(Context context, long rowId) {
        if (rowId <= 0) {
            return "";
        }
        String value = context.getSharedPreferences(PREFS, 0)
                .getString(Long.toString(rowId), "");
        return value == null ? "" : value;
    }

    /** Human-readable carrier/send result, never a raw numeric code alone. */
    static String reason(Context context, int resultCode) {
        switch (resultCode) {
            case SmsManager.RESULT_ERROR_RADIO_OFF:
            case SmsManager.RESULT_RADIO_NOT_AVAILABLE:
                return context.getString(R.string.send_error_radio_off);
            case SmsManager.RESULT_ERROR_NO_SERVICE:
                return context.getString(R.string.send_error_no_service);
            case SmsManager.RESULT_ERROR_LIMIT_EXCEEDED:
                return context.getString(R.string.send_error_limit);
            case SmsManager.RESULT_NO_DEFAULT_SMS_APP:
                return context.getString(R.string.send_error_no_sim);
            case SmsManager.RESULT_ERROR_FDN_CHECK_FAILURE:
            case SmsManager.RESULT_ERROR_SHORT_CODE_NOT_ALLOWED:
            case SmsManager.RESULT_ERROR_SHORT_CODE_NEVER_ALLOWED:
            case SmsManager.RESULT_OPERATION_NOT_ALLOWED:
                return context.getString(R.string.send_error_not_permitted);
            case SmsManager.RESULT_ERROR_NULL_PDU:
            case SmsManager.RESULT_INVALID_ARGUMENTS:
            case SmsManager.RESULT_INVALID_STATE:
            case SmsManager.RESULT_NO_MEMORY:
            case SmsManager.RESULT_INVALID_SMS_FORMAT:
            case SmsManager.RESULT_ENCODING_ERROR:
                return context.getString(R.string.send_error_format);
            case SmsManager.RESULT_NETWORK_REJECT:
            case SmsManager.RESULT_MODEM_ERROR:
            case SmsManager.RESULT_NETWORK_ERROR:
            case SmsManager.RESULT_INTERNAL_ERROR:
                return context.getString(R.string.send_error_rejected);
            case SmsManager.RESULT_ERROR_GENERIC_FAILURE:
                return context.getString(R.string.send_error_generic);
            default:
                return context.getString(R.string.send_error_unknown, resultCode);
        }
    }
}
