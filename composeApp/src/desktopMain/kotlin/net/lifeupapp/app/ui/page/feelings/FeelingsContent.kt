package net.lifeupapp.app.ui.page.feelings

import net.lifeupapp.app.ui.view.ClickableTextWithUrl

import net.lifeupapp.app.ui.component.DeskButton
import net.lifeupapp.app.ui.component.DeskOutline
import net.lifeupapp.app.ui.component.DeskTextButton
import net.lifeupapp.app.ui.component.DeskIconButton
import androidx.compose.foundation.HorizontalScrollbar
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.Icon
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import net.lifeupapp.app.ui.component.DesktopSearch
import net.lifeupapp.app.ui.component.SegmentedChoice
import net.lifeupapp.app.ui.component.pageGutter
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.datasource.ApiServiceImpl
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.unit.dp
import lifeupdesktop.composeapp.generated.resources.Res
import lifeupdesktop.composeapp.generated.resources.feelings_delete
import lifeupdesktop.composeapp.generated.resources.confirm_delete
import lifeupdesktop.composeapp.generated.resources.load_more
import lifeupdesktop.composeapp.generated.resources.download_24px
import lifeupdesktop.composeapp.generated.resources.empty_feelings
import lifeupdesktop.composeapp.generated.resources.ic_pic_loading_cir
import net.lifeupapp.app.datasource.data.Feelings
import net.lifeupapp.app.ui.component.AppCard
import net.lifeupapp.app.ui.component.AppList
import net.lifeupapp.app.ui.component.PageScaffold
import net.lifeupapp.app.ui.page.list.rememberScrollbarAdapter
import net.lifeupapp.app.ui.text.StringText
import net.lifeupapp.app.ui.theme.AppDimens
import net.lifeupapp.app.ui.theme.LocalAppPalette
import net.lifeupapp.app.ui.theme.important
import net.lifeupapp.app.ui.theme.unimportantText
import net.lifeupapp.app.ui.view.AsyncImage
import net.lifeupapp.app.ui.view.PageState
import net.lifeupapp.app.ui.view.loadImageBitmap
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

@Composable
internal fun FeelingsContent(
    modifier: Modifier = Modifier,
    items: List<Feelings>,
    onItemClicked: (id: Long) -> Unit,
    onFavoriteClicked: (id: Long) -> Unit,
    onDeleteClicked: (id: Long) -> Unit,
    onExportClicked: () -> Unit,
    onRefreshClick: () -> Unit,
    onAttachmentClicked: (attachment: String) -> Unit,
    onAddClicked: () -> Unit,
    onLoadMore: () -> Unit = {},
    hasMore: Boolean = false,
    pageState: PageState,
    listState: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(),
) {
    var query by remember { mutableStateOf("") }
    var favorites by remember { mutableStateOf(false) }
    val visible = remember(items, query, favorites) {
        items.filter { (!favorites || it.isFav) &&
            (it.content.contains(query.trim(), true) || it.title.contains(query.trim(), true)) }
    }
    val zone = ZoneId.systemDefault()
    val dateFormat = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL) }
    val timeFormat = remember { DateTimeFormatter.ofPattern("HH:mm:ss") }
    PageScaffold(
        modifier = modifier,
        title = { Text(StringText.module_feelings) },
        actions = {
            DeskButton(onAddClicked) { Icon(Icons.Default.Add, null, Modifier.size(18.dp)); Text(stringResource(Res.string.feelings_input_dialog_title)) }
            DeskTextButton(onExportClicked) { Icon(vectorResource(Res.drawable.download_24px), null, Modifier.size(18.dp)); Text(stringResource(Res.string.desk_export)) }
            DeskIconButton(onRefreshClick) { Icon(Icons.Default.Refresh, stringResource(Res.string.desk_refresh)) }
        },
        pageState = pageState,
        emptyText = stringResource(Res.string.empty_feelings)
    ) {
        Column {
            Row(Modifier.fillMaxWidth().padding(horizontal = pageGutter, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                DesktopSearch(query, { query = it }, Modifier.weight(1f), stringResource(Res.string.utilityui_find))
                SegmentedChoice(listOf(stringResource(Res.string.desk_all), stringResource(Res.string.desk_fav)),
                    if (favorites) 1 else 0, { favorites = it == 1 })
            }
            AppList(onNearEnd = onLoadMore, listState = listState) {
                if (visible.isEmpty() && !hasMore) item {
                    Text(stringResource(Res.string.desk_no_match), color = MaterialTheme.colors.unimportantText)
                }
                itemsIndexed(visible, key = { index, item -> item.id ?: "anonymous-$index" }) { index, item ->
                    val time = Instant.ofEpochMilli(item.time).atZone(zone)
                    val previousDay = visible.getOrNull(index - 1)?.let { Instant.ofEpochMilli(it.time).atZone(zone).toLocalDate() }
                    if (previousDay != time.toLocalDate()) {
                        Text(dateFormat.format(time), Modifier.padding(top = 8.dp, bottom = 10.dp),
                            style = MaterialTheme.typography.subtitle1)
                    }
                    val edit = { onItemClicked(item.id ?: 0L) }
                    AppCard(onClick = edit) {
                        FeelingRow(
                            item, timeFormat.format(time), edit, onAttachmentClicked,
                            onFavoriteClicked = { item.id?.let(onFavoriteClicked) },
                            onDeleteClicked = { item.id?.let(onDeleteClicked) },
                        )
                    }
                }
                if (hasMore) {
                    item { DeskOutline(onClick = onLoadMore) { Text(stringResource(Res.string.load_more)) } }
                }
            }
        }
    }
}

