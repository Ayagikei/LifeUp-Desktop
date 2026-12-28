package net.lifeupapp.app.ui.page.save.records

import net.lifeupapp.app.ui.component.DeskButton
import net.lifeupapp.app.ui.component.DeskOutline
import net.lifeupapp.app.ui.component.DeskTextButton
import net.lifeupapp.app.ui.component.DeskIconButton
import net.lifeupapp.app.ui.component.DeskField
import net.lifeupapp.app.ui.component.CalendarDayDialog
import androidx.compose.ui.platform.LocalDensity
import java.time.format.DateTimeParseException
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Check
import androidx.compose.ui.text.style.TextAlign
import net.lifeupapp.app.ui.theme.cardBorder
import net.lifeupapp.app.ui.theme.LocalAppPalette
import net.lifeupapp.app.ui.component.SegmentedChoice
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.ui.component.AppCard
import net.lifeupapp.app.ui.page.save.showDirectoryChooser
import net.lifeupapp.app.ui.theme.AppDimens
import net.lifeupapp.app.ui.theme.unimportantText
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import java.time.LocalDate
import java.time.ZoneId

private const val PAGE_SIZE = 20

private enum class Period(val label: StringResource) {
    Today(Res.string.recx_today),
    Week(Res.string.recx_week),
    Month(Res.string.recx_month),
    All(Res.string.recx_all),
    Custom(Res.string.recx_custom),
}

@Composable
internal fun RecordsPanel() {
    var kind by rememberSaveable { mutableStateOf(RecordKind.Overview) }
    var period by rememberSaveable { mutableStateOf(Period.Week) }
    var revision by remember { mutableStateOf(0) }
    val zone = remember(revision) { ZoneId.systemDefault() }
    val today = remember(revision) { LocalDate.now(zone) }
    var start by rememberSaveable { mutableStateOf(today.minusDays(6).toString()) }
    var end by rememberSaveable { mutableStateOf(today.toString()) }
    var exporting by remember { mutableStateOf(false) }
    val range = if (kind == RecordKind.Levels) null else when (period) {
        Period.Today -> RecordRange(today, today, zone)
        Period.Week -> RecordRange(today.minusDays(6), today, zone)
        Period.Month -> RecordRange(today.withDayOfMonth(1), today, zone)
        Period.All -> null
        Period.Custom -> RecordRange.parse(start, end, zone)
    }
    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(Res.string.recx_title), Modifier.weight(1f), style = MaterialTheme.typography.subtitle1)
            Choice(RecordKind.values().toList(), kind, { it.title }, !exporting, Modifier.weight(1.1f)) { kind = it }
            DeskIconButton(onClick = { revision++ }, enabled = !exporting) {
                Icon(Icons.Default.Refresh, stringResource(Res.string.recx_refresh))
            }
        }
        if (kind != RecordKind.Levels) {
            Spacer(Modifier.height(12.dp))
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val periods = Period.values().toList()
                if (maxWidth < 590.dp * LocalDensity.current.fontScale || exporting) {
                    Choice(periods, period, { it.label }, !exporting, Modifier.fillMaxWidth()) { period = it }
                } else {
                    SegmentedChoice(periods.map { stringResource(it.label) }, period.ordinal, { period = periods[it] })
                }
            }
        }
        if (period == Period.Custom && kind != RecordKind.Levels) {
            Spacer(Modifier.height(8.dp))
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                if (maxWidth < 392.dp * LocalDensity.current.fontScale) {
                    Column(verticalArrangement = Arrangement.spacedBy(AppDimens.space8)) {
                        DateField(Res.string.recx_from, start, !exporting, Modifier.fillMaxWidth()) { start = it }
                        DateField(Res.string.recx_to, end, !exporting, Modifier.fillMaxWidth()) { end = it }
                    }
                } else Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.space8)) {
                    DateField(Res.string.recx_from, start, !exporting, Modifier.weight(1f)) { start = it }
                    DateField(Res.string.recx_to, end, !exporting, Modifier.weight(1f)) { end = it }
                }
            }
            if (range == null) {
                Text(stringResource(Res.string.recx_bad_dates), color = MaterialTheme.colors.error)
                return@AppCard
            }
        }
        val includeStart = "pomodoro.include_start" in net.lifeupapp.app.ui.component.rememberApiCapabilities()
        val request = remember(kind, range, zone, revision, includeStart) {
            ReportRequest(kind, range, zone, includeFocusStart = includeStart)
        }
        key(request, revision) { ReportBrowser(request) { exporting = it } }
    }
}

