package net.lifeupapp.app.ui.component

import androidx.compose.material.Text
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import lifeupdesktop.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

// DatePicker encodes a calendar day as UTC midnight, independent of the user's time zone.
internal fun LocalDate.pickerMillis() = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
internal fun pickerDay(millis: Long) = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CalendarDayDialog(
    initial: LocalDate?, dismiss: () -> Unit, valid: (LocalDate) -> Boolean = { true }, apply: (LocalDate) -> Unit,
) {
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial?.takeIf { it.year in DatePickerDefaults.YearRange }?.pickerMillis()
    )
    val day = state.selectedDateMillis?.let(::pickerDay)?.takeIf(valid)
    DatePickerDialog(
        onDismissRequest = dismiss,
        confirmButton = {
            DeskTextButton({ day?.let(apply); dismiss() }, enabled = day != null) {
                Text(stringResource(Res.string.confirm))
            }
        },
        dismissButton = { DeskTextButton(dismiss) { Text(stringResource(Res.string.cancel)) } }
    ) { DatePicker(state, title = null, headline = null) }
}
