@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package net.lifeupapp.app.ui.page.list

import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.datasource.data.*
import net.lifeupapp.app.ui.component.*
import net.lifeupapp.app.ui.page.list.Dialog
import net.lifeupapp.app.ui.page.list.add.*
import org.jetbrains.compose.resources.stringResource
import net.lifeupapp.app.ui.AppStore
import net.lifeupapp.app.ui.CloudChange
import net.lifeupapp.app.ui.OnCloudChange

@Composable
fun TasksScreen(modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    val global = AppStore.current
    LaunchedEffect(global.coverStyle) {
        if (global.coverStyle == net.lifeupapp.app.ui.theme.CoverStyle.IMAGE) global.loadCover()
    }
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
    val current = state.categories.find { it.id == state.currentCategoryId }
    val views = taskViews(state.smartCategories).map { view ->
        val source = view.source(state.smartCategories)
        val label = source?.name?.takeIf { it.isNotBlank() } ?: stringResource(view.label)
        TaskCategory.builder { setId(view.key); setName(label) }
    }
    LaunchedEffect(action.success, adding, lists, state.editing?.id) {
        if (action.success != null && !adding && !lists && state.editing == null) {
            kotlinx.coroutines.delay(3000)
            action.clear()
        }
    }
    val busy = state.loading || action.busy || model.freezeConfirmation != null
    OnCloudChange(CloudChange.Tasks, busy = busy || adding || lists || state.editing != null) {
        model.onRefresh(reloadLists = CloudChange.Recheck in it || state.categories.isEmpty())
    }
    TaskViewport(modifier, refreshing = state.loading && state.pageState != net.lifeupapp.app.ui.view.PageState.Loading,
        feedback = {
            if (!adding && !lists && state.editing == null) TaskNotice(action, floating = true)
        }) {
        TaskContent(
            modifier = Modifier.fillMaxSize(),
            coverStyle = global.coverStyle, coverImage = global.coverImage,
            items = state.items,
            rewardCatalog = rewardCatalog,
            categories = views + state.categories,
            selectedCategory = current ?: views.find { it.id == state.currentCategoryId },
            onItemClicked = { id -> if (!busy) model.open(state.items.find { it.id == id }) },
            onItemDoneChanged = { model.complete(it) },
            busy = busy,
            onCategoryClicked = { model.onRefresh(it, false) },
            onRefreshClick = { rewardCatalog.refresh(); model.onRefresh() },
            onAddClicked = { action.clear(); adding = true },
            onManageLists = { action.clear(); lists = true },
            pageState = state.pageState
        )
    }
    if (lists) Dialog(stringResource(Res.string.taskx_lists), { if (!action.busy) lists = false }, scrollContent = false) {
        TaskListManager(state, action, onRefresh = { model.onRefresh() }, save = model::category)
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

@Composable
internal fun TaskViewport(
    modifier: Modifier, refreshing: Boolean, feedback: @Composable () -> Unit, content: @Composable () -> Unit
) {
    Box(modifier.fillMaxSize()) {
        content()
        Box(Modifier.align(Alignment.TopCenter).padding(horizontal = 16.dp, vertical = 8.dp).widthIn(max = 480.dp)) {
            feedback()
        }
        if (refreshing) LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter))
    }
}
