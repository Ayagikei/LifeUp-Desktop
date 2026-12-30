package net.lifeupapp.app.ui.component

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.*
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.ui.shell.SidebarPage
import net.lifeupapp.app.ui.theme.*
import org.jetbrains.compose.resources.stringResource

internal class DesktopShortcuts {
    var search: FocusRequester? = null
    var navigate: ((SidebarPage) -> Unit)? = null
    var add: (() -> Unit)? = null

    fun handle(e: KeyEvent): Boolean {
        if (e.type != KeyEventType.KeyDown || !(e.isCtrlPressed || e.isMetaPressed)) return false
        when (e.key) {
            Key.F -> (search ?: return false).requestFocus()
            Key.N -> (add ?: return false).invoke()
            else -> {
                if (e.isAltPressed || e.isShiftPressed) return false
                val page = SidebarPage.entries.firstOrNull { it.key == e.key } ?: return false
                (navigate ?: return false).invoke(page)
            }
        }
        return true
    }
}
internal val LocalDesktopShortcuts = staticCompositionLocalOf<DesktopShortcuts?> { null }

@Composable
internal fun AddShortcut(enabled: Boolean, onAdd: () -> Unit) {
    val shortcuts = LocalDesktopShortcuts.current ?: return
    val latest by rememberUpdatedState(onAdd)
    DisposableEffect(shortcuts, enabled) {
        val action = if (enabled) ({ latest() }) else null
        shortcuts.add = action
        onDispose { if (shortcuts.add === action) shortcuts.add = null }
    }
}

@Composable
internal fun PageSearch(value: String, change: (String) -> Unit, hint: String = stringResource(Res.string.search_hint)) {
    DesktopSearch(value, change, Modifier.fillMaxWidth().padding(horizontal = pageGutter).padding(bottom = 10.dp), hint)
}

@Composable
fun DesktopSearch(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    hint: String = stringResource(Res.string.search_hint),
) {
    val focus = remember { FocusRequester() }
    val target = LocalDesktopShortcuts.current
    DisposableEffect(target, focus) {
        target?.search = focus
        onDispose { if (target?.search === focus) target.search = null }
    }
    DeskField(
        value, onValueChange, modifier.focusRequester(focus).semantics { contentDescription = hint }
            .onPreviewKeyEvent { e ->
                if (e.key == Key.Escape && e.type == KeyEventType.KeyDown && value.isNotEmpty()) {
                    onValueChange("")
                    true
                } else false
            },
        singleLine = true,
        leadingIcon = { Glyph(Mark.Search, null, Modifier.size(17.dp)) },
        placeholder = { Text(hint, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
        trailingIcon = if (value.isEmpty()) null else ({
            DeskIconButton({ onValueChange("") }, Modifier.size(28.dp)) {
                Glyph(Mark.Close, stringResource(Res.string.desk_ui_clear))
            }
        }),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun QuantityField(
    label: String,
    value: String,
    maximum: Int,
    enabled: Boolean,
    invalid: Boolean,
    onChange: (String) -> Unit,
) {
    val amount = value.toIntOrNull()
    val less = amount?.takeIf { it > 1 }?.minus(1)
    val more = (amount ?: 0).takeIf { it in 0 until maximum }?.plus(1)
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val digits = value.length.coerceIn(5, 10)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(AppDimens.space12),
        verticalArrangement = Arrangement.spacedBy(AppDimens.space4),
    ) {
        Text(label, Modifier.align(Alignment.CenterVertically),
            style = MaterialTheme.typography.body2, color = LocalAppPalette.current.muted)
        DeskField(
            value, onChange,
            Modifier.width(110.dp + 9.dp * digits * scale)
                .semantics { contentDescription = label }
                .onPreviewKeyEvent { event ->
                    if (!enabled || event.type != KeyEventType.KeyDown || event.isCtrlPressed ||
                        event.isMetaPressed || event.isAltPressed || event.isShiftPressed) return@onPreviewKeyEvent false
                    val next = when (event.key) {
                        Key.DirectionUp -> more
                        Key.DirectionDown -> less
                        else -> return@onPreviewKeyEvent false
                    }
                    if (next != null) onChange(next.toString())
                    true
                },
            enabled = enabled, isError = invalid, singleLine = true,
            textStyle = MaterialTheme.typography.body2.copy(textAlign = TextAlign.Center),
            leadingIcon = {
                DeskIconButton({ less?.let { onChange(it.toString()) } }, Modifier.size(30.dp), enabled && less != null) {
                    Glyph(Mark.Minus, stringResource(Res.string.desk_quantity_minus, label))
                }
            },
            trailingIcon = {
                DeskIconButton({ more?.let { onChange(it.toString()) } }, Modifier.padding(end = 8.dp).size(30.dp), enabled && more != null) {
                    Glyph(Mark.Plus, stringResource(Res.string.desk_quantity_plus, label))
                }
            }
        )
    }
}

@Composable
fun DeskField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: TextStyle = MaterialTheme.typography.body2,
    label: @Composable (() -> Unit)? = null,
    placeholder: @Composable (() -> Unit)? = null,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1
) {
    val palette = LocalAppPalette.current
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val hover by source.collectIsHoveredAsState()
    val outline = when {
        isError -> palette.error
        focused -> palette.accentInk
        hover -> palette.muted
        else -> palette.secondaryLine
    }
    val shape = MaterialTheme.shapes.small
    val ink = if (enabled) palette.ink else palette.muted
    BasicTextField(
        value = value, onValueChange = onValueChange, modifier = modifier,
        enabled = enabled, readOnly = readOnly, interactionSource = source, singleLine = singleLine,
        textStyle = textStyle.copy(color = ink), cursorBrush = SolidColor(palette.accentInk),
        visualTransformation = visualTransformation, maxLines = maxLines, minLines = minLines,
        decorationBox = { input ->
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (label != null) {
                    CompositionLocalProvider(LocalContentColor provides (if (isError) palette.error else palette.muted)) {
                        ProvideTextStyle(MaterialTheme.typography.caption) { label() }
                    }
                }
                Row(
                    Modifier.fillMaxWidth().heightIn(min = AppDimens.controlHeight)
                        .clip(shape).background(if (focused) palette.page else palette.field)
                        .border(if (focused) 1.5.dp else 1.dp, outline, shape)
                        .hoverable(source, enabled)
                        .padding(start = 12.dp, end = if (trailingIcon != null) 4.dp else 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically
                ) {
                    CompositionLocalProvider(LocalContentColor provides palette.muted) {
                        leadingIcon?.invoke()
                        Box(Modifier.weight(1f).padding(vertical = 8.dp), contentAlignment = Alignment.CenterStart) {
                            if (value.isEmpty() && placeholder != null) ProvideTextStyle(textStyle) { placeholder() }
                            input()
                        }
                        trailingIcon?.invoke()
                    }
                }
            }
        }
    )
}
