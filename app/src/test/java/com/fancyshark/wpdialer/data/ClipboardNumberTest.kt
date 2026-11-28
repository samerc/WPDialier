package com.fancyshark.wpdialer.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ClipboardNumberTest {

    @Test fun acceptsCopiedNumbers() {
        assertEquals("+96170123456", ClipboardNumber.extract("+961 70 123 456"))
        assertEquals("03039056", ClipboardNumber.extract("  03-039-056 "))
        assertEquals("5551234567", ClipboardNumber.extract("(555) 123-4567"))
        assertEquals("70111222", ClipboardNumber.extract("70111222"))
    }

    @Test fun stripsBidiIsolatesFromPrettyOutput() {
        // Repo.pretty wraps numbers in LRI ... PDI.
        assertEquals("+96170123456", ClipboardNumber.extract("⁦+961 70 123 456⁩"))
    }

    @Test fun rejectsNonNumbers() {
        listOf(
            null, "", "hello", "call me at 555", "12.50", "1234", "a@b.com", "https://x.com/123456",
            "+", "1234567890123456", "12 34 56 abc", "*100#", "password123456",
        ).forEach { assertNull(it, ClipboardNumber.extract(it)) }
    }
}
