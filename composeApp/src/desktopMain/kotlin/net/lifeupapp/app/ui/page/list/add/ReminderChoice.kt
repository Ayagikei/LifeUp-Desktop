package net.lifeupapp.app.ui.page.list.add

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material.AlertDialog
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.ui.component.DeskButton
import net.lifeupapp.app.ui.component.DeskTextButton
import net.lifeupapp.app.ui.theme.AppDimens
import net.lifeupapp.app.ui.theme.LocalAppPalette
import org.jetbrains.compose.resources.stringResource
import java.math.RoundingMode
import java.time.LocalTime

private enum class Reminder { NONE, TIME, START, DEADLINE }

private val millisPerMinute = 60_000.toBigDecimal()
private val decimalMinutes = Regex("""[0-9]+(?:[.,][0-9]+)?""")

// Five decimal places are enough to recover every millisecond after rounding.
internal fun reminderMinutes(offset: Long): String =
    offset.toBigDecimal().divide(millisPerMinute, 5, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

internal fun reminderOffset(value: String, reference: Long?): Long? {
    val text = value.trim().takeIf(decimalMinutes::matches) ?: return null
    val minutes = text.replace(',', '.').toBigDecimalOrNull() ?: return null
    val millis = minutes.multiply(millisPerMinute).setScale(0, RoundingMode.HALF_UP)
    if (millis > (reference ?: Long.MAX_VALUE).toBigDecimal() ||
        (millis.signum() == 0 && minutes.signum() != 0)) return null
    return millis.toLong()
}

@Composable
internal fun TaskDraft.relativeReminderLabel(): String? {
    val offset = beforeStart ?: beforeDeadline ?: return null
    val start = beforeStart != null
    if (offset == 0L) return stringResource(if (start) Res.string.desk_reminder_at_start else Res.string.desk_reminder_at_end)
    return stringResource(if (start) Res.string.desk_reminder_start_time else Res.string.desk_reminder_due_time,
        reminderMinutes(offset))
}

// A successful task read can still contain offsets when /info was unavailable.
@Composable
internal fun StoredReminder(
    label: String, draft: TaskDraft, old: TaskDraft, canClear: Boolean,
    modifier: Modifier, update: (TaskDraft) -> Unit,
) {
    if (!canClear) {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(AppDimens.space8)) {
            Text(stringResource(Res.string.taskx_reminder), style = MaterialTheme.typography.caption,
                color = LocalAppPalette.current.muted)
            Text(label, style = MaterialTheme.typography.body2)
        }
        return
    }
    val options = listOf(true to label, false to stringResource(Res.string.desk_reminder_none))
    Choice(Res.string.taskx_reminder, options, draft.hasReminder, modifier) { keep ->
        update(draft.copy(
            beforeStart = if (keep) old.beforeStart else null,
            beforeDeadline = if (keep) old.beforeDeadline else null,
        ))
    }
}

@Composable
internal fun ReminderChoice(draft: TaskDraft, canClear: Boolean, modifier: Modifier, update: (TaskDraft) -> Unit) {
    val current = when {
        draft.beforeStart != null -> Reminder.START
        draft.beforeDeadline != null -> Reminder.DEADLINE
        draft.reminder != null -> Reminder.TIME
        else -> Reminder.NONE
    }
    val offsetLabel = draft.relativeReminderLabel()
    var picking by remember { mutableStateOf(Reminder.NONE) }
    val choices = buildList {
        if (canClear) add(Reminder.NONE to stringResource(Res.string.desk_reminder_none))
        add(Reminder.TIME to (draft.reminder?.let(::formatTime) ?: stringResource(Res.string.desk_reminder_specific)))
        if (draft.start != null || draft.startAtDeadline && draft.deadline != null || current == Reminder.START) {
            add(Reminder.START to (offsetLabel?.takeIf { current == Reminder.START }
                ?: stringResource(Res.string.desk_reminder_before_start)))
        }
        if (draft.deadline != null || current == Reminder.DEADLINE) {
            add(Reminder.DEADLINE to (offsetLabel?.takeIf { current == Reminder.DEADLINE }
                ?: stringResource(Res.string.desk_reminder_before_end)))
        }
    }
    val cleared = draft.copy(reminder = null, beforeStart = null, beforeDeadline = null)
    Choice(Res.string.taskx_reminder, choices, current, modifier) {
        if (it == Reminder.NONE) update(cleared)
        picking = it
    }
    val dismiss = { picking = Reminder.NONE }
    when (picking) {
        Reminder.TIME -> TaskDateDialog(draft.reminder, LocalTime.of(9, 0), dismiss) { update(cleared.copy(reminder = it)) }
        Reminder.START, Reminder.DEADLINE -> {
            val start = picking == Reminder.START
            val original = if (start) draft.beforeStart else draft.beforeDeadline
            var text by remember(picking) { mutableStateOf(original?.let(::reminderMinutes) ?: "10") }
            val reference = if (start && !draft.startAtDeadline) draft.start else draft.deadline
            val offset = reminderOffset(text, reference)
            AlertDialog(onDismissRequest = dismiss,
                title = { Text(stringResource(if (start) Res.string.desk_reminder_before_start else Res.string.desk_reminder_before_end)) },
                text = {
                    Column {
                        Field(Res.string.desk_reminder_offset, text) { text = it }
                        if (offset == null) Text(stringResource(Res.string.desk_invalid_offset),
                            style = MaterialTheme.typography.caption, color = MaterialTheme.colors.error)
                    }
                },
                dismissButton = { DeskTextButton(dismiss) { Text(stringResource(Res.string.cancel)) } },
                confirmButton = {
                    DeskButton({
                        update(if (start) cleared.copy(beforeStart = offset) else cleared.copy(beforeDeadline = offset))
                        dismiss()
                    }, enabled = offset != null) { Text(stringResource(Res.string.confirm)) }
                })
        }
        Reminder.NONE -> Unit
    }
}
