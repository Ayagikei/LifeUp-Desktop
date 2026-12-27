package net.lifeupapp.app.ui.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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

@Composable
fun NamePicker(
    options: List<PickerOption>,
    selectedId: Long?,
    onSelect: (Long?) -> Unit,
    modifier: Modifier = Modifier,
    allowClear: Boolean = true,
) {
    var query by remember { mutableStateOf("") }
    var expanded by remember { mutableStateOf(false) }
    val current = options.find { it.id == selectedId }
    val filtered = remember(options, query) {
        options.distinctBy { it.id }.filter { it.name.contains(query.trim(), ignoreCase = true) }
    }
    val focus = remember { FocusRequester() }
    fun pick(id: Long?) {
        query = ""
        expanded = false
        onSelect(id)
    }
    Column(modifier.fillMaxWidth().onPreviewKeyEvent {
        if (expanded && it.key == Key.Escape && it.type == KeyEventType.KeyDown) {
            expanded = false
            query = ""
            true
        } else false
    }, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            DeskOutline(onClick = { query = ""; expanded = !expanded }, modifier = Modifier.weight(1f)) {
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
            LaunchedEffect(Unit) { focus.requestFocus() }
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
                    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 200.dp)) {
                        items(filtered, key = { it.id }) { option ->
                            val interaction = remember { MutableInteractionSource() }
                            val hovered by interaction.collectIsHoveredAsState()
                            val focused by interaction.collectIsFocusedAsState()
                            val colors = LocalAppPalette.current
                            Row(Modifier.fillMaxWidth()
                                .background(if (hovered || focused || selectedId == option.id) colors.hover else colors.page)
                                .pointerHoverIcon(PointerIcon.Hand)
                                .clickable(interactionSource = interaction, indication = null) { pick(option.id) }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(option.name, Modifier.weight(1f))
                                if (option.id == selectedId) Icon(Icons.Default.Check, null, tint = LocalAppPalette.current.accentInk)
                            }
                        }
                    }
                }
            }
        }
    }
}
