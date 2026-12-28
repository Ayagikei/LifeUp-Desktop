package net.lifeupapp.app.ui.page.list

import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import net.lifeupapp.app.ui.component.*
import net.lifeupapp.app.ui.theme.LocalAppPalette
import androidx.compose.material.Text
import androidx.compose.runtime.*
import kotlinx.coroutines.*
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.datasource.ApiServiceImpl
import net.lifeupapp.app.datasource.data.*
import net.lifeupapp.app.ui.AppStoreImpl
import net.lifeupapp.app.ui.view.PageState
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

internal suspend fun taskRequest(api: String, params: List<Pair<String, String>>) =
    ApiServiceImpl.callApiWithResult(api, params).also {
        if (api == "edit_task" && !confirmedTaskEdit(params, it.rawData)) throw IOException()
    }

internal fun confirmedTaskEdit(params: List<Pair<String, String>>, response: Map<String, JsonElement>): Boolean =
    params.all { (key, value) ->
        if (value != "true") return@all true
        val (field, expected) = when (key) {
            "clear_repeat_end" -> "repeat_end_enabled" to false
            "clear_reminder" -> "reminder_enabled" to false
            "clear_background" -> "background_enabled" to false
            "auto_start" -> "auto_start" to true
            else -> return@all true
        }
        (response[field] as? JsonPrimitive)?.booleanOrNull == expected
    }

internal suspend fun <T> taskResult(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Result.failure(e)
}

internal class TaskAction(private val scope: CoroutineScope, private val refreshWallet: () -> Unit = {}) {
    var busy by mutableStateOf(false)
        private set
    var success by mutableStateOf<StringResource?>(null)
        private set
    var failure by mutableStateOf<String?>(null)
        private set

    fun clear() {
        success = null
        failure = null
    }

    fun submit(api: String, params: List<Pair<String, String>>, message: StringResource, done: () -> Unit) {
        if (busy) return
        clear()
        busy = true
        scope.launch {
            try {
                taskResult { taskRequest(api, params) }
                    .onFailure { failure = it.message.orEmpty() }
                    .onSuccess {
                        success = if (api == "complete" && (it.rawData["operation"] as? kotlinx.serialization.json.JsonPrimitive)?.content == "give_up")
                            Res.string.desk_gave_up else message
                        if (api in setOf("complete", "give_up", "subtask_operation", "history_operation")) refreshWallet()
                        done()
                    }
            } finally {
                busy = false
            }
        }
    }
}

@Composable
internal fun TaskNotice(action: TaskAction) {
    val colors = LocalAppPalette.current
    val failure = action.failure
    val label = when {
        action.busy -> stringResource(Res.string.taskx_saving)
        failure != null -> stringResource(Res.string.taskx_failed, failure)
        else -> action.success?.let { stringResource(it) } ?: return
    }
    val color = when {
        action.busy -> colors.accentInk
        failure != null -> colors.error
        else -> colors.success
    }
    Surface(Modifier.fillMaxWidth(), color = color.copy(.08f), contentColor = color) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (action.busy) CircularProgressIndicator(Modifier.size(16.dp), color = color, strokeWidth = 2.dp)
            else Glyph(if (failure != null) Mark.Info else Mark.Check)
            Text(label, Modifier.weight(1f).padding(vertical = 5.dp), style = MaterialTheme.typography.body2, maxLines = 4)
            if (!action.busy) DeskIconButton(action::clear) {
                Glyph(Mark.Close, stringResource(Res.string.desk_ui_dismiss))
            }
        }
    }
}

internal fun Task.matchesQuery(query: String): Boolean =
    name.contains(query, true) || nameExtended.contains(query, true) ||
        notes.contains(query, true) || subTasks.any { it.todo.contains(query, true) }

// Android uses zero for its editable default list and negative IDs for aggregate views.
internal fun TaskCategory.canHoldTasks() = id != null && id >= 0 && type == 0

internal enum class TaskView(val key: Long, val label: StringResource, val path: String?) {
    ALL(-1, Res.string.taskx_all, null),
    DAY(-2, Res.string.taskx_day, "daily"),
    WEEK(-3, Res.string.taskx_week, "weekly"),
    MONTH(-4, Res.string.taskx_month, "monthly");

    suspend fun load(): List<Task> = if (path == null) ApiServiceImpl.getAllTasks()
        else ApiServiceImpl.read("/smart_lists/$path/tasks?withSubTasks=true")
}

