package net.lifeupapp.app.ui.component

import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import lifeupdesktop.composeapp.generated.resources.Res
import lifeupdesktop.composeapp.generated.resources.desk_loading
import lifeupdesktop.composeapp.generated.resources.desk_retry
import lifeupdesktop.composeapp.generated.resources.link_read_failed
import lifeupdesktop.composeapp.generated.resources.load_more
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import net.lifeupapp.app.ui.page.list.rememberScrollbarAdapter
import net.lifeupapp.app.ui.theme.AppDimens

@Composable
fun AppList(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(start = pageGutter, end = pageGutter, bottom = 28.dp, top = 4.dp),
    listState: LazyListState = rememberLazyListState(),
    spacing: Dp = AppDimens.space12,
    content: LazyListScope.() -> Unit,
) {
    Box(modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(spacing),
            modifier = Modifier.fillMaxSize(),
            content = content
        )
        VerticalScrollbar(
            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
            adapter = rememberScrollbarAdapter(scrollState = listState)
        )
        ScrollEdgeFade(
            showTop = listState.canScrollBackward,
            showBottom = listState.canScrollForward,
            color = androidx.compose.material.MaterialTheme.colors.background
        )
    }
}

@Composable
internal fun PagedAppList(
    listState: LazyListState,
    hasMore: Boolean,
    loading: Boolean,
    onLoadMore: () -> Unit,
    failed: Boolean = false,
    enabled: Boolean = true,
    autoLoad: Boolean = true,
    spacing: Dp = AppDimens.space12,
    moreLabel: String = stringResource(Res.string.load_more),
    content: LazyListScope.() -> Unit,
) {
    val canLoad = hasMore && !loading && enabled
    val load by rememberUpdatedState(if (canLoad && autoLoad && !failed) onLoadMore else null)
    LaunchedEffect(listState) {
        // A shorter filter result or a new footer is not a scroll. Observe movement, not item count.
        var index = listState.firstVisibleItemIndex
        var offset = listState.firstVisibleItemScrollOffset
        var requestedAt = -1
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .collect { (nextIndex, nextOffset) ->
                val forward = nextIndex > index || nextIndex == index && nextOffset > offset
                index = nextIndex
                offset = nextOffset
                val info = listState.layoutInfo
                val last = info.visibleItemsInfo.lastOrNull()?.index ?: return@collect
                // The footer follows the last two data rows.
                if (last < info.totalItemsCount - 3) {
                    requestedAt = -1
                } else if (forward && requestedAt != info.totalItemsCount) {
                    val request = load ?: return@collect
                    requestedAt = info.totalItemsCount
                    request()
                }
            }
    }
    AppList(listState = listState, spacing = spacing) {
        content()
        if (hasMore) item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DeskTextButton(onLoadMore, enabled = canLoad) {
                    Text(when {
                        loading -> stringResource(Res.string.desk_loading)
                        failed -> stringResource(Res.string.desk_retry)
                        else -> moreLabel
                    })
                }
                if (failed && !loading) {
                    Text(stringResource(Res.string.link_read_failed), color = MaterialTheme.colors.error)
                }
            }
        }
    }
}

@Composable
internal fun PagedRefresh(
    listState: LazyListState, label: String, onRefresh: () -> Unit, enabled: Boolean = true,
) {
    HeaderRefresh(label, {
        listState.requestScrollToItem(0)
        onRefresh()
    }, enabled)
}

@Composable
internal fun AdaptiveList(
    columnWidth: Dp = 374.dp,
    content: LazyListScope.(Int) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val room = maxWidth - pageGutter * 2 - AppDimens.space12
        val columns = if (room >= columnWidth * 2 * LocalDensity.current.fontScale) 2 else 1
        AppList { content(columns) }
    }
}

internal fun <T> LazyListScope.cardRows(entries: List<T>, columns: Int, card: @Composable (T) -> Unit) {
    items((entries.size + columns - 1) / columns) { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppDimens.space12)) {
            repeat(columns) { column ->
                val index = row * columns + column
                if (index < entries.size) Box(Modifier.weight(1f)) { card(entries[index]) }
                else Spacer(Modifier.weight(1f))
            }
        }
    }
}
