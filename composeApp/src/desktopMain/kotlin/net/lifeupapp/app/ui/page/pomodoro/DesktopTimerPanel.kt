package net.lifeupapp.app.ui.page.pomodoro

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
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
    onFinish: (DesktopTimer, LocalFocusRecord?) -> Unit,
) {
    val form = remember(timer.active, timer.mode) { CycleForm(timer) }
    var expanded by remember(timer.active) { mutableStateOf(false) }
    val configured = if (expanded && timer.mode == TimerMode.DOWN) form.configure(timer) else timer
    val scroll = rememberScrollState()
    LaunchedEffect(timer.active, timer.mode, expanded) { scroll.scrollTo(0) }
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = pageGutter)) {
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val showPhoneNotice = !timer.canToggleTimer(phoneRunning) || timer.isBreak && phoneRunning
        val compact = maxHeight < (if (showPhoneNotice) 600.dp else 520.dp) * scale
        val gap = if (compact) AppDimens.space8 else AppDimens.space16
        Column(
            Modifier.fillMaxSize().padding(bottom = if (compact) AppDimens.space12 else AppDimens.space24),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(gap, Alignment.CenterVertically)
        ) {
            if (!timer.active) {
                TimerModes(timer.mode, compact = compact) { onChange((configured ?: timer).select(it)) }
            }
            BoxWithConstraints(Modifier.weight(1f, fill = false).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                val viewport = maxHeight
                Column(
                    Modifier.fillMaxWidth().verticalScroll(scroll),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(gap),
                ) {
                    if (expanded) CycleSettings(timer, form, tasks, onChange)
                    else TimerPreview(timer, viewport, gap)
                }
                if (scroll.canScrollBackward || scroll.canScrollForward) {
                    VerticalScrollbar(rememberScrollbarAdapter(scroll), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
                }
            }
            if (showPhoneNotice) {
                Text(stringResource(Res.string.focus_phone_active), Modifier.widthIn(max = 520.dp).fillMaxWidth(),
                    style = MaterialTheme.typography.body2, textAlign = TextAlign.Center)
                DeskTextButton(showPhone) { Text(stringResource(Res.string.desk_focus_open)) }
            }
            if (timer.active) RunningControls(timer, phoneRunning, onChange, onFinish)
            else StartControls(
                compact, timer.canToggleTimer(phoneRunning) && configured != null, expanded,
                start = { configured?.let { onChange(it.start(System.currentTimeMillis())) } },
                customize = {
                    if (expanded && configured != null && configured != timer) onChange(configured)
                    expanded = !expanded
                },
                valid = configured != null,
            )
        }
    }
}

@Composable
private fun TimerPreview(timer: DesktopTimer, viewport: Dp, gap: Dp) {
    // Measure the labels first, including wrapped translations. The dial uses the space left
    // after the mode picker and buttons, with scrolling only below its readable minimum.
    Layout(content = {
        LocalTimeDisplay(timer)
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(gap)) {
            if (!timer.isBreak) TimerDetails(timer)
        }
    }) { items, constraints ->
        val details = items[1].measure(constraints)
        val below = if (details.height == 0) 0 else details.height + gap.roundToPx()
        val minimum = if (timer.active) 190.dp else (144.dp * fontScale.coerceAtLeast(1f)).coerceAtMost(190.dp)
        val size = (viewport.roundToPx() - below).coerceIn(minimum.roundToPx(), 276.dp.roundToPx())
            .coerceAtMost(constraints.maxWidth)
        val dial = items[0].measure(Constraints.fixed(size, size))
        layout(constraints.maxWidth, size + below) {
            dial.placeRelative((constraints.maxWidth - size) / 2, 0)
            details.placeRelative((constraints.maxWidth - details.width) / 2, size + below - details.height)
        }
    }
}

@Composable
private fun TimerDetails(timer: DesktopTimer) {
    val name = timer.label.trim().ifEmpty { timer.taskName }
    if (name.isNotBlank()) Text(name, style = MaterialTheme.typography.subtitle1, maxLines = 1, overflow = TextOverflow.Ellipsis)
    if (timer.taskName.isNotBlank() && name != timer.taskName) LinkedTaskName(timer.taskName)
    if (!timer.active) {
        val rule = when {
            timer.mode == TimerMode.UP -> stringResource(Res.string.cycle_up_rule)
            timer.longBreakEvery == 1 -> stringResource(Res.string.cycle_single_rule, breakDuration(timer.longMillis))
            else -> stringResource(Res.string.cycle_rule, breakDuration(timer.shortMillis), breakDuration(timer.longMillis))
        }
        Text(rule, Modifier.widthIn(max = 520.dp).fillMaxWidth(), textAlign = TextAlign.Center,
            color = LocalAppPalette.current.muted, style = MaterialTheme.typography.body2)
    }
}

