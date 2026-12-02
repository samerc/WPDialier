package com.fancyshark.wpdialer.data

import com.fancyshark.wpdialer.call.RingOverride
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GroupRingTest {

    @Test
    fun rankedFollowsUserOrderThenAlphabetical() {
        val order = listOf("work", "family")
        assertEquals(
            listOf("work", "family", "club", "zoo"),
            GroupRing.ranked(order, listOf("zoo", "family", "club", "work")),
        )
    }

    @Test
    fun firstRankedGroupWithARingtoneWins() {
        val tones = mapOf("family" to "content://f", "club" to "content://c")
        assertEquals("content://f", GroupRing.ringtoneFor(listOf("work", "family", "club"), tones, listOf("club", "family")))
        assertEquals("content://c", GroupRing.ringtoneFor(listOf("club", "family"), tones, listOf("family", "club")))
        assertNull(GroupRing.ringtoneFor(emptyList(), tones, listOf("work")))
    }

    @Test
    fun movedSwapsWithNeighbourAndStopsAtEnds() {
        val shown = listOf("a", "b", "c")
        assertEquals(listOf("b", "a", "c"), GroupRing.moved(emptyList(), shown, "b", -1))
        assertEquals(listOf("a", "b", "c"), GroupRing.moved(emptyList(), shown, "a", -1))
        assertEquals(listOf("a", "c", "b"), GroupRing.moved(emptyList(), shown, "b", 1))
    }

    @Test
    fun mapAndListRoundTrip() {
        val m = mapOf("family" to "content://media/internal/audio/1", "work" to "content://x")
        assertEquals(m, GroupRing.decodeMap(GroupRing.encodeMap(m)))
        assertEquals(listOf("a", "b"), GroupRing.decodeList(GroupRing.encodeList(listOf("a", "", "b"))))
        assertTrue(GroupRing.decodeMap("garbage").isEmpty())
    }

    @Test
    fun planPlaysGroupToneOnlyWhenContactHasNone() {
        val p = RingOverride.plan("c", "g", false, true, false, false, false)
        assertFalse(p.play) // Telecom plays the contact's own tone
        val q = RingOverride.plan(null, "g", false, true, false, false, false)
        assertTrue(q.play); assertEquals("g", q.uri); assertFalse(q.throughDnd)
        assertFalse(RingOverride.plan(null, null, false, true, false, false, false).play)
    }

    @Test
    fun dndRingsThroughOnlyForGroupOrEnabledRepeat() {
        assertFalse(RingOverride.plan(null, "g", true, true, false, false, false).play)
        val grp = RingOverride.plan(null, "g", true, true, true, false, false)
        assertTrue(grp.play); assertTrue(grp.throughDnd)
        assertFalse(RingOverride.plan(null, null, true, true, false, true, false).play)
        assertTrue(RingOverride.plan(null, null, true, true, false, true, true).play)
        // Total silence blocks alarms too: nothing can be done.
        assertFalse(RingOverride.plan(null, "g", true, false, true, true, true).play)
    }
}
