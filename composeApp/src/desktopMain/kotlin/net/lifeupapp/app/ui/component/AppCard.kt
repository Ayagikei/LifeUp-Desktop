package net.lifeupapp.app.ui.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.*
import androidx.compose.runtime.*
import androidx.compose.ui.input.pointer.*
import net.lifeupapp.app.ui.theme.LocalAppPalette
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Divider
import androidx.compose.material.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import net.lifeupapp.app.ui.theme.AppDimens
import androidx.compose.ui.unit.Dp

data class CardGroup(val first: Boolean, val last: Boolean, val dividerInset: Dp = AppDimens.space16)

@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(AppDimens.space16),
    group: CardGroup? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val focused by source.collectIsFocusedAsState()
    val palette = LocalAppPalette.current
    val top = if (group?.first != false) AppDimens.radiusCard else 0.dp
    val bottom = if (group?.last != false) AppDimens.radiusCard else 0.dp
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(top, top, bottom, bottom),
        color = if (hovered || focused) palette.hover else palette.page,
        border = when {
            focused -> BorderStroke(2.dp, palette.accentInk)
            group == null -> BorderStroke(1.dp, palette.border)
            else -> null
        },
        elevation = 0.dp
    ) {
        val click = if (onClick != null) Modifier.pointerHoverIcon(PointerIcon.Hand)
            .clickable(interactionSource = source, indication = null, onClick = onClick) else Modifier
        if (group?.first == false) {
            Column(click) {
                Divider(Modifier.padding(start = group.dividerInset, end = AppDimens.space16), color = palette.border)
                Column(Modifier.padding(contentPadding), content = content)
            }
        } else Column(click.padding(contentPadding), content = content)
    }
}
