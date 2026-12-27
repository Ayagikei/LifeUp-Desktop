@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package net.lifeupapp.app.ui.page.list.add

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.ui.component.*
import net.lifeupapp.app.ui.page.list.getFrequencyText
import net.lifeupapp.app.ui.theme.AppDimens
import net.lifeupapp.app.ui.theme.LocalAppPalette
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.TextStyle
import java.util.Locale

@Composable
internal fun Schedule(draft: TaskDraft, old: TaskDraft?, update: (TaskDraft) -> Unit) {
    TaskSection {
        Frequency(draft, update)
        EditorGrid {
            TaskDate(Res.string.task_deadline, draft.deadline, modifier = Modifier.weight(1f),
                placeholder = Res.string.desk_due_none) { update(draft.copy(deadline = it)) }
            TaskDate(Res.string.taskx_reminder, draft.reminder, LocalTime.of(9, 0), old?.reminder == null,
                Modifier.weight(1f), Res.string.desk_reminder_none) { update(draft.copy(reminder = it)) }
        }
        StartTime(draft, old, update)
    }
    if (draft.canEnd) TaskSection {
        RepeatEnd(draft, old, update)
    }
}

@Composable
private fun StartTime(draft: TaskDraft, old: TaskDraft?, update: (TaskDraft) -> Unit) {
    var adjusting by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        val label = draft.start?.let { stringResource(Res.string.schedule_starts, formatTime(it)) }
            ?: stringResource(Res.string.desk_start_auto)
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.body2, color = LocalAppPalette.current.muted)
        DeskTextButton({ adjusting = true }) { Text(stringResource(Res.string.desk_start_adjust)) }
    }
    if (adjusting) TaskDateDialog(draft.start, LocalTime.MIDNIGHT, { adjusting = false }) {
        update(draft.copy(start = it))
    }
    if (draft.start != old?.start) {
        DeskTextButton({
            update(draft.copy(start = old?.start))
            adjusting = false
        }) {
            Text(stringResource(if (old?.start == null) Res.string.desk_start_reset else Res.string.desk_start_restore))
        }
    }
}

// Menu keys only. The scheme represents selected weekdays as daily with a weekdays list.
private const val WEEKDAYS = -6
private const val INTERVAL = -2

@Composable
private fun Frequency(draft: TaskDraft, update: (TaskDraft) -> Unit) {
    var custom by remember { mutableStateOf(false) }
    val menu = listOf(0, 1, WEEKDAYS, 7, -4, -5, -1, -3)
    val options = (menu + draft.frequency + INTERVAL).distinct().map {
        it to when (it) {
            WEEKDAYS -> stringResource(Res.string.schedule_weekdays)
            INTERVAL -> stringResource(Res.string.taskx_interval)
            else -> getFrequencyText(it)
        }
    }
    val current = if (draft.frequency == 1 && draft.days.isNotEmpty()) WEEKDAYS else draft.frequency
    Choice(Res.string.task_details_frequency, options, current) { key ->
        when (key) {
            INTERVAL -> custom = true
            WEEKDAYS -> {
                val date = draft.deadline?.let { localDateTime(it).toLocalDate() } ?: LocalDate.now()
                val days = if (current == WEEKDAYS) draft.days else setOf(date.dayOfWeek.value)
                update(draft.copy(frequency = 1, days = days))
            }
            else -> update(draft.copy(frequency = key, days = emptySet()))
        }
    }
    if (current == WEEKDAYS) WeekdayButtons(draft.days) { update(draft.copy(days = it)) }
    if (custom) PositiveNumberDialog(
        Res.string.taskx_interval, draft.frequency.takeIf { it > 0 }?.toString().orEmpty(),
        dismiss = { custom = false },
    ) { update(draft.copy(frequency = it, days = emptySet())) }
}

