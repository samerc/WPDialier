package com.fancyshark.wpdialer.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ContactQrTest {
    @Test
    fun vcardRoundTripsThroughTheImporter() {
        val text = ContactQr.vcard(
            "Alice; Martin, Jr.", listOf("+1 514 555 0100", "+1 514 555 0100", "5145550101"),
            listOf("a@example.com"), "Acme",
        )
        val c = VCardImport.parse(text).single()
        assertEquals(2, c.phones.size)
        assertEquals("a@example.com", c.emails.single().address)
        assertEquals("Acme", c.company)
        assertEquals("Alice; Martin, Jr.", c.name.shown)
    }
}
