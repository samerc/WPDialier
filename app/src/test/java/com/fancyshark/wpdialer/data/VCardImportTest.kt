package com.fancyshark.wpdialer.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VCardImportTest {

    private val sample = """
        BEGIN:VCARD
        VERSION:3.0
        N:Martin;Alice;;Dr.;
        FN:Dr. Alice Martin
        TEL;TYPE=CELL:+1 514 555 0100
        TEL;TYPE=WORK,VOICE:514-555-0101
        EMAIL;TYPE=INTERNET,HOME:alice@example.com
        ORG:Acme\, Inc.;Sales
        TITLE:Manager
        BDAY:1990-05-17
        NOTE:Line one\nLine two
        END:VCARD
        BEGIN:VCARD
        VERSION:2.1
        FN:Bob Only
        TEL:123456
        END:VCARD
        BEGIN:VCARD
        VERSION:3.0
        NOTE:no name no number
        END:VCARD
    """.trimIndent().replace("\n", "\r\n")

    @Test
    fun parsesManyCardsAndSkipsEmpty() {
        val cards = VCardImport.parse(sample)
        assertEquals(2, cards.size)
        val a = cards[0]
        assertEquals("Alice", a.name.given)
        assertEquals("Martin", a.name.family)
        assertEquals("Dr.", a.name.prefix)
        assertEquals(2, a.phones.size)
        assertEquals("mobile", a.phones[0].label)
        assertEquals("work", a.phones[1].label)
        assertEquals("alice@example.com", a.emails[0].address)
        assertEquals("Acme, Inc., Sales", a.company)
        assertEquals("1990-05-17", a.birthday)
        assertEquals("Line one\nLine two", a.note)
        assertEquals("Bob Only", cards[1].name.shown)
    }

    @Test
    fun foldedLinesAreJoined() {
        val c = VCardImport.parse("BEGIN:VCARD\r\nFN:Very Long\r\n  Name\r\nTEL:1\r\nEND:VCARD")
        assertEquals("Very Long Name", c[0].name.shown)
    }

    @Test
    fun quotedPrintableIsDecoded() {
        val c = VCardImport.parse("BEGIN:VCARD\nFN;CHARSET=UTF-8;ENCODING=QUOTED-PRINTABLE:=C3=A9lise\nTEL:1\nEND:VCARD")
        assertEquals("élise", c[0].name.shown)
    }

    @Test
    fun birthdayForms() {
        assertEquals("1990-05-17", VCardImport.birthday("19900517"))
        assertEquals("--05-17", VCardImport.birthday("--0517"))
        assertEquals("--05-17", VCardImport.birthday("--05-17"))
        assertEquals("--05-17", VCardImport.birthday("0000-05-17"))
        assertNull(VCardImport.birthday("soon"))
    }
}