internal fun Task.needsFreezeNotice(increment: Int, capabilities: Set<String>): Boolean {
    val rule = repeatEndCondition ?: return false
    if (rule.behavior != "FREEZE" || "complete.freeze" in capabilities || isTeamTask == true) return false
    if ((schemeFrequency ?: frequency) in setOf(0, -1)) return false
    if (countProgress != null && increment < countProgress.targetCount - countProgress.currentCount) return false
    // Older phones omit the current cycle. Do not assume this is the last one.
    return rule.mode != "COUNT" || currentCycle == null || rule.targetCycleCount == null ||
        currentCycle >= rule.targetCycleCount
}

internal class TaskStore(private val scope: CoroutineScope, private val globalStore: AppStoreImpl) {
    data class TaskState(
        val categories: List<TaskCategory> = emptyList(),
        val archivedCategories: List<TaskCategory> = emptyList(),
        val currentCategoryId: Long? = null,
        val items: List<TodoItem> = emptyList(),
        val editing: TodoItem? = null,
        val pageState: PageState = PageState.Loading,
        val loading: Boolean = false,
    )

    val state = MutableStateFlow(TaskState())
    val action = TaskAction(scope, globalStore::refreshRewards)
    private var refresh: Job? = null

    init { onRefresh() }

    fun onRefresh(category: Long? = state.value.currentCategoryId, reloadLists: Boolean = true) {
        refresh?.cancel()
        val previous = state.value
        state.value = previous.copy(loading = true, currentCategoryId = category,
            pageState = if (category != previous.currentCategoryId) PageState.Loading else previous.pageState)
        refresh = scope.launch {
            while (!globalStore.isReadyToCall) delay(500)
            taskResult {
                val all = if (reloadLists) {
                    ApiServiceImpl.getTaskCategories().dataOrThrow().filter { it.canHoldTasks() }.sortedBy { it.order }
                } else previous.categories + previous.archivedCategories
                val (visible, archived) = all.partition { it.isNotArchived() }
                val view = TaskView.entries.find { it.key == (category ?: TaskView.ALL.key) }
                val id = view?.key ?: category?.takeIf { id -> visible.any { it.id == id } } ?: visible.firstOrNull()?.id
                val records = view?.load() ?: id?.let { ApiServiceImpl.getTasks(it).dataOrThrow() }.orEmpty()
                val tasks = records.mapNotNull { task ->
                    task.id?.let { TodoItem(it, task.nameExtended.ifBlank { task.name }, task, task.status == 1, task) }
                }
                ensureActive()
                state.value.copy(
                    categories = visible,
                    archivedCategories = archived,
                    currentCategoryId = id,
                    items = tasks,
                    editing = state.value.editing?.let { active -> tasks.find { it.id == active.id } },
                    loading = false,
                    pageState = if (tasks.isEmpty()) PageState.Empty else PageState.Content
                )
            }.onSuccess { state.value = it }
                .onFailure { state.value = state.value.copy(loading = false, pageState = PageState.Error(it.message.orEmpty())) }
        }
    }

    fun open(item: TodoItem?) {
        action.clear()
        state.value = state.value.copy(editing = item)
    }

    var freezeConfirmation by mutableStateOf<Pair<TodoItem, Int>?>(null)
        private set

    fun confirmCompletion(proceed: Boolean) {
        val (item, amount) = freezeConfirmation ?: return
        freezeConfirmation = null
        if (proceed && !state.value.loading && item in state.value.items) submitCompletion(item, amount)
    }

    fun complete(item: TodoItem, amount: Int = 1) {
        if (item.task.needsFreezeNotice(amount, globalStore.cloudInfo?.capabilities.orEmpty())) {
            freezeConfirmation = item to amount
        } else submitCompletion(item, amount)
    }

    private fun submitCompletion(item: TodoItem, amount: Int) {
        val progress = item.task.countProgress
        val params = mutableListOf("id" to item.id.toString(), "ui" to "false")
        if (progress != null) {
            params += "count" to amount.toString()
            params += "count_set_type" to "relative"
        }
        action.submit("complete", params, Res.string.taskx_recorded) { onRefresh(reloadLists = false) }
    }

    fun category(name: String?, id: Long?, hidden: Boolean?, done: () -> Unit) {
        val params = buildList {
            add("type" to "tasks")
            id?.let { add("edit_id" to it.toString()) }
            name?.let { add("name" to it) }
            hidden?.let { add("hidden" to it.toString()) }
        }
        action.submit("category", params, Res.string.taskx_saved) {
            done()
            onRefresh(if (hidden == false) id else state.value.currentCategoryId)
        }
    }
}