@Composable
private fun <T> Choice(
    options: List<T>, selected: T, label: (T) -> StringResource,
    enabled: Boolean, modifier: Modifier, change: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        DeskOutline({ open = true }, Modifier.fillMaxWidth(), enabled) {
            Text(stringResource(label(selected)), Modifier.weight(1f))
            Icon(Icons.Default.ArrowDropDown, null)
        }
        DropdownMenu(open, { open = false }) {
            options.forEach { option ->
                DropdownMenuItem({ open = false; change(option) }) {
                    Text(stringResource(label(option)), Modifier.weight(1f))
                    if (option == selected) Icon(Icons.Default.Check, null, Modifier.size(18.dp), tint = LocalAppPalette.current.accentInk)
                }
            }
        }
    }
}

@Composable
private fun DateField(
    label: StringResource, text: String, enabled: Boolean, modifier: Modifier, change: (String) -> Unit,
) {
    var picking by remember { mutableStateOf(false) }
    DeskField(
        text, change, modifier, enabled = enabled, singleLine = true,
        label = { Text(stringResource(label)) }, placeholder = { Text("YYYY-MM-DD") },
        trailingIcon = {
            DeskIconButton({ picking = true }, enabled = enabled) {
                Icon(Icons.Default.DateRange, stringResource(label), Modifier.size(18.dp))
            }
        }
    )
    if (picking) {
        val initial = remember(text) {
            try { LocalDate.parse(text.trim()) } catch (_: DateTimeParseException) { null }
        }
        CalendarDayDialog(initial, { picking = false }) { change(it.toString()) }
    }
}

