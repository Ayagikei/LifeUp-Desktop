package net.lifeupapp.app.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.ui.platform.LocalDensity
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
internal fun DesktopPage(
    modifier: Modifier = Modifier, categories: CategoryPicker? = null,
    content: @Composable (hasRail: Boolean) -> Unit,
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val hasRail = categories != null && categories.options.size > 1 && maxWidth >= 1020.dp * scale
        val rail = if (hasRail) (maxWidth * .16f).coerceIn(170.dp * scale, 232.dp * scale) else 0.dp
        val width = maxWidth - rail
        val gutter = when {
            width >= 1050.dp -> 36.dp
            width >= 650.dp -> 28.dp
            width >= 420.dp -> 18.dp
            else -> 12.dp
        }
        Row(Modifier.fillMaxSize()) {
            if (hasRail) CategoryRail(requireNotNull(categories), Modifier.width(rail))
            CompositionLocalProvider(LocalGutter provides gutter) {
                Box(Modifier.weight(1f).fillMaxSize()) { content(hasRail) }
            }
        }
    }
}

@Composable
internal fun PageScaffold(
    modifier: Modifier = Modifier,
    title: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    pageState: PageState? = null,
    emptyText: String = "",
    views: (@Composable () -> Unit)? = null,
    categories: CategoryPicker? = null,
    content: @Composable () -> Unit,
) {
    DesktopPage(modifier, categories) { hasRail ->
        Column(Modifier.background(MaterialTheme.colors.background).fillMaxSize()) {
            PageHeader(title = { if (categories != null) CategoryMenuTitle(categories, hasRail) else title() }, actions = actions, views = views)
            Box(Modifier.weight(1f).fillMaxSize()) {
                if (pageState != null) {
                    StateLayout(pageState, Modifier.fillMaxSize(), emptyText, content)
                } else content()
            }
        }
    }
}
