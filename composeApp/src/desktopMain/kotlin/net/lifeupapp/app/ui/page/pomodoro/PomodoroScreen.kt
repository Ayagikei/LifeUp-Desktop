package net.lifeupapp.app.ui.page.pomodoro

import net.lifeupapp.app.ui.theme.LocalAppPalette
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.base.OkHttpClientHolder
import net.lifeupapp.app.datasource.data.*
import net.lifeupapp.app.ui.AppStore
import net.lifeupapp.app.ui.CloudChange
import net.lifeupapp.app.ui.OnCloudChange
import net.lifeupapp.app.ui.component.*
import net.lifeupapp.app.ui.page.list.Dialog
import net.lifeupapp.app.ui.theme.AppDimens
import net.lifeupapp.app.ui.theme.accentSoft
import net.lifeupapp.app.ui.theme.cardBorder
import net.lifeupapp.app.ui.theme.unimportantText
import org.jetbrains.compose.resources.stringResource

@Composable
fun PomodoroScreen(modifier: Modifier = Modifier) {
    val global = AppStore.current
    val local = global.desktopFocus
    val connected = global.isReadyToCall
    val capabilities = rememberApiCapabilities()
    val generation = OkHttpClientHolder.generation
    val store = key(global, connected, global.ip, global.port, global.apiToken, capabilities, generation) {
        val scope = rememberCoroutineScope()
        remember { PomodoroStore(scope, global, capabilities, generation) }
    }
    var phone by remember { mutableStateOf(false) }
    var manual by remember { mutableStateOf(false) }
    val remote = connected && phone
    var history by remember(remote) { mutableStateOf(false) }
    var showRecord by remember(store) { mutableStateOf(false) }
    var selected by remember(store) { mutableStateOf<PomodoroRecord?>(null) }
    val recordsList = androidx.compose.foundation.lazy.rememberLazyListState()
    OnCloudChange(CloudChange.Timer, CloudChange.Tasks,
        busy = manual || showRecord || store.sending || store.loading || remote && history && recordsList.canScrollBackward) { changes ->
        val all = CloudChange.Recheck in changes
        store.refreshFromEvent(all || CloudChange.Timer in changes, all || CloudChange.Records in changes,
            all || CloudChange.Tasks in changes)
    }
    fun edit(record: PomodoroRecord?) {
        store.clearMessage()
        selected = record
        showRecord = true
    }
    PageScaffold(
        modifier = modifier,
        title = {
            Text(stringResource(if (history) Res.string.tmx_history else Res.string.cycle_title))
        },
        views = if (connected) ({
            SegmentedChoice(listOf(stringResource(Res.string.desk_focus_here), stringResource(Res.string.desk_focus_phone)),
                if (remote) 1 else 0, { if (!store.sending) phone = it == 1 }, inHeader = true)
        }) else null,
        actions = {
            if (connected) {
                val label = stringResource(Res.string.tmx_refresh)
                if (remote && history) PagedRefresh(recordsList, label, store::refresh, enabled = !store.sending && !store.loading)
                else HeaderRefresh(label, store::refresh, enabled = !store.sending)
            }
            if (history) DeskOutline({ history = false }) {
                Glyph(Mark.Focus)
                Text(stringResource(Res.string.cycle_back))
            } else HeaderIcon(Mark.History, stringResource(Res.string.tmx_history)) { history = true }
            if (history) HeaderAdd(stringResource(Res.string.tmx_manual), { if (remote) edit(null) else manual = true },
                enabled = if (remote) !store.sending else local.journal != null)
        },
    ) {
        Column {
            if (!remote) {
                DesktopFocus(local, if (connected) store.tasks else emptyList(), connected, store.timer?.running != null, history) {
                    phone = true
                }
                return@Column
            }
            TimerFeedback(store)
            if (!history) AppList {
                item {
                    AppCard {
                        val timer = store.timer
                        if (local.journal?.timer?.running == true && timer?.running == null) {
                            Text(stringResource(Res.string.desk_focus_local_running))
                            DeskTextButton({ phone = false }) { Text(stringResource(Res.string.desk_focus_return)) }
                        } else if (timer != null) TimerPanel(timer, store)
                        else if (store.timerError == null) Text(stringResource(Res.string.tmx_loading))
                        ReadFailure(store.timerError, store::refresh)
                    }
                }
                item { TomatoPanel(store) }
            } else PagedAppList(
                recordsList, store.page.more && store.pageError == null, store.loading,
                { store.loadRecords(append = true) }, moreLabel = stringResource(Res.string.tmx_more),
            ) {
                items(store.page.records) { record ->
                    val taskName = record.taskId?.let { id -> store.tasks.find { it.id == id }?.name }
                    RecordCard(record, taskName, !store.sending && !store.loading, edit = { edit(record) }) { id ->
                        store.send("edit_pomodoro", listOf("edit_item_id" to id.toString(), "delete" to "true"))
                    }
                }
                if (store.pageError != null || store.page.records.isEmpty()) item {
                    when {
                        store.loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
                        store.pageError != null -> ReadFailure(store.pageError, store::retryPage)
                        else -> Text(stringResource(Res.string.empty_pomodoro))
                    }
                }
            }
        }
    }
    LaunchedEffect(store, remote) { store.showPhone(remote) }
    if (manual) LocalRecordForm(local, if (connected) store.tasks else emptyList()) { manual = false }
    if (showRecord) RecordForm(selected, store) { showRecord = false }
}

