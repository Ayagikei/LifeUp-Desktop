package net.lifeupapp.app.ui.page.pomodoro

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.datasource.data.*
import net.lifeupapp.app.ui.component.*
import net.lifeupapp.app.ui.page.list.Dialog
import net.lifeupapp.app.ui.theme.AppDimens
import net.lifeupapp.app.ui.theme.LocalAppPalette
import net.lifeupapp.app.ui.theme.cardBorder
import net.lifeupapp.app.ui.theme.unimportantText
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale

private val clockFormat = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss", Locale.ROOT)
    .withResolverStyle(ResolverStyle.STRICT)

internal fun parseEnd(text: String, zone: ZoneId = ZoneId.systemDefault()): Long? = try {
    val time = LocalDateTime.parse(text.trim(), clockFormat)
    zone.rules.getValidOffsets(time).singleOrNull()?.let { time.toInstant(it).toEpochMilli() }
} catch (_: DateTimeException) {
    null
} catch (_: ArithmeticException) {
    null
}

private val timeOnly = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ROOT)

private fun PomodoroRecord.range(): String = recordRange(startTime, endTime)

private fun recordRange(startTime: Long?, endTime: Long?): String {
    val zone = ZoneId.systemDefault()
    val start = startTime?.let { Instant.ofEpochMilli(it).atZone(zone) }
    val end = endTime?.let { Instant.ofEpochMilli(it).atZone(zone) }
    val sameDay = start != null && end != null && start.toLocalDate() == end.toLocalDate() && start.offset == end.offset
    return listOfNotNull(start?.format(clockFormat), end?.format(if (sameDay) timeOnly else clockFormat)).joinToString(" → ")
}

@Composable
internal fun RecordCard(
    record: PomodoroRecord, taskName: String?, enabled: Boolean, edit: () -> Unit, delete: (Long) -> Unit,
) {
    var confirm by remember(record) { mutableStateOf(false) }
    val id = record.id?.takeIf { it > 0 }
    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppDimens.space4)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space12)) {
                    Text(durationText(record.duration), style = MaterialTheme.typography.subtitle1)
                    record.startTime?.let { start ->
                        val day = Instant.ofEpochMilli(start).atZone(ZoneId.systemDefault()).dayOfWeek
                        Text(day.getDisplayName(java.time.format.TextStyle.FULL, Locale.getDefault()),
                            style = MaterialTheme.typography.body2, color = MaterialTheme.colors.unimportantText)
                    }
                }
                val range = record.range()
                if (range.isNotEmpty()) Text(range, style = MaterialTheme.typography.caption, color = MaterialTheme.colors.unimportantText)
                record.taskId?.let { taskId ->
                    LinkedTaskName(taskName ?: "#$taskId")
                }
            }
            if (record.reward > 0) TomatoReward(record.reward)
            if (id != null) {
                EditActions(stringResource(Res.string.tmx_edit), stringResource(Res.string.pomodoro_delete),
                    edit, { confirm = true }, enabled)
            }
        }
    }
    if (confirm && id != null) ConfirmDialog(
        stringResource(Res.string.pomodoro_delete), record.range() + "\n" + stringResource(Res.string.tmx_delete),
        onDismiss = { confirm = false }, onConfirm = {
            confirm = false
            delete(id)
        })
}

@Composable
private fun TomatoReward(reward: Double) {
    val amount = reward.toString().removeSuffix(".0")
    val description = stringResource(Res.string.tmx_paid, amount)
    val tomato = painterResource(Res.drawable.ic_tomato)
    Row(
        Modifier.padding(horizontal = AppDimens.space8).clearAndSetSemantics { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppDimens.space4),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy((-10).dp)) {
            repeat(reward.toInt().coerceIn(1, 3)) {
                Image(tomato, null, Modifier.size(24.dp).background(LocalAppPalette.current.page, CircleShape))
            }
        }
        Text("+$amount", style = MaterialTheme.typography.subtitle1, color = LocalAppPalette.current.ink)
    }
}

