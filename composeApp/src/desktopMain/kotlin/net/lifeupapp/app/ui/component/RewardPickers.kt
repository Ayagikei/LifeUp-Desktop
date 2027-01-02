@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package net.lifeupapp.app.ui.component

import SkillIcon
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.datasource.data.ShopItem
import net.lifeupapp.app.datasource.data.Skill
import net.lifeupapp.app.ui.page.item.MerchandiseArt
import net.lifeupapp.app.ui.page.list.add.ItemAmount
import net.lifeupapp.app.ui.theme.LocalAppPalette
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun SkillSelector(
    skills: List<Skill>, selected: Set<Long>, original: Set<Long> = emptySet(), onChange: (Set<Long>) -> Unit,
) {
    val catalog = remember(skills) { skills.mapNotNull { skill -> skill.id?.let { it to skill } }.toMap() }
    val ids = remember(catalog, selected, original) { (catalog.keys + original + selected).toList() }
    if (ids.isEmpty()) return
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val textScale = androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtLeast(1f)
        val capacity = ((maxWidth.value + 6f) / (84f * textScale)).toInt().coerceAtLeast(1)
        val rowCount = (ids.size + capacity - 1) / capacity
        val columns = if (ids.size < 4) capacity.coerceAtMost(6) else (ids.size + rowCount - 1) / rowCount
        var query by remember { mutableStateOf("") }
        val filtered = remember(ids, query, catalog) {
            val q = query.trim()
            if (q.isEmpty()) ids else ids.filter { (catalog[it]?.name ?: "#$it").contains(q, true) }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (rowCount > 2 || query.isNotEmpty()) {
                val hint = stringResource(Res.string.desk_picker_search_skills)
                DeskField(query, { query = it }, Modifier.fillMaxWidth().semantics { contentDescription = hint }
                    .onPreviewKeyEvent {
                        when {
                            it.type != KeyEventType.KeyDown || query.isBlank() -> false
                            it.key == Key.Escape -> { query = ""; true }
                            it.key == Key.Enter && filtered.size == 1 -> {
                                onChange(selected + filtered.single())
                                query = ""
                                true
                            }
                            else -> false
                        }
                    }, singleLine = true, leadingIcon = { Glyph(Mark.Search) },
                    placeholder = { Text(hint) }, trailingIcon = if (query.isEmpty()) null else ({
                        DeskIconButton({ query = "" }) { Glyph(Mark.Close, stringResource(Res.string.desk_ui_clear)) }
                    }))
            }
            if (filtered.isEmpty()) Text(stringResource(Res.string.desk_no_match), color = LocalAppPalette.current.muted)
            else key(query) { SkillGrid(filtered, columns, catalog, selected, onChange) }
        }
    }
}

