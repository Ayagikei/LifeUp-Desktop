@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package net.lifeupapp.app.ui.page.list.add

import androidx.compose.foundation.layout.*
import androidx.compose.ui.text.style.TextOverflow
import net.lifeupapp.app.ui.theme.LocalAppPalette
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.datasource.data.*
import net.lifeupapp.app.ui.component.*
import net.lifeupapp.app.ui.page.list.*
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.rememberDatePickerState
import java.time.LocalTime
import java.time.format.DateTimeParseException

@Composable
internal fun TaskEditor(
    initial: TaskDraft,
    categories: List<TaskCategory>,
    action: TaskAction,
    taskId: Long? = null,
    template: Boolean = false,
    catalog: RewardCatalog = rememberRewardCatalog(),
    editingTask: Task? = null,
    refreshSubtasks: () -> Unit = {},
    refreshing: Boolean = false,
    refreshFailed: Boolean = false,
    cancel: () -> Unit,
    saved: (Long?) -> Unit,
) {
    // A subtask refresh may replace the task snapshot. Keep both sides of the edit diff stable.
    val baseline = remember(taskId) { initial }
    val draftState = remember(taskId) { mutableStateOf(baseline) }
    var draft by draftState
    val pages = rememberSaveableStateHolder()
    var pendingTag by remember { mutableStateOf(false) }
    var tab by remember { mutableStateOf(TaskTab.BASIC) }
    LaunchedEffect(catalog, tab, draft.skills.isNotEmpty(), draft.rewards.isNotEmpty()) {
        catalog.request(tab == TaskTab.REWARDS || draft.skills.isNotEmpty(),
            tab == TaskTab.REWARDS || draft.rewards.isNotEmpty())
    }
    var confirmReset by remember { mutableStateOf(false) }
    val old = baseline.takeIf { taskId != null }
    val capabilities = rememberApiCapabilities()
    val issue = draft.issue(old, capabilities)
    val params = remember(draft, old, capabilities) { if (issue == null) draft.params(old, capabilities) else emptyList() }
    fun save() {
        val api = if (taskId == null) "add_task" else "edit_task"
        val fields = if (taskId == null) params else params + ("id" to taskId.toString())
        action.submit(api, fields, if (taskId == null) Res.string.add_tasks_success else Res.string.taskx_saved) {
            saved(draft.category)
        }
    }
    EditorPane(page = tab.ordinal, header = {
        SegmentedChoice(TaskTab.entries.map { stringResource(it.title) }, tab.ordinal,
            { tab = TaskTab.entries[it] })
    }, footer = {
        if (issue != null) {
            val section = issueTab(issue)
            if (section == tab) Text(stringResource(issue), color = MaterialTheme.colors.error)
            else DeskTextButton({ tab = section }) {
                Text(stringResource(issue), Modifier.weight(1f, fill = false), color = MaterialTheme.colors.error)
                Text(stringResource(section.title), Modifier.padding(start = 12.dp))
                Glyph(Mark.Next)
            }
        }
        if (pendingTag && tab != TaskTab.BASIC) DeskTextButton({ tab = TaskTab.BASIC }) {
            Glyph(Mark.Tag, modifier = Modifier.size(16.dp))
            Text(stringResource(Res.string.desk_tag_pending), Modifier.padding(start = 6.dp))
        }
        TaskNotice(action)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            DeskTextButton(onClick = cancel, enabled = !action.busy) { Text(stringResource(Res.string.cancel)) }
            DeskButton(enabled = params.isNotEmpty() && !pendingTag && !action.busy, onClick = {
                if (old?.type == 1 && params.any { it.first in setOf("coin", "coin_var", "items", "exp", "target_times",
                        "task_type", "skills", "is_affect_shop_reward", "enable_proportional_settlement") })
                    confirmReset = true
                else save()
            }) {
                Text(stringResource(if (taskId == null) Res.string.desk_new_task else Res.string.task_save))
            }
        }
    }) {
        if (template) Text(stringResource(Res.string.taskx_template_preview))
        pages.SaveableStateProvider(tab.name) {
            when (tab) {
                TaskTab.BASIC -> {
                    if (!template) DraftTemplateActions(draft, categories, action, old, pendingTag) { draft = it }
                    TaskBasics(draftState, categories, taskId) { pendingTag = it }
                    if (taskId != null && editingTask != null) {
                        if (refreshFailed) DeskTextButton(refreshSubtasks, enabled = !refreshing && !action.busy) {
                            Text(stringResource(Res.string.taskx_refresh_failed))
                        }
                        EditSubtasks(editingTask, action, catalog, refreshSubtasks, refreshing || refreshFailed)
                    }
                    if (draft.rewardIssue(null) == null && !draft.rewardPreview().empty) AppCard(onClick = { tab = TaskTab.REWARDS }) {
                        RewardPreview(draft, catalog)
                    }
                }
                TaskTab.SCHEDULE -> Schedule(draft, old) { draft = it }
                TaskTab.REWARDS -> {
                    TaskSection { RewardFields(draft, catalog) { draft = it } }
                    TaskSection {
                        Field(Res.string.taskx_words, draft.words, multiline = true) { draft = draft.copy(words = it) }
                    }
                }
                TaskTab.BACKGROUND -> TaskSection { BackgroundEditor(draft) { draft = it } }
            }
        }
    }
    if (confirmReset) ConfirmDialog(
        stringResource(Res.string.task_save),
        stringResource(Res.string.taskx_reset),
        onConfirm = { confirmReset = false; save() },
        onDismiss = { confirmReset = false }
    )
}