// A newly entered end time must be reproducible with the minute picker on retry.
internal fun manualEndMinute(now: Long) = now - now % 60_000L

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TimerActionRow(minWidth: Dp = 144.dp, content: @Composable RowScope.() -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val spacing = AppDimens.space12
        val pairWidth = minWidth * 2 * LocalDensity.current.fontScale.coerceAtLeast(1f) + spacing
        FlowRow(Modifier.fillMaxWidth(), maxItemsInEachRow = if (maxWidth >= pairWidth) 2 else 1,
            horizontalArrangement = Arrangement.spacedBy(spacing),
            verticalArrangement = Arrangement.spacedBy(AppDimens.space8)) { content() }
    }
}

@Composable
internal fun DurationFields(minutes: String, seconds: String, setMinutes: (String) -> Unit, setSeconds: (String) -> Unit) {
    TimerActionRow(minWidth = 104.dp) {
        DeskField(minutes, setMinutes, Modifier.weight(1f), singleLine = true,
            label = { Text(stringResource(Res.string.pomodoro_minutes)) },
            isError = durationMillis(minutes, "0") == null)
        DeskField(seconds, setSeconds, Modifier.weight(1f), singleLine = true,
            label = { Text(stringResource(Res.string.tmx_seconds)) },
            isError = durationMillis("0", seconds) == null)
    }
}

@Composable
internal fun RecordForm(record: PomodoroRecord?, store: PomodoroStore, close: () -> Unit) {
    val title = stringResource(if (record == null) Res.string.tmx_manual else Res.string.tmx_edit)
    val initial = record?.duration ?: 25L * 60_000
    var minutes by remember { mutableStateOf((initial / 60000).toString()) }
    var seconds by remember { mutableStateOf((initial / 1000 % 60).toString()) }
    var end by remember { mutableStateOf(record?.endTime ?: manualEndMinute(System.currentTimeMillis())) }
    val canLink = record != null && "pomodoro.link_only" in store.capabilities
    val initialTask = if (canLink) record?.taskId else null
    var task by remember { mutableStateOf(initialTask) }
    val paid = (record?.reward ?: 0.0) > 0
    var reward by remember { mutableStateOf(paid) }
    val duration = if (record != null && minutes == (initial / 60000).toString() &&
        seconds == (initial / 1000 % 60).toString()) initial else durationMillis(minutes, seconds)
    val linkChanged = canLink && task != initialTask
    val linkOnly = linkChanged && duration == initial && reward == paid
    val args = when {
        linkOnly -> linkArgs(record?.id, task)
        linkChanged && task == null -> null
        else -> recordArgs(record, duration, task.takeIf { !canLink || linkChanged }, reward, end)
    }
    val keyedPending = record == null && args != null && store.manualAdds.keyedPending(args)
    val prior = if (record == null && args != null) store.manualAdds.status(args) else null
    val changed = record == null || duration != initial || task != initialTask || reward != paid
    Dialog(title, onCloseRequest = { if (!store.sending) close() },
        preferredHeight = if (record == null) 620.dp else 550.dp) {
        AppCard(contentPadding = PaddingValues(AppDimens.space24)) {
            Column(verticalArrangement = Arrangement.spacedBy(AppDimens.space16)) {
                Text(title, style = MaterialTheme.typography.h6)
                if (record != null) {
                    Text(record.range())
                } else {
                    net.lifeupapp.app.ui.page.list.add.TaskDate(Res.string.desk_focus_end, end, clear = false) {
                        if (it != null) end = it
                    }
                }
                DurationFields(minutes, seconds, { minutes = it }, { seconds = it })
                if (args == null) Text(stringResource(when {
                    linkChanged -> Res.string.focus_separate_edits
                    record == null -> Res.string.tmx_invalid
                    else -> Res.string.tmx_span
                }),
                    color = MaterialTheme.colors.error)
                if (record == null && args != null) {
                    Text(recordRange(args.toMap().getValue("start_time").toLong(), end),
                        style = MaterialTheme.typography.body2, color = MaterialTheme.colors.unimportantText)
                }
                Divider(color = MaterialTheme.colors.cardBorder)
                Column(verticalArrangement = Arrangement.spacedBy(AppDimens.space8)) {
                    Text(stringResource(Res.string.tmx_task), style = MaterialTheme.typography.subtitle2)
                    if (record != null && !canLink && task == null) Text(stringResource(Res.string.tmx_keep),
                        style = MaterialTheme.typography.body2, color = MaterialTheme.colors.unimportantText)
                    NamePicker(store.tasks, task, { task = it })
                    ReadFailure(store.taskError, store::loadTasks)
                    if (task != null && !linkOnly) Text(stringResource(Res.string.tmx_task_effect), style = MaterialTheme.typography.body2)
                }
                if (linkOnly) Text(stringResource(if (task == null) Res.string.focus_unlink else Res.string.focus_relink))
                else if (paid) Text(stringResource(Res.string.tmx_recalc))
                else RewardOption(reward) { reward = it }
                if (keyedPending && !store.sending) Text(stringResource(Res.string.focus_pending_retry))
                if (prior != null && !store.sending) {
                    Text(stringResource(if (prior == FocusSync.Lookup.FOUND) Res.string.focus_manual_found
                        else Res.string.focus_manual_unknown), style = MaterialTheme.typography.body2)
                }
                TimerFeedback(store)
                Divider(color = MaterialTheme.colors.cardBorder)
                TimerActionRow {
                    DeskTextButton(close, Modifier.weight(1f), enabled = !store.sending) { Text(stringResource(Res.string.cancel)) }
                    DeskButton({
                        if (args != null) store.send(if (record == null) "add_pomodoro" else "edit_pomodoro", args, close)
                    }, Modifier.weight(1f), enabled = args != null && changed && !store.sending) {
                        Text(stringResource(if (prior == null && !keyedPending) Res.string.tmx_save else Res.string.focus_retry))
                    }
                }
            }
        }
    }
}

