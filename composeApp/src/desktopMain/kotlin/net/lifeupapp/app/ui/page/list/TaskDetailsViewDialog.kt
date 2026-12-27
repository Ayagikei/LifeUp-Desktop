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
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.style.TextDecoration
import net.lifeupapp.app.ui.view.ClickableTextWithUrl
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

private enum class TaskCommand(val api: String, val title: StringResource, val question: StringResource) {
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
    val draft = remember(task) { task.draft() }
    val title = stringResource(if (editing) Res.string.taskx_edit else Res.string.task_details_title)
    Dialog(title, { if (!action.busy) model.open(null) }, scrollContent = !editing) {
        if (editing) {
            TaskEditor(draft, state.categories, action, item.id, catalog = catalog, cancel = { editing = false; action.clear() }) {
                editing = false
                model.onRefresh(it)
            }
        } else Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            ClickableTextWithUrl(task.name, style = MaterialTheme.typography.h6)
            if (task.notes.isNotBlank()) ClickableTextWithUrl(task.notes)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DeskButton({ action.clear(); editing = true }, enabled = !busy) { Text(stringResource(Res.string.taskx_edit)) }
                DeskOutline({ action.clear(); template = true }, enabled = !busy) {
                    Text(stringResource(Res.string.taskx_as_template))
                }
            }
            TaskNotice(action)
            if (state.pageState is net.lifeupapp.app.ui.view.PageState.Error) {
                DeskTextButton({ model.onRefresh() }) { Text(stringResource(Res.string.taskx_refresh_failed)) }
            }
            TaskSummary(task, draft, catalog, state.categories.firstOrNull { it.id == task.categoryId }?.name)
            task.countProgress?.let { progress ->
                var amount by remember(progress) { mutableStateOf("1") }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Field(Res.string.taskx_increment, amount, Modifier.weight(1f)) { amount = it }
                    val count = amount.toIntOrNull() ?: 0
                    val remaining = progress.targetCount - progress.currentCount
                    DeskOutline({
                        val fields = listOf("id" to item.id.toString(), "ui" to "false",
                            "count" to count.toString(), "count_set_type" to "relative")
                        action.submit("complete", fields, Res.string.taskx_recorded) { model.onRefresh(reloadLists = false) }
                    }, enabled = !busy && count in 1..remaining && task.isFrozen != true) {
                        Text(stringResource(if (count == remaining) Res.string.taskx_complete else Res.string.taskx_record))
                    }
                }
            }
            Subtasks(item, action, catalog, busy) { model.onRefresh(reloadLists = false) }
            Divider()
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TaskCommand.entries.filterNot {
                    it == TaskCommand.DELETE || it == TaskCommand.GIVE_UP ||
                        (it == TaskCommand.FREEZE && task.isFrozen == true) ||
                        (it == TaskCommand.UNFREEZE && task.isFrozen == false)
                }.forEach { command ->
                    DeskOutline({ pending = command }, enabled = !busy) { Text(stringResource(command.title)) }
                }
                Spacer(Modifier.weight(1f))
                MoreActions(!busy) { close ->
                    DropdownMenuItem({ close(); pending = TaskCommand.GIVE_UP }) {
                        Text(stringResource(Res.string.task_give_up))
                    }
                    Divider(Modifier.padding(vertical = 5.dp))
                    DropdownMenuItem({ close(); pending = TaskCommand.DELETE }) {
                        Text(stringResource(Res.string.task_delete), color = MaterialTheme.colors.error)
                    }
                }
            }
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
                    model.onRefresh(reloadLists = false)
                }
            }
        )
    }
    if (template) Dialog(stringResource(Res.string.taskx_as_template), { template = false }) {
        var name by remember { mutableStateOf(task.name) }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Field(Res.string.template_name, name) { name = it }
            Text(stringResource(Res.string.taskx_template_limit))
            TaskNotice(action)
            DeskButton({
                val fields = listOf("method" to "create", "name" to name, "from_task_id" to item.id.toString())
                action.submit("task_template", fields, Res.string.taskx_saved) { template = false }
            }, enabled = !busy && name.isNotBlank()) { Text(stringResource(Res.string.template_create)) }
        }
    }
}