@Composable
private fun StartControls(
    compact: Boolean, enabled: Boolean, expanded: Boolean, start: () -> Unit, customize: () -> Unit, valid: Boolean,
) {
    val play: @Composable () -> Unit = {
        DeskButton(start, Modifier.width(if (compact) 168.dp else 210.dp).heightIn(min = 44.dp), enabled = enabled) {
            Icon(Icons.Default.PlayArrow, null, Modifier.size(AppDimens.iconSm))
            Text(stringResource(Res.string.pomodoro_start))
        }
    }
    val settings: @Composable () -> Unit = {
        DeskTextButton(customize, enabled = valid) {
            Glyph(Mark.Sliders)
            Text(stringResource(Res.string.cycle_customize))
            Glyph(if (expanded) Mark.Up else Mark.Down, modifier = Modifier.size(16.dp))
        }
    }
    if (compact) {
        Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.space12), verticalAlignment = Alignment.CenterVertically) {
            play()
            settings()
        }
    } else {
        play()
        settings()
    }
}

@Composable
private fun breakDuration(ms: Long): String =
    if (ms % 60_000L == 0L) stringResource(Res.string.cycle_minutes, ms / 60_000L) else durationText(ms)

@Composable
private fun RunningControls(
    timer: DesktopTimer, phoneRunning: Boolean, onChange: (DesktopTimer) -> Unit,
    onFinish: (DesktopTimer, LocalFocusRecord?) -> Unit,
) {
    var abandon by remember(timer) { mutableStateOf(false) }
    val canSkip = timer.isBreak && timer.stage == Stage.SHORT && timer.round > 0
    Box(Modifier.widthIn(max = 340.dp)) {
        TimerActionRow {
            DeskButton({
                val now = System.currentTimeMillis()
                onChange(if (timer.running) timer.pause(now) else timer.resume(now))
            }, Modifier.weight(1f), enabled = timer.canToggleTimer(phoneRunning)) {
                Text(stringResource(if (timer.running) Res.string.pomodoro_pause else Res.string.tmx_resume))
            }
            if (timer.isBreak) {
                DeskOutline({ onChange(timer.skipBreak(System.currentTimeMillis(), phoneRunning)) },
                    Modifier.weight(1f), enabled = !canSkip || !phoneRunning) {
                    Text(stringResource(if (canSkip) Res.string.cycle_skip else Res.string.cycle_stop))
                }
            } else {
                DeskOutline({
                    timer.finish(System.currentTimeMillis())?.let { (next, record) -> onFinish(next, record) }
                }, Modifier.weight(1f), enabled = timer.running || timer.accumulated > 0) {
                    Text(stringResource(Res.string.cycle_save))
                }
            }
        }
    }
    if (canSkip) DeskTextButton({ onChange(timer.abandon()) }) {
        Text(stringResource(Res.string.cycle_stop), color = LocalAppPalette.current.muted)
    } else if (!timer.isBreak) DeskTextButton({ abandon = true }) {
        Text(stringResource(Res.string.pomodoro_abandon), color = LocalAppPalette.current.muted)
    }
    if (abandon) ConfirmDialog(stringResource(Res.string.pomodoro_abandon), stringResource(Res.string.cycle_discard),
        onDismiss = { abandon = false }, onConfirm = {
            abandon = false
            val result = timer.autoFinish(System.currentTimeMillis())
            if (result == null) onChange(timer.abandon()) else onFinish(result.first, result.second)
        })
}

