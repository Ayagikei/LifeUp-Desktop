@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package net.lifeupapp.app.ui.page.history

import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.datasource.data.*
import net.lifeupapp.app.ui.component.*
import net.lifeupapp.app.ui.page.list.*
import net.lifeupapp.app.ui.page.list.Dialog
import net.lifeupapp.app.ui.page.list.add.*
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.platform.LocalDensity
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import net.lifeupapp.app.ui.theme.LocalAppPalette
import net.lifeupapp.app.ui.AppStore
import net.lifeupapp.app.ui.CloudChange
import net.lifeupapp.app.ui.OnCloudChange
import net.lifeupapp.app.ui.view.StateLayout
import java.time.LocalTime

@Composable
fun HistoryScreen(modifier: Modifier = Modifier) {
    val globalStore = AppStore.current
    val scope = rememberCoroutineScope()
    val store = remember(globalStore) { HistoryStore(scope, globalStore::refreshRewards) }
    val state by store.state.collectAsState()
    var query by remember { mutableStateOf("") }
    var showRewards by remember { mutableStateOf(false) }
    val remote = "history.search" in rememberApiCapabilities()
    var dates by remember { mutableStateOf(HistorySearch()) }
    val filter = if (remote) dates.copy(query = query.trim(), rewards = showRewards && query.isNotBlank()) else null
    val online = globalStore.isReadyToCall
    LaunchedEffect(store, filter, online, globalStore.ip, globalStore.port) {
        store.search(filter, online)
    }
    val catalog = rememberRewardCatalog(
        needSkills = showRewards && state.items.any { task ->
            task.skillIds.isNotEmpty() && (task.exp != 0 || task.subTasks.any { it.exp != 0 })
        },
        needItems = showRewards && state.items.any { task ->
            task.items.isNotEmpty() || task.itemId > 0 || task.subTasks.any { it.items.isNotEmpty() }
        }
    )
    var pending by remember { mutableStateOf<Pair<Task, HistoryCommand>?>(null) }
    val visible = remember(remote, state.items, query, showRewards, catalog.items, catalog.skillLabels) {
        val q = query.trim()
        if (remote) state.items else state.items.filter { it.matchesQuery(q) || showRewards && catalog.matches(it, q) }
    }
    val busy = store.action.busy || state.loading
    val listState = key(filter) { androidx.compose.foundation.lazy.rememberLazyListState() }
    OnCloudChange(CloudChange.History, busy = busy || pending != null || listState.canScrollBackward) {
        store.load()
    }
    Column(modifier) {
        TaskNotice(store.action)
        PageScaffold(
            modifier = Modifier.weight(1f),
            title = { Text(stringResource(Res.string.module_history)) },
            actions = {
                PagedRefresh(listState, stringResource(Res.string.taskx_refresh), {
                    if (showRewards) catalog.refresh()
                    store.load()
                }, enabled = !busy)
            },
        ) {
            Column {
                val date = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL) }
                val time = remember { DateTimeFormatter.ofPattern("HH:mm") }
                BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = pageGutter).padding(bottom = 10.dp)) {
                    val minimumWidth = when {
                        !remote -> 470.dp
                        dates == HistorySearch() -> 620.dp
                        else -> 870.dp
                    }
                    val narrow = maxWidth < minimumWidth * LocalDensity.current.fontScale
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        DesktopSearch(query, { query = it }, if (narrow) Modifier.fillMaxWidth() else Modifier.weight(1f),
                            stringResource(when {
                                remote && showRewards -> Res.string.history_search_rewards
                                remote -> Res.string.history_search_all
                                showRewards -> Res.string.desk_find_history_rewards
                                else -> Res.string.taskx_search_history
                            }))
                        DeskCheckbox(stringResource(Res.string.desk_reward_config), showRewards) { showRewards = it }
                        if (remote) HistoryDates(dates) { dates = it }
                    }
                }
                if (!remote && online && query.isNotBlank()) {
                    Text(stringResource(Res.string.history_upgrade), Modifier.padding(horizontal = pageGutter),
                        style = MaterialTheme.typography.caption)
                }
                if (state.refreshError) {
                    Text(stringResource(Res.string.taskx_refresh_failed), Modifier.padding(horizontal = pageGutter),
                        color = MaterialTheme.colors.error)
                }
                val filtered = query.isNotBlank() || remote && dates != HistorySearch()
                StateLayout(state.pageState, Modifier.weight(1f).fillMaxWidth(),
                    stringResource(if (filtered) Res.string.taskx_no_match else Res.string.empty_history)) {
                    PagedAppList(
                        listState, state.hasMore, state.loading, { store.load(append = true) },
                        failed = state.moreError, enabled = !store.action.busy,
                        autoLoad = remote || query.isBlank(), spacing = 0.dp,
                    ) {
                        if (showRewards && (catalog.itemError || catalog.skillError)) item { RewardRetry(catalog) }
                        if (visible.isEmpty()) item {
                            Text(stringResource(if (state.hasMore) Res.string.history_no_loaded_match else Res.string.taskx_no_match))
                        }
                        itemsIndexed(visible, key = { index, task -> task.id ?: "record-$index" }) { index, task ->
                            val end = task.endTime.realDate()?.let { localDateTime(it) }
                            fun dayAt(i: Int) = visible.getOrNull(i)?.endTime?.realDate()?.let { localDateTime(it).toLocalDate() }
                            val first = index == 0 || dayAt(index - 1) != end?.toLocalDate()
                            val last = index == visible.lastIndex || dayAt(index + 1) != end?.toLocalDate()
                            if (first && end != null) {
                                Text(date.format(end), Modifier.padding(top = 4.dp, bottom = 8.dp),
                                    color = LocalAppPalette.current.muted, style = MaterialTheme.typography.subtitle2)
                            }
                            AppCard(Modifier.padding(bottom = if (last) 16.dp else 0.dp),
                                group = CardGroup(first, last, dividerInset = 66.dp),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)) {
                                HistoryRow(task, end?.format(time), busy, catalog.takeIf { showRewards }, query.trim()) { pending = task to it }
                            }
                        }
                    }
                }
            }
        }
    }
    pending?.let { (task, command) ->
        var time by remember { mutableStateOf(task.endTime.realDate()) }
        Dialog(stringResource(command.title), { pending = null }) {
            Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                Text(stringResource(command.prompt, task.name))
                if (command == HistoryCommand.TIME) {
                    TaskDate(Res.string.taskx_edit_time, time, clear = false) { time = it }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DeskTextButton({ pending = null }) { Text(stringResource(Res.string.cancel)) }
                    DeskButton({
                        store.operate(task, command, time)
                        pending = null
                    }, enabled = !busy && (command != HistoryCommand.TIME || (time != null && time != task.endTime))) {
                        Text(stringResource(command.title))
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryDates(value: HistorySearch, apply: (HistorySearch) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val label = stringResource(Res.string.history_dates)
    val times = listOfNotNull(value.start?.let { "≥ " + formatTime(it) }, value.end?.let { "≤ " + formatTime(it) })
    DeskTextButton({ open = true }) { Text(times.joinToString("  ").ifEmpty { label }) }
    if (open) Dialog(label, { open = false }) {
        var start by remember { mutableStateOf(value.start) }
        var end by remember { mutableStateOf(value.end) }
        val valid = (start ?: Long.MIN_VALUE) <= (end ?: Long.MAX_VALUE)
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TaskDate(Res.string.recx_from, start, LocalTime.MIDNIGHT, placeholder = Res.string.history_unbounded) { start = it }
            TaskDate(Res.string.recx_to, end, placeholder = Res.string.history_unbounded) { end = it }
            if (!valid) Text(stringResource(Res.string.history_invalid_range), color = MaterialTheme.colors.error)
            FlowRow {
                DeskTextButton({ open = false }) { Text(stringResource(Res.string.cancel)) }
                DeskButton({
                    apply(HistorySearch(start = start, end = end?.let { Math.floorDiv(it, 60000L) * 60000L + 59999 }))
                    open = false
                }, enabled = valid) { Text(stringResource(Res.string.confirm)) }
            }
        }
    }
}

@Composable
internal fun HistoryRow(task: Task, time: String?, busy: Boolean, catalog: RewardCatalog?, query: String, request: (HistoryCommand) -> Unit) {
    val colors = LocalAppPalette.current
    val (label, color, mark) = when (task.status) {
        1 -> Triple(Res.string.task_details_completed, colors.success, Mark.Check)
        2 -> Triple(Res.string.taskx_overdue, colors.error, Mark.History)
        3 -> Triple(Res.string.taskx_given_up, colors.muted, Mark.Close)
        else -> Triple(Res.string.common_unknown, colors.muted, Mark.History)
    }
    BoxWithConstraints {
        // Reserve the status and two actions at their fixed sizes; only the text scales.
        val compact = maxWidth < 150.dp + 120.dp * LocalDensity.current.fontScale
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(36.dp).background(color.copy(.1f), CircleShape), contentAlignment = Alignment.Center) {
                Glyph(mark, tint = color, weight = 2.3f)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(task.nameExtended.ifBlank { task.name }, style = MaterialTheme.typography.subtitle1)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(label), style = MaterialTheme.typography.caption, color = color)
                    if (time != null) Text(time, style = MaterialTheme.typography.caption, color = colors.muted)
                }
                if (task.notes.isNotBlank()) Text(task.notes, style = MaterialTheme.typography.body2, color = colors.muted)
                if (catalog != null) RewardStrip(task.rewards(), catalog, Modifier.padding(top = 4.dp))
                task.subTasks.filter { child ->
                    if (query.isBlank()) catalog != null && !child.rewards(task).empty
                    else catalog?.matchesChild(task, child, query) ?: child.todo.contains(query, true)
                }.forEach { child ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Glyph(Mark.List, modifier = Modifier.size(16.dp), tint = colors.muted)
                        Text(child.todo, style = MaterialTheme.typography.body2)
                    }
                    if (catalog != null) RewardStrip(child.rewards(task), catalog, Modifier.padding(start = 22.dp))
                }
            }
            if (task.id != null) {
                val commands = HistoryCommand.entries.filter { it.available(task.status) }
                if (!compact) {
                    val action = commands.first()
                    val mark = when (action) {
                        HistoryCommand.COMPLETE -> Mark.Tasks
                        HistoryCommand.UNDO -> Mark.Undo
                        else -> Mark.Repeat
                    }
                    RowActionIcon(mark, stringResource(action.title),
                        if (action == HistoryCommand.COMPLETE) colors.success else colors.accentInk, !busy) {
                        request(action)
                    }
                }
                MoreActions(!busy) { close ->
                    commands.drop(if (compact) 0 else 1).forEach { command ->
                        val delete = command == HistoryCommand.DELETE
                        if (delete) Divider(Modifier.padding(vertical = 5.dp), color = colors.border)
                        DropdownMenuItem({ close(); request(command) }) {
                            Text(stringResource(command.title), color = if (delete) colors.error else colors.ink)
                        }
                    }
                }
            }
        }
    }
}
