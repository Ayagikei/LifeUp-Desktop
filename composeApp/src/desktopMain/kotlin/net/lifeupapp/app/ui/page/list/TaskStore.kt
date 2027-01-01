package net.lifeupapp.app.ui.page.list

import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import net.lifeupapp.app.ui.component.*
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
import net.lifeupapp.app.datasource.PhoneRejection
import net.lifeupapp.app.datasource.net.ApiError
import net.lifeupapp.app.datasource.net.HttpException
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

internal class TaskAction(
    private val scope: CoroutineScope,
    private val refreshWallet: () -> Unit = {},
    private val reloadCount: () -> Unit = {},
) {
    var busy by mutableStateOf(false)
        private set
    var success by mutableStateOf<StringResource?>(null)
        private set
    var failure by mutableStateOf<Throwable?>(null)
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
                    .onFailure {
                        failure = it
                        // Android may have persisted progress and proportional rewards before rejecting completion.
                        if (api == "complete" && params.any { field -> field.first == "count" }) {
                            refreshWallet()
                            reloadCount()
                        }
                    }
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
internal fun taskFailureLabel(error: Throwable): String = when {
    error is PhoneRejection -> error.message.orEmpty()
    error is HttpException && error.error == ApiError.AuthenticationError -> stringResource(Res.string.desk_auth)
    error is HttpException && error.error == ApiError.LifeUpNotRunning -> stringResource(Res.string.desk_check_phone)
    else -> stringResource(Res.string.taskx_failed)
}

@Composable
internal fun TaskNotice(action: TaskAction, floating: Boolean = false) {
    TaskFeedback(action.busy, action.success, action.failure, floating, action::clear)
}

@Composable
internal fun TaskFeedback(busy: Boolean, success: StringResource?, failure: Throwable?, floating: Boolean, dismiss: () -> Unit) {
    val label = when {
        busy -> stringResource(Res.string.taskx_saving)
        failure != null -> taskFailureLabel(failure)
        else -> success?.let { stringResource(it) } ?: return
    }
    FeedbackBanner(label, when {
        busy -> FeedbackTone.Busy
        failure != null -> FeedbackTone.Error
        else -> FeedbackTone.Success
    }, floating, dismiss)
}

internal fun Task.matchesQuery(query: String): Boolean =
    name.contains(query, true) || nameExtended.contains(query, true) ||
        notes.contains(query, true) || subTasks.any { it.todo.contains(query, true) }

// Android uses zero for its editable default list and negative IDs for aggregate views.
internal fun TaskCategory.canHoldTasks() = id != null && id >= 0 && type == 0

internal enum class TaskView(val key: Long, val label: StringResource, val path: String?, val phoneType: Int?) {
    ALL(-1, Res.string.taskx_all, null, null),
    DAY(-2, Res.string.taskx_day, "daily", 10),
    WEEK(-3, Res.string.taskx_week, "weekly", 11),
    MONTH(-4, Res.string.taskx_month, "monthly", 12);

    // Picker keys are local. Category writes must always use the phone row's real id.
    fun source(rows: List<TaskCategory>) = rows.firstOrNull {
        if (this == ALL) it.id == key else it.type == phoneType
    }

    suspend fun load(): List<Task> = if (path == null) ApiServiceImpl.getAllTasks()
        else ApiServiceImpl.read("/smart_lists/$path/tasks?withSubTasks=true")
}

internal fun taskViews(rows: List<TaskCategory>): List<TaskView> =
    TaskView.entries.filter { it == TaskView.ALL || it.source(rows)?.isNotArchived() == true }
        .sortedBy { it.source(rows)?.order ?: Int.MIN_VALUE }

internal fun Task.needsFreezeNotice(increment: Int, capabilities: Set<String>): Boolean {
    val rule = repeatEndCondition ?: return false
    if (rule.behavior != "FREEZE" || "complete.freeze" in capabilities || isTeamTask == true) return false
    if ((schemeFrequency ?: frequency) in setOf(0, -1)) return false
    if (countProgress != null && increment < countProgress.targetCount - countProgress.currentCount) return false
    // Older phones omit the current cycle. Do not assume this is the last one.
    return rule.mode != "COUNT" || currentCycle == null || rule.targetCycleCount == null ||
        currentCycle >= rule.targetCycleCount
}

internal fun TaskCountProgress.incrementForCompletion(amount: Int) =
    if (currentCount >= targetCount) 0 else amount

internal class TaskStore(private val scope: CoroutineScope, private val globalStore: AppStoreImpl) {
    data class TaskState(
        val categories: List<TaskCategory> = emptyList(),
        val smartCategories: List<TaskCategory> = emptyList(),
        val archivedCategories: List<TaskCategory> = emptyList(),
        val currentCategoryId: Long? = null,
        val items: List<TodoItem> = emptyList(),
        val editing: TodoItem? = null,
        val pageState: PageState = PageState.Loading,
        val loading: Boolean = false,
    )

    val state = MutableStateFlow(TaskState())
    val action = TaskAction(scope, globalStore::refreshRewards) { onRefresh(reloadLists = false) }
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
                    ApiServiceImpl.getTaskCategories().dataOrThrow().sortedBy { it.order }
                } else previous.smartCategories + previous.categories + previous.archivedCategories
                val smart = all.filter { it.id != null && (it.id == TaskView.ALL.key || it.type >= 10) }
                val (visible, archived) = all.filter { it.canHoldTasks() }.partition { it.isNotArchived() }
                val view = taskViews(smart).find { it.key == category }
                    ?: TaskView.ALL.takeUnless { visible.any { row -> row.id == category } }
                val id = view?.key ?: requireNotNull(category)
                ensureActive()
                // List edits are already committed even if the following task query fails.
                state.value = state.value.copy(categories = visible, smartCategories = smart,
                    archivedCategories = archived, currentCategoryId = id)
                val records = view?.load() ?: ApiServiceImpl.getTasks(id).dataOrThrow()
                val tasks = records.mapNotNull { task ->
                    task.id?.let { TodoItem(it, task.nameExtended.ifBlank { task.name }, task, task.status == 1, task) }
                }
                ensureActive()
                state.value.copy(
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
        val snapshot = state.value
        if (snapshot.loading || snapshot.pageState != PageState.Content || item !in snapshot.items) return
        val progress = item.task.countProgress
        val params = mutableListOf("id" to item.id.toString(), "ui" to "false")
        if (progress != null) {
            params += "count" to progress.incrementForCompletion(amount).toString()
            params += "count_set_type" to "relative"
        }
        action.submit("complete", params, Res.string.taskx_recorded) { onRefresh(reloadLists = false) }
    }

    fun category(name: String?, id: Long?, hidden: Boolean?, order: Int? = null, done: () -> Unit) {
        val params = buildList {
            add("type" to "tasks")
            id?.let { add("edit_id" to it.toString()) }
            name?.let { add("name" to it) }
            order?.let { add("order" to it.toString()) }
            hidden?.let { add("hidden" to it.toString()) }
        }
        action.submit("category", params, Res.string.taskx_saved) {
            done()
            onRefresh(if (hidden == false) id else state.value.currentCategoryId)
        }
    }
}
