package net.lifeupapp.app.ui.page.pomodoro

import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.ui.component.*
import net.lifeupapp.app.ui.theme.AppDimens
import net.lifeupapp.app.ui.theme.LocalAppPalette
import org.jetbrains.compose.resources.stringResource

internal fun DesktopTimer.canToggleTimer(phoneRunning: Boolean) = running || !phoneRunning

@Composable
internal fun DesktopTimerPanel(
    timer: DesktopTimer,
    tasks: List<PickerOption>,
    phoneRunning: Boolean,
    showPhone: () -> Unit,
    onChange: (DesktopTimer) -> Unit,
    onFinish: (DesktopTimer, LocalFocusRecord) -> Unit,
) {
    var now by remember(timer) { mutableStateOf(System.currentTimeMillis()) }
    var handled by remember(timer) { mutableStateOf(false) }
    var abandon by remember(timer) { mutableStateOf(false) }
    val change by rememberUpdatedState(onChange)
    val finish by rememberUpdatedState(onFinish)

    fun settle(result: Pair<DesktopTimer, LocalFocusRecord?>?) {
        if (handled || result == null) return
        handled = true
        val (next, record) = result
        if (record == null) change(next) else finish(next, record)
    }
    fun transition(action: (Long) -> DesktopTimer) {
        if (handled) return
        val time = System.currentTimeMillis()
        val expired = timer.autoFinish(time)
        if (expired != null) return settle(expired)
        val next = action(time)
        if (next != timer) settle(next to null)
    }

    LaunchedEffect(timer) {
        while (timer.running && !handled) {
            now = System.currentTimeMillis()
            val expired = timer.autoFinish(now)
            if (expired != null) {
                settle(expired)
                break
            }
            val elapsed = timer.elapsed(now)
            val nextTick = 1000L - elapsed % 1000
            delay(if (timer.mode == TimerMode.DOWN) minOf(nextTick, (timer.target - elapsed).coerceAtLeast(1)) else nextTick)
        }
    }

    var minutes by remember(timer.mode, timer.stage, timer.active) { mutableStateOf((timer.target / 60000).toString()) }
    var seconds by remember(timer.mode, timer.stage, timer.active) { mutableStateOf((timer.target / 1000 % 60).toString()) }
    val duration = durationMillis(minutes, seconds)?.takeIf { it > 0 }
    val down = timer.mode == TimerMode.DOWN
    val palette = LocalAppPalette.current
    val stageNames = listOf(stringResource(Res.string.tmx_work), stringResource(Res.string.tmx_short),
        stringResource(Res.string.tmx_long))
    val modes = listOf(stringResource(Res.string.module_pomodoro), stringResource(Res.string.pomodoro_count_up))
    AppCard(contentPadding = PaddingValues(AppDimens.space24)) {
        Column(verticalArrangement = Arrangement.spacedBy(AppDimens.space16)) {
            if (!timer.active) {
                SegmentedChoice(modes, timer.mode.ordinal, { index -> transition { timer.select(TimerMode.entries[index]) } })
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space12)) {
                    Text(modes[timer.mode.ordinal], style = MaterialTheme.typography.subtitle1)
                    MetaChip(stringResource(if (timer.running) Res.string.tmx_running else Res.string.tmx_paused))
                    if (!timer.isBreak) Text(timer.label.ifBlank { timer.taskName }, Modifier.weight(1f),
                        maxLines = 1, overflow = TextOverflow.Ellipsis, color = palette.muted)
                }
            }
            val display: @Composable () -> Unit = {
                LocalTimeDisplay(timer, now, if (timer.active) timer.target else duration,
                    if (down) stageNames[timer.stage.ordinal] else stringResource(Res.string.timerui_elapsed))
            }
            val controls: @Composable () -> Unit = {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AppDimens.space12)) {
                    if (!timer.active && down) {
                        SegmentedChoice(stageNames, timer.stage.ordinal, { index ->
                            transition { timer.select(TimerMode.DOWN, Stage.entries[index]) }
                        })
                        Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.space12)) {
                            DeskField(minutes, { minutes = it }, Modifier.weight(1f), singleLine = true,
                                label = { Text(stringResource(Res.string.pomodoro_minutes)) },
                                isError = minutes.toLongOrNull()?.let { it < 0 } != false)
                            DeskField(seconds, { seconds = it }, Modifier.weight(1f), singleLine = true,
                                label = { Text(stringResource(Res.string.tmx_seconds)) },
                                isError = seconds.toLongOrNull()?.let { it in 0L..59L } != true)
                        }
                        if (duration == null) Text(stringResource(Res.string.dtimer_invalid),
                            color = palette.error, style = MaterialTheme.typography.caption)
                    }
                    if (!timer.active && !timer.isBreak) {
                        LocalTaskFields(timer, tasks, onChange)
                    }
                    Text(stringResource(if (timer.isBreak) Res.string.dtimer_break else Res.string.dtimer_record),
                        color = palette.muted, style = MaterialTheme.typography.body2)
                    if (!timer.canToggleTimer(phoneRunning)) {
                        Text(stringResource(Res.string.focus_phone_active), style = MaterialTheme.typography.body2)
                        DeskTextButton(showPhone) { Text(stringResource(Res.string.desk_focus_open)) }
                    }
                    if (timer.active) {
                        Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.space12)) {
                            DeskButton({ transition { if (timer.running) timer.pause(it) else timer.resume(it) } },
                                Modifier.weight(1f), enabled = timer.canToggleTimer(phoneRunning)) {
                                Text(stringResource(if (timer.running) Res.string.pomodoro_pause else Res.string.tmx_resume))
                            }
                            DeskOutline({ settle(timer.finish(System.currentTimeMillis())) }, Modifier.weight(1f),
                                enabled = timer.isBreak || timer.finish(now) != null) {
                                Text(stringResource(if (timer.isBreak) Res.string.dtimer_end_break else Res.string.pomodoro_complete))
                            }
                        }
                        if (!timer.isBreak) DeskTextButton({ abandon = true }, Modifier.align(Alignment.End)) {
                            Text(stringResource(Res.string.pomodoro_abandon), color = palette.error)
                        }
                    } else {
                        DeskButton({ transition { timer.start(it, duration ?: timer.target) } }, Modifier.fillMaxWidth(),
                            enabled = timer.canToggleTimer(phoneRunning) && (!down || duration != null)) {
                            Text(stringResource(Res.string.pomodoro_start))
                        }
                    }
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                if (maxWidth >= 620.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space24)) {
                        Box(Modifier.fillMaxWidth(0.4f), contentAlignment = Alignment.Center) { display() }
                        controls()
                    }
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(AppDimens.space16)) {
                        display()
                        controls()
                    }
                }
            }
        }
    }
    if (abandon) ConfirmDialog(stringResource(Res.string.pomodoro_abandon), stringResource(Res.string.dtimer_discard),
        onDismiss = { abandon = false }, onConfirm = { abandon = false; transition { timer.abandon() } })
}

