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
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import net.lifeupapp.app.ui.page.list.rememberScrollbarAdapter
import net.lifeupapp.app.ui.theme.AppDimens

@Composable
fun AppList(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(start = pageGutter, end = pageGutter, bottom = 28.dp, top = 4.dp),
    onNearEnd: (() -> Unit)? = null,
    listState: androidx.compose.foundation.lazy.LazyListState = rememberLazyListState(),
    spacing: Dp = AppDimens.space12,
    content: LazyListScope.() -> Unit,
) {
    Box(modifier.fillMaxSize()) {
        val nearEnd = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index?.let { index ->
            index >= listState.layoutInfo.totalItemsCount - 3 && listState.layoutInfo.totalItemsCount > 0
        } == true
        androidx.compose.runtime.LaunchedEffect(nearEnd, listState.layoutInfo.totalItemsCount) {
            if (nearEnd) onNearEnd?.invoke()
        }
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
