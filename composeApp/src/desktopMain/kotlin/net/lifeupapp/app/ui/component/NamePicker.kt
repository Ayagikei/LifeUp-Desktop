package net.lifeupapp.app.ui.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.lazy.items
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.*
import androidx.compose.ui.input.pointer.*
import net.lifeupapp.app.ui.theme.LocalAppPalette
import androidx.compose.ui.unit.dp
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.ui.theme.unimportantText
import org.jetbrains.compose.resources.stringResource

data class PickerOption(val id: Long, val name: String)

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun NamePicker(
    options: List<PickerOption>,
    selectedId: Long?,
    onSelect: (Long?) -> Unit,
    modifier: Modifier = Modifier,
    allowClear: Boolean = true,
    leading: (@Composable (Long) -> Unit)? = null,
) {
    var query by remember { mutableStateOf("") }
    var expanded by remember { mutableStateOf(false) }
    val current = options.find { it.id == selectedId }
    val filtered = remember(options, query) {
        options.distinctBy { it.id }.filter { it.name.contains(query.trim(), ignoreCase = true) }
    }
    val focus = remember { FocusRequester() }
    val opener = remember { FocusRequester() }
    val region = remember { BringIntoViewRequester() }
    fun close() {
        expanded = false
        query = ""
        opener.requestFocus()
    }
    fun pick(id: Long?) {
        close()
        onSelect(id)
    }
    Column(modifier.fillMaxWidth().bringIntoViewRequester(region).onPreviewKeyEvent {
        if (expanded && it.key == Key.Escape && it.type == KeyEventType.KeyDown) {
            close()
            true
        } else false
    }, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            DeskOutline(onClick = { query = ""; expanded = !expanded }, modifier = Modifier.weight(1f).focusRequester(opener)) {
                if (current != null) leading?.invoke(current.id)
                Text(current?.name ?: stringResource(Res.string.desk_choose), Modifier.weight(1f),
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Glyph(if (expanded) Mark.Up else Mark.Down)
            }
            if (allowClear && selectedId != null) {
                DeskIconButton(onClick = { pick(null) }) {
                    Icon(Icons.Default.Close, stringResource(Res.string.desk_clear))
                }
            }
        }
        if (expanded) {
            LaunchedEffect(Unit) {
                focus.requestFocus()
                withFrameNanos { }
                region.bringIntoView()
            }
            DeskField(query, { query = it }, Modifier.fillMaxWidth().focusRequester(focus).onPreviewKeyEvent {
                if (it.type == KeyEventType.KeyDown && it.key == Key.Enter && filtered.size == 1) {
                    pick(filtered.single().id)
                    true
                } else false
            }, singleLine = true, leadingIcon = { Glyph(Mark.Search) },
                placeholder = { Text(stringResource(Res.string.search_hint)) })
            if (filtered.isEmpty()) {
                Text(stringResource(Res.string.desk_no_match), Modifier.padding(8.dp),
                    color = MaterialTheme.colors.unimportantText)
            } else {
                key(query) {
                    PickerList {
                        items(filtered, key = { it.id }) { option ->
                            val interaction = remember { MutableInteractionSource() }
                            val hovered by interaction.collectIsHoveredAsState()
                            val focused by interaction.collectIsFocusedAsState()
                            val colors = LocalAppPalette.current
                            Row(Modifier.fillMaxWidth()
                                .background(if (hovered || focused || selectedId == option.id) colors.hover else colors.page)
                                .pointerHoverIcon(PointerIcon.Hand)
                                .clickable(interactionSource = interaction, indication = null) { pick(option.id) }.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                leading?.invoke(option.id)
                                Text(option.name, Modifier.weight(1f), style = MaterialTheme.typography.body2)
                                if (option.id == selectedId) Icon(Icons.Default.Check, null, tint = LocalAppPalette.current.accentInk)
                            }
                        }
                    }
                }
            }
        }
    }
}