@Composable
private fun WeekdayButtons(days: Set<Int>, change: (Set<Int>) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(AppDimens.space8),
        verticalArrangement = Arrangement.spacedBy(AppDimens.space8)) {
        (1..7).forEach { day ->
            val active = day in days
            val label = DayOfWeek.of(day).getDisplayName(TextStyle.SHORT, Locale.getDefault())
            val palette = LocalAppPalette.current
            val shape = MaterialTheme.shapes.small
            val enabled = !active || days.size > 1
            Row(Modifier.clip(shape).background(if (active) palette.accentSoft else palette.page)
                .border(androidx.compose.ui.unit.Dp.Hairline, if (active) palette.accentInk else palette.secondaryLine, shape)
                .pointerHoverIcon(if (enabled) PointerIcon.Hand else PointerIcon.Default)
                .toggleable(active, enabled = enabled, role = Role.Checkbox) { checked ->
                    change(if (checked) days + day else days - day)
                }.heightIn(min = AppDimens.controlHeight).padding(horizontal = AppDimens.space12),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AppDimens.space4)) {
                if (active) Glyph(Mark.Check, modifier = Modifier.size(AppDimens.space16), tint = palette.accentInk)
                Text(label, color = if (active) palette.accentInk else palette.ink, style = MaterialTheme.typography.body2)
            }
        }
    }
}

private enum class EndMode { NONE, COUNT, DATE }

@Composable
private fun RepeatEnd(draft: TaskDraft, old: TaskDraft?, update: (TaskDraft) -> Unit) {
    var editing by remember { mutableStateOf(EndMode.NONE) }
    val existing = old?.hasEnd == true
    val mode = when {
        draft.end != null -> EndMode.DATE
        draft.cycles.isNotEmpty() -> EndMode.COUNT
        else -> EndMode.NONE
    }
    val count = if (mode == EndMode.COUNT) stringResource(Res.string.taskx_after, draft.cycles)
        else stringResource(Res.string.schedule_count)
    val date = draft.end?.let { localDateTime(it).toLocalDate().toString() } ?: stringResource(Res.string.taskx_end)
    val options = buildList {
        if (!existing) add(EndMode.NONE to stringResource(Res.string.schedule_never))
        add(EndMode.COUNT to count)
        add(EndMode.DATE to date)
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space8)) {
        Glyph(Mark.Calendar, tint = LocalAppPalette.current.accentInk)
        Text(stringResource(Res.string.schedule_end), style = MaterialTheme.typography.subtitle1)
    }
    Choice(Res.string.desk_repeat_rule, options, mode) {
        if (it == EndMode.NONE) update(draft.copy(cycles = "", end = null, freezeAtEnd = false))
        else editing = it
    }
    if (draft.hasEnd) DeskCheckbox(stringResource(Res.string.taskx_freeze_end), draft.freezeAtEnd) {
        update(draft.copy(freezeAtEnd = it))
    }
    if (existing) Text(stringResource(Res.string.schedule_clear_phone),
        style = MaterialTheme.typography.caption, color = LocalAppPalette.current.muted)
    val dismiss = { editing = EndMode.NONE }
    when (editing) {
        EndMode.NONE -> Unit
        EndMode.COUNT -> PositiveNumberDialog(Res.string.schedule_count, draft.cycles, dismiss) {
            update(draft.copy(cycles = it.toString(), end = null))
        }
        EndMode.DATE -> CalendarDayDialog(draft.end?.let { localDateTime(it).toLocalDate() }, dismiss,
            valid = { it.endTimestamp() != null }) { update(draft.copy(end = it.endTimestamp(), cycles = "")) }
    }
}

@Composable
private fun PositiveNumberDialog(label: StringResource, initial: String, dismiss: () -> Unit, apply: (Int) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    val value = text.toIntOrNull()?.takeIf { it > 0 }
    AlertDialog(
        onDismissRequest = dismiss,
        text = { Field(label, text) { text = it } },
        dismissButton = { DeskTextButton(dismiss) { Text(stringResource(Res.string.cancel)) } },
        confirmButton = {
            DeskButton({ value?.let(apply); dismiss() }, enabled = value != null) {
                Text(stringResource(Res.string.confirm))
            }
        }
    )
}

private fun LocalDate.endTimestamp() = selectedTime(pickerMillis(), LocalTime.MIDNIGHT)?.realDate()
