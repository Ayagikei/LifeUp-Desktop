package net.lifeupapp.app.ui.component

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.MaterialTheme
import androidx.compose.material.ProvideTextStyle
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.dp
import net.lifeupapp.app.ui.theme.AppDimens
import net.lifeupapp.app.ui.theme.LocalAppPalette

@Composable
internal fun HeadingSpace(content: @Composable BoxScope.() -> Unit) {
    Box(
        Modifier.fillMaxWidth().padding(top = AppDimens.pageTitleTop, bottom = AppDimens.pageTitleBottom)
            .heightIn(min = AppDimens.pageTitleHeight),
        contentAlignment = Alignment.CenterStart,
        content = content,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PageHeader(
    title: @Composable () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    views: (@Composable () -> Unit)? = null,
) {
    HeadingSpace {
        Layout(
            modifier = Modifier.fillMaxWidth().padding(horizontal = pageGutter),
            content = {
                Box { ProvideTextStyle(MaterialTheme.typography.h5, title) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(AppDimens.space4)) { actions() }
                Box { views?.invoke() }
            },
        ) { children, constraints ->
            // Measure real labels, including user-defined list names and the current font scale.
            val width = constraints.maxWidth
            val loose = constraints.copy(minWidth = 0, minHeight = 0)
            val heading = children[0].measure(loose)
            val buttons = children[1].measure(loose)
            val tabs = children[2].measure(loose)
            val gap = AppDimens.space16.roundToPx()
            val lineGap = AppDimens.space8.roundToPx()
            val stackActions = buttons.width > 0 && heading.width + gap + buttons.width > width
            val available = if (stackActions || buttons.width == 0) width else width - buttons.width - gap
            val tabX = heading.width + AppDimens.space24.roundToPx()
            val inline = tabs.width > 0 && tabX + tabs.width <= available
            val wrapTabs = tabs.width > 0 && !inline
            val first = maxOf(heading.height, if (stackActions) 0 else buttons.height, if (inline) tabs.height else 0)
            val second = if (wrapTabs) lineGap + tabs.height else 0
            val height = first + second + if (stackActions) lineGap + buttons.height else 0
            layout(width, height) {
                heading.placeRelative(0, (first - heading.height) / 2)
                tabs.placeRelative(if (inline) tabX else 0, if (wrapTabs) first + lineGap else (first - tabs.height) / 2)
                buttons.placeRelative(width - buttons.width,
                    if (stackActions) height - buttons.height else (first - buttons.height) / 2)
            }
        }
    }
}

@Composable
internal fun HeaderAdd(label: String, onClick: () -> Unit, enabled: Boolean = true) {
    DeskButton(onClick, enabled = enabled) {
        Glyph(Mark.Plus, weight = 2.1f)
        Text(label)
    }
}

@Composable
internal fun HeaderRefresh(label: String, onClick: () -> Unit, enabled: Boolean = true) {
    HeaderIcon(Mark.Refresh, label, enabled, onClick)
}

@Composable
internal fun HeaderIcon(mark: Mark, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    ActionTooltip(label) {
        DeskIconButton(onClick, enabled = enabled) { Glyph(mark, label) }
    }
}

@Composable
internal fun RowActionIcon(mark: Mark, label: String, tone: Color, enabled: Boolean, onClick: () -> Unit) {
    val ink = if (enabled) tone else LocalAppPalette.current.muted
    ActionTooltip(label) {
        val background = ink.copy(alpha = if (enabled) .12f else .05f)
        DeskIconButton(onClick, Modifier.background(background, MaterialTheme.shapes.small), enabled) {
            Glyph(mark, label, tint = if (enabled) ink else ink.copy(.6f), weight = 2.1f)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ActionTooltip(label: String, content: @Composable () -> Unit) {
    val colors = LocalAppPalette.current
    TooltipArea(tooltip = {
        Surface(shape = MaterialTheme.shapes.small, color = colors.ink, contentColor = colors.page) {
            Text(label, Modifier.padding(horizontal = AppDimens.space12, vertical = AppDimens.space4),
                style = MaterialTheme.typography.caption)
        }
    }, content = content)
}