@Composable
private fun LocalTimeDisplay(timer: DesktopTimer, now: Long, target: Long?, title: String) {
    val down = timer.mode == TimerMode.DOWN
    val elapsed = timer.elapsed(now)
    val remaining = target?.let { (it - elapsed).coerceAtLeast(0) }
    val time = if (!down) elapsed else remaining?.let { if (it % 1000 == 0L) it else it + 1000L - it % 1000 }
    val text = durationText(time)
    val palette = LocalAppPalette.current
    Box(Modifier.size(if (down) 222.dp else 192.dp), contentAlignment = Alignment.Center) {
        if (down) CircularProgressIndicator(
            progress = if (target != null && target > 0 && remaining != null) remaining.toFloat() / target else 0f,
            modifier = Modifier.fillMaxSize(), color = palette.accentInk, backgroundColor = palette.accentSoft, strokeWidth = 8.dp
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(AppDimens.space8)) {
            Text(title, style = MaterialTheme.typography.subtitle2, color = palette.accentInk)
            Text(text, fontSize = (256 / text.length.coerceAtLeast(5)).sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

@Composable
private fun LocalTaskFields(timer: DesktopTimer, tasks: List<PickerOption>, onChange: (DesktopTimer) -> Unit) {
    DeskField(timer.label, { onChange(timer.copy(label = it)) }, Modifier.fillMaxWidth(), singleLine = true,
        label = { Text(stringResource(Res.string.dtimer_name)) })
    if (tasks.isNotEmpty() || timer.taskId != null) {
        Text(stringResource(Res.string.tmx_task), style = MaterialTheme.typography.subtitle2)
        val options = if (timer.taskId != null && tasks.none { it.id == timer.taskId }) {
            listOf(PickerOption(timer.taskId, timer.taskName)) + tasks
        } else tasks
        NamePicker(options, timer.taskId, { id ->
            onChange(timer.copy(taskId = id, taskName = options.find { it.id == id }?.name.orEmpty()))
        })
    }
}
