@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package net.lifeupapp.app.ui.page.list

import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.datasource.data.*
import net.lifeupapp.app.ui.component.*
import net.lifeupapp.app.ui.page.list.add.*
import net.lifeupapp.app.ui.theme.AppDimens
import net.lifeupapp.app.ui.theme.LocalAppPalette
import net.lifeupapp.app.ui.view.ClickableTextWithUrl
import net.lifeupapp.app.ui.view.PageState
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

internal enum class TaskCommand(val api: String, val title: StringResource, val question: StringResource) {
    FREEZE("freeze", Res.string.task_freeze, Res.string.taskx_freeze_confirm),
    UNFREEZE("unfreeze", Res.string.task_unfreeze, Res.string.taskx_unfreeze_confirm),
    GIVE_UP("give_up", Res.string.task_give_up, Res.string.taskx_give_up_confirm),
    DELETE("delete_task", Res.string.task_delete, Res.string.taskx_delete_confirm)
}

@Composable
internal fun TaskDetailsViewDialog(item: TodoItem, model: TaskStore, catalog: RewardCatalog) {
    val state by model.state.collectAsState()
    val action = model.action
    val busy = action.busy || state.loading
    var editing by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<TaskCommand?>(null) }
    var template by remember { mutableStateOf(false) }
    val task = item.task
    val title = stringResource(if (editing) Res.string.taskx_edit else Res.string.task_details_title)
    val refresh = { model.onRefresh(reloadLists = false) }
    Dialog(title, { if (!action.busy) model.open(null) }, scrollContent = !editing) {
        if (editing) {
            // Keep the edit baseline stable while immediate child writes reload the live task.
            val initial = remember(item.id) { task.draft() }
            TaskEditor(initial, state.categories, action, item.id, catalog = catalog,
                editingTask = task, refreshSubtasks = refresh, refreshing = state.loading, refreshFailed = state.pageState is PageState.Error,
                cancel = { editing = false; action.clear() }) {
                editing = false
                model.onRefresh(it)
            }
        } else {
            TaskDetailsBody(task, catalog, state.categories.firstOrNull { it.id == task.categoryId }?.name, action,
                loading = state.loading, failed = state.pageState is PageState.Error,
                edit = { action.clear(); editing = true }, saveTemplate = { action.clear(); template = true },
                complete = { model.complete(item, it) }, refresh = refresh, command = { pending = it })
        }
    }
    pending?.let { command ->
        ConfirmDialog(
            stringResource(command.title), stringResource(command.question, task.name),
            onDismiss = { pending = null },
            onConfirm = {
                pending = null
                action.submit(command.api, listOf("id" to item.id.toString()), Res.string.taskx_saved) {
                    model.state.value = model.state.value.copy(editing = null)
                    refresh()
                }
            }
        )
    }
    if (template) Dialog(stringResource(Res.string.taskx_as_template), { if (!action.busy) template = false }) {
        var name by remember { mutableStateOf(task.name) }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Field(Res.string.template_name, name) { name = it }
            if ("task_template.apply" !in net.lifeupapp.app.ui.component.rememberApiCapabilities()) {
                Text(stringResource(Res.string.taskx_template_limit))
            }
            TaskNotice(action)
            DeskButton({
                val fields = listOf("method" to "create", "name" to name, "from_task_id" to item.id.toString())
                action.submit("task_template", fields, Res.string.taskx_saved) { template = false }
            }, enabled = !busy && name.isNotBlank()) { Text(stringResource(Res.string.template_create)) }
        }
    }
}

