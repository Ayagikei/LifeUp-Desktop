@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package net.lifeupapp.app.ui.page.feelings

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Share
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.datasource.data.Feelings
import net.lifeupapp.app.ui.component.*
import net.lifeupapp.app.ui.page.list.share.Kind
import net.lifeupapp.app.ui.page.list.share.ShareBlock
import net.lifeupapp.app.ui.page.list.share.SharePreviewContent
import net.lifeupapp.app.ui.theme.AppDimens
import net.lifeupapp.app.ui.theme.LocalAppPalette
import org.jetbrains.compose.resources.stringResource
import java.awt.HeadlessException
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

internal fun feelingClipboardText(item: Feelings) = item.content

internal fun feelingCardBlocks(item: Feelings, fallback: String) = buildList {
    add(ShareBlock(Kind.TITLE, item.title.ifBlank { fallback }))
    if (item.content.isNotEmpty()) add(ShareBlock(Kind.NOTE, item.content))
}

private fun Feelings.dateLabel(): String = DateTimeFormatter
    .ofLocalizedDateTime(FormatStyle.LONG, FormatStyle.SHORT)
    .format(Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()))

@Composable
internal fun FeelingSharePreview(item: Feelings, busy: Boolean, setBusy: (Boolean) -> Unit) {
    val fallback = stringResource(Res.string.module_feelings)
    SharePreviewContent(
        title = item.title.ifBlank { fallback }, picture = true, busy = busy, setBusy = setBusy,
        source = remember(item, fallback) { { feelingCardBlocks(item, fallback) } },
        caption = "PNG", failed = stringResource(Res.string.feeling_detail_image_failed),
        cardFooter = item.dateLabel(),
    ) {
        Text(stringResource(Res.string.feeling_detail_local), style = MaterialTheme.typography.body2,
            color = LocalAppPalette.current.muted)
    }
}

@Composable
internal fun FeelingDetail(
    item: Feelings,
    onEdit: () -> Unit,
    onAttachment: (String) -> Unit,
    onShare: () -> Unit,
    saving: Boolean = false,
) {
    val palette = LocalAppPalette.current
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    var copied by remember(item.content) { mutableStateOf<Boolean?>(null) }
    Column(Modifier.fillMaxSize().padding(AppDimens.space24), verticalArrangement = Arrangement.spacedBy(AppDimens.space16)) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
                AppCard(contentPadding = PaddingValues(AppDimens.space24)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(item.dateLabel(), Modifier.weight(1f), style = MaterialTheme.typography.subtitle2, color = palette.accentInk)
                        if (item.isFav) {
                            Icon(Icons.Default.Favorite, stringResource(Res.string.utilityui_fav),
                                Modifier.size(20.dp), tint = palette.accentInk)
                        }
                    }
                    if (item.title.isNotBlank()) {
                        SelectionContainer {
                            Text(item.title, Modifier.padding(top = AppDimens.space8),
                                style = MaterialTheme.typography.h5, color = palette.ink)
                        }
                    }
                    Divider(Modifier.padding(vertical = AppDimens.space16), color = palette.border)
                    if (item.content.isNotEmpty()) {
                        SelectionContainer {
                            Text(item.content, style = MaterialTheme.typography.body1.copy(
                                fontSize = 17.sp, lineHeight = 29.sp, color = palette.ink))
                        }
                    } else if (item.attachments.isEmpty()) {
                        Text(stringResource(Res.string.feeling_detail_empty), color = palette.muted)
                    }
                    if (item.attachments.isNotEmpty()) {
                        Spacer(Modifier.height(AppDimens.space12))
                        FeelingAttachments(item.attachments, onAttachment)
                    }
                }
            }
            VerticalScrollbar(rememberScrollbarAdapter(scroll), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
        }
        copied?.let { success ->
            Text(stringResource(if (success) Res.string.desktop_share_copied else Res.string.desktop_share_failed),
                color = if (success) palette.success else palette.error, style = MaterialTheme.typography.body2)
        }
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppDimens.space12, Alignment.End),
            verticalArrangement = Arrangement.spacedBy(AppDimens.space8)) {
            DeskOutline(onClick = {
                scope.launch {
                    copied = withContext(Dispatchers.IO) { copyFeeling(item) }
                }
            }, enabled = item.content.isNotEmpty()) { Text(stringResource(Res.string.feeling_detail_copy)) }
            DeskOutline(onShare, enabled = item.title.isNotBlank() || item.content.isNotBlank()) {
                Icon(Icons.Default.Share, null, Modifier.size(17.dp))
                Text(stringResource(Res.string.feeling_detail_share))
            }
            if (item.id != null) {
                DeskButton(onEdit, enabled = !saving) {
                    Icon(Icons.Default.Edit, null, Modifier.size(17.dp))
                    Text(stringResource(Res.string.desk_editing))
                }
            }
        }
    }
}

private fun copyFeeling(item: Feelings): Boolean = try {
    Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(feelingClipboardText(item)), null)
    true
} catch (_: IllegalStateException) {
    false
} catch (_: HeadlessException) {
    false
} catch (_: SecurityException) {
    false
}
