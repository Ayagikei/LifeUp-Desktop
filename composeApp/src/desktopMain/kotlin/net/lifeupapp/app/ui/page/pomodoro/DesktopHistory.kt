package net.lifeupapp.app.ui.page.pomodoro

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.ui.component.*
import net.lifeupapp.app.ui.page.list.Dialog
import net.lifeupapp.app.ui.page.list.add.TaskDate
import net.lifeupapp.app.ui.theme.LocalAppPalette
import org.jetbrains.compose.resources.stringResource
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
internal fun DesktopFocus(
    store: DesktopFocusStore, tasks: List<PickerOption>, connected: Boolean, phoneRunning: Boolean,
    history: Boolean, showPhone: () -> Unit,
) {
    val data = store.journal
    val palette = LocalAppPalette.current
    if (data == null) {
        if (!store.readFailed) LinearProgressIndicator(Modifier.fillMaxWidth())
        else Column(Modifier.padding(horizontal = pageGutter)) {
            Text(stringResource(Res.string.desk_focus_missing), color = palette.error)
            DeskOutline(store::restore) { Text(stringResource(Res.string.tmx_retry)) }
        }
        return
    }
    Column(Modifier.fillMaxSize()) {
        if (store.writeFailed) Column(Modifier.padding(horizontal = pageGutter)) {
            Text(stringResource(Res.string.desk_focus_write), color = palette.error)
            DeskOutline(store::retrySave) { Text(stringResource(Res.string.tmx_retry)) }
        }
        if (history) DesktopHistory(store, data, tasks, connected)
        else DesktopTimerPanel(data.timer, tasks, connected && phoneRunning, showPhone,
            onChange = { store.change(data.timer, it) },
            onFinish = { next, record -> store.finish(data.timer, next, record) })
    }
}

@Composable
private fun DesktopHistory(
    store: DesktopFocusStore, data: FocusJournal, tasks: List<PickerOption>, connected: Boolean,
) {
    val palette = LocalAppPalette.current
    AppList {
        if (connected) item {
            AppCard {
                DeskCheckbox(stringResource(Res.string.desk_focus_automatic), store.autoTarget != null, Modifier.fillMaxWidth(), change = store::setAuto)
                Text(stringResource(Res.string.desk_focus_privacy), Modifier.padding(top = 5.dp),
                    style = MaterialTheme.typography.caption, color = palette.muted)
            }
        }
        item {
            Text(stringResource(Res.string.desk_focus_heading), Modifier.padding(top = 8.dp),
                style = MaterialTheme.typography.h6)
            if (data.entries.isEmpty()) Text(stringResource(Res.string.desk_focus_empty),
                Modifier.padding(top = 10.dp), color = palette.muted)
        }
        items(data.entries, key = { it.id }) { entry ->
            FocusEntryCard(store, entry, connected, tasks)
        }
    }
}

private val shortTime = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
private fun stamp(time: Long) = shortTime.format(Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()))

@Composable
internal fun LinkedTaskName(name: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Glyph(Mark.Tasks, stringResource(Res.string.tmx_task), Modifier.size(16.dp), tint = LocalAppPalette.current.muted)
        Text(name, style = MaterialTheme.typography.body2, color = LocalAppPalette.current.muted)
    }
}

