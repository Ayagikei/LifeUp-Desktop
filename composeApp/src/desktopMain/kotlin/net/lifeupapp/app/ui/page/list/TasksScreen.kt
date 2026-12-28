@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package net.lifeupapp.app.ui.page.list

import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.datasource.ApiServiceImpl
import net.lifeupapp.app.datasource.data.*
import net.lifeupapp.app.ui.component.*
import net.lifeupapp.app.ui.page.list.Dialog
import net.lifeupapp.app.ui.page.list.add.*
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import net.lifeupapp.app.ui.AppStore
import net.lifeupapp.app.ui.CloudChange
import net.lifeupapp.app.ui.OnCloudChange

@Composable
fun TasksScreen(modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    val global = AppStore.current
    val model = remember { TaskStore(scope, global) }
    val state by model.state.collectAsState()
    val action = model.action
    val rewardCatalog = rememberRewardCatalog(
        needSkills = state.items.any { row ->
            row.task.skillIds.isNotEmpty() && (row.task.exp != 0 || row.task.subTasks.any { it.exp != 0 })
        },
        needItems = state.items.any { row ->
            row.task.items.isNotEmpty() || row.task.itemId > 0 || row.task.subTasks.any { it.items.isNotEmpty() }
        }
    )
    var lists by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    var archive by remember { mutableStateOf<TaskCategory?>(null) }
    var menu by remember { mutableStateOf(false) }
    val current = state.categories.find { it.id == state.currentCategoryId }
    val views = TaskView.entries.map { view ->
        val label = stringResource(view.label)
        TaskCategory.builder { setId(view.key); setName(label) }
    }
    val busy = state.loading || action.busy || model.freezeConfirmation != null
    OnCloudChange(CloudChange.Tasks, busy = busy || adding || lists || archive != null || state.editing != null) {
        model.onRefresh(reloadLists = CloudChange.Recheck in it || state.categories.isEmpty())
    }
    Column(modifier) {
        if (!adding && !lists && state.editing == null) TaskNotice(action)
        if (state.loading && state.pageState != net.lifeupapp.app.ui.view.PageState.Loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        TaskContent(
            modifier = Modifier.weight(1f),
            items = state.items,
            rewardCatalog = rewardCatalog,
            categoryExpanded = menu,
            categories = views + state.categories,
            selectedCategory = current ?: views.find { it.id == state.currentCategoryId },
            onItemClicked = { id -> if (!busy) model.open(state.items.find { it.id == id }) },
            onItemDoneChanged = { model.complete(it) },
            busy = busy,
            onCategoryClicked = { menu = false; model.onRefresh(it, false) },
            onCategoryExpended = { menu = true },
            onCategoryDismissed = { menu = false },
            onRefreshClick = { rewardCatalog.refresh(); model.onRefresh() },
            onAddClicked = { action.clear(); adding = true },
            onAddCategoryClicked = { action.clear(); lists = true },
            onHideCategory = { archive = current },
            canHideCategory = current != null,
            pageState = state.pageState
        )
    }
    archive?.let { category ->
        ConfirmDialog(
            stringResource(Res.string.category_archive),
            stringResource(Res.string.taskx_archive, category.name),
            onConfirm = { model.category(null, category.id, true) {}; archive = null },
            onDismiss = { archive = null }
        )
    }
    if (lists) Dialog(stringResource(Res.string.taskx_lists), { lists = false }) {
        var name by remember { mutableStateOf("") }
        var rename by remember { mutableStateOf(current?.name.orEmpty()) }
        Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Field(Res.string.category_name, name) { name = it }
            DeskButton({ model.category(name.trim(), null, null) { lists = false } }, enabled = !busy && name.isNotBlank()) {
                Text(stringResource(Res.string.category_add))
            }
            if (current != null) {
                Divider()
                Field(Res.string.category_rename, rename) { rename = it }
                DeskOutline(
                    { model.category(rename.trim(), current.id, null) { lists = false } },
                    enabled = !busy && rename.isNotBlank() && rename.trim() != current.name
                ) { Text(stringResource(Res.string.task_save)) }
            }
            TaskNotice(action)
            state.archivedCategories.forEach { category ->
                DeskOutline({ model.category(null, category.id, false) { lists = false } }, enabled = !busy) {
                    Text(stringResource(Res.string.category_unarchive) + "   " + category.name)
                }
            }
        }
    }
    if (adding) Dialog(stringResource(Res.string.add_tasks_dialog_title), { if (!action.busy) adding = false }, scrollContent = false) {
        TaskEditor(TaskDraft(category = current?.id ?: state.categories.firstOrNull()?.id), state.categories, action, catalog = rewardCatalog, cancel = { adding = false }) {
            adding = false
            model.onRefresh(it)
        }
    }
    state.editing?.let { item ->
        key(item.id) { TaskDetailsViewDialog(item, model, rewardCatalog) }
    }
    if (model.freezeConfirmation != null) {
        ConfirmDialog(
            stringResource(Res.string.taskx_complete), stringResource(Res.string.desk_legacy_freeze),
            onConfirm = { model.confirmCompletion(true) },
            onDismiss = { model.confirmCompletion(false) }
        )
    }
}