@Composable
internal fun ReadFailure(error: String?, retry: () -> Unit) {
    if (error != null) {
        Text(stringResource(Res.string.tmx_error) + " " + error, color = MaterialTheme.colors.error)
        DeskTextButton(retry) { Text(stringResource(Res.string.tmx_retry)) }
    }
}

@Composable
internal fun TimerFeedback(store: PomodoroStore) {
    if (store.sending) LinearProgressIndicator(Modifier.fillMaxWidth())
    store.startNotice?.let { notice ->
        val observed = notice == StartNotice.OBSERVED
        Text(stringResource(if (observed) Res.string.tmx_observed else Res.string.tmx_launch_unconfirmed),
            Modifier.padding(horizontal = pageGutter), style = MaterialTheme.typography.body2,
            color = if (observed) MaterialTheme.colors.onSurface else MaterialTheme.colors.error)
    }
    store.error?.takeIf { store.startNotice == null }?.let {
        val background = it.contains("background_start_not_allowed") || it.contains("from the background")
        Text(if (background) stringResource(Res.string.tmx_background) else stringResource(Res.string.tmx_failed) + " " + it,
            Modifier.padding(horizontal = pageGutter), color = MaterialTheme.colors.error)
    }
    val result = store.lastResult ?: return
    val message = when (store.lastApi) {
        "pomodoro_timer" -> when (result.text("applied")?.toBooleanStrictOrNull()) {
            false -> stringResource(Res.string.tmx_noop)
            null -> stringResource(Res.string.tmx_unconfirmed)
            true -> when (result.text("record_created")?.toBooleanStrictOrNull()) {
                true -> stringResource(Res.string.tmx_settled,
                    durationText(result.text("settled_elapsed_millis")?.toLongOrNull()), result.text("reward_tomatoes") ?: "—")
                false -> stringResource(Res.string.tmx_not_saved)
                null -> stringResource(Res.string.tmx_applied)
            }
        }
        "tomato" -> stringResource(Res.string.tmx_changed)
        else -> when {
            result.text("id") != null -> stringResource(Res.string.tmx_removed)
            result.text("duplicate") == "true" -> stringResource(Res.string.focus_duplicate)
            result.text("record_id") != null && result.text("tomatoes") == null -> stringResource(Res.string.focus_link_saved)
            result.text("tomatoes") != null -> stringResource(Res.string.tmx_saved, result.text("tomatoes").orEmpty())
            else -> stringResource(Res.string.tmx_unconfirmed)
        }
    }
    Text(message, Modifier.padding(horizontal = pageGutter), style = MaterialTheme.typography.body2)
}

@Composable
internal fun Stage.label() = stringResource(when (this) {
    Stage.WORK -> Res.string.tmx_work
    Stage.SHORT -> Res.string.tmx_short
    Stage.LONG -> Res.string.tmx_long
})

@Composable
private fun RunState.label() = stringResource(when (this) {
    RunState.RUNNING -> Res.string.tmx_running
    RunState.PAUSED -> Res.string.tmx_paused
    RunState.STOPPED -> Res.string.tmx_stopped
})

