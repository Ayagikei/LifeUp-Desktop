package net.lifeupapp.app.ui.page.list

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.datasource.data.TaskCategory
import net.lifeupapp.app.ui.component.*
import net.lifeupapp.app.ui.page.list.add.Field
import net.lifeupapp.app.ui.theme.AppDimens
import net.lifeupapp.app.ui.theme.LocalAppPalette
import net.lifeupapp.app.ui.view.PageState
import org.jetbrains.compose.resources.stringResource

internal typealias SaveList = (String?, Long?, Boolean?, Int?, () -> Unit) -> Unit

@Composable
internal fun TaskListManager(
    state: TaskStore.TaskState, action: TaskAction, onRefresh: () -> Unit, save: SaveList
) {
    val palette = LocalAppPalette.current
    val busy = state.loading || action.busy
    var editing by remember { mutableStateOf<TaskCategory?>(null) }
    var archive by remember { mutableStateOf<TaskCategory?>(null) }
    val scroll = rememberLazyListState()
    val selected = editing
    val newList = selected?.takeIf { it.id == null }
    LaunchedEffect(newList) { if (newList != null) scroll.scrollToItem(0) }
    val groups = listOf(
        Res.string.lists_smart to state.smartCategories.filter { it.isNotArchived() },
        Res.string.lists_regular to state.categories,
        Res.string.lists_archive to state.archivedCategories
    )
    Column(Modifier.fillMaxSize().padding(top = AppDimens.space16)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = pageGutter), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(Res.string.taskx_lists), Modifier.weight(1f), style = MaterialTheme.typography.h5)
            DeskButton({ action.clear(); editing = TaskCategory.builder {} }, enabled = !busy && editing == null) {
                Text(stringResource(Res.string.category_add))
            }
        }
        Box(Modifier.fillMaxWidth().height(12.dp), contentAlignment = Alignment.Center) {
            if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        if (state.pageState is PageState.Error) {
            DeskTextButton(onRefresh, Modifier.padding(horizontal = pageGutter), enabled = !busy && editing == null) {
                Text(stringResource(Res.string.taskx_refresh_failed))
            }
        }
        Box(Modifier.padding(horizontal = pageGutter)) { TaskNotice(action) }
        AppList(Modifier.weight(1f), listState = scroll, spacing = 0.dp) {
            if (newList != null) item("new") {
                ListFields(newList, busy, save) { editing = null }
            }
            groups.forEach { (title, rows) ->
                if (rows.isNotEmpty()) item {
                    Text(stringResource(title), Modifier.padding(top = AppDimens.space16, bottom = AppDimens.space8),
                        style = MaterialTheme.typography.subtitle2, color = palette.muted)
                }
                itemsIndexed(rows, key = { _, row -> requireNotNull(row.id) }) { index, row ->
                    if (selected != null && selected.id == row.id) {
                        ListFields(selected, busy, save) { editing = null }
                    } else {
                        val enabled = !busy && editing == null
                        AppCard(group = CardGroup(index == 0, index == rows.lastIndex),
                            contentPadding = PaddingValues(horizontal = AppDimens.space16, vertical = AppDimens.space8)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(AppDimens.space8)) {
                                Glyph(if (row.type >= 10) Mark.Calendar else Mark.List, tint = palette.muted)
                                Column(Modifier.weight(1f)) {
                                    Text(row.name, style = MaterialTheme.typography.body1)
                                    if (row.type >= 10 && TaskView.entries.none { it.phoneType == row.type }) {
                                        Text(stringResource(Res.string.lists_on_phone), style = MaterialTheme.typography.caption, color = palette.muted)
                                    }
                                }
                                DeskTextButton({ action.clear(); editing = row }, enabled = enabled) {
                                    Text(stringResource(Res.string.taskx_edit))
                                }
                                if (row.canHoldTasks()) {
                                    if (row.isNotArchived()) DeskTextButton({ archive = row }, enabled = enabled) {
                                        Text(stringResource(Res.string.category_archive))
                                    } else DeskOutline({ save(null, row.id, false, null) {} }, enabled = enabled) {
                                        Text(stringResource(Res.string.category_unarchive))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    archive?.let { row ->
        ConfirmDialog(stringResource(Res.string.category_archive), stringResource(Res.string.taskx_archive, row.name),
            onDismiss = { archive = null }, onConfirm = { archive = null; save(null, row.id, true, null) {} })
    }
}

@Composable
private fun ListFields(row: TaskCategory, busy: Boolean, save: SaveList, close: () -> Unit) {
    var name by androidx.compose.runtime.saveable.rememberSaveable(row.id) { mutableStateOf(row.name) }
    var order by androidx.compose.runtime.saveable.rememberSaveable(row.id) { mutableStateOf(row.order.toString()) }
    val newName = name.takeUnless { it == row.name }?.trim()?.takeUnless { it == row.name }
    val newOrder = order.toIntOrNull()?.takeUnless { it == row.order }
    DetailSection {
        Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.space12)) {
            Field(Res.string.category_name, name, Modifier.weight(1f)) { name = it }
            Field(Res.string.shopx_order, order, Modifier.width(132.dp)) { order = it }
        }
        if (order.toIntOrNull() == null) Text(stringResource(Res.string.lists_order_invalid), color = MaterialTheme.colors.error)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppDimens.space8, Alignment.End)) {
            DeskTextButton(close, enabled = !busy) { Text(stringResource(Res.string.cancel)) }
            DeskButton({ save(newName, row.id, null, newOrder, close) },
                enabled = !busy && name.isNotBlank() && order.toIntOrNull() != null && (newName != null || newOrder != null)) {
                Text(stringResource(Res.string.task_save))
            }
        }
    }
}
