package net.lifeupapp.app.ui.component

import net.lifeupapp.app.ui.theme.LocalAppPalette
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import net.lifeupapp.app.ui.theme.AppDimens

@Composable
fun MetaChip(
    text: String,
    color: Color = LocalAppPalette.current.accentInk,
    modifier: Modifier = Modifier,
    leading: @Composable (RowScope.() -> Unit)? = null,
) {
    Surface(
        modifier = modifier,
        color = color.copy(alpha = 0.12f),
        shape = RoundedCornerShape(AppDimens.radiusChip),
        elevation = 0.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            leading?.invoke(this)
            Text(text = text, style = MaterialTheme.typography.caption, color = color)
        }
    }
}
