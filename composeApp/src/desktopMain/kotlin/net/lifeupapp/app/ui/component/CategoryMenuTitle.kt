package net.lifeupapp.app.ui.component

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.ui.theme.AppDimens
import net.lifeupapp.app.ui.theme.LocalAppPalette
import org.jetbrains.compose.resources.stringResource

data class CategoryOption(val id: Long, val name: String)

internal data class CategoryPicker(
    val label: String,
    val selectedId: Long?,
    val options: List<CategoryOption>,
    val enabled: Boolean = true,
    val smartHeading: String? = null,
    val onSelect: (Long) -> Unit,
) {
    fun matching(query: String): List<CategoryOption> {
        val term = query.trim()
        return if (term.isEmpty()) options else options.filter { it.name.contains(term, ignoreCase = true) }
    }
}

@Composable
internal fun CategoryMenuTitle(picker: CategoryPicker, hasRail: Boolean) {
    val palette = LocalAppPalette.current
    if (hasRail || picker.options.size < 2) {
        Text(picker.label, Modifier.widthIn(max = 280.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        return
    }
    var expanded by remember { mutableStateOf(false) }
    val change = stringResource(Res.string.desk_ui_change)
    Box {
        Row(
            Modifier.clip(MaterialTheme.shapes.small)
                .pointerHoverIcon(PointerIcon.Hand)
                .clickable(enabled = picker.enabled, onClickLabel = change) { expanded = true }
                .padding(vertical = 2.dp, horizontal = AppDimens.space4),
            horizontalArrangement = Arrangement.spacedBy(AppDimens.space8),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(picker.label, Modifier.weight(1f, fill = false).widthIn(max = 240.dp),
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(
                Modifier.clip(MaterialTheme.shapes.small).background(palette.page)
                    .border(1.dp, palette.border, MaterialTheme.shapes.small)
                    .padding(horizontal = 6.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Glyph(Mark.List, change, Modifier.size(17.dp), palette.muted)
                Glyph(if (expanded) Mark.Up else Mark.Down, modifier = Modifier.size(15.dp), tint = palette.muted)
            }
        }
        DropdownMenu(expanded && picker.enabled, { expanded = false }, Modifier.width(menuWidth)) {
            CategoryPopup(picker) { expanded = false }
        }
    }
}

private val menuWidth = 292.dp
private const val menuRows = 6

@Composable
private fun CategoryPopup(picker: CategoryPicker, dismiss: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val matches = picker.matching(query)
    fun pick(id: Long) {
        dismiss()
        picker.onSelect(id)
    }
    // Six rows fit in the compact picker. Longer lists get a search field above the scroll area.
    if (picker.options.size > menuRows) {
        Box(Modifier.padding(horizontal = AppDimens.space12, vertical = AppDimens.space8)) {
            CategorySearch(query, { query = it }, matches, ::pick, dismiss)
        }
    }
    if (matches.size > menuRows) {
        // Desktop menus query intrinsic size. Only embed a lazy list with a bounded viewport.
        CategoryOptions(picker, matches, rememberLazyListState(), Modifier.size(menuWidth, 280.dp), true, ::pick)
    } else {
        Column(Modifier.padding(horizontal = AppDimens.space8).selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(AppDimens.space4)) {
            if (matches.isEmpty()) NoCategoriesFound()
            matches.forEachIndexed { index, option ->
                CategoryHeading(picker, matches, index)
                CategoryEntry(option, picker.selectedId == option.id, picker.enabled, true) { pick(option.id) }
            }
        }
    }
}

@Composable
private fun CategorySearch(
    query: String, change: (String) -> Unit, matches: List<CategoryOption>,
    select: (Long) -> Unit, close: () -> Unit,
) {
    val hint = stringResource(Res.string.desk_ui_find_list)
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    DeskField(
        query, change,
        Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = hint }.onPreviewKeyEvent {
            when {
                it.type != KeyEventType.KeyDown -> false
                it.key == Key.Escape -> { close(); true }
                it.key == Key.Enter && matches.size == 1 -> { select(matches.single().id); true }
                else -> false
            }
        },
        singleLine = true,
        placeholder = { Text(hint, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        trailingIcon = {
            DeskIconButton({ if (query.isEmpty()) close() else change("") }, Modifier.size(28.dp)) {
                Glyph(Mark.Close, stringResource(if (query.isEmpty()) Res.string.cancel else Res.string.desk_ui_clear))
            }
        }
    )
}

@Composable
internal fun CategoryRail(picker: CategoryPicker, modifier: Modifier) {
    val palette = LocalAppPalette.current
    val state = rememberLazyListState()
    var query by remember { mutableStateOf<String?>(null) }
    val matches = picker.matching(query.orEmpty())
    // A local ::pick reference can compare equal across loads and retain the disabled picker.
    val pick: (Long) -> Unit = { id ->
        if (picker.enabled) {
            query = null
            picker.onSelect(id)
        }
    }
    Row(modifier.fillMaxHeight().background(palette.sidebar)) {
        Column(Modifier.weight(1f)) {
            HeadingSpace {
                if (query != null) {
                    Box(Modifier.padding(horizontal = AppDimens.space12)) {
                        CategorySearch(query.orEmpty(), { query = it }, matches, pick) { query = null }
                    }
                } else Row(
                    Modifier.fillMaxWidth().padding(start = AppDimens.space24, end = AppDimens.space12),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(Res.string.desk_ui_list), Modifier.weight(1f),
                        style = MaterialTheme.typography.subtitle1, color = palette.muted)
                    if (state.canScrollForward || state.canScrollBackward) {
                        HeaderIcon(Mark.Search, stringResource(Res.string.desk_ui_find_list), picker.enabled) { query = "" }
                    }
                }
            }
            CategoryOptions(picker, matches, state, Modifier.fillMaxSize(), query != null, pick)
        }
        Box(Modifier.width(1.dp).fillMaxHeight().background(palette.border))
    }
}

@Composable
private fun CategoryOptions(
    picker: CategoryPicker, options: List<CategoryOption>, state: LazyListState,
    modifier: Modifier, showFullName: Boolean, pick: (Long) -> Unit,
) {
    val palette = LocalAppPalette.current
    val selected = options.indexOfFirst { it.id == picker.selectedId }
    LaunchedEffect(selected, options) {
        val target = selected.coerceAtLeast(0)
        if (options.isNotEmpty() && state.layoutInfo.visibleItemsInfo.none { it.index == target }) state.scrollToItem(target)
    }
    Box(modifier) {
        LazyColumn(Modifier.fillMaxWidth().selectableGroup(), state = state,
            contentPadding = PaddingValues(start = AppDimens.space12, end = AppDimens.space12, bottom = AppDimens.space8),
            verticalArrangement = Arrangement.spacedBy(AppDimens.space4)) {
            if (options.isEmpty()) item { NoCategoriesFound() }
            itemsIndexed(options) { index, option ->
                CategoryHeading(picker, options, index)
                if (picker.smartHeading == null && index > 0 && option.id >= 0 && options[index - 1].id < 0) {
                    Divider(Modifier.padding(horizontal = AppDimens.space12, vertical = AppDimens.space8), color = palette.border)
                }
                CategoryEntry(option, index == selected, picker.enabled, showFullName) { pick(option.id) }
            }
        }
        if (state.canScrollForward || state.canScrollBackward) Box(Modifier.matchParentSize()) {
            VerticalScrollbar(rememberScrollbarAdapter(state), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
        }
    }
}

@Composable
private fun CategoryHeading(picker: CategoryPicker, options: List<CategoryOption>, index: Int) {
    val heading = picker.smartHeading ?: return
    val smart = options[index].id < 0
    if (index > 0 && (options[index - 1].id < 0) == smart) return
    Text(if (smart) heading else stringResource(Res.string.lists_regular),
        Modifier.padding(horizontal = AppDimens.space12, vertical = AppDimens.space8),
        style = MaterialTheme.typography.caption, color = LocalAppPalette.current.muted)
}

@Composable
private fun NoCategoriesFound() {
    Text(stringResource(Res.string.desk_no_match), Modifier.padding(AppDimens.space12),
        style = MaterialTheme.typography.body2, color = LocalAppPalette.current.muted)
}

@Composable
private fun CategoryEntry(
    item: CategoryOption, selected: Boolean, enabled: Boolean, showFullName: Boolean, select: () -> Unit,
) {
    val palette = LocalAppPalette.current
    val source = remember { MutableInteractionSource() }
    val hover by source.collectIsHoveredAsState()
    val focus by source.collectIsFocusedAsState()
    val shape = MaterialTheme.shapes.small
    val bg = when {
        selected -> palette.accentSoft
        hover || focus -> palette.hover
        else -> Color.Transparent
    }
    Row(
        Modifier.fillMaxWidth().clip(shape).background(bg)
            .then(if (focus) Modifier.border(2.dp, palette.accentInk, shape) else Modifier)
            .pointerHoverIcon(PointerIcon.Hand)
            .selectable(selected, source, null, enabled = enabled, onClick = select)
            .heightIn(min = AppDimens.controlHeight).padding(horizontal = AppDimens.space12, vertical = AppDimens.space4),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space8)
    ) {
        val icon = when {
            item.id == -1L -> Mark.List
            item.id < 0 -> Mark.Calendar
            else -> Mark.Tag
        }
        Glyph(icon, tint = if (selected) palette.accentInk else palette.muted, modifier = Modifier.size(16.dp))
        if (showFullName) {
            Text(item.name, Modifier.weight(1f), color = if (selected) palette.accentInk else palette.ink,
                style = if (selected) MaterialTheme.typography.subtitle2 else MaterialTheme.typography.body2)
            if (selected) Glyph(Mark.Check, tint = palette.accentInk)
        } else PickerName(item.name, Modifier.weight(1f), selected = selected)
    }
}
