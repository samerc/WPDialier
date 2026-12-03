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
    /** Flattened phone account (SIM) the call used, or "" when unknown. */
    val sim: String = "",
)

/** One SIM's share of the calls. */
data class SimShare(val sim: String, val calls: Int, val talkSeconds: Long)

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
    /** Calls per Calendar.DAY_OF_WEEK (index 1 = Sunday .. 7 = Saturday; index 0 unused). */
    val weekdayCounts: List<Int> = List(8) { 0 },
    /** Calls per hour of day, 0..23. */
    val hourCounts: List<Int> = List(24) { 0 },
    val incomingTalkSeconds: Long = 0,
    val outgoingTalkSeconds: Long = 0,
    /** People who called and weren't answered, and who you haven't called since. */
    val unreturned: List<TopCaller> = emptyList(),
    /** Most-missed callers (missed count in [TopCaller.calls]). */
    val topMissed: List<TopCaller> = emptyList(),
    /** Total of the period just before this one, for the +/- comparison; null for all time. */
    val previousTotal: Int? = null,
    /** Calls per day, oldest first; empty for all time. */
    val daily: List<Int> = emptyList(),
    /** Distinct numbers in the period. */
    val uniquePeople: Int = 0,
    /** Share (0..100) of calls with no saved name. */
    val unknownPercent: Int = 0,
    /** Start of the local day with the most calls, and how many. */
    val busiestDate: Long? = null,
    val busiestDateCalls: Int = 0,
    /** Who the longest call was with. */
    val longestWith: TopCaller? = null,
    /** Calls / days spanned (period length, or first call to now for all time), one decimal. */
    val perDay: Double = 0.0,
    /** Numbers that appear in this period but never before it (windowed periods only). */
    val newPeople: Int? = null,
    /** Calls in night 0-5, morning 6-11, afternoon 12-17, evening 18-23. */
    val partsOfDay: List<Int> = List(4) { 0 },
    /** Per-SIM split, busiest first; empty unless two or more SIMs were used. */
    val simShares: List<SimShare> = emptyList(),
    /** Calls per month for the last 12 months, oldest first; all-time only. */
    val monthly: List<Int> = emptyList(),
) {
    companion object {
        val Empty = CallStatsResult(0, 0, 0, 0, 0, 0, 0, 0, null, null, emptyList(), emptyList())
    }
}

/** Call statistics over the device call log. Computed on demand, never stored. */
object CallStats {

    enum class Period(val days: Int?) { WEEK(7), MONTH(30), ALL(null) }

