package net.lifeupapp.app.ui.page.list

import androidx.compose.foundation.layout.*
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.datasource.data.SubTask
import net.lifeupapp.app.datasource.data.Task
import net.lifeupapp.app.ui.component.*
import net.lifeupapp.app.ui.page.list.add.Field
import net.lifeupapp.app.ui.theme.AppDimens
import net.lifeupapp.app.ui.theme.LocalAppPalette
import org.jetbrains.compose.resources.stringResource

// Android accepts a signed order key, not a position or a list of replacement children.
internal fun subtaskFields(mainId: Long, old: SubTask?, title: String, order: String): List<Pair<String, String>> {
    val rank = order.toIntOrNull() ?: return emptyList()
    val orderChanged = old == null || (old.order ?: 0) != rank
    if (title.isBlank() || (old?.todo == title && !orderChanged)) return emptyList()
    return buildList {
        add("main_id" to mainId.toString())
        if (old != null) add("edit_id" to old.id.toString())
        if (old?.todo != title) add("todo" to title)
        if (orderChanged) add("order" to rank.toString())
    }
}

@Composable
internal fun EditSubtasks(task: Task, action: TaskAction, catalog: RewardCatalog, refresh: () -> Unit, stale: Boolean) {
    val busy = action.busy || stale
    val mainId = task.id ?: return
    var adding by remember(mainId) { mutableStateOf(false) }
    var editing by remember(mainId) { mutableStateOf<SubTask?>(null) }
    var deleting by remember(mainId) { mutableStateOf<SubTask?>(null) }
    val hint = stringResource(Res.string.task_sub_immediate)
    DetailSection(stringResource(Res.string.task_details_subtasks)) {
        Text(hint, style = MaterialTheme.typography.body2, color = LocalAppPalette.current.muted)
        task.subTasks.forEach { sub ->
            key(sub.id) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space8)) {
                    sub.order?.let { MetaChip(it.toString()) }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppDimens.space4)) {
                        Text(sub.todo, style = MaterialTheme.typography.body1)
                        RewardStrip(sub.rewards(task), catalog)
                    }
                    EditActions(stringResource(Res.string.taskx_edit), stringResource(Res.string.task_delete),
                        { action.clear(); editing = sub }, { deleting = sub }, !busy)
                }
            }
        }
        DeskOutline({ action.clear(); adding = true }, enabled = !busy) {
            Text(stringResource(Res.string.task_add_subtask))
        }
    }
    if (adding || editing != null) {
        val old = editing
        val close = { adding = false; editing = null }
        Dialog(stringResource(if (adding) Res.string.task_add_subtask else Res.string.task_sub_edit),
            { if (!action.busy) close() }, preferredHeight = 420.dp) {
            var title by remember { mutableStateOf(old?.todo.orEmpty()) }
            var order by remember { mutableStateOf((old?.order ?: 0).toString()) }
            val fields = subtaskFields(mainId, old, title, order)
            Column(verticalArrangement = Arrangement.spacedBy(AppDimens.space12)) {
                Text(hint, style = MaterialTheme.typography.body2, color = LocalAppPalette.current.muted)
                Field(Res.string.taskx_subtitle, title) { title = it }
                Field(Res.string.task_sub_order, order) { order = it }
                if (order.toIntOrNull() == null) Text(stringResource(Res.string.task_sub_invalid_order),
                    style = MaterialTheme.typography.caption, color = MaterialTheme.colors.error)
                TaskNotice(action)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppDimens.space8, Alignment.End)) {
                    DeskTextButton(close, enabled = !busy) { Text(stringResource(Res.string.cancel)) }
                    DeskButton({
                        action.submit("subtask", fields, Res.string.task_sub_saved) { close(); refresh() }
                    }, enabled = !busy && fields.isNotEmpty() && (old == null || old in task.subTasks)) {
                        Text(stringResource(if (adding) Res.string.task_add_subtask else Res.string.task_save))
                    }
                }
            }
        }
    }
    deleting?.let { sub ->
        ConfirmDialog(stringResource(Res.string.task_delete), stringResource(Res.string.taskx_delete_sub, sub.todo) + "\n\n" + hint,
            onDismiss = { deleting = null },
            onConfirm = {
                deleting = null
                val fields = listOf("main_id" to mainId.toString(), "edit_id" to sub.id.toString(), "operation" to "delete")
                if (!busy && sub in task.subTasks) action.submit("subtask_operation", fields, Res.string.task_sub_saved, refresh)
            })
    }
}
