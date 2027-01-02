package net.lifeupapp.app.ui.component

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.*
import net.lifeupapp.app.ui.theme.LocalAppPalette
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.*
import androidx.compose.ui.unit.dp
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.ui.theme.accentSoft
import org.jetbrains.compose.resources.stringResource

// Keep tags in ordinary text so Android, search, backups and Markdown all see the same content.
internal object NoteTags {
    private val token = Regex("""(?<!\S)#([\p{L}\p{N}\p{M}_-]+)(?=\s|$)""")
    fun read(text: String) = token.findAll(text).map { it.groupValues[1] }.distinct().toList()
    fun valid(name: String) = name.isNotEmpty() && token.matches("#$name")

    fun change(text: String, from: String?, to: String): String {
        if (to.isNotEmpty() && !valid(to)) return text
        if (from == null) {
            if (to.isEmpty() || to in read(text)) return text
            val gap = if (text.isEmpty() || text.last().isWhitespace()) "" else " "
            return "$text$gap#$to"
        }
        return token.replace(text) { match ->
            if (match.groupValues[1] != from) match.value else if (to.isEmpty()) "" else "#$to"
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TagEditor(
    text: String, onTextChange: (String) -> Unit, modifier: Modifier = Modifier,
    onPendingChange: ((Boolean) -> Unit)? = null
) {
    val tags = remember(text) { NoteTags.read(text) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var draft by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val palette = LocalAppPalette.current
    val name = draft.trim().removePrefix("#")
    if (onPendingChange != null) SideEffect {
        onPendingChange(if (editing == null) draft.isNotBlank() else name != editing)
    }
    val duplicate = name != editing && name in tags
    val ready = NoteTags.valid(name) && !duplicate && (editing == null || editing in tags)
    fun clear() { draft = ""; editing = null }
    fun apply() {
        if (!ready) return
        onTextChange(NoteTags.change(text, editing, name))
        clear()
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(Res.string.desk_ui_tags), style = MaterialTheme.typography.caption, color = palette.muted)
        if (tags.isNotEmpty())
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            tags.forEach { tag ->
                Surface(
                    color = if (editing == tag) palette.accent else palette.accentSoft,
                    contentColor = if (editing == tag) palette.onAccent else palette.accentInk,
                    shape = RoundedCornerShape(8.dp), modifier = Modifier.padding(bottom = 2.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("#$tag", Modifier.pointerHoverIcon(PointerIcon.Hand).clickable {
                            editing = tag
                            draft = tag
                            focus.requestFocus()
                        }.padding(start = 10.dp, top = 6.dp, bottom = 6.dp, end = 3.dp),
                            style = MaterialTheme.typography.body2)
                        val ink = LocalContentColor.current
                        DeskIconButton(onClick = {
                            onTextChange(NoteTags.change(text, tag, ""))
                            if (editing == tag) clear()
                        }, modifier = Modifier.size(30.dp)) {
                            Glyph(Mark.Close, stringResource(Res.string.desk_remove_tag, tag), Modifier.size(14.dp), ink)
                        }
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DeskField(draft, { draft = it }, Modifier.weight(1f).focusRequester(focus).onPreviewKeyEvent {
                when {
                    it.key == Key.Enter && it.type == KeyEventType.KeyDown && ready -> { apply(); true }
                    it.key == Key.Escape && it.type == KeyEventType.KeyDown && (draft.isNotBlank() || editing != null) -> { clear(); true }
                    else -> false
                }
            }, singleLine = true, isError = draft.isNotEmpty() && !ready,
                leadingIcon = { Glyph(Mark.Tag, stringResource(Res.string.desk_ui_tags), Modifier.size(16.dp)) },
                placeholder = { Text(stringResource(if (editing == null) Res.string.desk_tag else Res.string.desk_edit_tag)) })
            DeskOutline(onClick = { apply() }, enabled = ready) {
                Text(stringResource(if (editing == null) Res.string.desk_add else Res.string.desk_apply))
            }
            if (editing != null) {
                DeskIconButton(onClick = { clear() }) { Icon(Icons.Default.Close, stringResource(Res.string.feelings_input_cancel)) }
            }
        }
        if (draft.isNotEmpty() && !ready) Text(
            stringResource(if (duplicate) Res.string.desk_duplicate else Res.string.desk_tag_error),
            style = MaterialTheme.typography.caption, color = MaterialTheme.colors.error
        )
    }
}