@Composable
private fun ReportBrowser(request: ReportRequest, exporting: (Boolean) -> Unit) {
    var page by remember { mutableStateOf<ReportPage?>(null) }
    var offset by remember { mutableStateOf(0) }
    var failed by remember { mutableStateOf(false) }
    var retry by remember { mutableStateOf(0) }
    var caption by remember { mutableStateOf("") }
    val reader = remember { RecordReader(request) }
    LaunchedEffect(offset, retry) {
        page = null
        failed = false
        caption = request.caption()
        try {
            page = reader.load(offset, PAGE_SIZE + 1)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        }
    }
    Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        if (request.kind != RecordKind.Levels) {
            Icon(Icons.Default.DateRange, null, Modifier.size(16.dp), tint = MaterialTheme.colors.unimportantText)
        }
        Text(caption, style = MaterialTheme.typography.body2, color = MaterialTheme.colors.unimportantText)
    }
    val current = page
    if (failed) {
        Text(stringResource(Res.string.recx_failed), color = MaterialTheme.colors.error)
        DeskTextButton({ retry++ }) { Text(stringResource(Res.string.recx_retry)) }
    } else if (current == null) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
    } else {
        if (current.note.isNotBlank()) Text(current.note, style = MaterialTheme.typography.body2)
        val rows = if (request.kind.paged) current.rows.take(PAGE_SIZE) else current.rows
        if (rows.isEmpty()) Text(stringResource(Res.string.recx_empty))
        else if (request.kind == RecordKind.Overview) Overview(rows)
        else key(offset) { RecordRows(current.headers, rows) }
    }
    if (request.kind.paged && (offset != 0 || (current?.rows?.size ?: 0) > PAGE_SIZE)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            DeskTextButton({ if (offset > 0) offset -= PAGE_SIZE }, enabled = offset > 0) { Text(stringResource(Res.string.recx_prev)) }
            Text(stringResource(Res.string.recx_page, offset / PAGE_SIZE + 1))
            DeskTextButton({
                if (page != null) {
                    page = null
                    offset = Math.addExact(offset, PAGE_SIZE)
                }
            }, enabled = (current?.rows?.size ?: 0) > PAGE_SIZE) {
                Text(stringResource(Res.string.recx_next))
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    ExportButton(request, current?.rows?.isNotEmpty() == true, exporting)
}

@Composable
private fun Overview(rows: List<List<String>>) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = if (maxWidth >= 680.dp) 4 else 2
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            rows.take(4).chunked(columns).forEach { group ->
                Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    group.forEach { (label, value) ->
                        Column(Modifier.weight(1f).fillMaxHeight().background(MaterialTheme.colors.primary.copy(alpha = .065f),
                            MaterialTheme.shapes.small).padding(12.dp)) {
                            Text(value, style = MaterialTheme.typography.h6, color = LocalAppPalette.current.accentInk)
                            Text(label, style = MaterialTheme.typography.body2)
                        }
                    }
                }
            }
            rows.drop(4).chunked(if (columns == 4) 2 else 1).forEach { group ->
                Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                    group.forEach { (label, value) ->
                        Column(Modifier.weight(1f)) {
                            RecordPair(label, value)
                            Divider(color = MaterialTheme.colors.cardBorder)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecordRows(headers: List<String>, rows: List<List<String>>) {
    Box(Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
        val state = rememberLazyListState()
        LazyColumn(Modifier.fillMaxWidth().padding(end = AppDimens.space12), state = state) {
            item {
                RecordPair(headers[0], headers[1])
            }
            items(rows) { row ->
                Divider(color = MaterialTheme.colors.cardBorder)
                RecordPair(row[0], row[1])
                for (i in 2 until row.size) {
                    if (row[i].isNotBlank()) {
                        Row(Modifier.padding(bottom = AppDimens.space4), horizontalArrangement = Arrangement.spacedBy(AppDimens.space8)) {
                            Text(headers[i], style = MaterialTheme.typography.caption, color = MaterialTheme.colors.unimportantText)
                            Text(row[i], Modifier.weight(1f), style = MaterialTheme.typography.body2)
                        }
                    }
                }
            }
        }
        VerticalScrollbar(rememberScrollbarAdapter(state), Modifier.align(Alignment.CenterEnd))
    }
}

@Composable
private fun RecordPair(label: String, value: String) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = AppDimens.space8),
        horizontalArrangement = Arrangement.spacedBy(AppDimens.space8),
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.body2, color = MaterialTheme.colors.unimportantText)
        Text(value, Modifier.weight(1f), style = MaterialTheme.typography.subtitle2, textAlign = TextAlign.End)
    }
}

@Composable
private fun ExportButton(request: ReportRequest, enabled: Boolean, exporting: (Boolean) -> Unit) {
    val scope = rememberCoroutineScope()
    var active by remember { mutableStateOf<Job?>(null) }
    var saved by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    var count by remember { mutableStateOf(0) }
    if (active != null) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
        Text(stringResource(Res.string.recx_progress, count))
        DeskTextButton({ active?.cancel() }) { Text(stringResource(Res.string.cancel)) }
    } else {
        DeskButton(
            onClick = {
                if (active != null) return@DeskButton
                exporting(true)
                count = 0
                failed = false
                saved = null
                active = scope.launch {
                    try {
                        val directory = showDirectoryChooser(
                            getString(Res.string.save_select_export_directory),
                            getString(Res.string.save_export_button),
                            getString(Res.string.recx_export)
                        ) ?: return@launch
                        saved = exportReport(directory.toPath(), request) {
                            withContext(Dispatchers.Main) { count = it }
                        }.toString()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        failed = true
                    } finally {
                        exporting(false)
                        active = null
                    }
                }
            },
            enabled = enabled
        ) { Text(stringResource(Res.string.recx_export)) }
    }
    saved?.let { SelectionContainer { Text(stringResource(Res.string.save_export_path, it)) } }
    if (failed) Text(stringResource(Res.string.recx_export_failed), color = MaterialTheme.colors.error)
}