@Composable
private fun FocusEntryCard(store: DesktopFocusStore, entry: FocusEntry, connected: Boolean, tasks: List<PickerOption>) {
    val palette = LocalAppPalette.current
    val record = entry.record
    var confirm by remember { mutableStateOf(false) }
    var remove by remember { mutableStateOf(false) }
    val sending = entry.id in store.sending
    val valid = record.syncArgs() != null
    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(durationText(record.duration), style = MaterialTheme.typography.h6)
                if (record.label.isNotBlank()) Text(record.label, style = MaterialTheme.typography.subtitle1)
                if (record.taskId != null && record.taskName.isNotBlank() && record.taskName != record.label) {
                    LinkedTaskName(record.taskName)
                }
                Text(stamp(record.startTime) + " → " + stamp(record.endTime),
                    style = MaterialTheme.typography.caption, color = palette.muted)
            }
            when {
                entry.taskUnverified -> MetaChip(stringResource(Res.string.focus_existing))
                entry.synced -> MetaChip(stringResource(Res.string.desk_focus_synced), palette.success)
                !valid || !connected -> MetaChip(stringResource(Res.string.desk_focus_stored))
                else -> DeskOutline({
                    if (record.taskId == null) store.send(entry.id) else confirm = true
                }, enabled = !sending) {
                    Text(stringResource(if (sending) Res.string.desk_focus_busy else Res.string.desk_focus_upload))
                }
            }
            MoreActions(!sending) { close ->
                DropdownMenuItem({ close(); remove = true }) {
                    Text(stringResource(Res.string.desk_focus_remove), color = palette.error)
                }
            }
        }
        val notice = when {
            entry.taskUnverified -> Res.string.focus_link_unknown
            entry.id in store.failed -> Res.string.desk_focus_problem
            !valid -> Res.string.desk_focus_short
            !connected && !entry.synced -> Res.string.desk_focus_offline_link
            else -> null
        }
        if (notice != null) Text(stringResource(notice), Modifier.padding(top = 8.dp),
            color = if (entry.id in store.failed) palette.error else palette.muted, style = MaterialTheme.typography.body2)
    }
    if (confirm) {
        val retry = entry.retryWithTask
        val link = retry ?: store.canLink(record, tasks)
        val samePhone = !link || store.onOriginalPhone(record)
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(Res.string.desk_focus_upload)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(record.taskName, style = MaterialTheme.typography.subtitle1)
                    Text(stringResource(when {
                        !samePhone -> Res.string.focus_original_phone
                        retry != null -> Res.string.focus_pending_retry
                        link -> Res.string.desk_focus_confirm
                        else -> Res.string.desk_focus_other_task
                    }))
                }
            },
            confirmButton = {
                DeskButton({ confirm = false; store.send(entry.id, withTask = link) }, enabled = samePhone) {
                    Text(stringResource(if (link) Res.string.desk_focus_with_task else Res.string.desk_focus_time_only))
                }
            },
            dismissButton = {
                if (link && retry == null) DeskTextButton({ confirm = false; store.send(entry.id) }) {
                    Text(stringResource(Res.string.desk_focus_time_only))
                }
                DeskOutline({ confirm = false }) { Text(stringResource(Res.string.cancel)) }
            }
        )
    }
    if (remove) ConfirmDialog(stringResource(Res.string.desk_focus_remove), stringResource(Res.string.desk_focus_question),
        onDismiss = { remove = false }, onConfirm = { remove = false; store.remove(entry.id) })
}

@Composable
internal fun LocalRecordForm(store: DesktopFocusStore, tasks: List<PickerOption>, close: () -> Unit) {
    var minutes by remember { mutableStateOf("25") }
    var seconds by remember { mutableStateOf("0") }
    var name by remember { mutableStateOf("") }
    var task by remember { mutableStateOf<Long?>(null) }
    var end by remember { mutableStateOf(System.currentTimeMillis() / 1000 * 1000) }
    val duration = durationMillis(minutes, seconds)?.takeIf { it in 1 until end }
    Dialog(stringResource(Res.string.tmx_manual), close) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            AppCard(contentPadding = PaddingValues(20.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    TaskDate(Res.string.desk_focus_end, end, clear = false) { if (it != null) end = it }
                    DurationFields(minutes, seconds, { minutes = it }, { seconds = it })
                    if (duration == null) Text(stringResource(Res.string.desk_focus_positive), color = MaterialTheme.colors.error)
                    else {
                        Text(stringResource(Res.string.desk_focus_start, stamp(end - duration)),
                            style = MaterialTheme.typography.body2)
                        if (duration <= 30_000) Text(stringResource(Res.string.dtimer_record),
                            style = MaterialTheme.typography.caption)
                    }
                }
            }
            AppCard(contentPadding = PaddingValues(20.dp)) {
                DeskField(name, { name = it }, singleLine = true, label = { Text(stringResource(Res.string.desk_focus_name)) })
                if (tasks.isNotEmpty()) {
                    Text(stringResource(Res.string.tmx_task), Modifier.padding(top = 16.dp, bottom = 6.dp))
                    NamePicker(tasks, task, { task = it })
                }
            }
            TimerActionRow {
                DeskTextButton(close, Modifier.weight(1f)) { Text(stringResource(Res.string.cancel)) }
                DeskButton({
                    if (duration != null) {
                        val taskName = tasks.firstOrNull { it.id == task }?.name.orEmpty()
                        store.add(LocalFocusRecord(end - duration, end, duration, task,
                            name.trim().ifBlank { taskName }, taskName))
                        close()
                    }
                }, Modifier.weight(1f), enabled = duration != null) { Text(stringResource(Res.string.desk_focus_local_save)) }
            }
        }
    }
}
