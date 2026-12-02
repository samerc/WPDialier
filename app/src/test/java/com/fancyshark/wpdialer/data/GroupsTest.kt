package com.fancyshark.wpdialer.data

import com.fancyshark.wpdialer.data.Groups.PhoneRow
import org.junit.Assert.assertEquals
import org.junit.Test

class GroupsTest {

    private fun row(
        id: Long, number: String,
        superPrimary: Boolean = false, primary: Boolean = false, mobile: Boolean = false,
    ) = PhoneRow(id, number, superPrimary, primary, mobile)

    @Test
    fun keyIgnoresCaseAndOuterSpaces() {
        assertEquals(Groups.keyOf("Family"), Groups.keyOf("  family "))
    }

    @Test
    fun superPrimaryBeatsPrimaryBeatsMobile() {
        val rows = listOf(
            row(1, "100", mobile = true),
            row(1, "101", primary = true),
            row(1, "102", superPrimary = true),
            row(2, "200"),
            row(2, "201", mobile = true),
            row(3, "300"),
            row(3, "301", primary = true),
        )
        assertEquals(listOf("102", "201", "301"), Groups.pickNumbers(rows))
    }

    @Test
    fun sharedNumberAppearsOnceAndBlanksAreSkipped() {
        val rows = listOf(row(1, "555"), row(2, "555"), row(3, " "))
        assertEquals(listOf("555"), Groups.pickNumbers(rows))
    }
}