@Composable
internal fun TomatoPanel(store: PomodoroStore) {
    var show by remember { mutableStateOf(false) }
    val balance = store.balance
    val title = stringResource(Res.string.tmx_adjust)
    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(Res.string.tomatoes_title), style = MaterialTheme.typography.subtitle1)
                if (balance != null) Text(stringResource(Res.string.tomatoes_count, balance.available, balance.total))
            }
            DeskOutline({ store.clearMessage(); show = true }, enabled = balance != null && !store.sending) { Text(title) }
        }
        ReadFailure(store.balanceError, store::loadBalance)
    }
    if (show && balance != null) {
        var number by remember { mutableStateOf("1") }
        var confirm by remember { mutableStateOf(false) }
        val amount = number.toIntOrNull() ?: -1
        fun change(action: String) {
            store.send("tomato", listOf("action" to action, "number" to amount.toString())) { show = false }
        }
        Dialog(title, onCloseRequest = { if (!store.sending) show = false }) {
            AppCard(contentPadding = PaddingValues(AppDimens.space24)) {
                Column(verticalArrangement = Arrangement.spacedBy(AppDimens.space16)) {
                    Text(stringResource(Res.string.tomatoes_count, balance.available, balance.total), style = MaterialTheme.typography.h6)
                    Text(stringResource(Res.string.tmx_set_warning), style = MaterialTheme.typography.body2)
                    DeskField(number, { number = it }, Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text(stringResource(Res.string.tmx_amount)) }, isError = amount < 0)
                    TimerActionRow {
                        mapOf("increase" to Res.string.tmx_increase, "decrease" to Res.string.tmx_decrease).forEach { (action, label) ->
                            DeskOutline({ change(action) },
                                Modifier.weight(1f), enabled = balance.allows(action, amount) && !store.sending) {
                                Text(stringResource(label))
                            }
                        }
                    }
                    Divider(color = MaterialTheme.colors.cardBorder)
                    DeskOutline({ confirm = true }, Modifier.align(Alignment.End),
                        enabled = balance.allows("set", amount) && !store.sending) {
                        Text(stringResource(Res.string.tmx_set))
                    }
                    TimerFeedback(store)
                }
            }
        }
        if (confirm) ConfirmDialog(title, stringResource(Res.string.tmx_confirm_set, amount),
            onDismiss = { confirm = false }, onConfirm = { confirm = false; change("set") })
    }
}