@Composable
internal fun TaskDetailsBody(
    task: Task, catalog: RewardCatalog, category: String?, action: TaskAction,
    loading: Boolean = false, failed: Boolean = false,
    edit: () -> Unit = {}, saveTemplate: () -> Unit = {}, complete: (Int) -> Unit = {},
    refresh: () -> Unit = {}, command: (TaskCommand) -> Unit = {},
) {
    val busy = loading || failed || action.busy
    val draft = remember(task) { task.draft() }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AppDimens.space16)) {
        DetailSection {
            ClickableTextWithUrl(task.name, style = MaterialTheme.typography.h6)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(AppDimens.space8),
                verticalArrangement = Arrangement.spacedBy(AppDimens.space4)) {
                category?.let { MetaChip(it) }
                MetaChip(stringResource(if (task.status == 1) Res.string.task_details_completed else Res.string.task_details_pending))
                if (task.isFrozen == true) MetaChip(stringResource(Res.string.taskx_frozen))
            }
            if (task.notes.isNotBlank()) ClickableTextWithUrl(task.notes)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(AppDimens.space8),
                verticalArrangement = Arrangement.spacedBy(AppDimens.space8)) {
                DeskButton(edit, enabled = !busy) { Text(stringResource(Res.string.taskx_edit)) }
                DeskOutline(saveTemplate, enabled = !busy) { Text(stringResource(Res.string.taskx_as_template)) }
            }
        }
        TaskNotice(action)
        if (failed) DeskTextButton(refresh, enabled = !loading && !action.busy) { Text(stringResource(Res.string.taskx_refresh_failed)) }
        TaskStatus(task, busy, complete, command)
        TaskRewards(task, catalog)
        TaskSchedule(task, draft)
        if (task.subTasks.isNotEmpty()) DetailSection(stringResource(Res.string.task_details_subtasks)) {
            task.subTasks.forEach { sub ->
                key(sub.id) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        DeskCheckbox("", sub.status == 1, Modifier.semantics { contentDescription = sub.todo },
                            enabled = !busy && task.id != null) { done ->
                            val operation = if (done) "complete" else "undo_complete"
                            val fields = listOf("main_id" to task.id.toString(), "edit_id" to sub.id.toString(), "operation" to operation)
                            action.submit("subtask_operation", fields, Res.string.taskx_saved, refresh)
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppDimens.space4)) {
                            ClickableTextWithUrl(sub.todo, style = MaterialTheme.typography.body1.copy(
                                textDecoration = if (sub.status == 1) TextDecoration.LineThrough else null))
                            RewardStrip(sub.rewards(task), catalog)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TaskStatus(task: Task, busy: Boolean, complete: (Int) -> Unit, command: (TaskCommand) -> Unit) {
    val progress = task.countProgress
    val canComplete = !busy && task.isFrozen != true && task.status != 1
    DetailSection(stringResource(Res.string.task_details_status)) {
        if (progress != null) {
            DetailFact(stringResource(Res.string.task_count_progress), "${progress.currentCount} / ${progress.targetCount}")
            var amount by remember(progress) { mutableStateOf("1") }
            val count = amount.toIntOrNull() ?: 0
            val remaining = progress.targetCount - progress.currentCount
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space8)) {
                if (remaining <= 0) {
                    DeskButton({ complete(0) }, enabled = canComplete) { Text(stringResource(Res.string.taskx_complete)) }
                } else {
                    Field(Res.string.taskx_increment, amount, Modifier.weight(1f)) { amount = it }
                    DeskButton({ complete(count) }, enabled = canComplete && count in 1..remaining) {
                        Text(stringResource(if (count == remaining) Res.string.taskx_complete else Res.string.taskx_record))
                    }
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(AppDimens.space8),
            verticalArrangement = Arrangement.spacedBy(AppDimens.space8)) {
            if (progress == null && task.status != 1 && task.isFrozen != true && task.taskType != 2 && task.taskType != 4) {
                DeskButton({ complete(1) }, enabled = canComplete) { Text(stringResource(Res.string.taskx_complete)) }
            }
            if (task.isFrozen != true) DeskOutline({ command(TaskCommand.FREEZE) }, enabled = !busy) {
                Text(stringResource(Res.string.task_freeze))
            }
            if (task.isFrozen != false) DeskOutline({ command(TaskCommand.UNFREEZE) }, enabled = !busy) {
                Text(stringResource(Res.string.task_unfreeze))
            }
            MoreActions(!busy) { close ->
                DropdownMenuItem({ close(); command(TaskCommand.GIVE_UP) }) { Text(stringResource(Res.string.task_give_up)) }
                Divider(color = LocalAppPalette.current.border)
                DropdownMenuItem({ close(); command(TaskCommand.DELETE) }) {
                    Text(stringResource(Res.string.task_delete), color = MaterialTheme.colors.error)
                }
            }
        }
        if (task.taskType == 4) Text(stringResource(Res.string.task_timed_phone),
            style = MaterialTheme.typography.caption, color = LocalAppPalette.current.muted)
        if (task.taskType == 2) Text(stringResource(Res.string.taskx_penalty),
            style = MaterialTheme.typography.caption, color = LocalAppPalette.current.muted)
    }
}

@Composable
private fun TaskRewards(task: Task, catalog: RewardCatalog) {
    val reward = task.rewards()
    if (!reward.empty || task.words.isNotBlank()) DetailSection(stringResource(Res.string.task_details_rewards)) {
        if (!reward.empty) {
            RewardStrip(reward, catalog)
            RewardRetry(catalog)
            if (catalog.skillLabels.isNotEmpty() && task.skillIds.any { it !in catalog.skillLabels }) {
                Text(stringResource(Res.string.taskx_skill_missing), style = MaterialTheme.typography.caption)
            }
            if (catalog.items.isNotEmpty() && reward.items.any { it.itemId !in catalog.items }) {
                Text(stringResource(Res.string.desk_reward_item_unavailable), style = MaterialTheme.typography.caption)
            }
        }
        if (task.words.isNotBlank()) DetailFact(stringResource(Res.string.taskx_words), task.words)
    }
}

@Composable
private fun TaskSchedule(task: Task, draft: TaskDraft) {
    DetailSection(stringResource(Res.string.taskx_schedule)) {
        DetailFact(stringResource(Res.string.task_details_frequency), getFrequencyText(draft.frequency, draft.days))
        if (draft.startAtDeadline) DetailFact(stringResource(Res.string.taskx_start), stringResource(Res.string.desk_start_on_due))
        else draft.start?.let { DetailFact(stringResource(Res.string.taskx_start), formatTime(it)) }
        draft.deadline?.let { DetailFact(stringResource(Res.string.task_deadline), formatTime(it)) }
        val reminder = draft.relativeReminderLabel() ?: task.remindTime.realDate()?.let { formatTime(it) }
        reminder?.let { DetailFact(stringResource(Res.string.taskx_reminder), it) }
        if (draft.hasEnd) {
            val end = draft.end?.let { formatTime(it) } ?: stringResource(Res.string.taskx_after, draft.cycles)
            val behavior = stringResource(if (draft.freezeAtEnd) Res.string.task_freeze else Res.string.taskx_stop)
            DetailFact(stringResource(Res.string.task_repeat_end), "$end · $behavior")
        }
    }
}
