package net.lifeupapp.app.ui.page.pomodoro

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.ui.component.Glyph
import net.lifeupapp.app.ui.component.Mark
import net.lifeupapp.app.ui.theme.AppDimens
import net.lifeupapp.app.ui.theme.LocalAppPalette
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun TimerModes(
    mode: TimerMode, enabled: Boolean = true, compact: Boolean = false, select: (TimerMode) -> Unit,
) {
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val small = compact || maxWidth < 418.dp * scale
        ModeChoices(mode, enabled, small, Modifier.widthIn(max = (if (small) 342.dp else 436.dp) * scale), select)
    }
}

@Composable
private fun ModeChoices(
    mode: TimerMode, enabled: Boolean, small: Boolean, modifier: Modifier,
    select: (TimerMode) -> Unit,
) {
    val focus = remember { TimerMode.entries.map { FocusRequester() } }
    Row(
        modifier.fillMaxWidth().height(IntrinsicSize.Max).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(AppDimens.space12),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TimerMode.entries.forEach { option ->
            val target = Modifier.weight(1f).fillMaxHeight().focusRequester(focus[option.ordinal]).onPreviewKeyEvent { event ->
                if (!enabled || event.type != KeyEventType.KeyDown || event.isCtrlPressed || event.isMetaPressed || event.isAltPressed) {
                    return@onPreviewKeyEvent false
                }
                val next = when (event.key) {
                    Key.DirectionLeft, Key.MoveHome -> TimerMode.DOWN
                    Key.DirectionRight, Key.MoveEnd -> TimerMode.UP
                    else -> return@onPreviewKeyEvent false
                }
                focus[next.ordinal].requestFocus()
                if (mode != next) select(next)
                true
            }
            TimerModeTab(option, mode == option, enabled, small, target) { if (option != mode) select(option) }
        }
    }
}

@Composable
private fun TimerModeTab(
    mode: TimerMode, selected: Boolean, enabled: Boolean, small: Boolean, modifier: Modifier, onClick: () -> Unit,
) {
    val palette = LocalAppPalette.current
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val hovered by source.collectIsHoveredAsState()
    val shape = MaterialTheme.shapes.medium
    val ink = if (selected) palette.accentInk else palette.ink
    val surface by animateColorAsState(when {
        selected -> palette.accentSoft
        hovered && enabled -> palette.hover
        else -> palette.page
    }, tween(145))
    val outline by animateColorAsState(when {
        focused -> palette.accentInk
        selected -> lerp(palette.accentSoft, palette.accentInk, .53f)
        hovered && enabled -> palette.secondaryLine
        else -> palette.border
    }, tween(145))
    val tomato = mode == TimerMode.DOWN
    Row(
        modifier.clip(shape).background(surface).border(if (focused) 2.dp else 1.dp, outline, shape)
            .pointerHoverIcon(if (enabled) PointerIcon.Hand else PointerIcon.Default)
            .selectable(selected, source, null, enabled, Role.Tab, onClick)
            .padding(horizontal = if (small) AppDimens.space12 else AppDimens.space16,
                vertical = if (small) AppDimens.space8 else AppDimens.space12),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (small) AppDimens.space8 else AppDimens.space12,
            if (small) Alignment.CenterHorizontally else Alignment.Start)
    ) {
        val icon = if (tomato) Mark.Tomato else Mark.Focus
        val tile = if (selected) palette.buttonFill else palette.field
        Box(Modifier.size(if (small) 30.dp else 40.dp).background(tile, CircleShape),
            contentAlignment = Alignment.Center) {
            Glyph(icon, modifier = Modifier.size(if (small) 19.dp else 24.dp),
                tint = if (selected) palette.onAccent else palette.muted)
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(if (tomato) Res.string.module_pomodoro else Res.string.pomodoro_count_up),
                style = if (small) MaterialTheme.typography.subtitle1 else MaterialTheme.typography.h6, color = ink)
            if (!small) Text(stringResource(if (tomato) Res.string.cycle_rounds_label else Res.string.cycle_free_label),
                style = MaterialTheme.typography.caption, color = palette.muted)
        }
    }
}