    /** Pure: [calls] already limited to the period. */
    fun compute(
        calls: List<StatCall>,
        zone: TimeZone = TimeZone.getDefault(),
        top: Int = 5,
        /** Every call ever loaded, newest or not, to tell which missed calls were returned. */
        history: List<StatCall> = calls,
        periodDays: Int? = null,
    ): CallStatsResult {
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
        val missedPeople = calls.filter { it.type == CallLog.Calls.MISSED_TYPE && it.key.isNotBlank() }
            .groupBy { it.key }
        val lastOutgoing = history.filter { it.type == CallLog.Calls.OUTGOING_TYPE && it.key.isNotBlank() }
            .groupBy { it.key }.mapValues { (_, r) -> r.maxOf { it.date } }
        fun asTop(k: String, rows: List<StatCall>) = TopCaller(
            k, rows.maxBy { it.date }.number,
            rows.firstNotNullOfOrNull { it.name?.takeIf { n -> n.isNotBlank() } },
            rows.size, 0,
        )
        val unreturned = missedPeople.filter { (k, rows) ->
            (lastOutgoing[k] ?: 0L) < rows.maxOf { it.date }
        }.map { (k, rows) -> asTop(k, rows) }.sortedByDescending { it.calls }.take(top)
        val byDay = calls.groupBy {
            cal.timeInMillis = it.date
            cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0); cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0)
            cal.timeInMillis
        }
        val busiest = byDay.maxByOrNull { it.value.size }
        val longest = answered.maxByOrNull { it.duration }
        val oldest = calls.minOf { it.date }
        val spanDays = (((System.currentTimeMillis() - oldest) / 86_400_000L).toInt() + 1).coerceAtLeast(1)
        val sims = calls.filter { it.sim.isNotBlank() }.groupBy { it.sim }
            .map { (k, r) -> SimShare(k, r.size, r.sumOf { it.duration }) }
            .sortedByDescending { it.calls }.takeIf { it.size >= 2 } ?: emptyList()
        return CallStatsResult(
            simShares = sims,
            uniquePeople = calls.map { it.key.ifBlank { it.number } }.distinct().size,
            unknownPercent = calls.count { it.name.isNullOrBlank() } * 100 / calls.size,
            busiestDate = busiest?.key,
            busiestDateCalls = busiest?.value?.size ?: 0,
            longestWith = longest?.let { l -> TopCaller(l.key, l.number, l.name?.takeIf { it.isNotBlank() }, 1, l.duration) },
            perDay = Math.round(calls.size * 10.0 / (periodDays ?: spanDays)) / 10.0,
            partsOfDay = List(4) { part -> (part * 6 until part * 6 + 6).sumOf { hours[it] } },
            weekdayCounts = days.toList(),
            hourCounts = hours.toList(),
            incomingTalkSeconds = answered.filter { it.type == CallLog.Calls.INCOMING_TYPE }.sumOf { it.duration },
            outgoingTalkSeconds = answered.filter { it.type == CallLog.Calls.OUTGOING_TYPE }.sumOf { it.duration },
            unreturned = unreturned,
            topMissed = missedPeople.map { (k, rows) -> asTop(k, rows) }.sortedByDescending { it.calls }.take(top),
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

    /** Calls per local day for the [days] days ending [now], oldest first. */
    fun daily(calls: List<StatCall>, now: Long, days: Int, zone: TimeZone = TimeZone.getDefault()): List<Int> {
        val cal = Calendar.getInstance(zone).apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_YEAR, -(days - 1))
        }
        val starts = LongArray(days + 1)
        for (i in 0..days) { starts[i] = cal.timeInMillis; cal.add(Calendar.DAY_OF_YEAR, 1) }
        val out = IntArray(days)
        for (c in calls) {
            if (c.date < starts[0] || c.date >= starts[days]) continue
            var i = days - 1
            while (c.date < starts[i]) i--
            out[i]++
        }
        return out.toList()
    }

    /** Calls per local month for the [months] months ending [now], oldest first. */
    fun monthly(calls: List<StatCall>, now: Long, months: Int, zone: TimeZone = TimeZone.getDefault()): List<Int> {
        val cal = Calendar.getInstance(zone)
        fun index(t: Long): Int { cal.timeInMillis = t; return cal.get(Calendar.YEAR) * 12 + cal.get(Calendar.MONTH) }
        val last = index(now)
        val out = IntArray(months)
        for (c in calls) {
            val i = months - 1 - (last - index(c.date))
            if (i in 0 until months) out[i]++
        }
        return out.toList()
    }

    suspend fun load(context: Context, period: Period): CallStatsResult = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val windowMs = period.days?.let { it * 86_400_000L }
        val since = windowMs?.let { now - 2 * it } // one extra window for the comparison
        val rows = ArrayList<StatCall>()
        runCatching {
            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                arrayOf(
                    CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME, CallLog.Calls.TYPE,
                    CallLog.Calls.DATE, CallLog.Calls.DURATION,
                    CallLog.Calls.PHONE_ACCOUNT_COMPONENT_NAME, CallLog.Calls.PHONE_ACCOUNT_ID,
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
                        sim = c.getString(5)?.let { comp -> c.getString(6)?.let { "$comp/$it" } }.orEmpty(),
                    )
                }
            }
        }
        val inPeriod = if (windowMs == null) rows else rows.filter { it.date >= now - windowMs }
        val base = compute(inPeriod, history = rows, periodDays = period.days)
        if (windowMs == null) base.copy(monthly = monthly(inPeriod, now, 12))
        else base.copy(
            newPeople = run {
                val before = rows.filter { it.date < now - windowMs }.map { it.key.ifBlank { it.number } }.toSet()
                inPeriod.map { it.key.ifBlank { it.number } }.distinct().count { it !in before }
            },
            previousTotal = rows.size - inPeriod.size,
            daily = daily(inPeriod, now, period.days!!),
        )
    }
}