@Composable
internal fun EditorGrid(content: @Composable FlowRowScope.() -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        FlowRow(
            Modifier.fillMaxWidth(), maxItemsInEachRow = if (maxWidth >= 460.dp) 2 else 1,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            content = content
        )
    }
}

private enum class TaskTab(val title: StringResource) {
    BASIC(Res.string.shopx_basic),
    SCHEDULE(Res.string.taskx_schedule),
    REWARDS(Res.string.task_details_rewards),
    BACKGROUND(Res.string.desk_background)
}

private fun issueTab(issue: StringResource) = when (issue) {
    Res.string.desk_bad_url -> TaskTab.BACKGROUND
    Res.string.taskx_coin_error, Res.string.taskx_exp_error, Res.string.taskx_item_error -> TaskTab.REWARDS
    Res.string.taskx_date_error, Res.string.taskx_cycles_error,
    Res.string.desk_cycle_underflow, Res.string.desk_need_deadline -> TaskTab.SCHEDULE
    else -> TaskTab.BASIC
}

@Composable
internal fun TaskSection(content: @Composable ColumnScope.() -> Unit) {
    AppCard(contentPadding = PaddingValues(20.dp)) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp), content = content)
    }
}

@Composable
private fun TaskBasics(
    state: MutableState<TaskDraft>, categories: List<TaskCategory>, taskId: Long?, onPending: (Boolean) -> Unit
) {
    var draft by state
    val editType = taskId == null || (draft.typeKnown && !draft.team && "task.edit_fields" in rememberApiCapabilities())
    TaskSection {
        DeskField(draft.name, { draft = draft.copy(name = it) }, Modifier.fillMaxWidth(), singleLine = true,
            textStyle = MaterialTheme.typography.subtitle1, label = { Text(stringResource(Res.string.task_details_name)) })
        Field(Res.string.task_details_notes, draft.notes, multiline = true) { draft = draft.copy(notes = it) }
        TagEditor(draft.notes, { draft = draft.copy(notes = it) }, onPendingChange = onPending)
    }
    TaskSection {
        val names = categories.mapNotNull { cat -> cat.id?.let { it to cat.name } }
        EditorGrid {
            if (names.isNotEmpty()) {
                Choice(Res.string.task_details_category, names, draft.category, Modifier.weight(1f)) { draft = draft.copy(category = it) }
            }
            if (editType) {
                val types = listOf(Res.string.taskx_normal, Res.string.taskx_count, Res.string.taskx_negative,
                    Res.string.desk_automate, Res.string.taskx_timed)
                Choice(Res.string.taskx_type, types.mapIndexed { i, label -> i to stringResource(label) }, draft.type, Modifier.weight(1f)) {
                    if (draft.type != it) draft = draft.copy(type = it, target = if (it == 4) "25" else "")
                }
            }
        }
        if (editType && draft.type == 2) Text(stringResource(Res.string.taskx_penalty))
        if (draft.type == 1 || draft.type == 4) {
            Field(if (draft.type == 1) Res.string.taskx_target else Res.string.taskx_minutes, draft.target) {
                draft = draft.copy(target = it)
            }
        }
        if (editType && draft.type == 1) {
            DeskCheckbox(stringResource(Res.string.desk_reward_partial), draft.proportional) { draft = draft.copy(proportional = it) }
            DeskCheckbox(stringResource(Res.string.desk_reward_scale), draft.scaleItems) { draft = draft.copy(scaleItems = it) }
        }
        val levels = (1..4).map { it to it.toString() }
        EditorGrid {
            Choice(Res.string.taskx_importance, levels, draft.importance, Modifier.weight(1f)) { draft = draft.copy(importance = it) }
            Choice(Res.string.taskx_difficulty, levels, draft.difficulty, Modifier.weight(1f)) { draft = draft.copy(difficulty = it) }
        }
    }
}

