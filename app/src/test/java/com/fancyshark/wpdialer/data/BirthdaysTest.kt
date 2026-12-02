package com.fancyshark.wpdialer.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.util.TimeZone

class BirthdaysTest {

    private val utc = TimeZone.getTimeZone("UTC")
    private fun at(y: Int, m: Int, d: Int, h: Int, min: Int = 0): Long =
        java.time.ZonedDateTime.of(y, m, d, h, min, 0, 0, java.time.ZoneId.of("UTC")).toInstant().toEpochMilli()

    @Test fun matchesDatesWithAndWithoutYear() {
        val today = LocalDate.of(2026, 12, 2)
        assertTrue(Birthdays.isBirthdayOn("1990-12-02", today))
        assertTrue(Birthdays.isBirthdayOn("--12-02", today))
        assertFalse(Birthdays.isBirthdayOn("1990-12-03", today))
        assertFalse(Birthdays.isBirthdayOn("junk", today))
    }

    @Test fun leapDayFallsOnFeb28InCommonYears() {
        assertTrue(Birthdays.isBirthdayOn("1992-02-29", LocalDate.of(2028, 2, 29)))
        assertTrue(Birthdays.isBirthdayOn("1992-02-29", LocalDate.of(2027, 2, 28)))
        assertFalse(Birthdays.isBirthdayOn("1992-02-29", LocalDate.of(2027, 3, 1)))
        assertFalse(Birthdays.isBirthdayOn("1992-02-29", LocalDate.of(2028, 2, 28)))
    }

    @Test fun ageNeedsAYear() {
        assertEquals(36, Birthdays.ageOn("1990-12-02", LocalDate.of(2026, 12, 2)))
        assertNull(Birthdays.ageOn("--12-02", LocalDate.of(2026, 12, 2)))
        assertNull(Birthdays.ageOn("2026-12-02", LocalDate.of(2026, 12, 2)))
    }

    @Test fun nextFireIsTodayBeforeNineElseTomorrow() {
        assertEquals(at(2026, 12, 2, 9), Birthdays.nextFire(at(2026, 12, 2, 8, 59), utc))
        assertEquals(at(2026, 12, 3, 9), Birthdays.nextFire(at(2026, 12, 2, 9, 0), utc))
        assertEquals(at(2026, 12, 3, 9), Birthdays.nextFire(at(2026, 12, 2, 23, 0), utc))
        assertEquals(at(2027, 1, 1, 9), Birthdays.nextFire(at(2026, 12, 31, 12), utc))
    }

    @Test fun dueOncePerDayAfterNine() {
        val key = "2026-12-02"
        assertFalse(Birthdays.due(at(2026, 12, 2, 8, 59), null, utc))
        assertTrue(Birthdays.due(at(2026, 12, 2, 9, 0), null, utc))
        // A phone that booted at 11:00 still posts today's...
        assertTrue(Birthdays.due(at(2026, 12, 2, 11), "2026-12-01", utc))
        // ...but never twice.
        assertFalse(Birthdays.due(at(2026, 12, 2, 11), key, utc))
        assertEquals(key, Birthdays.dayKey(at(2026, 12, 2, 15), utc))
    }
}
