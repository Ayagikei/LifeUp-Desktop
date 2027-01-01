package net.lifeupapp.app.ui.page.item

import androidx.compose.foundation.layout.*
import androidx.compose.ui.unit.dp
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.ui.component.*
import net.lifeupapp.app.ui.theme.AppDimens
import net.lifeupapp.app.ui.theme.LocalAppPalette
import org.jetbrains.compose.resources.stringResource
import java.io.File
import java.net.URI
import javax.swing.JFileChooser

private val isMacDesktop = System.getProperty("os.name").startsWith("Mac")
private val ComputerKind.title get() = when (this) {
    ComputerKind.APP -> Res.string.computer_editor_app
    ComputerKind.WEB -> Res.string.computer_editor_web
    ComputerKind.LINK -> Res.string.computer_editor_link
    ComputerKind.FILE -> Res.string.computer_editor_file
    ComputerKind.MESSAGE -> Res.string.computer_editor_message
    ComputerKind.COUNTDOWN -> Res.string.computer_editor_countdown
    ComputerKind.SHORTCUT -> Res.string.computer_editor_shortcut
    ComputerKind.WEBHOOK -> Res.string.computer_editor_webhook
}

private val ComputerKind.hint get() = when (this) {
    ComputerKind.APP -> Res.string.computer_editor_app_hint
    ComputerKind.WEB -> Res.string.computer_editor_web_hint
    ComputerKind.LINK -> Res.string.computer_editor_link_hint
    ComputerKind.FILE -> Res.string.computer_editor_file_hint
    ComputerKind.MESSAGE -> Res.string.computer_editor_message_hint
    ComputerKind.COUNTDOWN -> Res.string.computer_editor_countdown_hint
    ComputerKind.SHORTCUT -> Res.string.computer_editor_shortcut_hint
    ComputerKind.WEBHOOK -> Res.string.computer_editor_webhook_hint
}

@Composable
private fun EffectIcon(kind: ComputerKind) {
    val palette = LocalAppPalette.current
    Surface(shape = MaterialTheme.shapes.small, color = palette.accentSoft) {
        Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
            Glyph(when (kind) {
                ComputerKind.APP -> Mark.Desktop
                ComputerKind.COUNTDOWN -> Mark.Focus
                ComputerKind.FILE -> Mark.Folder
                ComputerKind.WEB -> Mark.Website
                ComputerKind.LINK -> Mark.Link
                ComputerKind.MESSAGE -> Mark.Info
                ComputerKind.SHORTCUT -> Mark.Sliders
                ComputerKind.WEBHOOK -> Mark.Repeat
            }, tint = palette.accentInk)
        }
    }
}

@Composable
private fun ComputerAction.detail(): String {
    return when (kind) {
        ComputerKind.APP, ComputerKind.FILE -> File(target).name.ifEmpty { target }
        ComputerKind.COUNTDOWN -> stringResource(Res.string.computer_editor_duration, target)
        ComputerKind.WEBHOOK -> {
            // Never include a webhook path, user info or query in a trade dialog or result message.
            val uri = runCatching { URI(target) }.getOrNull() ?: return ""
            if (uri.host !in setOf("127.0.0.1", "[::1]")) return ""
            if (uri.port == -1) uri.host else "${uri.host}:${uri.port}"
        }
        else -> target
    }
}

@Composable
internal fun ComputerAction.label(): String {
    val title = stringResource(kind.title)
    val detail = detail()
    return if (detail.isEmpty()) title else stringResource(Res.string.computer_editor_label, title, detail)
}

