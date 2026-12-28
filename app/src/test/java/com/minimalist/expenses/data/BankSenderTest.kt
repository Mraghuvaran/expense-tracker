package com.minimalist.expenses.data

import org.junit.Assert.*
import org.junit.Test

/**
 * QA matrix for [SmsBackfill.isBankSender] (data/SmsBackfill.kt:32).
 *
 * Pure JVM: the object only touches Android inside scan()/resync(), which are
 * never invoked here, so class init is side-effect free.
 */
class BankSenderTest {

    @Test
    fun promoPrefixes_accepted() {
        // Regulatory sender format: 2-letter prefix + "-" (VM-, AD-, JD-, DM-, ...).
        assertTrue(SmsBackfill.isBankSender("VM-HDFCBK"))
        assertTrue(SmsBackfill.isBankSender("AD-ICICIB"))
        assertTrue(SmsBackfill.isBankSender("JD-SBIBNK"))
        assertTrue(SmsBackfill.isBankSender("DM-SWIGGY"))
        assertTrue(SmsBackfill.isBankSender("AX-AXISBK"))
    }

    @Test
    fun promoPrefix_isCaseInsensitive() {
        assertTrue(SmsBackfill.isBankSender("vm-hdfcbk"))
    }

    @Test
    fun numericShortCodes_accepted() {
        assertTrue(SmsBackfill.isBankSender("56767"))
        assertTrue(SmsBackfill.isBankSender("567671"))
        assertTrue(SmsBackfill.isBankSender("140057"))
    }

    @Test
    fun bankHintSenders_accepted() {
        assertTrue(SmsBackfill.isBankSender("HDFCBK"))
        assertTrue(SmsBackfill.isBankSender("AXISBK"))
        assertTrue(SmsBackfill.isBankSender("SBIBNK"))
        assertTrue(SmsBackfill.isBankSender("PAYTM"))
        assertTrue(SmsBackfill.isBankSender("PHONEPE"))
    }

    @Test
    fun personalTenDigitNumbers_rejected() {
        assertFalse(SmsBackfill.isBankSender("9876543210"))
        assertFalse(SmsBackfill.isBankSender("9810012345"))
    }

    @Test
    fun nonBankPromoText_rejected() {
        assertFalse(SmsBackfill.isBankSender("MYJIO"))
        assertFalse(SmsBackfill.isBankSender("SWIGGY"))
    }

    @Test
    fun blankSenders_rejected() {
        assertFalse(SmsBackfill.isBankSender(""))
        assertFalse(SmsBackfill.isBankSender("   "))
    }

    @Test
    fun surroundingWhitespace_ignored() {
        assertTrue(SmsBackfill.isBankSender("  VM-HDFCBK  "))
    }
}
