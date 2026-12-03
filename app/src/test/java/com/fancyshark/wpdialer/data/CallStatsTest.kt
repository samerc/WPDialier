package com.fancyshark.wpdialer.data

import android.provider.CallLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class CallStatsTest {
    private val utc = TimeZone.getTimeZone("UTC")

    private fun at(day: Int, hour: Int): Long = Calendar.getInstance(utc).run {
        clear(); set(2026, Calendar.NOVEMBER, day, hour, 0, 0); timeInMillis
    }

    private fun call(key: String, type: Int, date: Long, dur: Long = 0, name: String? = null) =
        StatCall(key, key, name, type, date, dur)

    @Test
    fun emptyGivesEmptyResult() {
        val r = CallStats.compute(emptyList(), utc)
        assertEquals(0, r.total)
        assertNull(r.busiestDay)
    }

    @Test
    fun countsTimesAndBusiestSlots() {
        val calls = listOf(
            call("111", CallLog.Calls.INCOMING_TYPE, at(2, 9), 120, "Ann"), // Mon 2026-11-02
            call("111", CallLog.Calls.OUTGOING_TYPE, at(9, 9), 60),         // Mon
            call("222", CallLog.Calls.MISSED_TYPE, at(3, 14)),
            call("333", CallLog.Calls.REJECTED_TYPE, at(4, 9)),
            call("333", CallLog.Calls.BLOCKED_TYPE, at(5, 9)),
        )
        val r = CallStats.compute(calls, utc)
        assertEquals(5, r.total)
        assertEquals(1, r.incoming); assertEquals(1, r.outgoing)
        assertEquals(1, r.missed); assertEquals(2, r.rejected)
        assertEquals(180, r.talkSeconds); assertEquals(120, r.longestSeconds); assertEquals(90, r.averageSeconds)
        assertEquals(Calendar.MONDAY, r.busiestDay)
        assertEquals(9, r.busiestHour)
        assertEquals("111", r.topByCalls.first().key)
        assertEquals("Ann", r.topByCalls.first().name)
        assertEquals(listOf("111"), r.topByTime.map { it.key })
    }

    @Test
    fun extrasUnreturnedDailyAndParts() {
        val now = at(10, 12)
        val calls = listOf(
            call("111", CallLog.Calls.MISSED_TYPE, at(9, 8)),
            call("222", CallLog.Calls.MISSED_TYPE, at(9, 9)),
            call("222", CallLog.Calls.OUTGOING_TYPE, at(9, 10), 30, "Bo"),
            call("333", CallLog.Calls.INCOMING_TYPE, at(10, 20), 50),
        )
        val r = CallStats.compute(calls, utc)
        assertEquals(listOf("111"), r.unreturned.map { it.key }) // 222 was called back
        assertEquals(3, r.uniquePeople)
        assertEquals(75, r.unknownPercent)
        assertEquals("333", r.longestWith?.key)
        assertEquals(listOf(0, 3, 0, 1), r.partsOfDay)
        val d = CallStats.daily(calls, now, 3, utc)
        assertEquals(listOf(0, 3, 1), d)
    }
}
