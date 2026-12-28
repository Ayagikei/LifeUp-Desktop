package net.lifeupapp.app.ui.page.template

import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonPrimitive
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.ui.component.*
import net.lifeupapp.app.ui.page.list.*
import net.lifeupapp.app.ui.page.list.Dialog
import net.lifeupapp.app.ui.page.list.add.*
import net.lifeupapp.app.ui.theme.LocalAppPalette
import org.jetbrains.compose.resources.StringResource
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
    val todo: String, val notes: String, val zone: String, val start: String?,
    val deadline: String?, val reminder: String?, val subtasks: Int,
    val coin: Long?, val variable: Long?,
) {
    fun rewards(draft: TaskDraft): Rewards {
        val saved = draft.rewardPreview()
        return if (coin == null) saved else saved.copy(coins = coin, variable = variable ?: 0L)
    }
}

internal fun phonePreview(raw: Map<String, JsonElement>): PhonePreview {
    val zone = ZoneId.of(raw.getValue("time_zone").jsonPrimitive.content)
    val format = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(zone)
    fun time(key: String) = raw[key]?.jsonPrimitive?.content?.let { format.format(Instant.ofEpochMilli(it.toLong())) }
    return PhonePreview(
        raw.getValue("todo").jsonPrimitive.content, raw["notes"]?.jsonPrimitive?.content.orEmpty(),
        zone.id, time("start_time"), time("deadline"), time("remind_time"),
        raw.getValue("subtask_count").jsonPrimitive.content.toInt(),
        raw["coin"]?.jsonPrimitive?.content?.toLongOrNull(), raw["coin_var"]?.jsonPrimitive?.content?.toLongOrNull(),
    )
}

@Composable
internal fun PhoneTemplateDialog(item: TaskTemplate, action: TaskAction, catalog: RewardCatalog, close: () -> Unit) {
    var attempt by remember(item) { mutableStateOf(0) }
    val result by produceState<Result<PhonePreview>?>(null, item.id, attempt) {
        value = null
        value = taskResult {
            phonePreview(taskRequest("task_template", templateCommand("preview", item.id)).rawData)
        }
    }
    Dialog(item.name, { if (!action.busy) close() }, preferredHeight = 510.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val preview = result?.getOrNull()
            when {
                result == null -> CircularProgressIndicator()
                preview == null -> {
                    Text(stringResource(Res.string.template_preview_failed))
                    DeskOutline({ attempt++ }) { Text(stringResource(Res.string.desk_retry)) }
                }
                else -> {
                    PreviewCard(preview, item, catalog)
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
private fun PreviewCard(preview: PhonePreview, item: TaskTemplate, catalog: RewardCatalog) {
    val colors = LocalAppPalette.current
    TaskSection {
        Text(preview.todo, style = MaterialTheme.typography.h6)
        if (preview.notes.isNotBlank()) Text(preview.notes, style = MaterialTheme.typography.body2)
        RewardStrip(preview.rewards(item.draft()), catalog, Modifier.fillMaxWidth())
        Divider(color = colors.border)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Glyph(Mark.Calendar, modifier = Modifier.size(17.dp), tint = colors.accentInk)
            Text(stringResource(Res.string.template_phone_zone, preview.zone),
                style = MaterialTheme.typography.body2, color = colors.muted)
        }
        preview.start?.let { PreviewField(Res.string.taskx_start, it) }
        if (preview.deadline == null) Text(stringResource(Res.string.desk_due_none))
        else PreviewField(Res.string.task_deadline, preview.deadline)
        preview.reminder?.let { PreviewField(Res.string.taskx_reminder, it) }
        if (preview.subtasks > 0) PreviewField(Res.string.task_details_subtasks, preview.subtasks.toString())
    }
}

@Composable
private fun PreviewField(label: StringResource, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.body2,
            color = LocalAppPalette.current.muted)
        Text(value, style = MaterialTheme.typography.subtitle2)
    }
}
