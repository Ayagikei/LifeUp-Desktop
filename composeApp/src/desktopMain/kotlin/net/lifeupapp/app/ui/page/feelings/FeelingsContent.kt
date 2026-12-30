package net.lifeupapp.app.ui.page.feelings

import net.lifeupapp.app.ui.view.ClickableTextWithUrl

import net.lifeupapp.app.ui.component.HeaderAdd
import net.lifeupapp.app.ui.component.HeaderRefresh
import net.lifeupapp.app.ui.component.DeskOutline
import net.lifeupapp.app.ui.component.DeskTextButton
import net.lifeupapp.app.ui.component.DeskIconButton
import androidx.compose.foundation.HorizontalScrollbar
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.lerp
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.Icon
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import net.lifeupapp.app.ui.component.PageSearch
import net.lifeupapp.app.ui.component.SegmentedChoice
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.datasource.ApiServiceImpl
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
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
import net.lifeupapp.app.ui.component.CardGroup
import net.lifeupapp.app.ui.component.AppList
import net.lifeupapp.app.ui.component.PageScaffold
import net.lifeupapp.app.ui.page.list.rememberScrollbarAdapter
import net.lifeupapp.app.ui.text.StringText
import net.lifeupapp.app.ui.theme.AppDimens
import net.lifeupapp.app.ui.theme.LocalAppPalette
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
    val timeFormat = remember { DateTimeFormatter.ofPattern("HH:mm") }
    PageScaffold(
        modifier = modifier,
        title = { Text(StringText.module_feelings) },
        views = {
            SegmentedChoice(listOf(stringResource(Res.string.desk_all), stringResource(Res.string.desk_fav)),
                if (favorites) 1 else 0, { favorites = it == 1 }, inHeader = true)
        },
        actions = {
            DeskTextButton(onExportClicked) { Icon(vectorResource(Res.drawable.download_24px), null, Modifier.size(18.dp)); Text(stringResource(Res.string.desk_export)) }
            HeaderRefresh(stringResource(Res.string.desk_refresh), onRefreshClick)
            HeaderAdd(stringResource(Res.string.feelings_input_dialog_title), onAddClicked)
        },
        pageState = pageState,
        emptyText = stringResource(Res.string.empty_feelings)
    ) {
        Column {
            PageSearch(query, { query = it }, stringResource(Res.string.utilityui_find))
            AppList(onNearEnd = onLoadMore, listState = listState, spacing = 0.dp) {
                if (visible.isEmpty() && !hasMore) item {
                    Text(stringResource(Res.string.desk_no_match), color = MaterialTheme.colors.unimportantText)
                }
                itemsIndexed(visible, key = { index, item -> item.id ?: "anonymous-$index" }) { index, item ->
                    val time = Instant.ofEpochMilli(item.time).atZone(zone)
                    fun dayAt(i: Int) = visible.getOrNull(i)?.let { Instant.ofEpochMilli(it.time).atZone(zone).toLocalDate() }
                    val day = time.toLocalDate()
                    val edit = { onItemClicked(item.id ?: 0L) }
                    JournalEntry(day, dayAt(index - 1) != day, dayAt(index + 1) != day, edit) {
                        FeelingRow(
                            item, timeFormat.format(time), edit, onAttachmentClicked,
                            onFavoriteClicked = { item.id?.let(onFavoriteClicked) },
                            onDeleteClicked = { item.id?.let(onDeleteClicked) },
                        )
                    }
                }
                if (hasMore) {
                    item { DeskOutline(onClick = onLoadMore, modifier = Modifier.padding(top = AppDimens.space12)) { Text(stringResource(Res.string.load_more)) } }
                }
            }
        }
    }
}

@Composable
private fun JournalEntry(
    day: LocalDate, first: Boolean, last: Boolean, edit: () -> Unit, content: @Composable ColumnScope.() -> Unit,
) {
    val scale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth().padding(bottom = if (last) AppDimens.space16 else 0.dp)) {
        val inline = maxWidth >= 560.dp * scale
        Column {
            if (first && !inline) JournalDate(day, inline = false)
            Row(Modifier.fillMaxWidth()) {
                if (inline) Box(Modifier.width(112.dp * scale).padding(top = AppDimens.space12)) {
                    if (first) JournalDate(day, inline = true)
                }
                AppCard(onClick = edit, group = CardGroup(first, last),
                    contentPadding = PaddingValues(start = AppDimens.space16, end = AppDimens.space12,
                        top = AppDimens.space8, bottom = AppDimens.space16),
                    content = content)
            }
        }
    }
}

@Composable
private fun JournalDate(day: LocalDate, inline: Boolean) {
    val palette = LocalAppPalette.current
    val locale = Locale.getDefault()
    val month = remember(locale) { DateTimeFormatter.ofPattern(if (locale.language == "zh") "yyyy年M月" else "MMM yyyy", locale) }
    val number = day.dayOfMonth.toString().padStart(2, '0')
    val weekday = day.dayOfWeek.getDisplayName(TextStyle.SHORT, locale)
    if (inline) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space8)) {
                Text(number, style = MaterialTheme.typography.h5, color = palette.ink)
                Text(weekday, style = MaterialTheme.typography.body2, color = palette.accentInk)
            }
            Text(month.format(day), style = MaterialTheme.typography.caption, color = palette.muted)
        }
    } else {
        Text(DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.FULL).format(day),
            Modifier.padding(bottom = AppDimens.space4), style = MaterialTheme.typography.subtitle2, color = palette.muted)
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
                if (item.title.isNotBlank()) ClickableTextWithUrl(item.title, modifier = Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.subtitle1.copy(fontWeight = FontWeight.SemiBold, color = LocalAppPalette.current.ink))
                Text(time, style = MaterialTheme.typography.caption, color = MaterialTheme.colors.unimportantText)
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
                    style = MaterialTheme.typography.body1.copy(
                        color = lerp(LocalAppPalette.current.ink, LocalAppPalette.current.muted, .38f)))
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