@Composable
internal fun Field(
    label: StringResource, value: String, modifier: Modifier = Modifier, multiline: Boolean = false,
    change: (String) -> Unit,
) {
    DeskField(
        value, change, modifier.fillMaxWidth(), label = { Text(stringResource(label)) },
        singleLine = !multiline, minLines = if (multiline) 2 else 1, maxLines = if (multiline) 5 else 1
    )
}

@Composable
internal fun <T> Choice(
    label: StringResource, options: List<Pair<T, String>>, selected: T?, modifier: Modifier = Modifier,
    change: (T) -> Unit,
) {
    var show by remember { mutableStateOf(false) }
    val palette = LocalAppPalette.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        EditorLabel(label)
        Box {
            DeskOutline({ show = true }, Modifier.fillMaxWidth()) {
                val name = options.find { it.first == selected }?.second ?: stringResource(Res.string.common_unselected)
                Text(name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Glyph(if (show) Mark.Up else Mark.Down, modifier = Modifier.size(15.dp), tint = palette.muted)
            }
            DropdownMenu(show, { show = false }) {
                options.forEach { (key, name) ->
                    DropdownMenuItem({ show = false; change(key) }) {
                        Text(name, color = if (selected == key) palette.accentInk else palette.ink)
                    }
                }
            }
        }
    }
}

@Composable
private fun EditorLabel(label: StringResource) {
    Text(stringResource(label), style = MaterialTheme.typography.caption, color = LocalAppPalette.current.muted)
}

@Composable
internal fun TaskDate(
    label: StringResource, value: Long?, defaultTime: LocalTime = LocalTime.of(23, 59),
    clear: Boolean = true, modifier: Modifier = Modifier, placeholder: StringResource = Res.string.desk_reward_date,
    change: (Long?) -> Unit,
) {
    var show by remember { mutableStateOf(false) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        EditorLabel(label)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DeskOutline({ show = true }, Modifier.weight(1f)) {
                Glyph(Mark.Calendar, tint = LocalAppPalette.current.muted)
                Text(value?.let { formatTime(it) } ?: stringResource(placeholder), Modifier.weight(1f))
            }
            if (value != null && clear) DeskIconButton({ change(null) }) {
                Glyph(Mark.Close, stringResource(Res.string.taskx_clear))
            }
        }
    }
    if (show) TaskDateDialog(value, defaultTime, { show = false }, change)
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun TaskDateDialog(value: Long?, defaultTime: LocalTime, dismiss: () -> Unit, change: (Long) -> Unit) {
    val date = rememberDatePickerState(initialSelectedDateMillis = value?.let { pickerDate(it) })
    var time by remember { mutableStateOf(value?.let { localDateTime(it).toLocalTime().toString().take(5) } ?: defaultTime.toString()) }
    val parsed = try { LocalTime.parse(time) } catch (_: DateTimeParseException) { null }
    val millis = parsed?.let { t -> date.selectedDateMillis?.let { editedTime(it, t, value) } }
    DatePickerDialog(
        onDismissRequest = dismiss,
        confirmButton = {
            DeskTextButton({ millis?.let(change); dismiss() }, enabled = millis != null) { Text(stringResource(Res.string.confirm)) }
        },
        dismissButton = { DeskTextButton(dismiss) { Text(stringResource(Res.string.cancel)) } }
    ) {
        Field(Res.string.taskx_clock, time, Modifier.padding(horizontal = 16.dp)) { time = it }
        DatePicker(date, title = null, headline = null)
    }
}

