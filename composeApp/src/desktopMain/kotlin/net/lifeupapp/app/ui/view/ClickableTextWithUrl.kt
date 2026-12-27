package net.lifeupapp.app.ui.view

import androidx.compose.foundation.ContextMenuArea
import androidx.compose.foundation.ContextMenuItem
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.AlertDialog
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.*
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.ui.component.DeskButton
import net.lifeupapp.app.ui.component.DeskOutline
import net.lifeupapp.app.ui.component.DeskTextButton
import net.lifeupapp.app.ui.theme.LocalAppPalette
import org.jetbrains.compose.resources.stringResource

@Composable
fun ClickableTextWithUrl(
    text: String,
    style: TextStyle = MaterialTheme.typography.body1,
    urlColor: Color = LocalAppPalette.current.accentInk,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    modifier: Modifier = Modifier
) {
    val links = remember(text) { desktopLinks(text) }
    if (links.isEmpty()) {
        Text(text, modifier, style = style, maxLines = maxLines, overflow = overflow)
        return
    }
    key(text) {
        val clipboard = LocalClipboardManager.current
        val scope = rememberCoroutineScope()
        var pending by remember { mutableStateOf<DesktopLink?>(null) }
        var busy by remember { mutableStateOf(false) }
        var failed by remember { mutableStateOf(false) }
        var copyFailed by remember { mutableStateOf(false) }
        fun dismiss() {
            if (!busy) {
                pending = null
                failed = false
                copyFailed = false
            }
        }
        fun copy(link: DesktopLink) {
            val copied = try {
                clipboard.setText(AnnotatedString(link.address))
                true
            } catch (_: IllegalStateException) {
                false
            } catch (_: SecurityException) {
                false
            }
            if (copied) dismiss() else {
                pending = link
                copyFailed = true
            }
        }
        fun open(link: DesktopLink) {
            if (busy) return
            busy = true
            scope.launch {
                val opened = withContext(Dispatchers.IO) { openDesktopLink(link) }
                busy = false
                if (opened) dismiss() else {
                    pending = link
                    failed = true
                }
            }
        }
        val annotated = remember(links, urlColor) {
            linkedText(text, links, urlColor) { link ->
                if (!busy) {
                    if (link.needsPreview) pending = link else open(link)
                }
            }
        }
        val copyLabel = stringResource(Res.string.desktop_link_copy)
        Box(modifier) {
            ContextMenuArea(items = {
                links.map { link ->
                    ContextMenuItem(if (links.size == 1) copyLabel else "$copyLabel  ${link.label}") { copy(link) }
                }
            }) {
                Text(annotated, style = style, maxLines = maxLines, overflow = overflow)
            }
        }
        pending?.let { link ->
            AlertDialog(
                onDismissRequest = ::dismiss,
                title = {
                    val title = when {
                        failed -> stringResource(Res.string.desktop_link_failed)
                        !link.canOpen -> stringResource(Res.string.desktop_link_unsupported)
                        link.web -> stringResource(Res.string.desktop_link_browser)
                        else -> stringResource(Res.string.desktop_link_app, link.uri.scheme)
                    }
                    Text(title, style = MaterialTheme.typography.subtitle1)
                },
                text = {
                    Column(Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (failed) Text(stringResource(Res.string.desktop_link_handler))
                        if (copyFailed) Text(stringResource(Res.string.desktop_link_copy_failed), color = MaterialTheme.colors.error)
                        SelectionContainer { Text(link.address, style = MaterialTheme.typography.body2) }
                    }
                },
                buttons = {
                    Row(Modifier.fillMaxWidth().padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, androidx.compose.ui.Alignment.End)) {
                        DeskTextButton(::dismiss, enabled = !busy) { Text(stringResource(Res.string.cancel)) }
                        DeskOutline({ copy(link) }, enabled = !busy) { Text(copyLabel) }
                        if (link.canOpen) DeskButton({ open(link) }, enabled = !busy) {
                            Text(stringResource(Res.string.desktop_link_open))
                        }
                    }
                }
            )
        }
    }
}

internal fun linkedText(
    source: String, links: List<DesktopLink>, color: Color, select: (DesktopLink) -> Unit,
): AnnotatedString = buildAnnotatedString {
    val styles = TextLinkStyles(
        style = SpanStyle(color = color, textDecoration = TextDecoration.Underline),
        focusedStyle = SpanStyle(background = color.copy(alpha = .16f)),
        hoveredStyle = SpanStyle(background = color.copy(alpha = .09f))
    )
    var cursor = 0
    for (link in links) {
        append(source.substring(cursor, link.start))
        val start = length
        append(link.label)
        addLink(LinkAnnotation.Clickable(link.address, styles) { select(link) }, start, length)
        cursor = link.end
    }
    append(source.substring(cursor))
}
