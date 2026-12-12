package com.familyrelay.local;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class OtpDetectorTest {

    @Test
    public void detectsEnglishOtp() {
        assertTrue(OtpDetector.isOtp("Your OTP is 482915. Do not share it."));
    }

    @Test
    public void detectsVerificationCode() {
        assertTrue(OtpDetector.isOtp("Your verification code is 1234"));
    }

    @Test
    public void detectsHindiOtp() {
        assertTrue(OtpDetector.isOtp(
                "\u0906\u092a\u0915\u093e \u0913\u091f\u0940\u092a\u0940 "
                + "482915 \u0939\u0948"));
    }

    @Test
    public void ignoresMoneyAmount() {
        assertFalse(OtpDetector.isOtp("Your OTP is Rs 4500"));
    }

    @Test
    public void ignoresNineDigitNumber() {
        assertFalse(OtpDetector.isOtp("Your OTP is 123456789"));
    }

    @Test
    public void ignoresOrdinaryChat() {
        assertFalse(OtpDetector.isOtp("Dinner at 8?"));
    }

    @Test
    public void ignoresRelayPrefix() {
        assertFalse(OtpDetector.isOtp("[Family Relay] Your OTP is 482915"));
    }

    @Test
    public void returnsTheCodeForTheCodesView() {
        assertEquals("482915", OtpDetector.findCode("Your OTP is 482915."));
        assertNull(OtpDetector.findCode("Dinner at 8?"));
    }
}
