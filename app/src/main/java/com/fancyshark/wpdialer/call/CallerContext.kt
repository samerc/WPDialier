package com.fancyshark.wpdialer.call

import android.content.Context
import android.provider.CallLog
import com.fancyshark.wpdialer.data.Groups
import com.fancyshark.wpdialer.data.Repo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * What the incoming-call screen and banner know about a caller beyond the
 * name: the contact groups they sit in and how recently they called.
 */
data class CallerContext(
    /** Group titles the caller belongs to, alphabetical. */
    val groups: List<String> = emptyList(),
    /** Epoch millis of the previous call with this number (any direction), or null. */
    val lastCallAt: Long? = null,
    /** Calls from this number so far today, NOT counting the one ringing now. */
    val callsToday: Int = 0,
    /** 0 = their birthday is today, 1 = tomorrow, null = neither. */
    val birthdayDays: Int? = null,
) {
    companion object {
        val Empty = CallerContext()

        /** Is a "called you N times today" line worth showing? (ringing call is one more.) */
        fun showsRepeat(callsToday: Int) = callsToday >= 1

        /** Joins group titles for the one-line banner form ("Work · Family"). */
        fun groupLine(groups: List<String>): String = groups.joinToString("  ·  ")

        /** Only calls the person was actually offered count as "called you". */
        internal fun countsAsCalledYou(type: Int) =
            type == CallLog.Calls.INCOMING_TYPE ||
                type == CallLog.Calls.MISSED_TYPE ||
                type == CallLog.Calls.REJECTED_TYPE
    }
}

object CallerContextLoader {

    suspend fun load(context: Context, number: String): CallerContext =
        withContext(Dispatchers.IO) {
            if (number.isBlank()) return@withContext CallerContext.Empty
            val groups = runCatching { groupsFor(context, number) }.getOrDefault(emptyList())
            val (last, today) = runCatching { history(context, number) }
                .getOrDefault(null to 0)
            val birthday = runCatching {
                Repo.contactIdFor(context, number)?.let {
                    com.fancyshark.wpdialer.data.Birthdays.soonFor(context, it, java.time.LocalDate.now())
                }
            }.getOrNull()
            CallerContext(groups, last, today, birthday)
        }

    private suspend fun groupsFor(context: Context, number: String): List<String> {
        val id = Repo.contactIdFor(context, number) ?: return emptyList()
        return Groups.load(context)
            .filter { id in it.members }
            .map { it.title }
            .sortedBy { it.lowercase() }
    }

    private fun history(context: Context, number: String): Pair<Long?, Int> {
        val key = Repo.numberKey(number)
        if (key.isBlank()) return null to 0
        val startOfDay = java.util.Calendar.getInstance().run {
            set(java.util.Calendar.HOUR_OF_DAY, 0)
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
            timeInMillis
        }
        var last: Long? = null
        var today = 0
        context.contentResolver.query(
            CallLog.Calls.CONTENT_URI,
            arrayOf(CallLog.Calls.NUMBER, CallLog.Calls.DATE, CallLog.Calls.TYPE),
            "${CallLog.Calls.NUMBER} LIKE ?",
            arrayOf("%$key%"),
            "${CallLog.Calls.DATE} DESC LIMIT 100",
        )?.use { c ->
            while (c.moveToNext()) {
                val n = c.getString(0).orEmpty()
                if (!Repo.numbersMatch(n, number)) continue
                val at = c.getLong(1)
                if (last == null) last = at
                if (at >= startOfDay && CallerContext.countsAsCalledYou(c.getInt(2))) today++
            }
        }
        return last to today
    }
}
