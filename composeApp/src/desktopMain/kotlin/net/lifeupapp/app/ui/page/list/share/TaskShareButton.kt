@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package net.lifeupapp.app.ui.page.list.share

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.ui.component.*
import net.lifeupapp.app.ui.page.list.Dialog
import net.lifeupapp.app.ui.page.list.TodoItem
import net.lifeupapp.app.ui.page.save.showDirectoryChooser
import net.lifeupapp.app.ui.theme.LocalAppPalette
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import java.awt.HeadlessException
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.awt.image.BufferedImage
import java.io.IOException

private data class Snapshot(val title: String, val entries: List<TodoItem>)

@Composable
internal fun TaskShareButton(title: String, entries: List<TodoItem>, compact: Boolean, enabled: Boolean = true) {
    var snapshot by remember { mutableStateOf<Snapshot?>(null) }
    val open = { snapshot = Snapshot(title, entries.toList()) }
    if (compact) {
        DeskIconButton(open, enabled = enabled && entries.isNotEmpty()) {
            Icon(Icons.Default.Share, stringResource(Res.string.desktop_share_title))
        }
    } else {
        DeskOutline(open, enabled = enabled && entries.isNotEmpty()) {
            Icon(Icons.Default.Share, null, Modifier.size(17.dp))
            Text(stringResource(Res.string.desktop_share_button))
        }
    }
    snapshot?.let { current ->
        var busy by remember { mutableStateOf(false) }
        Dialog(stringResource(Res.string.desktop_share_title), { if (!busy) snapshot = null }, scrollContent = false) {
            SharePreview(current.title, current.entries, busy, { busy = it })
        }
    }
}

private data class Rendered(val original: BufferedImage, val bitmap: ImageBitmap)
private data class Notice(val text: String, val error: Boolean = false)

@Composable
internal fun SharePreview(title: String, entries: List<TodoItem>, busy: Boolean, setBusy: (Boolean) -> Unit) {
    var picture by remember { mutableStateOf(false) }
    var notes by remember { mutableStateOf(false) }
    val includeNotes = notes
    SharePreviewContent(
        title, picture, busy, setBusy,
        source = remember(title, entries, includeNotes) { { shareBlocks(title, entries, includeNotes) } },
        caption = stringResource(Res.string.desktop_share_count, entries.size),
        failed = stringResource(Res.string.desktop_share_imagefail),
    ) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SegmentedChoice(listOf("Markdown", stringResource(Res.string.desktop_share_image)),
                if (picture) 1 else 0, { if (!busy) picture = it == 1 })
            DeskCheckbox(stringResource(Res.string.desktop_share_notes), notes, enabled = !busy) { notes = it }
        }
    }
}

@Composable
internal fun SharePreviewContent(
    title: String, picture: Boolean, busy: Boolean, setBusy: (Boolean) -> Unit,
    source: () -> List<ShareBlock>, caption: String, failed: String,
    cardFooter: String? = null, controls: @Composable () -> Unit = {},
) {
    val palette = LocalAppPalette.current
    val scope = rememberCoroutineScope()
    var notice by remember(picture, source) { mutableStateOf<Notice?>(null) }
    var page by remember(picture, source) { mutableStateOf(0) }
    var markdown by remember(source, cardFooter, picture) { mutableStateOf<String?>(null) }
    var cards by remember(source, cardFooter, picture, palette) { mutableStateOf<ShareCards?>(null) }
    var image by remember(cards, page) { mutableStateOf<Rendered?>(null) }
    LaunchedEffect(source, cardFooter, picture, palette) {
        val blocks = withContext(Dispatchers.Default) { source() }
        if (picture) {
            try {
                cards = withContext(Dispatchers.Default) { layoutCards(blocks, palette, cardFooter) }
            } catch (_: IllegalArgumentException) {
                notice = Notice(failed, true)
            }
        } else markdown = withContext(Dispatchers.Default) { shareMarkdown(blocks) }
    }
    val document = cards
    LaunchedEffect(document, page) {
        if (document != null) {
            image = withContext(Dispatchers.Default) {
                val original = document.draw(page)
                Rendered(original, original.toComposeImageBitmap())
            }
        }
    }
    val multiple = document != null && document.pages.size > 1
    val ready = !busy && if (picture) image != null else markdown != null
    val save = stringResource(if (multiple) Res.string.desktop_share_saveall else Res.string.desktop_share_save)
    Column(Modifier.fillMaxSize().padding(22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        controls()
        Surface(Modifier.weight(1f).fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = palette.page,
            border = BorderStroke(1.dp, palette.border)) {
            Box(contentAlignment = Alignment.Center) {
                val rendered = image
                val text = markdown
                when {
                    picture && rendered != null -> Image(rendered.bitmap, title, Modifier.fillMaxSize())
                    !picture && text != null -> key(text) {
                        val scroll = rememberScrollState()
                        SelectionContainer(Modifier.fillMaxSize().verticalScroll(scroll).padding(20.dp)) {
                            Text(text, style = MaterialTheme.typography.body1)
                        }
                        VerticalScrollbar(rememberScrollbarAdapter(scroll), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
                    }
                    notice?.error != true -> CircularProgressIndicator(Modifier.size(26.dp))
                }
            }
        }
        if (multiple) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                DeskTextButton({ notice = null; page-- }, enabled = !busy && page > 0) { Text(stringResource(Res.string.recx_prev)) }
                Text("${page+1} / ${document.pages.size}", style = MaterialTheme.typography.body2)
                DeskTextButton({ notice = null; page++ }, enabled = !busy && page < document.pages.lastIndex) {
                    Text(stringResource(Res.string.recx_next))
                }
            }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        notice?.let {
            SelectionContainer {
                Text(it.text, color = if (it.error) palette.error else palette.success, style = MaterialTheme.typography.body2)
            }
        }
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(caption,
                Modifier.align(Alignment.CenterVertically).padding(end = 8.dp),
                style = MaterialTheme.typography.body2, color = palette.muted)
            DeskOutline(onClick = {
                val content = markdown
                setBusy(true)
                notice = null
                scope.launch {
                    try {
                        val parent = showDirectoryChooser(save, save, save)?.toPath() ?: return@launch
                        val path = withContext(Dispatchers.IO) {
                            if (document != null) saveImages(parent, document) else saveMarkdown(parent, requireNotNull(content))
                        }
                        notice = Notice(getString(Res.string.desk_saved, path.toString()))
                    } catch (_: IOException) {
                        notice = Notice(getString(Res.string.desktop_share_writefail), true)
                    } catch (_: SecurityException) {
                        notice = Notice(getString(Res.string.desktop_share_writefail), true)
                    } finally {
                        setBusy(false)
                    }
                }
            }, enabled = ready) { Text(save) }
            val success = stringResource(Res.string.desktop_share_copied)
            val failure = stringResource(Res.string.desktop_share_failed)
            DeskButton(onClick = {
                val data = image?.let { ClipboardPng(it.original) } ?: StringSelection(markdown.orEmpty())
                notice = try {
                    Toolkit.getDefaultToolkit().systemClipboard.setContents(data, null)
                    Notice(success)
                } catch (_: IllegalStateException) {
                    Notice(failure, true)
                } catch (_: HeadlessException) {
                    Notice(failure, true)
                } catch (_: SecurityException) {
                    Notice(failure, true)
                }
            }, enabled = ready) {
                Text(stringResource(if (multiple) Res.string.desktop_share_page else Res.string.desktop_share_copy))
            }
        }
    }
}
