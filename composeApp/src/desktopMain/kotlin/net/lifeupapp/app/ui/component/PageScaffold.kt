package net.lifeupapp.app.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.unit.*
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.Modifier
import net.lifeupapp.app.ui.view.PageState
import net.lifeupapp.app.ui.view.StateLayout

private val LocalGutter = staticCompositionLocalOf { 28.dp }
val pageGutter: Dp @Composable get() = LocalGutter.current

@Composable
internal fun DesktopPage(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val gutter = when {
            maxWidth >= 1050.dp -> 36.dp
            maxWidth >= 650.dp -> 28.dp
            maxWidth >= 420.dp -> 18.dp
            else -> 12.dp
        }
        CompositionLocalProvider(LocalGutter provides gutter, content = content)
    }
}

@Composable
fun PageScaffold(
    modifier: Modifier = Modifier,
    title: @Composable () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    pageState: PageState? = null,
    emptyText: String = "",
    content: @Composable () -> Unit,
) {
    DesktopPage(modifier) {
        Column(Modifier.background(MaterialTheme.colors.background).fillMaxSize()) {
            PageHeader(title = title, actions = actions)
            Box(Modifier.weight(1f).fillMaxSize()) {
                if (pageState != null) {
                    StateLayout(pageState, Modifier.fillMaxSize(), emptyText, content)
                } else content()
            }
        }
    }
}