@Composable
private fun SkillGrid(
    ids: List<Long>, columns: Int, catalog: Map<Long, Skill>, selected: Set<Long>, onChange: (Set<Long>) -> Unit,
) {
    val rows = remember(ids, columns) { ids.chunked(columns) }
    PickerList {
        items(rows.size) { index ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val row = rows[index]
                row.forEach { id ->
                    key(id) {
                        Box(Modifier.weight(1f)) {
                            SkillChoice(id, catalog[id], id in selected) { checked ->
                                onChange(if (checked) selected + id else selected - id)
                            }
                        }
                    }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun SkillChoice(id: Long, skill: Skill?, checked: Boolean, change: (Boolean) -> Unit) {
    val name = skill?.name?.takeIf { it.isNotBlank() }
        ?: stringResource(Res.string.desk_picker_unknown_skill, id.toString())
    val colors = LocalAppPalette.current
    val source = remember { MutableInteractionSource() }
    val hover by source.collectIsHoveredAsState()
    val focused by source.collectIsFocusedAsState()
    val edge = if (focused || hover || checked) colors.accentInk else colors.secondaryLine
    val shape = MaterialTheme.shapes.small
    val fill = when {
        checked -> colors.accentSoft
        hover || focused -> colors.hover
        else -> colors.page
    }
    Column(
        Modifier.fillMaxWidth().clip(shape).background(fill)
            .border(if (focused) 2.dp else 1.dp, edge, shape)
            .pointerHoverIcon(PointerIcon.Hand)
            .toggleable(value = checked, interactionSource = source, indication = null,
                role = Role.Checkbox, onValueChange = change)
            .padding(vertical = 7.dp, horizontal = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(Modifier.fillMaxWidth().clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
            val icon = Modifier.size(32.dp).clip(CircleShape)
            if (skill != null && (skill.icon.isNotBlank() || skill.type in 1..6)) {
                key(skill.icon) { SkillIcon(skill, icon) }
            } else {
                Glyph(Mark.Stats, modifier = icon, tint = colors.reward)
            }
            if (checked) Glyph(Mark.Check, modifier = Modifier.align(Alignment.TopEnd).size(16.dp)
                .background(colors.buttonFill, CircleShape).padding(2.dp), tint = colors.onAccent, weight = 3f)
        }
        PickerName(name, Modifier.fillMaxWidth(), compact = true)
    }
}

@Composable
internal fun PickerName(
    name: String, modifier: Modifier, compact: Boolean = false, selected: Boolean = false,
) {
    val colors = LocalAppPalette.current
    var truncated by remember(name) { mutableStateOf(false) }
    TooltipArea(modifier = modifier, delayMillis = 350, tooltip = {
        if (truncated) Surface(shape = MaterialTheme.shapes.small, color = colors.ink, contentColor = colors.page) {
            Text(name, Modifier.widthIn(max = 360.dp).padding(10.dp), style = MaterialTheme.typography.body2)
        }
    }) {
        Text(name, Modifier.fillMaxWidth(), maxLines = if (compact) 1 else 2, overflow = TextOverflow.Ellipsis,
            textAlign = if (compact) TextAlign.Center else TextAlign.Start,
            color = if (selected) colors.accentInk else colors.ink,
            style = when {
                compact -> MaterialTheme.typography.caption
                selected -> MaterialTheme.typography.subtitle2
                else -> MaterialTheme.typography.body2
            },
            onTextLayout = { truncated = it.hasVisualOverflow || it.isLineEllipsized(it.lineCount - 1) })
    }
}

@Composable
internal fun ItemRewardPicker(items: List<ShopItem>, selected: List<ItemAmount>, onChange: (List<ItemAmount>) -> Unit) {
    val catalog = remember(items) { items.mapNotNull { item -> item.id?.let { it to item } }.toMap() }
    val ids = selected.mapTo(mutableSetOf()) { it.id }
    val available = remember(catalog, ids) { catalog.filterKeys { it !in ids } }
    if (selected.isEmpty() && available.isEmpty()) return
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        selected.forEachIndexed { index, reward ->
            key(reward.id, index) {
                RewardItemRow(catalog[reward.id], reward, change = { amount ->
                    onChange(selected.toMutableList().apply { set(index, reward.copy(amount = amount)) })
                }, remove = { onChange(selected.toMutableList().apply { removeAt(index) }) })
            }
        }
        if (available.isNotEmpty()) AddRewardItem(available) { id ->
            onChange(selected + ItemAmount(id))
        }
    }
}

@Composable
private fun RewardItemRow(item: ShopItem?, reward: ItemAmount, change: (String) -> Unit, remove: () -> Unit) {
    val name = item?.name?.takeIf { it.isNotBlank() }
        ?: stringResource(Res.string.desk_picker_unknown_item, reward.id.toString())
    val quantity = stringResource(Res.string.desk_picker_quantity, name)
    val controls = @Composable {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("×", Modifier.clearAndSetSemantics {}, color = LocalAppPalette.current.muted)
            DeskField(reward.amount, change, Modifier.width(88.dp).semantics { contentDescription = quantity },
                textStyle = MaterialTheme.typography.body2.copy(textAlign = TextAlign.Center), singleLine = true)
            val action = stringResource(Res.string.desk_reward_remove, name)
            DeskTextButton(remove) {
                Text(stringResource(Res.string.taskx_remove), Modifier.semantics { contentDescription = action })
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val narrow = maxWidth < 310.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale
        Column(verticalArrangement = Arrangement.spacedBy(4.dp), horizontalAlignment = Alignment.End) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ItemPicture(name, item?.icon.orEmpty())
                PickerName(name, Modifier.weight(1f))
                if (!narrow) controls()
            }
            if (narrow) controls()
        }
    }
}

@Composable
private fun ItemPicture(name: String, icon: String) {
    MerchandiseArt(name, icon, 32.dp, Modifier.size(32.dp).clearAndSetSemantics {})
}

@Composable
private fun AddRewardItem(available: Map<Long, ShopItem>, add: (Long) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val opener = remember { FocusRequester() }
    val region = remember { BringIntoViewRequester() }
    fun close() {
        expanded = false
        opener.requestFocus()
    }
    fun pick(id: Long) {
        close()
        add(id)
    }
    Column(Modifier.fillMaxWidth().bringIntoViewRequester(region).onPreviewKeyEvent {
        if (expanded && it.type == KeyEventType.KeyDown && it.key == Key.Escape) {
            close()
            true
        } else false
    }, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        DeskOutline({ query = ""; expanded = !expanded }, Modifier.fillMaxWidth().focusRequester(opener)) {
            Glyph(Mark.Plus)
            Text(stringResource(Res.string.desk_picker_add_item), Modifier.weight(1f))
            Glyph(if (expanded) Mark.Up else Mark.Down)
        }
        if (!expanded) return@Column
        val matches = remember(available, query) {
            val term = query.trim()
            available.entries.filter { it.value.name.contains(term, ignoreCase = true) }
        }
        val search = remember { FocusRequester() }
        val hint = stringResource(Res.string.desk_picker_search_items)
        LaunchedEffect(Unit) {
            search.requestFocus()
            withFrameNanos { }
            region.bringIntoView()
        }
        DeskField(query, { query = it }, Modifier.fillMaxWidth().focusRequester(search)
            .semantics { contentDescription = hint }.onPreviewKeyEvent {
                if (it.type == KeyEventType.KeyDown && it.key == Key.Enter && matches.size == 1) {
                    pick(matches.single().key)
                    true
                } else false
            }, singleLine = true, leadingIcon = { Glyph(Mark.Search) }, placeholder = { Text(hint) })
        if (matches.isEmpty()) {
            Text(stringResource(Res.string.desk_no_match), Modifier.padding(8.dp), color = LocalAppPalette.current.muted)
        } else key(query) {
            PickerList {
                items(matches.size, key = { matches[it].key }) { index ->
                    val (id, item) = matches[index]
                    val name = item.name.ifBlank { stringResource(Res.string.desk_picker_unknown_item, id.toString()) }
                    DeskTextButton({ pick(id) }, Modifier.fillMaxWidth()) {
                        ItemPicture(name, item.icon)
                        PickerName(name, Modifier.weight(1f))
                        Glyph(Mark.Plus)
                    }
                }
            }
        }
    }
}

@Composable
internal fun PickerList(content: LazyListScope.() -> Unit) {
    val state = rememberLazyListState()
    val scrollable by remember { derivedStateOf { state.canScrollForward || state.canScrollBackward } }
    Box(Modifier.fillMaxWidth().heightIn(max = 240.dp)) {
        LazyColumn(Modifier.fillMaxWidth().padding(end = if (scrollable) 12.dp else 0.dp),
            state = state, verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
        if (scrollable) Box(Modifier.matchParentSize()) {
            VerticalScrollbar(rememberScrollbarAdapter(state), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
        }
    }
}
