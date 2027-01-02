package net.lifeupapp.app.ui.page.template

import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import net.lifeupapp.app.base.json
import net.lifeupapp.app.datasource.PhoneRejection
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.ui.component.*
import net.lifeupapp.app.ui.page.list.*
import net.lifeupapp.app.ui.page.list.Dialog
import net.lifeupapp.app.ui.page.list.add.*
import net.lifeupapp.app.ui.theme.LocalAppPalette
import org.jetbrains.compose.resources.stringResource
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal fun supportsPhoneCreation(capabilities: Set<String>) =
    "task_template.preview" in capabilities && "task_template.apply" in capabilities

internal fun templateChangeFields(
    target: TaskTemplate?, patch: Boolean, name: String, todo: String, notes: String
): List<Pair<String, String>> {
    if (name.isBlank()) return emptyList()
    if (target == null) return if (todo.isBlank()) emptyList() else
        listOf("method" to "create", "name" to name, "todo" to todo, "notes" to notes)
    val original = target.draft()
    if (patch && todo != original.name && todo.isBlank()) return emptyList()
    val edits = buildList {
        if (name != target.name) add("name" to name)
        if (patch && todo != original.name) add("todo" to todo)
        if (patch && notes != original.notes) add("notes" to notes)
    }
    return if (edits.isEmpty()) emptyList() else templateCommand("update", target.id) + edits
}

internal fun templateCommand(method: String, id: Long) = listOf("method" to method, "id" to id.toString())

internal data class PhonePreview(
    val todo: String, val notes: String?, val zone: String, val startMillis: Long?,
    val deadlineMillis: Long?, val reminderMillis: Long?, val subtasks: Int,
    val coin: Long?, val variable: Long?,
) {
    private val format = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.of(zone))
    private fun display(time: Long?) = time?.let { format.format(Instant.ofEpochMilli(it)) }
    val start = display(startMillis)
    val deadline = display(deadlineMillis)
    val reminder = display(reminderMillis)
    fun rewards(draft: TaskDraft): Rewards {
        val saved = draft.rewardPreview()
        return if (coin == null) saved else saved.copy(coins = coin, variable = variable ?: 0L)
    }
}

internal fun phonePreview(raw: Map<String, JsonElement>): PhonePreview {
    val zone = ZoneId.of(raw.getValue("time_zone").jsonPrimitive.content)
    fun time(key: String) = raw[key]?.jsonPrimitive?.content?.toLong()
    return PhonePreview(
        raw.getValue("todo").jsonPrimitive.content, raw["notes"]?.jsonPrimitive?.contentOrNull,
        zone.id, time("start_time"), time("deadline"), time("remind_time"),
        raw.getValue("subtask_count").jsonPrimitive.content.toInt(),
        raw["coin"]?.jsonPrimitive?.content?.toLongOrNull(), raw["coin_var"]?.jsonPrimitive?.content?.toLongOrNull(),
    )
}

internal fun decodeTemplate(raw: JsonElement): TaskTemplate =
    json.decodeFromString(if (raw is JsonPrimitive) raw.content else raw.toString())

internal suspend fun readSelection(listed: TaskTemplate, preview: PhonePreview?): TaskTemplate? {
    val fetched = taskResult {
        decodeTemplate(taskRequest("task_template", templateCommand("get", listed.id)).rawData.getValue("template"))
    }
    return resolveSelection(listed, fetched, preview)
}

// Never mix a stale template with a newer preview, even if both have the same title.
internal fun resolveSelection(listed: TaskTemplate, fetched: Result<TaskTemplate>, preview: PhonePreview?): TaskTemplate? {
    val selected = fetched.getOrElse { error ->
        if (error is PhoneRejection) {
            if (error.message == "Template not found: ${listed.id}") return null
            if (preview == null && error.message == "Unknown method: get") return listed
        }
        throw error
    }
    if (selected != listed) return null
    val input = selected.template?.input
    if (preview != null && input != null) {
        // Android applies ensureDbLength before returning these fields.
        if (input.contentText != null && input.contentText.take(200_000) != preview.todo) return null
        if (preview.notes != null && input.remarkText != null && input.remarkText.take(200_000) != preview.notes) return null
    }
    return selected
}

@Composable
internal fun PhoneTemplateDialog(
    item: TaskTemplate, action: TaskAction, catalog: RewardCatalog,
    copyToEditor: ((TaskTemplate, PhonePreview?) -> Unit)? = null, changed: () -> Unit, close: () -> Unit,
) {
    var attempt by remember(item) { mutableStateOf(0) }
    val result by produceState<Result<Pair<TaskTemplate, PhonePreview>>?>(null, item, attempt) {
        value = null
        val response = taskResult {
            phonePreview(taskRequest("task_template", templateCommand("preview", item.id)).rawData)
        }
        val preview = response.getOrElse {
            if (it is PhoneRejection && it.message == "Template not found: ${item.id}") changed()
            else value = Result.failure(it)
            return@produceState
        }
        val selected = taskResult { readSelection(item, preview) }.getOrElse {
            value = Result.failure(it)
            return@produceState
        } ?: return@produceState changed()
        value = Result.success(selected to preview)
    }
    Dialog(item.name, { if (!action.busy) close() }, preferredHeight = 510.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val selection = result?.getOrNull()
            when {
                result == null -> CircularProgressIndicator()
                selection == null -> {
                    Text(stringResource(Res.string.template_preview_failed))
                    DeskOutline({ attempt++ }) { Text(stringResource(Res.string.desk_retry)) }
                }
                else -> {
                    val (selected, preview) = selection
                    PreviewCard(preview, selected, catalog)
                    if (copyToEditor != null) {
                        DeskOutline({ copyToEditor(selected, preview) }, Modifier.align(Alignment.End), enabled = !action.busy) {
                            Text(stringResource(Res.string.template_copy_draft))
                        }
                        Text(stringResource(Res.string.template_apply_separate), style = MaterialTheme.typography.body2,
                            color = LocalAppPalette.current.muted)
                    }
                    TaskNotice(action)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End)) {
                        DeskTextButton(close, enabled = !action.busy) { Text(stringResource(Res.string.cancel)) }
                        DeskButton({
                            action.submit("task_template", templateCommand("apply", item.id), Res.string.template_applied, close)
                        }, enabled = !action.busy) { Text(stringResource(Res.string.template_create_task)) }
                    }
                }
            }
        }
    }
}

@Composable
internal fun PreviewCard(preview: PhonePreview, item: TaskTemplate, catalog: RewardCatalog) {
    DetailSection(preview.todo) {
        val draft = item.draft()
        val notes = preview.notes ?: draft.notes
        if (notes.isNotBlank()) Text(notes, style = MaterialTheme.typography.body2)
        RewardStrip(preview.rewards(draft), catalog, Modifier.fillMaxWidth())
        Text(stringResource(Res.string.template_phone_zone, preview.zone),
            style = MaterialTheme.typography.body2, color = LocalAppPalette.current.muted)
        preview.start?.let { DetailFact(stringResource(Res.string.taskx_start), it) }
        DetailFact(stringResource(Res.string.task_deadline), preview.deadline ?: stringResource(Res.string.desk_due_none))
        preview.reminder?.let { DetailFact(stringResource(Res.string.taskx_reminder), it) }
        if (preview.subtasks > 0) DetailFact(stringResource(Res.string.task_details_subtasks), preview.subtasks.toString())
    }
}
