package com.fancyshark.wpdialer.call

import android.provider.CallLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CallerContextTest {

    @Test
    fun repeatLineNeedsAtLeastOnePreviousCallToday() {
        assertFalse(CallerContext.showsRepeat(0))
        assertTrue(CallerContext.showsRepeat(1))
    }

    @Test
    fun groupLineJoinsWithMiddleDots() {
        assertEquals("Work  ·  Family", CallerContext.groupLine(listOf("Work", "Family")))
        assertEquals("", CallerContext.groupLine(emptyList()))
    }

    @Test
    fun onlyOfferedCallsCountAsCalledYou() {
        assertTrue(CallerContext.countsAsCalledYou(CallLog.Calls.MISSED_TYPE))
        assertTrue(CallerContext.countsAsCalledYou(CallLog.Calls.INCOMING_TYPE))
        assertTrue(CallerContext.countsAsCalledYou(CallLog.Calls.REJECTED_TYPE))
        assertFalse(CallerContext.countsAsCalledYou(CallLog.Calls.OUTGOING_TYPE))
        assertFalse(CallerContext.countsAsCalledYou(CallLog.Calls.BLOCKED_TYPE))
    }
}
