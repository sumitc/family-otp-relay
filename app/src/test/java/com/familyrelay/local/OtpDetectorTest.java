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
    public void readsRelayPrefixAsOtp() {
        assertTrue(OtpDetector.isOtp("[Family Relay]\nFrom: +919876543210\nYour OTP is 482915"));
        assertEquals("482915", OtpDetector.findCode("[Family Relay]\nFrom: +919876543210\nYour OTP is 482915"));
    }

    @Test
    public void ignoresRelayedFromHeaderWhenPickingTheCode() {
        // RelayQueue.forward adds "From: <original sender>"; a short sender code
        // must never be copied instead of the actual OTP.
        assertEquals("482915", OtpDetector.findCode(
                "[Family Relay]\nFrom: 51234\nYour OTP is 482915. Do not share."));
        assertEquals("482915", OtpDetector.findCode(
                "[Family Relay]\nFrom: VM-HDFCBK\nYour OTP is 482915."));
        assertEquals("482915", OtpDetector.findCode(
                "[Family Relay]\nFrom: +91 98765 43210\nYour OTP is 482915."));
    }

    @Test
    public void readsHindiForwardedOtp() {
        assertEquals("482915", OtpDetector.findCode(
                "[Family Relay]\nFrom: 51234\n\u0906\u092a\u0915\u093e \u0913\u091f\u0940\u092a\u0940 482915 \u0939\u0948"));
    }

    @Test
    public void emptyRelayPrefixIsNotAnOtp() {
        assertNull(OtpDetector.findCode("[Family Relay]"));
        assertNull(OtpDetector.findCode("[Family Relay]\nFrom: +919876543210"));
    }

    @Test
    public void returnsTheCodeForTheCodesView() {
        assertEquals("482915", OtpDetector.findCode("Your OTP is 482915."));
        assertNull(OtpDetector.findCode("Dinner at 8?"));
    }
}
