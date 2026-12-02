package com.fancyshark.wpdialer.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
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
import java.text.DateFormatSymbols

/** History menu -> statistics: counts, talk time, busiest times and top callers. */
@Composable
fun StatsScreen(accent: Color) {
    val context = LocalContext.current
    var periodIx by rememberSaveable { mutableStateOf(1) }
    val period = CallStats.Period.entries[periodIx]
    val stats by produceState<CallStatsResult?>(null, period) {
        value = null
        value = CallStats.load(context, period)
    }
    val accentText = Metro.textAccent(accent)
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp)) {
            Text(stringResource(R.string.stats_header), color = Metro.Foreground, style = Metro.Type.AppTitle)
            Text(stringResource(R.string.stats_title), color = Metro.Foreground, style = Metro.Type.PageTitle)
        }
        Row(
            Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            val labels = listOf(R.string.stats_week, R.string.stats_month, R.string.stats_all)
            labels.forEachIndexed { i, res ->
                Text(
                    stringResource(res),
                    color = if (i == periodIx) accentText else Metro.Subtle,
                    style = Metro.Type.Large,
                    fontWeight = FontWeight.Light,
                    modifier = Modifier
                        .clickable(role = Role.Tab) { periodIx = i }
                        .padding(vertical = 6.dp),
                )
            }
        }
        val s = stats
        when {
            s == null -> MetroProgressDots(Modifier.padding(top = 16.dp))
            s.total == 0 -> MetroEmptyState(stringResource(R.string.stats_none))
            else -> Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            ) {
                Row(Modifier.fillMaxWidth()) {
                    Big(s.total.toString(), stringResource(R.string.stats_calls), accentText, Modifier.weight(1f))
                    Big(longTime(s.talkSeconds), stringResource(R.string.stats_talk_time), accentText, Modifier.weight(1.4f))
                }
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth()) {
                    Small(s.incoming.toString(), stringResource(R.string.stats_incoming), Modifier.weight(1f))
                    Small(s.outgoing.toString(), stringResource(R.string.stats_outgoing), Modifier.weight(1f))
                    Small(s.missed.toString(), stringResource(R.string.stats_missed), Modifier.weight(1f))
                    Small(s.rejected.toString(), stringResource(R.string.stats_declined), Modifier.weight(1f))
                }
                Spacer(Modifier.height(18.dp))
                Row(Modifier.fillMaxWidth()) {
                    Small(Repo.formatDuration(s.averageSeconds), stringResource(R.string.stats_average), Modifier.weight(1f))
                    Small(Repo.formatDuration(s.longestSeconds), stringResource(R.string.stats_longest), Modifier.weight(1f))
                    Small(
                        s.busiestDay?.let { DateFormatSymbols.getInstance().shortWeekdays[it] }.orEmpty(),
                        stringResource(R.string.stats_busiest_day), Modifier.weight(1f),
                    )
                    Small(
                        s.busiestHour?.let { "%d:00".format(it) }.orEmpty(),
                        stringResource(R.string.stats_busiest_hour), Modifier.weight(1f),
                    )
                }
                if (s.topByCalls.isNotEmpty()) {
                    Section(stringResource(R.string.stats_top_calls), accentText)
                    s.topByCalls.forEach { Person(it, "${it.calls}") }
                }
                if (s.topByTime.isNotEmpty()) {
                    Section(stringResource(R.string.stats_top_time), accentText)
                    s.topByTime.forEach { Person(it, longTime(it.talkSeconds)) }
                }
                Spacer(Modifier.height(24.dp))
            }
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
private fun Section(title: String, accentText: Color) {
    Spacer(Modifier.height(26.dp))
    Text(title, color = accentText, style = Metro.Type.Small, fontWeight = FontWeight.SemiBold)
    Spacer(Modifier.height(4.dp))
}

@Composable
private fun Person(p: TopCaller, value: String) {
    val context = LocalContext.current
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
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
