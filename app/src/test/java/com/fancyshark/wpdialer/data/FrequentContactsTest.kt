package com.fancyshark.wpdialer.data

import org.junit.Assert.assertEquals
import org.junit.Test

class FrequentContactsTest {

    private val day = 24L * 3600 * 1000
    private val now = 1_000_000_000_000L
    private val byKey = mapOf("1111111" to 1L, "2222222" to 2L, "3333333" to 3L)

    private fun calls(key: String, vararg daysAgo: Int) =
        daysAgo.map { FrequentContacts.Stamp(key, now - it * day) }

    @Test fun mostCalledFirstAndOneOffsDontCount() {
        val stamps = calls("1111111", 1, 2) + calls("2222222", 1, 3, 5) + calls("3333333", 2)
        assertEquals(listOf(2L, 1L), FrequentContacts.rank(stamps, byKey, now))
    }

    @Test fun tiesGoToTheMoreRecentCall() {
        val stamps = calls("1111111", 10, 20) + calls("2222222", 1, 30)
        assertEquals(listOf(2L, 1L), FrequentContacts.rank(stamps, byKey, now))
    }

    @Test fun oldCallsAndUnknownNumbersAreIgnored() {
        val stamps = calls("1111111", 100, 120) + calls("9999999", 1, 2, 3) + calls("2222222", 1, 2)
        assertEquals(listOf(2L), FrequentContacts.rank(stamps, byKey, now))
    }

    @Test fun capsAtTop() {
        val many = (1L..8L).associateBy { "k$it" }
        val stamps = many.keys.flatMap { calls(it, 1, 2) }
        assertEquals(5, FrequentContacts.rank(stamps, many.mapValues { it.value }.entries
            .associate { it.key to it.value }, now).size)
    }
}
