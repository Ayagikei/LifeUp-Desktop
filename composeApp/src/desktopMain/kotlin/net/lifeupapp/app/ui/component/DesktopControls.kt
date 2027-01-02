@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package net.lifeupapp.app.ui.component

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import net.lifeupapp.app.ui.theme.*
import lifeupdesktop.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun DeskCheckbox(
    label: String, checked: Boolean, modifier: Modifier = Modifier, enabled: Boolean = true, change: (Boolean) -> Unit,
) {
    val palette = LocalAppPalette.current
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val shape = MaterialTheme.shapes.small
    Row(modifier.clip(shape)
        .then(if (focused) Modifier.border(1.dp, palette.accentInk, shape) else Modifier)
        .pointerHoverIcon(if (enabled) PointerIcon.Hand else PointerIcon.Default)
        .toggleable(checked, source, indication = null, enabled = enabled, role = Role.Checkbox, onValueChange = change)
        .heightIn(min = AppDimens.controlHeight).padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space8)) {
        Checkbox(checked, onCheckedChange = null, enabled = enabled)
        Text(label, style = MaterialTheme.typography.body2, color = if (enabled) palette.ink else palette.muted)
    }
}

private enum class ActionStyle { Primary, Secondary, Tonal, Text, Icon }

@Composable
fun DeskButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) =
    ActionButton(ActionStyle.Primary, onClick, modifier, enabled, content)

@Composable
internal fun DeskTonal(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) =
    ActionButton(ActionStyle.Tonal, onClick, modifier, enabled, content)

@Composable
fun DeskOutline(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) =
    ActionButton(ActionStyle.Secondary, onClick, modifier, enabled, content)

@Composable
fun DeskTextButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) =
    ActionButton(ActionStyle.Text, onClick, modifier, enabled, content)

@Composable
fun DeskIconButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable () -> Unit) =
    ActionButton(ActionStyle.Icon, onClick, modifier, enabled) {
        Box(Modifier.size(19.dp), contentAlignment = Alignment.Center) { content() }
    }

@Composable
private fun ActionButton(
    style: ActionStyle, onClick: () -> Unit, modifier: Modifier, enabled: Boolean,
    content: @Composable RowScope.() -> Unit
) {
    val palette = LocalAppPalette.current
    val source = remember { MutableInteractionSource() }
    val hover by source.collectIsHoveredAsState()
    val focus by source.collectIsFocusedAsState()
    val pressed by source.collectIsPressedAsState()
    val primary = style == ActionStyle.Primary
    val secondary = style == ActionStyle.Secondary
    val icon = style == ActionStyle.Icon
    val bg = when {
        !enabled -> if (primary || secondary) palette.field else Color.Transparent
        primary -> {
            val shade = if (palette.onAccent.luminance() > .5f) Color.Black else Color.White
            if (hover || pressed) lerp(palette.buttonFill, shade, if (pressed) .19f else .10f) else palette.buttonFill
        }
        style == ActionStyle.Tonal -> if (hover || pressed || focus) palette.accentSoft else lerp(palette.page, palette.accentSoft, .58f)
        pressed -> palette.accentSoft
        hover || focus -> palette.hover
        secondary -> palette.page
        else -> Color.Transparent
    }
    val ink = when {
        !enabled -> palette.muted.copy(alpha = 0.65f)
        primary -> palette.onAccent
        hover || focus || style == ActionStyle.Text -> palette.accentInk
        style == ActionStyle.Tonal -> lerp(palette.accentInk, palette.ink, .32f)
        icon -> palette.muted
        else -> palette.ink
    }
    val shape = MaterialTheme.shapes.small
    val edge = when {
        focus -> BorderStroke(2.dp, if (primary) palette.ink else palette.accentInk)
        secondary -> BorderStroke(1.dp, if (hover) palette.accentInk else palette.secondaryLine)
        else -> null
    }
    val inset = when (style) {
        ActionStyle.Icon -> 0.dp
        ActionStyle.Text -> 10.dp
        else -> 14.dp
    }
    Surface(
        modifier = modifier.then(if (enabled) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier),
        shape = shape, color = bg, contentColor = ink, border = edge,
    ) {
        Row(
            Modifier.clip(shape)
                .clickable(interactionSource = source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
                .defaultMinSize(minWidth = if (icon) 36.dp else 44.dp, minHeight = if (icon) 36.dp else AppDimens.controlHeight)
                .padding(horizontal = inset, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CompositionLocalProvider(LocalContentAlpha provides 1f) {
                ProvideTextStyle(MaterialTheme.typography.button) { content() }
            }
        }
    }
}

@Composable
fun SegmentedChoice(
    labels: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier,
    inHeader: Boolean = false,
) {
    val palette = LocalAppPalette.current
    FlowRow(
        modifier = modifier.then(if (inHeader) Modifier else Modifier.clip(RoundedCornerShape(10.dp))
            .background(palette.field).padding(3.dp)).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        labels.forEachIndexed { index, label ->
            val active = index == selected
            val source = remember { MutableInteractionSource() }
            val focused by source.collectIsFocusedAsState()
            val hovered by source.collectIsHoveredAsState()
            val shape = RoundedCornerShape(7.dp)
            Box(
                Modifier.clip(shape).background(when {
                    active && inHeader -> palette.accentSoft
                    active -> palette.page
                    hovered -> palette.hover
                    else -> Color.Transparent
                }).then(when {
                    focused -> Modifier.border(2.dp, palette.accentInk, shape)
                    active && !inHeader -> Modifier.border(1.dp, palette.border, shape)
                    else -> Modifier
                }).pointerHoverIcon(PointerIcon.Hand)
                    .selectable(active, source, null, role = Role.Tab) { onSelect(index) }
                    .heightIn(min = 32.dp).padding(horizontal = 13.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(label, style = if (active) MaterialTheme.typography.subtitle2 else MaterialTheme.typography.body2,
                    color = if (active) palette.accentInk else palette.muted)
            }
        }
    }
}

@Composable
internal fun MoreActions(enabled: Boolean = true, content: @Composable ColumnScope.(dismiss: () -> Unit) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        DeskIconButton({ expanded = true }, enabled = enabled) {
            Glyph(Mark.More, stringResource(Res.string.desk_more), weight = 3.1f)
        }
        DropdownMenu(expanded, { expanded = false }, Modifier.widthIn(min = 168.dp)) {
            content { expanded = false }
        }
    }
}

@Composable
internal fun EditActions(
    editLabel: String, deleteLabel: String, edit: () -> Unit, requestDelete: () -> Unit, enabled: Boolean = true
) {
    MoreActions(enabled) { close ->
        DropdownMenuItem({ close(); edit() }) { Text(editLabel) }
        Divider(Modifier.padding(vertical = 5.dp), color = LocalAppPalette.current.border)
        DropdownMenuItem({ close(); requestDelete() }) { Text(deleteLabel, color = MaterialTheme.colors.error) }
    }
}