@Composable
internal fun ComputerSummary(actions: List<ComputerAction>, buy: Boolean, busy: Boolean, onEdit: () -> Unit) {
    val palette = LocalAppPalette.current
    AppCard(contentPadding = PaddingValues(horizontal = AppDimens.space24, vertical = AppDimens.space16)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(Res.string.computer_editor_title), Modifier.weight(1f), style = MaterialTheme.typography.subtitle1)
            DeskTextButton(onEdit, enabled = !busy) {
                Glyph(if (actions.isEmpty()) Mark.Plus else Mark.Sliders)
                Text(stringResource(if (actions.isEmpty()) Res.string.computer_editor_add else Res.string.computer_editor_edit))
            }
        }
        for (action in actions) {
            Row(Modifier.padding(vertical = AppDimens.space8), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AppDimens.space12)) {
                EffectIcon(action.kind)
                Text(stringResource(action.kind.title), Modifier.weight(1f), style = MaterialTheme.typography.body2)
                Text(action.detail(), Modifier.widthIn(max = 192.dp), color = palette.accentInk,
                    style = MaterialTheme.typography.subtitle2, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        if (actions.isNotEmpty()) {
            Divider(Modifier.padding(vertical = AppDimens.space12), color = palette.border)
        }
        val note = when {
            buy -> stringResource(Res.string.pc_buy)
            actions.isNotEmpty() -> stringResource(Res.string.pc_once)
            else -> ""
        }
        Text(listOf(stringResource(Res.string.computer_editor_local), note).filter { it.isNotBlank() }.joinToString(" "),
            style = MaterialTheme.typography.caption, color = palette.muted)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ComputerEditor(
    itemName: String, original: List<ComputerAction>, busy: Boolean,
    onCancel: () -> Unit, onSave: (List<ComputerAction>) -> Unit, onTest: (ComputerAction) -> Unit,
) {
    val actions = remember(original, itemName) { original.toMutableStateList() }
    var adding by remember { mutableStateOf(false) }
    val palette = LocalAppPalette.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AppDimens.space16)) {
        Column(verticalArrangement = Arrangement.spacedBy(AppDimens.space8)) {
            Text(itemName, style = MaterialTheme.typography.h6, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(stringResource(Res.string.computer_editor_about), style = MaterialTheme.typography.body2, color = palette.muted)
        }
        actions.forEachIndexed { index, action ->
            key(action.kind) {
                AppCard(contentPadding = PaddingValues(horizontal = AppDimens.space24, vertical = AppDimens.space16)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        EffectIcon(action.kind)
                        Spacer(Modifier.width(AppDimens.space12))
                        Text(stringResource(action.kind.title), Modifier.weight(1f), style = MaterialTheme.typography.subtitle1)
                        if (actions.size > 1) {
                            DeskIconButton({ actions.add(index - 1, actions.removeAt(index)) }, enabled = !busy && index > 0) {
                                Glyph(Mark.Up, stringResource(Res.string.computer_editor_up))
                            }
                            DeskIconButton({ actions.add(index + 1, actions.removeAt(index)) }, enabled = !busy && index < actions.lastIndex) {
                                Glyph(Mark.Down, stringResource(Res.string.computer_editor_down))
                            }
                        }
                        DeskIconButton({ actions.removeAt(index) }, enabled = !busy) {
                            Glyph(Mark.Close, stringResource(Res.string.shopx_remove))
                        }
                    }
                    Spacer(Modifier.height(AppDimens.space12))
                    ComputerTarget(action, busy, onTest) { actions[index] = action.copy(target = it) }
                }
            }
        }
        if (actions.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space8)) {
                Glyph(Mark.Info, tint = palette.muted)
                Text(stringResource(Res.string.computer_editor_test_note), style = MaterialTheme.typography.caption, color = palette.muted)
            }
        }
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppDimens.space12),
            verticalArrangement = Arrangement.spacedBy(AppDimens.space8)) {
            Box {
                val available = ComputerKind.entries.filter { kind ->
                    (kind != ComputerKind.SHORTCUT || isMacDesktop) && actions.none { it.kind == kind }
                }
                DeskOutline({ adding = true }, enabled = !busy && available.isNotEmpty()) {
                    Glyph(Mark.Plus)
                    Text(stringResource(Res.string.computer_editor_add))
                }
                DropdownMenu(adding, { adding = false }) {
                    available.forEach { kind ->
                        DropdownMenuItem({
                            adding = false
                            actions.add(ComputerAction(kind, ""))
                        }, enabled = !busy) { Text(stringResource(kind.title)) }
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            DeskTextButton(onCancel, enabled = !busy) { Text(stringResource(Res.string.cancel)) }
            DeskButton({ onSave(actions.toList()) }, Modifier.widthIn(min = 96.dp), enabled = !busy && actions.all { it.valid() }) {
                Text(stringResource(Res.string.shopx_save))
            }
        }
    }
}

@Composable
private fun ComputerTarget(action: ComputerAction, busy: Boolean, onTest: (ComputerAction) -> Unit, change: (String) -> Unit) {
    val (kind, target) = action
    val valid = action.valid()
    val title = stringResource(kind.title)
    val hint = stringResource(kind.hint)
    val palette = LocalAppPalette.current
    var rejected by remember(target) { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space8)) {
        if (kind == ComputerKind.APP || kind == ComputerKind.FILE) {
            Column(Modifier.weight(1f)) {
                if (target.isEmpty()) {
                    Text(hint, style = MaterialTheme.typography.body2, color = palette.muted)
                } else {
                    Text(File(target).name.ifEmpty { target }, style = MaterialTheme.typography.subtitle2,
                        color = palette.accentInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(target, style = MaterialTheme.typography.caption, color = palette.muted,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            DeskOutline({
                val chooser = JFileChooser().apply {
                    dialogTitle = title
                    // macOS application bundles are directories.
                    fileSelectionMode = if (kind == ComputerKind.APP && !isMacDesktop) JFileChooser.FILES_ONLY
                        else JFileChooser.FILES_AND_DIRECTORIES
                }
                if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                    val file = chooser.selectedFile
                    rejected = !action.copy(target = file.absolutePath).valid() || when {
                        kind == ComputerKind.FILE -> !file.isFile && !file.isDirectory
                        isMacDesktop -> !file.isDirectory
                        else -> !file.isFile || !file.canExecute()
                    }
                    if (!rejected) change(file.absolutePath)
                }
            }, enabled = !busy) { Text(stringResource(Res.string.desk_ui_pick)) }
        } else {
            if (kind == ComputerKind.COUNTDOWN) {
                Text(stringResource(Res.string.desktop_time_alert), Modifier.weight(1f),
                    style = MaterialTheme.typography.body2, color = palette.muted)
            }
            val field = if (kind == ComputerKind.COUNTDOWN) Modifier.width(132.dp) else Modifier.weight(1f)
            DeskField(target, change, field.semantics { contentDescription = title },
                enabled = !busy, isError = target.isNotEmpty() && !valid,
                singleLine = kind != ComputerKind.MESSAGE, maxLines = if (kind == ComputerKind.MESSAGE) 3 else 1,
                placeholder = { Text(hint) },
                trailingIcon = if (kind == ComputerKind.COUNTDOWN) ({
                    Text(stringResource(Res.string.computer_editor_minutes), Modifier.padding(end = AppDimens.space8),
                        style = MaterialTheme.typography.body2)
                }) else null)
        }
        DeskTonal({ onTest(action) }, enabled = !busy && valid) { Text(stringResource(Res.string.computer_editor_test)) }
    }
    if (rejected || (target.isNotEmpty() && !valid)) {
        Text(hint, Modifier.padding(top = AppDimens.space4), style = MaterialTheme.typography.caption, color = palette.error)
    }
}
