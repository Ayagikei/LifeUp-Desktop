package net.lifeupapp.app.ui.page.history

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.datasource.ApiServiceImpl
import net.lifeupapp.app.datasource.data.Task
import net.lifeupapp.app.ui.AppStoreImpl
import net.lifeupapp.app.ui.page.list.TaskAction
import net.lifeupapp.app.ui.page.list.taskResult
import net.lifeupapp.app.ui.view.PageState
import org.jetbrains.compose.resources.StringResource

internal enum class HistoryCommand(val operation: String, val title: StringResource, val prompt: StringResource) {
    COMPLETE("complete", Res.string.taskx_complete, Res.string.taskx_complete_confirm),
    UNDO("undo_complete", Res.string.history_undo, Res.string.taskx_undo_confirm),
    RESTART("restart", Res.string.history_restart, Res.string.taskx_restart_confirm),
    GIVE_UP("set_to_give_up", Res.string.taskx_mark_given_up, Res.string.taskx_change_status),
    OVERDUE("set_to_overdue", Res.string.taskx_mark_overdue, Res.string.taskx_change_status),
    TIME("edit_completed_time", Res.string.taskx_edit_time, Res.string.taskx_time_confirm),
    DELETE("delete", Res.string.history_delete, Res.string.taskx_delete_record);

    fun available(status: Int) = when (this) {
        COMPLETE -> status in 2..3
        UNDO, TIME -> status == 1
        GIVE_UP -> status != 3
        OVERDUE -> status != 2
        else -> true
    }
}

internal class HistoryStore(private val scope: CoroutineScope, private val globalStore: AppStoreImpl) {
    data class State(
        val pageState: PageState = PageState.Loading,
        val items: List<Task> = emptyList(),
        val hasMore: Boolean = false,
        val loading: Boolean = false,
        val moreError: Boolean = false,
        val offset: Int = 0,
    )

    val state = MutableStateFlow(State())
    val action = TaskAction(scope, globalStore::refreshRewards)
    private val pageSize = 50

    init { load() }

    fun load(append: Boolean = false, keepRange: Boolean = false) {
        val previous = state.value
        if (previous.loading || (append && !previous.hasMore)) return
        state.value = previous.copy(loading = true)
        scope.launch {
            while (!globalStore.isReadyToCall) delay(500)
            val offset = if (append) previous.offset else 0
            val limit = if (keepRange && !append) maxOf(previous.offset, pageSize) else pageSize
            taskResult { ApiServiceImpl.getHistory(offset, limit) }.onSuccess { page ->
                val items = if (append) (previous.items + page).distinctBy { it.id } else page
                state.value = State(
                    pageState = if (items.isEmpty()) PageState.Empty else PageState.Content,
                    items = items,
                    hasMore = page.size == limit,
                    offset = offset + page.size,
                )
            }.onFailure {
                state.value = if (append) previous.copy(moreError = true)
                else State(pageState = PageState.Error(it.message.orEmpty()))
            }
        }
    }

    fun operate(task: Task, command: HistoryCommand, time: Long?) {
        val id = task.id ?: return
        val fields = mutableListOf("id" to id.toString(), "operation" to command.operation)
        if (command == HistoryCommand.TIME) fields += "completed_time" to (time ?: return).toString()
        action.submit("history_operation", fields, Res.string.taskx_saved) { load(keepRange = true) }
    }
}
