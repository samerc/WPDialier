package com.fancyshark.wpdialer.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fancyshark.wpdialer.R
import com.fancyshark.wpdialer.data.CallStats
import com.fancyshark.wpdialer.data.CallStatsResult
import com.fancyshark.wpdialer.data.Repo
import com.fancyshark.wpdialer.data.TopCaller
import com.fancyshark.wpdialer.ui.Metro
import com.fancyshark.wpdialer.ui.MetroEmptyState
import com.fancyshark.wpdialer.ui.MetroProgressDots
import com.fancyshark.wpdialer.ui.Pivot
import java.text.DateFormatSymbols

/**
 * History menu -> statistics: a three-page pivot (overview, people, patterns)
 * over one shared period (7 days / 30 days / all time).
 */
@Composable
fun StatsScreen(accent: Color, onOpenCaller: (number: String, name: String?) -> Unit) {
    val context = LocalContext.current
    var periodIx by rememberSaveable { mutableStateOf(1) }
    val period = CallStats.Period.entries[periodIx]
    val stats by produceState<CallStatsResult?>(null, period) {
        value = null
        value = CallStats.load(context, period)
    }
    val accentText = Metro.textAccent(accent)

    @Composable
    fun Page(content: @Composable (CallStatsResult) -> Unit) {
        Column(Modifier.fillMaxSize()) {
            PeriodRow(periodIx, accentText) { periodIx = it }
            val s = stats
            when {
                s == null -> MetroProgressDots(Modifier.padding(top = 16.dp))
                s.total == 0 -> MetroEmptyState(stringResource(R.string.stats_none))
                else -> Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
                ) {
                    content(s)
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }

    Pivot(
        title = stringResource(R.string.stats_header),
        modifier = Modifier.fillMaxSize(),
        pages = listOf(
            stringResource(R.string.stats_page_overview) to { Page { Overview(it, accent, accentText, period) } },
            stringResource(R.string.stats_page_people) to { Page { People(it, accentText, onOpenCaller) } },
            stringResource(R.string.stats_page_patterns) to { Page { Patterns(it, accent, accentText) } },
        ),
    )
}

@Composable
private fun PeriodRow(selected: Int, accentText: Color, onSelect: (Int) -> Unit) {
    @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
    androidx.compose.foundation.layout.FlowRow(
        Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        listOf(R.string.stats_week, R.string.stats_month, R.string.stats_all).forEachIndexed { i, res ->
            Text(
                stringResource(res),
                color = if (i == selected) accentText else Metro.Subtle,
                style = Metro.Type.Large,
                fontWeight = FontWeight.Light,
                modifier = Modifier.clickable(role = Role.Tab) { onSelect(i) }.padding(vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun Overview(s: CallStatsResult, accent: Color, accentText: Color, period: CallStats.Period) {
    Row(Modifier.fillMaxWidth()) {
        Big(s.total.toString(), stringResource(R.string.stats_calls), accentText, Modifier.weight(1f))
        Big(longTime(s.talkSeconds), stringResource(R.string.stats_talk_time), accentText, Modifier.weight(1.4f))
    }
    s.previousTotal?.let { prev ->
        val d = s.total - prev
        Text(
            when {
                d > 0 -> stringResource(R.string.stats_more, d)
                d < 0 -> stringResource(R.string.stats_fewer, -d)
                else -> stringResource(R.string.stats_same)
            },
            color = Metro.Subtle,
            style = Metro.Type.Small,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
    Spacer(Modifier.height(16.dp))
    StatGrid(
        listOf(
            s.incoming.toString() to stringResource(R.string.stats_incoming),
            s.outgoing.toString() to stringResource(R.string.stats_outgoing),
            s.missed.toString() to stringResource(R.string.stats_missed),
            s.rejected.toString() to stringResource(R.string.stats_declined),
        ),
    )
    Spacer(Modifier.height(16.dp))
    StatGrid(
        listOf(
            Repo.formatDuration(s.averageSeconds) to stringResource(R.string.stats_average),
            Repo.formatDuration(s.longestSeconds) to stringResource(R.string.stats_longest),
            longTime(s.incomingTalkSeconds) to stringResource(R.string.stats_in_talk),
            longTime(s.outgoingTalkSeconds) to stringResource(R.string.stats_out_talk),
        ),
    )
    val inbound = s.incoming + s.missed + s.rejected
    Spacer(Modifier.height(16.dp))
    StatGrid(
        listOf(
            s.uniquePeople.toString() to stringResource(R.string.stats_people),
            s.perDay.toString() to stringResource(R.string.stats_per_day),
            (if (inbound > 0) "${(s.missed * 100) / inbound}%" else "-") to stringResource(R.string.stats_missed_rate),
            "${s.unknownPercent}%" to stringResource(R.string.stats_unknown),
        ),
    )
    if (s.newPeople != null || s.longestWith != null) {
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth()) {
            s.newPeople?.let { Small(it.toString(), stringResource(R.string.stats_new_people), Modifier.weight(1f)) }
            s.busiestDate?.let {
                Small(
                    java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(it)),
                    stringResource(R.string.stats_busiest_date, s.busiestDateCalls), Modifier.weight(2f),
                )
            }
        }
    }
    if (s.simShares.isNotEmpty()) {
        Section(stringResource(R.string.stats_by_sim), accentText)
        val context = LocalContext.current
        val labels = remember { com.fancyshark.wpdialer.data.Sims.options(context).associate { it.flat to it.label } }
        s.simShares.forEachIndexed { i, sh ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Text(
                    labels[sh.sim] ?: "SIM ${i + 1}", color = Metro.Foreground, style = Metro.Type.Large,
                    fontWeight = FontWeight.Light, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                )
                Text(
                    "${sh.calls} · " + longTime(sh.talkSeconds), color = Metro.Subtle, style = Metro.Type.Large,
                    fontWeight = FontWeight.Light, modifier = Modifier.padding(start = 12.dp),
                )
            }
        }
    }
    if (s.monthly.isNotEmpty()) {
        Section(stringResource(R.string.stats_monthly), accentText)
        val cal = java.util.Calendar.getInstance()
        val months = DateFormatSymbols.getInstance().shortMonths
        Bars(
            s.monthly, accent, height = 90,
            labels = List(s.monthly.size) { i ->
                cal.timeInMillis = System.currentTimeMillis()
                cal.add(java.util.Calendar.MONTH, -(s.monthly.size - 1 - i))
                months[cal.get(java.util.Calendar.MONTH)].take(1)
            },
            gap = 4,
        )
    }
    if (s.daily.isNotEmpty()) {
        Section(stringResource(R.string.stats_daily), accentText)
        Bars(
            s.daily, accent, height = 90,
            labels = if (period == CallStats.Period.WEEK) {
                val short = DateFormatSymbols.getInstance().shortWeekdays
                val cal = java.util.Calendar.getInstance()
                List(s.daily.size) { i ->
                    cal.timeInMillis = System.currentTimeMillis()
                    cal.add(java.util.Calendar.DAY_OF_YEAR, -(s.daily.size - 1 - i))
                    short[cal.get(java.util.Calendar.DAY_OF_WEEK)].take(1)
                }
            } else emptyList(),
            gap = if (s.daily.size > 10) 2 else 6,
        )
    }
    val shareContext = LocalContext.current
    val shareTitle = stringResource(R.string.stats_share)
    val shareText = listOf(
        stringResource(R.string.stats_calls) + ": " + s.total,
        stringResource(R.string.stats_talk_time) + ": " + longTime(s.talkSeconds),
        stringResource(R.string.stats_incoming) + ": " + s.incoming,
        stringResource(R.string.stats_outgoing) + ": " + s.outgoing,
        stringResource(R.string.stats_missed) + ": " + s.missed,
        stringResource(R.string.stats_declined) + ": " + s.rejected,
        stringResource(R.string.stats_average) + ": " + Repo.formatDuration(s.averageSeconds),
        stringResource(R.string.stats_longest) + ": " + Repo.formatDuration(s.longestSeconds),
        stringResource(R.string.stats_people) + ": " + s.uniquePeople,
    ).joinToString("\n")
    Text(
        shareTitle, color = accentText, style = Metro.Type.Large, fontWeight = FontWeight.Light,
        modifier = Modifier.padding(top = 26.dp).clickable(role = Role.Button) {
            runCatching {
                shareContext.startActivity(
                    android.content.Intent.createChooser(
                        android.content.Intent(android.content.Intent.ACTION_SEND)
                            .setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, shareText),
                        shareTitle,
                    ),
                )
            }
        }.padding(vertical = 6.dp),
    )
}

@Composable
private fun People(s: CallStatsResult, accentText: Color, open: (String, String?) -> Unit) {
    if (s.topByCalls.isNotEmpty()) {
        Section(stringResource(R.string.stats_top_calls), accentText, first = true)
        s.topByCalls.forEach { Person(it, "${it.calls}", open) }
    }
    if (s.topByTime.isNotEmpty()) {
        Section(stringResource(R.string.stats_top_time), accentText)
        s.topByTime.forEach { Person(it, longTime(it.talkSeconds), open) }
    }
    s.longestWith?.let { w ->
        Section(stringResource(R.string.stats_longest), accentText)
        Person(w, Repo.formatDuration(w.talkSeconds), open)
    }
    if (s.topMissed.isNotEmpty()) {
        Section(stringResource(R.string.stats_top_missed), accentText)
        s.topMissed.forEach { Person(it, "${it.calls}", open) }
    }
    if (s.unreturned.isNotEmpty()) {
        Section(stringResource(R.string.stats_unreturned), accentText)
        s.unreturned.forEach { Person(it, "${it.calls}", open) }
    }
}

@Composable
private fun Patterns(s: CallStatsResult, accent: Color, accentText: Color) {
    Section(stringResource(R.string.stats_by_day), accentText, first = true)
    val sym = DateFormatSymbols.getInstance().shortWeekdays
    val order = listOf(2, 3, 4, 5, 6, 7, 1) // Monday first
    Bars(order.map { s.weekdayCounts[it] }, accent, height = 110, labels = order.map { sym[it].take(3) }, gap = 6)
    s.busiestDay?.let {
        Text(
            stringResource(R.string.stats_busiest_day) + ": " + DateFormatSymbols.getInstance().weekdays[it],
            color = Metro.Subtle, style = Metro.Type.Small, modifier = Modifier.padding(top = 6.dp),
        )
    }
    Section(stringResource(R.string.stats_by_part), accentText)
    val partNames = listOf(R.string.stats_part_night, R.string.stats_part_morning, R.string.stats_part_afternoon, R.string.stats_part_evening)
    val total = s.partsOfDay.sum().coerceAtLeast(1)
    StatGrid(partNames.mapIndexed { i, r -> "${s.partsOfDay[i] * 100 / total}%" to stringResource(r) })
    Section(stringResource(R.string.stats_by_hour), accentText)
    Bars(
        s.hourCounts, accent, height = 110,
        labels = List(24) { if (it % 6 == 0) "$it" else "" }, gap = 2,
    )
    s.busiestHour?.let {
        Text(
            stringResource(R.string.stats_busiest_hour) + ": " + "%d:00".format(it),
            color = Metro.Subtle, style = Metro.Type.Small, modifier = Modifier.padding(top = 6.dp),
        )
    }
}

/** Flat accent columns, the tallest filling [height]; [labels] sit under each (blank = none). */
@Composable
private fun Bars(values: List<Int>, accent: Color, height: Int, labels: List<String>, gap: Int) {
    val max = (values.maxOrNull() ?: 0).coerceAtLeast(1)
    Row(
        Modifier.fillMaxWidth().height(height.dp),
        horizontalArrangement = Arrangement.spacedBy(gap.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        values.forEach { v ->
            Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.BottomCenter) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(if (v == 0) 0.02f else (v.toFloat() / max).coerceAtLeast(0.04f))
                        .background(if (v == 0) Metro.Subtle.copy(alpha = 0.35f) else accent),
                )
            }
        }
    }
    if (labels.any { it.isNotEmpty() }) {
        Row(Modifier.fillMaxWidth().padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(gap.dp)) {
            labels.forEach {
                Text(
                    it, color = Metro.Subtle, style = Metro.Type.Tiny, maxLines = 1, softWrap = false,
                    // A label may be wider than its column (hours); let it run on.
                    modifier = Modifier.weight(1f).wrapContentWidth(Alignment.Start, unbounded = true),
                )
            }
        }
    }
}

/** Four figures across; two across once the system text size is large. */
@Composable
private fun StatGrid(items: List<Pair<String, String>>) {
    val columns = if (LocalDensity.current.fontScale > 1.3f) 2 else 4
    items.chunked(columns).forEachIndexed { i, row ->
        Row(Modifier.fillMaxWidth().padding(top = if (i == 0) 0.dp else 12.dp)) {
            row.forEach { (value, label) -> Small(value, label, Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun longTime(seconds: Long): String {
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    return when {
        h > 0 -> stringResource(R.string.stats_hm, h, m)
        m > 0 -> stringResource(R.string.stats_m, m)
        else -> stringResource(R.string.stats_s, seconds)
    }
}

@Composable
private fun Big(value: String, label: String, accentText: Color, modifier: Modifier) {
    Column(modifier) {
        Text(value, color = accentText, style = Metro.Type.Header, fontWeight = FontWeight.Light, maxLines = 1)
        Text(label, color = Metro.Subtle, style = Metro.Type.Small)
    }
}

@Composable
private fun Small(value: String, label: String, modifier: Modifier) {
    Column(modifier.padding(end = 6.dp)) {
        Text(value, color = Metro.Foreground, style = Metro.Type.Large, fontWeight = FontWeight.Light, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(label, color = Metro.Subtle, style = Metro.Type.Tiny, maxLines = 2)
    }
}

@Composable
private fun Section(title: String, accentText: Color, first: Boolean = false) {
    Spacer(Modifier.height(if (first) 8.dp else 26.dp))
    Text(title, color = accentText, style = Metro.Type.Small, fontWeight = FontWeight.SemiBold)
    Spacer(Modifier.height(4.dp))
}

@Composable
private fun Person(p: TopCaller, value: String, open: (String, String?) -> Unit) {
    val context = LocalContext.current
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button) { open(p.number, p.name?.takeIf { it.isNotBlank() }) }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            p.name?.takeIf { it.isNotBlank() } ?: Repo.pretty(context, p.number),
            color = Metro.Foreground,
            style = Metro.Type.Large,
            fontWeight = FontWeight.Light,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(value, color = Metro.Subtle, style = Metro.Type.Large, fontWeight = FontWeight.Light, modifier = Modifier.padding(start = 12.dp))
    }
}