@Composable
private fun TimerPanel(timer: PhoneTimer, store: PomodoroStore) {
    val mode = store.selectedMode
    val active = timer.running
    TimerModes(mode, enabled = !store.sending, select = store::selectMode)
    Spacer(Modifier.height(AppDimens.space16))
    val display: @Composable () -> Unit = {
        if (mode == TimerMode.DOWN) CountdownDial(timer) else ElapsedDisplay(timer)
    }
    val controls: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AppDimens.space16)) {
            if (active != null && active != mode) {
                Text(stringResource(Res.string.timerui_other_running), style = MaterialTheme.typography.body1)
                DeskButton({ store.selectMode(active) }, enabled = !store.sending) {
                    Text(stringResource(if (active == TimerMode.DOWN) Res.string.timerui_back_down else Res.string.timerui_back_up))
                }
            } else {
                key(mode, timer.session(mode)) {
                    TimerControls(mode, timer, store)
                    Divider(color = MaterialTheme.colors.cardBorder)
                    TaskControl(mode, timer, store)
                }
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // Keep pause and skip beside the dial in short desktop windows.
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        if (maxWidth >= 488.dp * scale) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space24)) {
                Box(Modifier.fillMaxWidth(0.4f), contentAlignment = Alignment.Center) { display() }
                controls()
            }
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(AppDimens.space16)) {
                display()
                controls()
            }
        }
    }
    Spacer(Modifier.height(AppDimens.space16))
    Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.space8)) {
        Icon(Icons.Default.Info, null, Modifier.size(16.dp), tint = MaterialTheme.colors.unimportantText)
        Column {
            Text(stringResource(Res.string.desk_timer), style = MaterialTheme.typography.caption,
                color = MaterialTheme.colors.unimportantText)
            timer.background?.let { allowed ->
                Text(stringResource(if (allowed) Res.string.tmx_start_allowed else Res.string.tmx_background),
                    style = MaterialTheme.typography.caption,
                    color = if (allowed) MaterialTheme.colors.unimportantText else MaterialTheme.colors.onSurface)
            }
        }
    }
}

@Composable
private fun CountdownDial(timer: PhoneTimer) {
    val remaining = if (timer.total != null && timer.total > 0 && timer.remaining != null && timer.remaining >= 0) {
        (timer.remaining.toFloat() / timer.total).coerceIn(0f, 1f)
    } else null
    val accent = LocalAppPalette.current.accentInk
    val duration = durationText(timer.remaining)
    BoxWithConstraints(Modifier.widthIn(max = 232.dp).fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
        val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val textSize = ((maxWidth.value - 4f) / duration.length.coerceAtLeast(5) / fontScale).sp
        TimerRing(remaining)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(timer.stage.label(), style = MaterialTheme.typography.subtitle2, color = accent)
            Text(duration, fontSize = textSize, lineHeight = textSize, fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.h4, maxLines = 1)
            Text(timer.down.label(), style = MaterialTheme.typography.body2, color = MaterialTheme.colors.unimportantText)
        }
    }
}

@Composable
internal fun BoxScope.TimerRing(remaining: Float?, elapsed: Long? = null) {
    val accent = LocalAppPalette.current.accentInk
    val track = MaterialTheme.colors.accentSoft
    Canvas(Modifier.matchParentSize().padding(6.dp).semantics {
        if (remaining != null) progressBarRangeInfo = ProgressBarRangeInfo(remaining, 0f..1f)
    }) {
        val stroke = Stroke(width = if (elapsed == null) 8.dp.toPx() else 3.dp.toPx(), cap = StrokeCap.Round)
        drawCircle(track, style = stroke)
        if (remaining != null && remaining > 0f) drawArc(accent, -90f, remaining * 360f, false, style = stroke)
        // A stopwatch has no completion target. Only its seconds hand travels around the dial.
        if (elapsed != null) rotate(elapsed % 60_000L * .006f) {
            drawCircle(accent, radius = 5.dp.toPx(), center = Offset(center.x, 0f))
        }
        repeat(60) { tick ->
            val major = tick % 5 == 0
            rotate(tick * 6f) {
                val inset = size.minDimension * .046f
                drawLine(if (major) accent else track, Offset(center.x, inset),
                    Offset(center.x, inset * if (major) 1.6f else 1.25f), 1.5.dp.toPx())
            }
        }
    }
}

@Composable
private fun ElapsedDisplay(timer: PhoneTimer) {
    val duration = durationText(timer.elapsed)
    Column(
        Modifier.fillMaxWidth().heightIn(min = 196.dp)
            .background(LocalAppPalette.current.field, RoundedCornerShape(AppDimens.radiusCard))
            .padding(AppDimens.space16),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(AppDimens.space12, Alignment.CenterVertically)
    ) {
        Text(stringResource(Res.string.timerui_elapsed), style = MaterialTheme.typography.subtitle2,
            color = LocalAppPalette.current.accentInk)
        Text(duration, style = MaterialTheme.typography.h4, fontWeight = FontWeight.SemiBold,
            fontSize = (272 / duration.length.coerceAtLeast(5)).sp, maxLines = 1)
        MetaChip(timer.up.label(), color = LocalAppPalette.current.accentInk)
    }
}

