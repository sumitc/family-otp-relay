package com.familyrelay.local.sms;

import com.familyrelay.local.sms.MessageClassifier.Category;
import com.familyrelay.local.sms.MessageClassifier.Result;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class MessageClassifierTest {

    private static Result classify(String address, String body) {
        return MessageClassifier.classify(address, body);
    }

    @Test
    public void otpWinsOverPromotionalWords() {
        Result result = classify("VM-HDFCBK",
                "Your OTP is 482915. Get 10% cashback on your next order.");
        assertEquals(Category.TRANSACTIONAL, result.category);
        assertTrue(result.otp);
        assertFalse(result.silent());
    }

    @Test
    public void bankDebitIsTransactional() {
        Result result = classify("VM-HDFCBK",
                "Rs. 2,499 debited from A/c XX1234 on 12-12. Balance Rs 18,000.");
        assertEquals(Category.TRANSACTIONAL, result.category);
        assertEquals("transaction", result.reason);
    }

    @Test
    public void bankPromotionStaysPromotional() {
        Result result = classify("AD-HDFCBK",
                "HDFC Bank: Get 10% cashback on your next order. Limited time.");
        assertEquals(Category.PROMOTIONAL, result.category);
        assertTrue(result.silent());
    }

    @Test
    public void deliveryUpdateIsTransactional() {
        Result result = classify("AMZNIN",
                "Your order #A1234 has shipped and will be delivered tomorrow.");
        assertEquals(Category.TRANSACTIONAL, result.category);
        assertEquals("service", result.reason);
    }

    @Test
    public void personalChatStaysPersonal() {
        Result result = classify("+919876543210", "Dinner at 8?");
        assertEquals(Category.PERSONAL, result.category);
        assertFalse(result.silent());
    }

    @Test
    public void numericShortCodeIsTransactional() {
        Result result = classify("51234", "Thanks for your request.");
        assertEquals(Category.TRANSACTIONAL, result.category);
        assertEquals("sender", result.reason);
    }

    @Test
    public void loginCodeIsOtp() {
        Result result = classify("Google", "Your login code is 9911");
        assertEquals(Category.TRANSACTIONAL, result.category);
        assertTrue(result.otp);
    }

    @Test
    public void flatDiscountIsPromotional() {
        Result result = classify("BIGBASKET", "Flat 50% off. Shop now.");
        assertEquals(Category.PROMOTIONAL, result.category);
    }

    @Test
    public void salaryCreditIsTransactional() {
        Result result = classify("VM-AXISBK", "Your salary has been credited to your account.");
        assertEquals(Category.TRANSACTIONAL, result.category);
    }

    @Test
    public void emptyMessageIsPersonal() {
        Result result = classify("+919876543210", "");
        assertEquals(Category.PERSONAL, result.category);
    }
}
