package com.fancyshark.wpdialer.data

import android.content.Context
import android.provider.CallLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The "frequent" people at the top of the People page. Derived from the
 * call log: since Android 10 the contacts provider no longer keeps
 * TIMES_CONTACTED / LAST_TIME_CONTACTED (and STREQUENT would be empty).
 */
object FrequentContacts {

    const val WINDOW_MS = 90L * 24 * 3600 * 1000
    const val TOP = 5
    const val MIN_CALLS = 2

    /** One answered call: [key] is [Repo.numberKey] of its number. */
    data class Stamp(val key: String, val date: Long)

    /**
     * Contact ids, most called first, from calls inside [windowMs] before
     * [now]. Ties go to the more recent call. A contact needs [minCalls]
     * calls to count as frequent, so one-off calls never fill the list.
     */
    fun rank(
        stamps: List<Stamp>,
        contactByKey: Map<String, Long>,
        now: Long,
        windowMs: Long = WINDOW_MS,
        top: Int = TOP,
        minCalls: Int = MIN_CALLS,
    ): List<Long> {
        val counts = HashMap<Long, Int>()
        val latest = HashMap<Long, Long>()
        for (s in stamps) {
            if (s.date < now - windowMs || s.date > now) continue
            val id = contactByKey[s.key] ?: continue
            counts[id] = (counts[id] ?: 0) + 1
            latest[id] = maxOf(latest[id] ?: 0L, s.date)
        }
        return counts.entries
            .filter { it.value >= minCalls }
            .sortedWith(
                compareByDescending<Map.Entry<Long, Int>> { it.value }
                    .thenByDescending { latest[it.key] ?: 0L }
                    .thenBy { it.key },
            )
            .take(top)
            .map { it.key }
    }

    /** Incoming + outgoing calls of the last [WINDOW_MS], ranked. Never throws. */
    suspend fun load(context: Context): List<Long> {
        val entries = Repo.loadDialEntries(context)
        return withContext(Dispatchers.IO) {
            val byKey = HashMap<String, Long>()
            entries.forEach {
                val k = Repo.numberKey(it.number)
                if (k.isNotEmpty()) byKey.putIfAbsent(k, it.contactId)
            }
            val now = System.currentTimeMillis()
            val stamps = mutableListOf<Stamp>()
            runCatching {
                val uri = CallLog.Calls.CONTENT_URI.buildUpon()
                    .appendQueryParameter(CallLog.Calls.LIMIT_PARAM_KEY, "600")
                    .build()
                context.contentResolver.query(
                    uri,
                    arrayOf(CallLog.Calls.NUMBER, CallLog.Calls.DATE),
                    "${CallLog.Calls.TYPE} IN (${CallLog.Calls.INCOMING_TYPE}, " +
                        "${CallLog.Calls.OUTGOING_TYPE}) AND ${CallLog.Calls.DATE} >= ?",
                    arrayOf((now - WINDOW_MS).toString()),
                    "${CallLog.Calls.DATE} DESC",
                )?.use { c ->
                    while (c.moveToNext()) {
                        val number = c.getString(0) ?: continue
                        val k = Repo.numberKey(number)
                        if (k.isNotEmpty()) stamps += Stamp(k, c.getLong(1))
                    }
                }
            }
            rank(stamps, byKey, now)
        }
    }
}
