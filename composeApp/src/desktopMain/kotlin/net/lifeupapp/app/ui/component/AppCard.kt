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
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import net.lifeupapp.app.ui.theme.AppDimens
import net.lifeupapp.app.ui.theme.cardBorder

@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(AppDimens.space16),
    content: @Composable ColumnScope.() -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val focused by source.collectIsFocusedAsState()
    val palette = LocalAppPalette.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(AppDimens.radiusCard),
        color = if (hovered || focused) palette.hover else palette.page,
        border = if (focused) BorderStroke(2.dp, palette.accentInk) else BorderStroke(1.dp, palette.border),
        elevation = 0.dp
    ) {
        Column(
            modifier = Modifier
                .then(if (onClick != null) Modifier.pointerHoverIcon(PointerIcon.Hand).clickable(interactionSource = source, indication = null, onClick = onClick) else Modifier)
                .padding(contentPadding),
            content = content
        )
    }
}
