package net.lifeupapp.app.ui.component

import androidx.compose.foundation.clickable
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.*
import androidx.compose.material.MaterialTheme
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.draw.clip
import net.lifeupapp.app.ui.theme.LocalAppPalette
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.DropdownMenu
import androidx.compose.material.DropdownMenuItem
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

data class CategoryOption(
    val id: Long,
    val name: String,
)

@Composable
fun CategoryMenuTitle(
    label: String,
    expanded: Boolean,
    options: List<CategoryOption>,
    onExpand: () -> Unit,
    onDismiss: () -> Unit,
    onSelect: (Long) -> Unit,
    selectedId: Long?,
) {
    Box {
        Row(
            modifier = Modifier.clip(MaterialTheme.shapes.small).pointerHoverIcon(PointerIcon.Hand).clickable(onClick = onExpand).padding(vertical = 3.dp, horizontal = 1.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = label, modifier = Modifier.weight(1f, fill = false).widthIn(max = 280.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.width(8.dp))
            Glyph(if (expanded) Mark.Up else Mark.Down, modifier = Modifier.size(18.dp), tint = LocalAppPalette.current.muted)
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = onDismiss,
            modifier = Modifier.widthIn(min = 208.dp, max = 340.dp)
        ) {
            options.forEach { option ->
                DropdownMenuItem(onClick = { onSelect(option.id) }) {
                    Text(option.name, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (selectedId == option.id) Glyph(Mark.Check, tint = LocalAppPalette.current.accentInk)
                }
            }
        }
    }
}
