package com.fancyshark.wpdialer.call

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Message
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fancyshark.wpdialer.R
import com.fancyshark.wpdialer.ui.Metro
import kotlinx.coroutines.delay

/**
 * One line, never wrapped: the font shrinks until [text] fits the width.
 * [ltr] pins the direction (phone numbers read left to right in RTL locales).
 */
@Composable
internal fun FitLine(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    ltr: Boolean = false,
    lineHeight: TextUnit = TextUnit.Unspecified,
    minSize: Float = 16f,
) {
    var size by remember(text, style.fontSize) { mutableFloatStateOf(style.fontSize.value) }
    val direction = if (ltr) LayoutDirection.Ltr else LocalLayoutDirection.current
    CompositionLocalProvider(LocalLayoutDirection provides direction) {
        Text(
            text,
            color = color,
            style = style.copy(fontSize = size.sp),
            lineHeight = lineHeight,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
            onTextLayout = { layout ->
                if (layout.didOverflowWidth && size > minSize) {
                    size = (size * 0.92f).coerceAtLeast(minSize)
                }
            },
            modifier = modifier.fillMaxWidth(),
        )
    }
}

/** Accent tags for the caller's contact groups. */
@Composable
internal fun GroupChips(groups: List<String>, accent: Color) {
    if (groups.isEmpty()) return
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.padding(top = 8.dp),
    ) {
        groups.forEach { g ->
            Text(
                g,
                color = Metro.onAccent(accent),
                style = Metro.Type.Small,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.background(accent).padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
    }
}

/** SIM chip + "called you N times today" / "last call 2 days ago". */
@Composable
internal fun CallerMeta(
    ctx: CallerContext,
    simLabel: String?,
    accentText: Color,
    subtle: Color,
) {
    val repeat = CallerContext.showsRepeat(ctx.callsToday)
    val last = ctx.lastCallAt
    if (ctx.birthdayDays != null) {
        Text(
            stringResource(
                if (ctx.birthdayDays == 0) R.string.call_birthday_today else R.string.call_birthday_tomorrow,
            ),
            color = accentText,
            style = Metro.Type.Small,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
    if (simLabel == null && !repeat && last == null) return
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(top = 8.dp),
    ) {
        if (simLabel != null) {
            Text(
                simLabel,
                color = subtle,
                style = Metro.Type.Tiny,
                maxLines = 1,
                modifier = Modifier
                    .border(1.dp, subtle)
                    .padding(horizontal = 5.dp),
            )
        }
        val line = when {
            // The ringing call is one more than the logged ones.
            repeat -> pluralStringResource(
                R.plurals.call_called_times_today, ctx.callsToday + 1, ctx.callsToday + 1,
            )
            last != null -> stringResource(
                R.string.call_last_call,
                DateUtils.getRelativeTimeSpanString(
                    last, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS,
                ).toString().lowercase(),
            )
            else -> null
        }
        if (line != null) {
            Text(
                line,
                color = if (repeat) accentText else subtle,
                style = Metro.Type.Small,
                fontWeight = FontWeight.Light,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Lock-screen clock: time + date, shown in place of the app title while locked. */
@Composable
internal fun LockClock(fg: Color, subtle: Color) {
    val context = LocalContext.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000L - System.currentTimeMillis() % 60_000L)
            now = System.currentTimeMillis()
        }
    }
    val time = android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date(now))
    val date = DateUtils.formatDateTime(
        context, now, DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_SHOW_DATE,
    )
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(time, color = fg, style = Metro.Type.SubHeader)
        Text(
            date,
            color = subtle,
            style = Metro.Type.Small,
            fontWeight = FontWeight.Light,
            modifier = Modifier.padding(bottom = 4.dp),
        )
    }
}

/**
 * Pocket-safe answer (Settings, lock screen only): drag the tile up to
 * answer, down to ignore. TalkBack gets both as custom actions.
 */
@Composable
internal fun SwipeAnswer(accent: Color, onAnswer: () -> Unit, onIgnore: () -> Unit) {
    val threshold = with(androidx.compose.ui.platform.LocalDensity.current) { 80.dp.toPx() }
    var drag by remember { mutableFloatStateOf(0f) }
    val answerLabel = stringResource(R.string.call_answer)
    val ignoreLabel = stringResource(R.string.call_ignore)
    val accentText = Metro.textAccent(accent)
    Column(
        Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {
                customActions = listOf(
                    CustomAccessibilityAction(answerLabel) { onAnswer(); true },
                    CustomAccessibilityAction(ignoreLabel) { onIgnore(); true },
                )
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(answerLabel, color = accentText, style = Metro.Type.Body)
        Icon(Icons.Filled.KeyboardArrowUp, null, tint = accentText, modifier = Modifier.size(24.dp))
        Box(
            Modifier
                .offset { IntOffset(0, drag.roundToInt()) }
                .size(84.dp)
                .background(accent)
                .pointerInput(threshold) {
                    detectVerticalDragGestures(
                        onDragEnd = {
                            val d = drag
                            drag = 0f
                            if (d <= -threshold) onAnswer() else if (d >= threshold) onIgnore()
                        },
                        onDragCancel = { drag = 0f },
                    ) { _, delta -> drag = (drag + delta).coerceIn(-1.5f * threshold, 1.5f * threshold) }
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.Call, null, tint = Metro.onAccent(accent), modifier = Modifier.size(34.dp))
        }
        Icon(Icons.Filled.KeyboardArrowDown, null, tint = Metro.Subtle, modifier = Modifier.size(24.dp))
        Text(ignoreLabel, color = Metro.Subtle, style = Metro.Type.Body)
    }
}

/** What the sheet over the caller area is showing. */
internal enum class IncomingSheet { Replies, Remind }

/** The three small actions under answer/ignore. */
@Composable
internal fun IncomingActions(
    canRemind: Boolean,
    silenced: Boolean,
    onTextReply: () -> Unit,
    onRemind: () -> Unit,
    onSilence: () -> Unit,
) {
    Row(Modifier.fillMaxWidth()) {
        ActionCell(
            Icons.AutoMirrored.Filled.Message, stringResource(R.string.call_text_reply),
            true, Modifier.weight(1f), onTextReply,
        )
        ActionCell(
            Icons.Filled.Alarm, stringResource(R.string.home_remind_me),
            canRemind, Modifier.weight(1f), onRemind,
        )
        ActionCell(
            Icons.AutoMirrored.Filled.VolumeOff, stringResource(R.string.call_silence),
            !silenced, Modifier.weight(1f), onSilence,
        )
    }
}

@Composable
private fun ActionCell(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    enabled: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val tint = if (enabled) Metro.Foreground.copy(alpha = 0.85f) else Metro.Subtle.copy(alpha = 0.4f)
    Column(
        modifier
            .height(56.dp)
            .clickable(
                enabled = enabled,
                role = androidx.compose.ui.semantics.Role.Button,
                onClick = onClick,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.height(4.dp))
        Text(label, color = tint, style = Metro.Type.Tiny.copy(fontSize = 13.sp), maxLines = 1)
    }
}

/** Replies / reminder choices sliding in over the caller area. */
@Composable
internal fun IncomingSheetArea(
    title: String,
    name: String,
    numberLine: String?,
    items: List<Pair<String, () -> Unit>>,
    accent: Color,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 16.dp)) {
            Text(
                stringResource(R.string.call_incoming),
                color = Metro.Subtle,
                style = Metro.Type.Small,
                fontWeight = FontWeight.Light,
            )
            Text(
                name, color = Metro.Foreground, style = Metro.Type.SubHeader,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (numberLine != null) {
                Text(
                    numberLine, color = Metro.Subtle, style = Metro.Type.Small,
                    fontWeight = FontWeight.Light, maxLines = 1,
                )
            }
        }
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(Metro.Key)
                .padding(horizontal = 24.dp, vertical = 14.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    title.uppercase(), color = Metro.Subtle, style = Metro.Type.Tiny,
                    letterSpacing = 1.sp,
                )
                Text(
                    stringResource(R.string.call_cancel),
                    color = Metro.Subtle,
                    style = Metro.Type.Small,
                    fontWeight = FontWeight.Light,
                    modifier = Modifier.clickable(onClick = onCancel).padding(vertical = 8.dp, horizontal = 4.dp),
                )
            }
            Column(Modifier.verticalScroll(rememberScrollState())) {
                items.forEach { (label, action) ->
                    Text(
                        label,
                        color = Metro.Foreground,
                        style = Metro.Type.Large,
                        fontWeight = FontWeight.Light,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = action)
                            .padding(vertical = 12.dp),
                    )
                }
            }
        }
    }
}