@Composable
private fun LocalTimeDisplay(timer: DesktopTimer) {
    // The store owns transitions, including when this page is closed. This clock only repaints the dial.
    var now by remember(timer) { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(timer) {
        while (timer.running) {
            delay(1000L - timer.elapsed(now) % 1000)
            now = System.currentTimeMillis()
        }
    }
    val down = timer.mode == TimerMode.DOWN
    val elapsed = timer.elapsed(now)
    val remaining = (timer.target - elapsed).coerceAtLeast(0)
    val rounded = remaining + (1000L - remaining % 1000L) % 1000L
    val time = durationText(if (down) rounded else elapsed).padStart(5, '0')
    val palette = LocalAppPalette.current
    val paused = timer.active && !timer.running
    BoxWithConstraints(contentAlignment = Alignment.Center) {
        val scale = LocalDensity.current.fontScale
        val tight = maxWidth < 190.dp * scale
        val dialSize = (maxWidth.value * 1.12f / time.length * scale.coerceAtMost(1.12f) / scale).sp
        if (down) TimerRing((remaining.toFloat() / timer.target).coerceIn(0f, 1f))
        else TimerRing(remaining = null, elapsed = elapsed)
        Column(horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(if (tight) 2.dp else AppDimens.space8)) {
            Text(if (down) timer.stage.label() else stringResource(Res.string.timerui_elapsed),
                style = MaterialTheme.typography.subtitle1, color = palette.accentInk)
            Text(time, fontSize = dialSize, lineHeight = dialSize,
                fontWeight = FontWeight.SemiBold, maxLines = 1)
            if (down && (!timer.isBreak || timer.round > 0)) {
                Text(stringResource(Res.string.cycle_round, timer.round.coerceAtLeast(1), timer.longBreakEvery),
                    style = if (tight) MaterialTheme.typography.caption else MaterialTheme.typography.body2,
                    color = palette.muted)
            }
            if (paused) Text(stringResource(Res.string.tmx_paused),
                style = MaterialTheme.typography.subtitle2, color = palette.accentInk)
        }
    }
}

private class CycleForm(timer: DesktopTimer) {
    var work by mutableStateOf(durationText(timer.workMillis))
    var short by mutableStateOf(durationText(timer.shortMillis))
    var long by mutableStateOf(durationText(timer.longMillis))
    var rounds by mutableStateOf(timer.longBreakEvery.toString())
    val interval get() = rounds.toIntOrNull()?.takeIf { it > 0 }

    fun configure(timer: DesktopTimer): DesktopTimer? {
        return timer.copy(
            workMillis = cycleDuration(work) ?: return null,
            shortMillis = cycleDuration(short) ?: return null,
            longMillis = cycleDuration(long) ?: return null,
            longBreakEvery = interval ?: return null,
        )
    }
}

internal fun cycleDuration(input: String): Long? {
    val text = input.trim().replace('：', ':')
    return durationMillis(text.substringBefore(':'), text.substringAfter(':', "0"))?.takeIf { it > 0 }
}

@Composable
private fun CycleSettings(
    timer: DesktopTimer, form: CycleForm, tasks: List<PickerOption>, onChange: (DesktopTimer) -> Unit,
) {
    AppCard(Modifier.widthIn(max = 480.dp), contentPadding = PaddingValues(AppDimens.space24)) {
        Column(verticalArrangement = Arrangement.spacedBy(AppDimens.space12)) {
            if (timer.mode == TimerMode.DOWN) {
                TimerActionRow {
                    DurationInput(Stage.WORK, form.work, Modifier.weight(1f)) { form.work = it }
                    DurationInput(Stage.SHORT, form.short, Modifier.weight(1f)) { form.short = it }
                }
                TimerActionRow {
                    DurationInput(Stage.LONG, form.long, Modifier.weight(1f)) { form.long = it }
                    DeskField(form.rounds, { form.rounds = it }, Modifier.weight(1f), singleLine = true,
                        isError = form.interval == null,
                        label = { Text(stringResource(Res.string.cycle_interval)) })
                }
                Text(stringResource(Res.string.cycle_inputs), style = MaterialTheme.typography.caption,
                    color = if (form.configure(timer) != null) LocalAppPalette.current.muted else MaterialTheme.colors.error)
            }
            DeskField(timer.label, { onChange(timer.copy(label = it)) }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text(stringResource(Res.string.dtimer_name)) })
            if (tasks.isNotEmpty() || timer.taskId != null) {
                Text(stringResource(Res.string.cycle_task), style = MaterialTheme.typography.caption, color = LocalAppPalette.current.muted)
                val options = if (timer.taskId != null && tasks.none { it.id == timer.taskId }) {
                    listOf(PickerOption(timer.taskId, timer.taskName)) + tasks
                } else tasks
                NamePicker(options, timer.taskId, { id ->
                    onChange(timer.copy(taskId = id, taskName = options.find { it.id == id }?.name.orEmpty()))
                })
            }
        }
    }
}

@Composable
private fun DurationInput(stage: Stage, text: String, modifier: Modifier, change: (String) -> Unit) {
    DeskField(text, change, modifier, singleLine = true,
        label = { Text(stage.label()) }, isError = cycleDuration(text) == null)
}
