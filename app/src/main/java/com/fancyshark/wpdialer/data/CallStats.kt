package com.fancyshark.wpdialer.data

import android.content.Context
import android.provider.CallLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.TimeZone

/** One call-log row reduced to what statistics need; [key] groups numbers of one line. */
data class StatCall(
    val key: String,
    val number: String,
    val name: String?,
    val type: Int,
    val date: Long,
    val duration: Long,
)

data class TopCaller(
    val key: String,
    val number: String,
    val name: String?,
    val calls: Int,
    val talkSeconds: Long,
)

data class CallStatsResult(
    val total: Int,
    val incoming: Int,
    val outgoing: Int,
    val missed: Int,
    /** Rejected + blocked. */
    val rejected: Int,
    val talkSeconds: Long,
    val longestSeconds: Long,
    /** Average over calls that connected (duration > 0). */
    val averageSeconds: Long,
    /** Calendar.DAY_OF_WEEK (1 = Sunday) of the most calls, or null with no calls. */
    val busiestDay: Int?,
    val busiestHour: Int?,
    val topByCalls: List<TopCaller>,
    val topByTime: List<TopCaller>,
) {
    companion object {
        val Empty = CallStatsResult(0, 0, 0, 0, 0, 0, 0, 0, null, null, emptyList(), emptyList())
    }
}

/** Call statistics over the device call log. Computed on demand, never stored. */
object CallStats {

    enum class Period(val days: Int?) { WEEK(7), MONTH(30), ALL(null) }

    /** Pure: [calls] already limited to the period. */
    fun compute(calls: List<StatCall>, zone: TimeZone = TimeZone.getDefault(), top: Int = 5): CallStatsResult {
        if (calls.isEmpty()) return CallStatsResult.Empty
        val answered = calls.filter { it.duration > 0 }
        val days = IntArray(8)
        val hours = IntArray(24)
        val cal = Calendar.getInstance(zone)
        for (c in calls) {
            cal.timeInMillis = c.date
            days[cal.get(Calendar.DAY_OF_WEEK)]++
            hours[cal.get(Calendar.HOUR_OF_DAY)]++
        }
        val people = calls.filter { it.key.isNotBlank() }.groupBy { it.key }.map { (k, rows) ->
            val newest = rows.maxBy { it.date }
            TopCaller(
                k, newest.number,
                rows.firstNotNullOfOrNull { it.name?.takeIf { n -> n.isNotBlank() } },
                rows.size, rows.sumOf { it.duration },
            )
        }
        return CallStatsResult(
            total = calls.size,
            incoming = calls.count { it.type == CallLog.Calls.INCOMING_TYPE },
            outgoing = calls.count { it.type == CallLog.Calls.OUTGOING_TYPE },
            missed = calls.count { it.type == CallLog.Calls.MISSED_TYPE },
            rejected = calls.count { it.type == CallLog.Calls.REJECTED_TYPE || it.type == CallLog.Calls.BLOCKED_TYPE },
            talkSeconds = answered.sumOf { it.duration },
            longestSeconds = answered.maxOfOrNull { it.duration } ?: 0,
            averageSeconds = if (answered.isEmpty()) 0 else answered.sumOf { it.duration } / answered.size,
            busiestDay = days.indices.maxByOrNull { days[it] }?.takeIf { days[it] > 0 },
            busiestHour = hours.indices.maxByOrNull { hours[it] }?.takeIf { hours[it] > 0 },
            topByCalls = people.sortedWith(compareByDescending<TopCaller> { it.calls }.thenByDescending { it.talkSeconds }).take(top),
            topByTime = people.filter { it.talkSeconds > 0 }.sortedByDescending { it.talkSeconds }.take(top),
        )
    }

    suspend fun load(context: Context, period: Period): CallStatsResult = withContext(Dispatchers.IO) {
        val since = period.days?.let { System.currentTimeMillis() - it * 86_400_000L }
        val rows = ArrayList<StatCall>()
        runCatching {
            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                arrayOf(
                    CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME, CallLog.Calls.TYPE,
                    CallLog.Calls.DATE, CallLog.Calls.DURATION,
                ),
                since?.let { "${CallLog.Calls.DATE} >= ?" },
                since?.let { arrayOf(it.toString()) },
                "${CallLog.Calls.DATE} DESC",
            )?.use { c ->
                while (c.moveToNext()) {
                    val number = c.getString(0).orEmpty()
                    rows += StatCall(
                        key = if (number.isBlank()) "" else Repo.numberKey(number),
                        number = number,
                        name = c.getString(1),
                        type = c.getInt(2),
                        date = c.getLong(3),
                        duration = c.getLong(4),
                    )
                }
            }
        }
        compute(rows)
    }
}
