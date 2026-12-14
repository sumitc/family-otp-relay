package com.familyrelay.local.sms;

import com.familyrelay.local.OtpDetector;

import java.util.regex.Pattern;

/**
 * Deterministic, offline classifier for P0 of the Improm SMS app.
 *
 * <p>Order matters: OTP wins over everything, then money movement verbs, then
 * promotional keywords, then the remaining transaction markers. Promotion is
 * checked before amount-only markers because real offers quote prices
 * ("flat 40% off", "Rs 5 lakh loan") just like receipts do. A message is only
 * silent when it is promotional and not an OTP.
 */
public final class MessageClassifier {

    public enum Category {
        PERSONAL,
        TRANSACTIONAL,
        PROMOTIONAL
    }

    public static final class Result {
        public final Category category;
        public final boolean otp;
        public final String reason;

        Result(Category category, boolean otp, String reason) {
            this.category = category;
            this.otp = otp;
            this.reason = reason;
        }

        /** Promotional mail is quiet unless it carries a live code. */
        public boolean silent() {
            return category == Category.PROMOTIONAL && !otp;
        }
    }

    private static final Pattern STRONG = Pattern.compile(
            "\\b(?:debited|credited|withdrawn|deposited|transferred|refunded|"
            + "a/c|account\\s+(?:no|number)|balance|txn|transaction(?:\\s+id)?|"
            + "upi|neft|imps|emi|overdue|invoice|otp|"
            + "one[\\s-]*time\\s*(?:password|code|pin)|verification\\s+code|"
            + "security\\s+code)\\b|\\brs\\.?\\s*\\d|\\u20b9",
            Pattern.CASE_INSENSITIVE);

    /** Money actually moved; these beat a promotional word in the same SMS. */
    private static final Pattern MOVEMENT = Pattern.compile(
            "\\b(?:debited|credited|withdrawn|deposited|transferred|refunded|"
            + "reversed)\\b",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern WEAK = Pattern.compile(
            "\\b(?:order|ordered|shipped|delivered|dispatch|booking|booked|"
            + "ticket|appointment|bill|payment|paid|receipt|subscription|"
            + "renewal|expiry|expires|statement|salary)\\b",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern PROMO = Pattern.compile(
            "\\b(?:offer|offers|sale|discount|cashback|coupon|subscribe|"
            + "unsubscribe|unsub|limited\\s+time|shop\\s+now|buy\\s+now|"
            + "pre[\\s-]?approved|instant\\s+loan|low\\s+interest|apply\\s+now|"
            + "win\\s+(?:a\\s+)?(?:prize|cash|rs|\\u20b9)|"
            + "you(?:'ve|\\s+have)?\\s+won)\\b|%\\s*off|\\b(?:save|flat)\\s+\\d+",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern SHORT_CODE =
            Pattern.compile("^\\d{3,6}$|^[A-Za-z]{2}[- ]?[A-Za-z0-9]{2,8}$");

    private static final Pattern BANK = Pattern.compile(
            "\\b(?:bank|sbi|hdfc|icici|axis|kotak|yesb|paytm|phonepe|gpay|"
            + "amazonpay|airtel|jio)\\b",
            Pattern.CASE_INSENSITIVE);

    private MessageClassifier() {
    }

    public static Result classify(String address, String body) {
        String text = body == null ? "" : body;
        String sender = address == null ? "" : address.trim();

        if (OtpDetector.isOtp(text)) {
            return new Result(Category.TRANSACTIONAL, true, "otp");
        }
        if (MOVEMENT.matcher(text).find()) {
            return new Result(Category.TRANSACTIONAL, false, "transaction");
        }
        if (PROMO.matcher(text).find()) {
            return new Result(Category.PROMOTIONAL, false, "promo");
        }
        if (STRONG.matcher(text).find()) {
            return new Result(Category.TRANSACTIONAL, false, "transaction");
        }
        if (WEAK.matcher(text).find()) {
            return new Result(Category.TRANSACTIONAL, false, "service");
        }
        if (SHORT_CODE.matcher(sender).matches() || BANK.matcher(sender).find()) {
            return new Result(Category.TRANSACTIONAL, false, "sender");
        }
        return new Result(Category.PERSONAL, false, "personal");
    }
}
