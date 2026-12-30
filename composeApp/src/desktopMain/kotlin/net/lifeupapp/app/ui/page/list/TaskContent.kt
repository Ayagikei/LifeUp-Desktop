@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package net.lifeupapp.app.ui.page.list

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.datasource.data.TaskCategory
import net.lifeupapp.app.ui.component.*
import net.lifeupapp.app.ui.page.list.add.*
import net.lifeupapp.app.ui.page.list.share.TaskShareButton
import net.lifeupapp.app.ui.text.StringText
import net.lifeupapp.app.ui.theme.*
import net.lifeupapp.app.ui.view.PageState
import net.lifeupapp.app.ui.AppStore
import net.lifeupapp.app.ui.view.StateLayout
import org.jetbrains.compose.resources.stringResource
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay

internal enum class TaskFilter { ALL, TODAY, OVERDUE, FROZEN }

internal fun TodoItem.matchesFilter(filter: TaskFilter, now: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean {
    if (filter == TaskFilter.ALL) return true
    if (filter == TaskFilter.FROZEN) return task.isFrozen == true
    if (isDone || task.isFrozen == true) return false
    val end = task.deadline.realDate() ?: return false
    if (filter == TaskFilter.OVERDUE) return end < now
    return localDateTime(end, zone).toLocalDate() == localDateTime(now, zone).toLocalDate()
}

@Composable
internal fun TaskContent(
    modifier: Modifier = Modifier,
    categories: List<TaskCategory>,
    selectedCategory: TaskCategory?,
    items: List<TodoItem>,
    rewardCatalog: RewardCatalog,
    onItemClicked: (id: Long) -> Unit,
    onItemDoneChanged: (TodoItem) -> Unit,
    busy: Boolean,
    onCategoryClicked: (Long) -> Unit,
    onRefreshClick: () -> Unit,
    onAddClicked: () -> Unit,
    onAddCategoryClicked: () -> Unit,
    onHideCategory: () -> Unit,
    canHideCategory: Boolean,
    pageState: PageState
) {
    val palette = LocalAppPalette.current
    val store = AppStore.current
    val decorated = store.coverStyle != CoverStyle.MINIMAL
    LaunchedEffect(store.coverStyle) { if (store.coverStyle == CoverStyle.IMAGE) store.loadCover() }
    var search by remember(selectedCategory?.id) { mutableStateOf("") }
    var filter by remember(selectedCategory?.id) { mutableStateOf(TaskFilter.ALL) }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000 - System.currentTimeMillis() % 60_000)
            now = System.currentTimeMillis()
        }
    }
    val today = localDateTime(now).toLocalDate()
    val visible = remember(items, search, filter, now, rewardCatalog.skills, rewardCatalog.items) {
        val query = search.trim()
        val zone = ZoneId.systemDefault()
        if (filter == TaskFilter.ALL && query.isEmpty()) items
        else items.filter { it.matchesFilter(filter, now, zone) && (query.isEmpty() || it.task.matchesQuery(query) || rewardCatalog.matches(it.task, query)) }
    }
    val labels = listOf(
        Res.string.desk_ui_all_tasks, Res.string.desk_ui_today, Res.string.desk_ui_overdue, Res.string.taskx_frozen
    ).map { stringResource(it) }
    AddShortcut(!busy, onAddClicked)
    val picker = CategoryPicker(
        selectedCategory?.name ?: StringText.module_tasks, selectedCategory?.id,
        categories.mapNotNull { c -> c.id?.let { CategoryOption(it, c.name) } },
        onSelect = onCategoryClicked,
    )
    DesktopPage(modifier, picker) { hasRail ->
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val width = maxWidth - pageGutter * 2
            val fontScale = LocalDensity.current.fontScale
            val compact = width < 756.dp * fontScale
            val rewardsWidth = (width * .35f).coerceIn(238.dp * fontScale, 380.dp * fontScale)
            val showListLabel = width >= 710.dp * fontScale
            val short = maxHeight < 610.dp
            val date = remember(today) {
                val pattern = if (Locale.getDefault().language == "zh") "M月d日  EEEE" else "EEEE, MMM d"
                today.format(DateTimeFormatter.ofPattern(pattern))
            }
            val title: @Composable () -> Unit = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CategoryMenuTitle(picker, hasRail)
                    if (!compact && pageState == PageState.Content) Text(
                        stringResource(Res.string.desk_ui_count, items.size),
                        style = MaterialTheme.typography.body2, color = palette.muted)
                }
            }
            val create: @Composable () -> Unit = {
                HeaderAdd(stringResource(Res.string.desk_new_task), onAddClicked, enabled = !busy)
            }
            Column(Modifier.fillMaxSize().padding(bottom = 14.dp)) {
                if (!decorated) {
                    PageHeader(
                        title = title,
                        views = { SegmentedChoice(labels, filter.ordinal, { filter = TaskFilter.entries[it] }, inHeader = true) },
                        actions = {
                            CoverMenu()
                            HeaderRefresh(stringResource(Res.string.taskx_refresh), onRefreshClick, enabled = !busy)
                            create()
                        }
                    )
                } else {
                    Box(Modifier.fillMaxWidth().padding(horizontal = pageGutter, vertical = AppDimens.space12)
                        .clip(MaterialTheme.shapes.medium).heightIn(min = if (short) 84.dp else 132.dp),
                        contentAlignment = Alignment.CenterStart) {
                        QuestLandscape(store.coverStyle, store.coverImage, Modifier.matchParentSize())
                        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(AppDimens.space12)) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppDimens.space4)) {
                                Text(date, color = palette.muted, style = MaterialTheme.typography.body2)
                                ProvideTextStyle(MaterialTheme.typography.h5, title)
                            }
                            Box(Modifier.background(palette.page.copy(.94f), MaterialTheme.shapes.small)) { CoverMenu() }
                            create()
                        }
                    }
                }
                Column(Modifier.fillMaxWidth().weight(1f).padding(horizontal = pageGutter)) {
                    if (decorated && compact) {
                        SegmentedChoice(labels, filter.ordinal, { filter = TaskFilter.entries[it] })
                        Spacer(Modifier.height(AppDimens.space8))
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(AppDimens.space12)) {
                        if (decorated && !compact) SegmentedChoice(labels, filter.ordinal, { filter = TaskFilter.entries[it] })
                        DesktopSearch(search, { search = it }, Modifier.weight(1f), stringResource(Res.string.desk_ui_search_tasks))
                        if (!decorated && width >= 440.dp * fontScale) {
                            Glyph(Mark.Calendar, modifier = Modifier.size(16.dp), tint = palette.muted)
                            Text(date, style = MaterialTheme.typography.body2, color = palette.muted)
                        }
                        if (pageState == PageState.Content && !busy && visible.isNotEmpty()) {
                            TaskShareButton(selectedCategory?.name ?: StringText.module_tasks, visible, compact)
                        }
                        ListActions(showListLabel, busy, canHideCategory, onAddCategoryClicked, onHideCategory)
                        if (decorated) HeaderRefresh(stringResource(Res.string.taskx_refresh), onRefreshClick, enabled = !busy)
                    }
                    Spacer(Modifier.height(AppDimens.space12))
                    StateLayout(pageState, Modifier.weight(1f).fillMaxWidth(), stringResource(Res.string.desk_ui_check)) {
                        if (visible.isEmpty()) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Glyph(Mark.Search, modifier = Modifier.size(28.dp), tint = palette.muted)
                                Text(stringResource(Res.string.taskx_no_match))
                                RewardRetry(rewardCatalog)
                                DeskOutline({ search = ""; filter = TaskFilter.ALL }) { Text(stringResource(Res.string.desk_ui_back)) }
                            }
                        } else {
                            Column {
                                key(selectedCategory?.id, filter, search) {
                                    Box(Modifier.weight(1f)) {
                                        TaskList(visible, now, compact, busy, rewardCatalog, rewardsWidth, search.trim(),
                                            onItemClicked, onItemDoneChanged)
                                    }
                                }
                                RewardRetry(rewardCatalog)
                                Row(Modifier.padding(top = 9.dp, start = 3.dp), verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Glyph(Mark.Info, modifier = Modifier.size(15.dp), tint = palette.muted)
                                    Text(stringResource(Res.string.desk_negative), style = MaterialTheme.typography.caption,
                                        color = palette.muted)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ListActions(
    showListLabel: Boolean, busy: Boolean, canHideCategory: Boolean,
    onAddCategoryClicked: () -> Unit, onHideCategory: () -> Unit,
) {
    var more by remember { mutableStateOf(false) }
    Box {
        DeskOutline({ more = true }) {
            Glyph(Mark.Sliders, stringResource(Res.string.desk_ui_more))
            if (showListLabel) Text(stringResource(Res.string.taskx_lists))
        }
        DropdownMenu(more, { more = false }) {
            DropdownMenuItem({ more = false; onAddCategoryClicked() }, enabled = !busy) {
                Text(stringResource(Res.string.taskx_lists))
            }
            if (canHideCategory) DropdownMenuItem({ more = false; onHideCategory() }, enabled = !busy) {
                Text(stringResource(Res.string.category_archive))
            }
        }
    }
}

@Composable
private fun TaskList(
    entries: List<TodoItem>, now: Long, compact: Boolean, busy: Boolean,
    catalog: RewardCatalog, rewardsWidth: androidx.compose.ui.unit.Dp, query: String,
    onOpen: (Long) -> Unit, onComplete: (TodoItem) -> Unit
) {
    val colors = LocalAppPalette.current
    val state = rememberLazyListState()
    Surface(Modifier.fillMaxSize(), color = colors.page, shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, colors.border)) {
        Box {
            LazyColumn(Modifier.fillMaxSize(), state = state) {
                if (!compact) item {
                    Row(Modifier.fillMaxWidth().background(colors.field).padding(horizontal = 18.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(Res.string.task_details_name), Modifier.weight(1f).padding(start = 40.dp),
                            color = colors.muted, style = MaterialTheme.typography.caption)
                        Text(stringResource(Res.string.desk_ui_due), Modifier.width(155.dp),
                            style = MaterialTheme.typography.caption, color = colors.muted)
                        Text(stringResource(Res.string.desk_ui_reward), Modifier.width(rewardsWidth + 24.dp),
                            style = MaterialTheme.typography.caption, color = colors.muted)
                    }
                }
                itemsIndexed(entries, key = { _, task -> task.id }) { index, item ->
                    QuestRow(item, now, compact, busy, catalog, rewardsWidth, catalog.childMatches(item.task, query),
                        { onOpen(item.id) }, { onComplete(item) })
                    if (index < entries.lastIndex) Divider(Modifier.padding(start = 58.dp, end = 18.dp), color = colors.border)
                }
            }
            androidx.compose.foundation.VerticalScrollbar(
                adapter = rememberScrollbarAdapter(state), modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight()
            )
        }
    }
}

@Composable
internal fun getFrequencyText(frequency: Int, days: Set<Int> = emptySet()): String {
    if (frequency == 1 && days.size in 1..6 && days.all { it in 1..7 }) {
        val locale = java.util.Locale.getDefault()
        return days.sorted().joinToString(if (locale.language == "zh") "、" else ", ") { day ->
            java.time.DayOfWeek.of(day).getDisplayName(java.time.format.TextStyle.SHORT, locale)
        }
    }
    return when (frequency) {
        0 -> stringResource(Res.string.task_details_frequency_none)
        1 -> stringResource(Res.string.task_details_frequency_daily)
        7 -> stringResource(Res.string.task_details_frequency_weekly)
        -4 -> stringResource(Res.string.task_details_frequency_monthly)
        -5 -> stringResource(Res.string.task_details_frequency_yearly)
        -3 -> stringResource(Res.string.taskx_ebbinghaus)
        -1 -> stringResource(Res.string.task_details_frequency_unlimited)
        else -> stringResource(Res.string.task_details_frequency_custom, frequency)
    }
}
