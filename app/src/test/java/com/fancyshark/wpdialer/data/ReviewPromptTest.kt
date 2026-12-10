package com.fancyshark.wpdialer.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReviewPromptTest {
    private val day = 86_400_000L

    @Test
    fun asksOnceAfterAWeekOfUse() {
        val first = 1_000 * day
        assertTrue(ReviewPrompt.shouldAsk(first + 7 * day, first, 8, false))
        assertFalse(ReviewPrompt.shouldAsk(first + 6 * day, first, 50, false))
        assertFalse(ReviewPrompt.shouldAsk(first + 30 * day, first, 7, false))
        assertFalse(ReviewPrompt.shouldAsk(first + 30 * day, first, 50, true))
        assertFalse(ReviewPrompt.shouldAsk(first, 0, 50, false))
    }

    @Test
    fun itsCountersStayOutOfBackups() {
        assertFalse(SettingsBackup.accepts("review_first_seen", "l", null))
        assertFalse(SettingsBackup.accepts("review_opens", "i", null))
        assertFalse(SettingsBackup.accepts("review_asked", "b", null))
    }
}