@Composable
private fun RewardPreview(draft: TaskDraft, catalog: RewardCatalog) {
    Text(stringResource(Res.string.desk_reward_preview), style = MaterialTheme.typography.subtitle2)
    Spacer(Modifier.height(8.dp))
    RewardStrip(draft.rewardPreview(), catalog)
}

@Composable
private fun RewardFields(draft: TaskDraft, catalog: RewardCatalog, update: (TaskDraft) -> Unit) {
    if (draft.rewardIssue(null) == null && !draft.rewardPreview().empty) Column { RewardPreview(draft, catalog) }
    EditorGrid {
        Field(Res.string.task_details_coins, draft.coins, Modifier.weight(1f)) { update(draft.copy(coins = it, templateAutoCoins = false)) }
        Field(Res.string.taskx_coin_max, draft.max, Modifier.weight(1f)) { update(draft.copy(max = it, templateAutoCoins = false)) }
    }
    if (draft.templateAutoCoins) Text(stringResource(Res.string.desk_reward_auto),
        style = MaterialTheme.typography.caption, color = LocalAppPalette.current.muted)
    RewardRetry(catalog)
    Divider(color = LocalAppPalette.current.border)
    Text(stringResource(Res.string.task_details_skills), style = MaterialTheme.typography.subtitle2)
    SkillSelector(catalog.skills.values.toList(), draft.skills) { update(draft.copy(skills = it)) }
    Field(Res.string.task_details_exp, draft.exp) { update(draft.copy(exp = it)) }
    if (draft.skills.isEmpty() && (draft.exp.toIntOrNull() ?: 0) > 0) Text(
        stringResource(Res.string.desk_reward_need_skill), style = MaterialTheme.typography.body2,
        color = LocalAppPalette.current.accentInk)
    if (draft.skills.size > 1) Text(stringResource(Res.string.desk_reward_hint),
        style = MaterialTheme.typography.caption, color = LocalAppPalette.current.muted)
    Divider(color = LocalAppPalette.current.border)
    Text(stringResource(Res.string.task_details_item_reward), style = MaterialTheme.typography.subtitle2)
    ItemRewardPicker(catalog.items.values.toList(), draft.rewards) { update(draft.copy(rewards = it)) }
}

@Composable
private fun BackgroundEditor(draft: TaskDraft, update: (TaskDraft) -> Unit) {
    if (draft.localPicture && draft.picture.isEmpty()) Text(stringResource(Res.string.desk_photo_saved))
    Field(Res.string.desk_picture, draft.picture) { update(draft.copy(picture = it)) }
    if (!draft.hasPicture) return
    if ("edit_task.clear_background" in rememberApiCapabilities()) {
        DeskTextButton({ update(draft.copy(picture = "", localPicture = false, opacity = 1f, outline = false, lightNotes = false)) }) {
            Text(stringResource(Res.string.desk_remove_background))
        }
    }
    Text(stringResource(Res.string.desk_opacity, (draft.opacity * 100).toInt()))
    Slider(draft.opacity, { update(draft.copy(opacity = it)) })
    FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        DeskCheckbox(stringResource(Res.string.desk_outline), draft.outline) { update(draft.copy(outline = it)) }
        DeskCheckbox(stringResource(Res.string.desk_light), draft.lightNotes) { update(draft.copy(lightNotes = it)) }
    }
}