@Composable
internal fun TaskSummary(task: Task, draft: TaskDraft, catalog: RewardCatalog, category: String?) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        category?.let { MetaChip(it) }
        if (task.isFrozen == true) MetaChip(stringResource(Res.string.taskx_frozen))
        MetaChip(getFrequencyText(draft.frequency))
        draft.days.filter { it in 1..7 }.forEach { day ->
            MetaChip(DayOfWeek.of(day).getDisplayName(TextStyle.SHORT, Locale.getDefault()))
        }
        task.countProgress?.let { MetaChip(stringResource(Res.string.task_count_progress) + "  ${it.currentCount}/${it.targetCount}") }
    }
    val reward = task.rewards()
    if (!reward.empty) {
        AppCard {
            Text(stringResource(Res.string.task_details_rewards), style = MaterialTheme.typography.subtitle1)
            RewardStrip(reward, catalog, Modifier.padding(top = 10.dp))
            RewardRetry(catalog)
            if (catalog.skills.isNotEmpty() && task.skillIds.any { it !in catalog.skills }) {
                Text(stringResource(Res.string.taskx_skill_missing), style = MaterialTheme.typography.caption)
            }
            if (catalog.items.isNotEmpty() && reward.items.any { it.itemId !in catalog.items }) {
                Text(stringResource(Res.string.desk_reward_item_unavailable), style = MaterialTheme.typography.caption)
            }
        }
    }
    listOf(Res.string.taskx_start to draft.start, Res.string.task_deadline to draft.deadline,
        Res.string.taskx_reminder to draft.reminder).forEach { (label, date) ->
        if (date != null) Text(stringResource(label) + "   " + formatTime(date))
    }
    if (draft.hasEnd) {
        val end = draft.end?.let { formatTime(it) } ?: stringResource(Res.string.taskx_after, draft.cycles)
        Text(stringResource(Res.string.task_repeat_end) + "   " + end + "   " +
            stringResource(if (draft.freezeAtEnd) Res.string.task_freeze else Res.string.taskx_stop))
    }
    if (draft.words.isNotBlank()) Text(stringResource(Res.string.taskx_words) + "   " + draft.words)
}

@Composable
private fun Subtasks(item: TodoItem, action: TaskAction, catalog: RewardCatalog, busy: Boolean, refresh: () -> Unit) {
    val main = "main_id" to item.id.toString()
    var editing by remember { mutableStateOf<SubTask?>(null) }
    var deleting by remember { mutableStateOf<SubTask?>(null) }
    var title by remember { mutableStateOf("") }
    Text(stringResource(Res.string.task_details_subtasks), style = MaterialTheme.typography.subtitle1)
    item.task.subTasks.forEach { sub ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(sub.status == 1, { done ->
                val operation = if (done) "complete" else "undo_complete"
                action.submit("subtask_operation", listOf(main, "edit_id" to sub.id.toString(), "operation" to operation),
                    Res.string.taskx_saved, refresh)
            }, enabled = !busy)
            Column(Modifier.weight(1f)) {
                ClickableTextWithUrl(sub.todo, style = MaterialTheme.typography.body1.copy(
                    textDecoration = if (sub.status == 1) TextDecoration.LineThrough else null))
                RewardStrip(sub.rewards(item.task), catalog, Modifier.padding(top = 6.dp))
            }
            EditActions(stringResource(Res.string.taskx_edit), stringResource(Res.string.task_delete),
                { editing = sub; title = sub.todo }, { deleting = sub }, !busy)
        }
    }
    Field(if (editing == null) Res.string.task_add_subtask else Res.string.taskx_subtitle, title) { title = it }
    FlowRow {
        DeskOutline({
            val fields = mutableListOf(main, "todo" to title)
            editing?.let { fields += "edit_id" to it.id.toString() }
            action.submit("subtask", fields, Res.string.taskx_saved) {
                editing = null
                title = ""
                refresh()
            }
        }, enabled = title.isNotBlank() && !busy) {
            Text(stringResource(if (editing == null) Res.string.task_add_subtask else Res.string.task_save))
        }
        if (editing != null) DeskTextButton({ editing = null; title = "" }) { Text(stringResource(Res.string.cancel)) }
    }
    deleting?.let { sub ->
        ConfirmDialog(
            stringResource(Res.string.task_delete), stringResource(Res.string.taskx_delete_sub, sub.todo),
            onDismiss = { deleting = null },
            onConfirm = {
                deleting = null
                val fields = listOf(main, "edit_id" to sub.id.toString(), "operation" to "delete")
                action.submit("subtask_operation", fields, Res.string.taskx_saved) {
                    if (editing?.id == sub.id) { editing = null; title = "" }
                    refresh()
                }
            }
        )
    }
}