@Composable
private fun FeelingRow(
    item: Feelings,
    time: String,
    onEdit: () -> Unit,
    onAttachmentClicked: (attachment: String) -> Unit,
    onFavoriteClicked: () -> Unit,
    onDeleteClicked: () -> Unit,
) {
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(AppDimens.space12),
                verticalAlignment = Alignment.CenterVertically) {
                Text(time, style = MaterialTheme.typography.caption, color = MaterialTheme.colors.unimportantText)
                if (item.title.isNotBlank()) ClickableTextWithUrl(item.title, modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.subtitle1)
            }
            DeskIconButton(onClick = onFavoriteClicked) {
                Icon(if (item.isFav) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    stringResource(if (item.isFav) Res.string.desk_unfav else Res.string.utilityui_fav),
                    Modifier.size(19.dp), tint = if (item.isFav) LocalAppPalette.current.accentInk else MaterialTheme.colors.unimportantText)
            }
            var confirmDelete by remember { mutableStateOf(false) }
            net.lifeupapp.app.ui.component.EditActions(
                stringResource(Res.string.desk_editing), stringResource(Res.string.feelings_delete),
                onEdit, { confirmDelete = true }
            )
            if (confirmDelete) {
                net.lifeupapp.app.ui.DeferCloudRefresh()
                net.lifeupapp.app.ui.component.ConfirmDialog(
                    title = stringResource(Res.string.feelings_delete),
                    message = stringResource(Res.string.confirm_delete),
                    onDismiss = { confirmDelete = false },
                    onConfirm = {
                        onDeleteClicked()
                        confirmDelete = false
                    }
                )
            }
        }
        if (item.content.isNotBlank()) {
            SelectionContainer {
                ClickableTextWithUrl(item.content, modifier = Modifier.padding(top = AppDimens.space4),
                    style = MaterialTheme.typography.body1.copy(color = MaterialTheme.colors.important))
            }
        }
        if (item.attachments.isNotEmpty()) {
            val listState = rememberLazyListState()
            LazyRow(state = listState) {
                itemsIndexed(item.attachments) { index, attachment ->
                    key(attachment) { AsyncImage(
                        condition = attachment.isNotBlank(),
                        load = { loadImageBitmap(ApiServiceImpl.getIconUrl(attachment)) },
                        painterFor = { remember(it) { BitmapPainter(it) } },
                        contentDescription = stringResource(Res.string.feelings_input_attachment_desc, index + 1),
                        modifier = Modifier
                            .padding(end = AppDimens.space8, top = AppDimens.space8)
                            .size(156.dp)
                            .clip(RoundedCornerShape(AppDimens.radiusCard))
                            .clickable { onAttachmentClicked(attachment) },
                        onError = {
                            Image(
                                painter = painterResource(Res.drawable.ic_pic_loading_cir),
                                contentDescription = stringResource(Res.string.feelings_input_attachment_desc, index + 1),
                                modifier = Modifier.size(156.dp)
                            )
                        }
                    ) }
                }
            }
            HorizontalScrollbar(
                modifier = Modifier.align(Alignment.CenterHorizontally),
                adapter = rememberScrollbarAdapter(scrollState = listState)
            )
        }
    }
}
