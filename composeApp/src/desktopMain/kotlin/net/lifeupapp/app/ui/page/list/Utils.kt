@file:JvmName("Utils")

package net.lifeupapp.app.ui.page.list

import net.lifeupapp.app.ui.component.DeskIconButton
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter as composeScrollbarAdapter
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindow
import androidx.compose.ui.window.DialogWindowScope
import androidx.compose.ui.window.rememberDialogState

internal val MARGIN_SCROLLBAR: Dp = 8.dp

internal typealias ScrollbarAdapter = androidx.compose.foundation.v2.ScrollbarAdapter

@Composable
internal fun rememberScrollbarAdapter(scrollState: LazyListState): ScrollbarAdapter =
    composeScrollbarAdapter(scrollState)

@Composable
internal fun VerticalScrollbar(
    modifier: Modifier,
    adapter: androidx.compose.foundation.v2.ScrollbarAdapter
) {
    androidx.compose.foundation.VerticalScrollbar(
        modifier = modifier,
        adapter = adapter
    )
}

@Composable
internal fun Dialog(
    title: String,
    onCloseRequest: () -> Unit,
    scrollContent: Boolean = true,
    preferredHeight: Dp? = null,
    content: @Composable () -> Unit
) {
    val bounds = androidx.compose.runtime.remember { java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds }
    val height = preferredHeight?.times(LocalDensity.current.fontScale.coerceAtLeast(1f)) ?: 796.dp
    DialogWindow(
        onCloseRequest = onCloseRequest,
        title = title,
        state = rememberDialogState(width = minOf(712, bounds.width - 40).dp, height = minOf(height, (bounds.height - 48).dp)),
        resizable = true
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colors.background) {
            if (!scrollContent) {
                content()
                return@Surface
            }
            val scroll = rememberScrollState()
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxWidth().verticalScroll(scroll).padding(24.dp)) { content() }
                VerticalScrollbar(Modifier.align(Alignment.CenterEnd).fillMaxHeight(), composeScrollbarAdapter(scroll))
            }
        }
    }
}


@Composable
fun EnhancedLargeDialog(
    onCloseRequest: () -> Unit,
    title: String,
    content: @Composable DialogWindowScope.() -> Unit
) {
    val dialogState = rememberDialogState(
        width = 800.dp,
        height = 600.dp
    )

    DialogWindow(
        onCloseRequest = onCloseRequest,
        state = dialogState,
        title = title,
        resizable = true,
        focusable = true
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colors.background
        ) {
            Column {
                // Custom title bar
                TopAppBar(
                    title = { Text(title) },
                    actions = {
                        DeskIconButton(onClick = onCloseRequest) {
                            Icon(Icons.Default.Close, contentDescription = "Close")
                        }
                    },
                    backgroundColor = MaterialTheme.colors.surface,
                    contentColor = MaterialTheme.colors.onSurface
                )

                // Content area with scrollbar
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    val scrollState = rememberScrollState()
                    val scrollAdapter = composeScrollbarAdapter(scrollState)
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(end = 12.dp) // Make room for scrollbar
                            .verticalScroll(scrollState)
                    ) {
                        Box(modifier = Modifier.padding(16.dp)) {
                            content()
                        }
                    }
                    VerticalScrollbar(
                        modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                        adapter = scrollAdapter
                    )
                }
            }
        }
    }
}