@Composable
private fun TaskControl(mode: TimerMode, timer: PhoneTimer, store: PomodoroStore) {
    val current = store.tasks.find { it.id == timer.taskId }
    Column(verticalArrangement = Arrangement.spacedBy(AppDimens.space4)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(Res.string.tmx_task), Modifier.weight(1f), style = MaterialTheme.typography.subtitle2)
            if (current == null) {
                Text(stringResource(if (timer.taskId == null) Res.string.tmx_none else Res.string.tmx_unknown),
                    color = MaterialTheme.colors.unimportantText, style = MaterialTheme.typography.caption)
            }
        }
        if (timer.taskLocked || store.sending) {
            current?.let { Text(it.name) }
            if (timer.taskLocked) Text(stringResource(Res.string.tmx_locked), style = MaterialTheme.typography.caption)
        } else {
            NamePicker(store.tasks, timer.taskId, { store.command(timer, mode, selectionArgs(it)) }, allowClear = true)
        }
    }
    ReadFailure(store.taskError, store::loadTasks)
}

@Composable
private fun TimerControls(mode: TimerMode, timer: PhoneTimer, store: PomodoroStore) {
    val down = mode == TimerMode.DOWN
    val state = timer.state(mode)
    val available = !store.sending && (if (down) timer.up else timer.down) != RunState.RUNNING
    var stage by remember(timer.stage, state) { mutableStateOf(timer.stage) }
    var confirm by remember(state, timer.stage, timer.taskId) { mutableStateOf<String?>(null) }
    val title = if (down) stringResource(Res.string.tmx_down) + " / " + timer.stage.label()
        else stringResource(Res.string.pomodoro_count_up)
    Column(verticalArrangement = Arrangement.spacedBy(AppDimens.space12)) {
        if (down && state == RunState.STOPPED) {
            Text(stringResource(Res.string.tmx_start_stage), style = MaterialTheme.typography.subtitle2)
            SegmentedChoice(Stage.entries.map { it.label() }, stage.ordinal, { stage = Stage.entries[it] })
        } else if (!down) {
            Text(stringResource(Res.string.timerui_up_hint), style = MaterialTheme.typography.body2,
                color = MaterialTheme.colors.unimportantText)
        }
        TimerActionRow(minWidth = 128.dp) {
            if (state == RunState.RUNNING) {
                DeskButton({ store.command(timer, mode, timerArgs("pause", mode)) }, Modifier.weight(1f), enabled = available) {
                    Text(stringResource(Res.string.pomodoro_pause))
                }
            } else {
                DeskButton({
                    val startStage = stage.takeIf { down && state == RunState.STOPPED }
                    store.command(timer, mode, timerArgs("start", mode, startStage))
                }, Modifier.weight(1f), enabled = available) {
                    Icon(Icons.Default.PlayArrow, null, Modifier.size(AppDimens.iconSm))
                    Text(stringResource(if (state == RunState.PAUSED) Res.string.tmx_resume else Res.string.pomodoro_start))
                }
            }
            if (down || state != RunState.STOPPED) {
                DeskOutline({ confirm = if (down) "skip" else "complete" }, Modifier.weight(1f), enabled = available) {
                    Text(stringResource(if (down) Res.string.pomodoro_skip else Res.string.pomodoro_complete))
                }
            }
        }
        if (state != RunState.STOPPED) {
            DeskTextButton({ confirm = "abandon" }, Modifier.align(Alignment.End), enabled = available) {
                Text(stringResource(Res.string.pomodoro_abandon), color = MaterialTheme.colors.error)
            }
        }
    }
    confirm?.let { action ->
        if (action == "complete") {
            var reward by remember { mutableStateOf(false) }
            Dialog(stringResource(Res.string.pomodoro_complete), onCloseRequest = { confirm = null }) {
                AppCard(contentPadding = PaddingValues(AppDimens.space24)) {
                    Column(verticalArrangement = Arrangement.spacedBy(AppDimens.space16)) {
                        Text(stringResource(Res.string.timerui_elapsed), style = MaterialTheme.typography.subtitle2)
                        Text(durationText(timer.elapsed), style = MaterialTheme.typography.h5)
                        Text(stringResource(Res.string.tmx_finish_hint))
                        RewardOption(reward) { reward = it }
                        Divider(color = MaterialTheme.colors.cardBorder)
                        DeskButton({
                            confirm = null
                            store.command(timer, mode, timerArgs("complete", mode, reward = reward))
                        }, Modifier.align(Alignment.End), enabled = available) { Text(stringResource(Res.string.pomodoro_complete)) }
                    }
                }
            }
        } else {
            ConfirmDialog(title, stringResource(if (action == "skip") Res.string.tmx_skip else Res.string.tmx_abandon),
                onConfirm = { confirm = null; if (available) store.command(timer, mode, timerArgs(action, mode)) },
                onDismiss = { confirm = null })
        }
    }
}

@Composable
internal fun RewardOption(value: Boolean, change: (Boolean) -> Unit) {
    DeskCheckbox(stringResource(Res.string.tmx_reward), value, Modifier.fillMaxWidth(), change = change)
}
