@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package net.lifeupapp.app.ui.page.list.add

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import net.lifeupapp.app.ui.page.list.Dialog
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.rememberDatePickerState
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.DateTimeParseException
import java.time.format.TextStyle
import java.util.Locale

@Composable
internal fun TaskEditor(
    initial: TaskDraft,
    categories: List<TaskCategory>,
    action: TaskAction,
    taskId: Long? = null,
    template: Boolean = false,
    catalog: RewardCatalog = rememberRewardCatalog(),
    cancel: () -> Unit,
    saved: (Long?) -> Unit,
) {
    val draftState = remember { mutableStateOf(initial) }
    var draft by draftState
    val pages = rememberSaveableStateHolder()
    var pendingTag by remember { mutableStateOf(false) }
    var tab by remember { mutableStateOf(TaskTab.BASIC) }
    LaunchedEffect(catalog, tab) {
        catalog.request(tab == TaskTab.REWARDS || draft.skills.isNotEmpty(),
            tab == TaskTab.REWARDS || draft.rewards.isNotEmpty())
    }
    var confirmReset by remember { mutableStateOf(false) }
    val old = initial.takeIf { taskId != null }
    val issue = draft.issue(old)
    val params = remember(draft, old) { if (issue == null) draft.params(old) else emptyList() }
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
            DeskButton(enabled = params.isNotEmpty() && !action.busy, onClick = {
                if (old?.type == 1 && params.any { it.first in setOf("coin", "coin_var", "items", "exp", "target_times") })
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
                    TaskBasics(draftState, categories, taskId) { pendingTag = it }
                    if (draft.rewardIssue(null) == null && !draft.rewardPreview().empty) AppCard(onClick = { tab = TaskTab.REWARDS }) {
                        RewardPreview(draft, catalog)
                    }
                }
                TaskTab.SCHEDULE -> TaskSection { Schedule(draft, old) { draft = it } }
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
private fun CountOption(label: StringResource, checked: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox, onValueChange = change)
        .heightIn(min = 34.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Checkbox(checked, null)
        Text(stringResource(label), style = MaterialTheme.typography.body2)
    }
}

@Composable
private fun EditorGrid(content: @Composable FlowRowScope.() -> Unit) {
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
    Res.string.taskx_date_error, Res.string.taskx_cycles_error -> TaskTab.SCHEDULE
    else -> TaskTab.BASIC
}

@Composable
private fun TaskSection(content: @Composable ColumnScope.() -> Unit) {
    AppCard(contentPadding = PaddingValues(20.dp)) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp), content = content)
    }
}

@Composable
private fun TaskBasics(
    state: MutableState<TaskDraft>, categories: List<TaskCategory>, taskId: Long?, onPending: (Boolean) -> Unit
) {
    var draft by state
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
            if (taskId == null) {
                val types = listOf(Res.string.taskx_normal, Res.string.taskx_count, Res.string.taskx_negative,
                    Res.string.desk_automate, Res.string.taskx_timed)
                Choice(Res.string.taskx_type, types.mapIndexed { i, label -> i to stringResource(label) }, draft.type, Modifier.weight(1f)) {
                    draft = draft.copy(type = it, target = "")
                }
            }
        }
        if (taskId == null && draft.type == 2) Text(stringResource(Res.string.taskx_penalty))
        if (draft.type == 1 || draft.type == 4) {
            Field(if (draft.type == 1) Res.string.taskx_target else Res.string.taskx_minutes, draft.target) {
                draft = draft.copy(target = it)
            }
        }
        if (taskId == null && draft.type == 1) {
            CountOption(Res.string.desk_reward_partial, draft.proportional) { draft = draft.copy(proportional = it) }
            CountOption(Res.string.desk_reward_scale, draft.scaleItems) { draft = draft.copy(scaleItems = it) }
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
private fun <T> Choice(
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
private fun Schedule(draft: TaskDraft, old: TaskDraft?, update: (TaskDraft) -> Unit) {
    var custom by remember { mutableStateOf(false) }
    var interval by remember { mutableStateOf("") }
    val options = (listOf(0, 1, 7, -4, -5, -1, -3) + draft.frequency).distinct().map {
        it to getFrequencyText(it)
    } + (-2 to stringResource(Res.string.taskx_interval))
    Choice(Res.string.task_details_frequency, options, draft.frequency) {
        if (it == -2) {
            interval = draft.frequency.takeIf { it > 0 }?.toString().orEmpty()
            custom = true
        } else update(draft.copy(frequency = it, days = emptySet()))
    }
    if (custom) Dialog(stringResource(Res.string.taskx_interval), { custom = false }) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp), horizontalAlignment = Alignment.End) {
            Field(Res.string.taskx_interval, interval) { interval = it }
            DeskButton({
                interval.toIntOrNull()?.let { update(draft.copy(frequency = it, days = emptySet())) }
                custom = false
            }, enabled = (interval.toIntOrNull() ?: 0) > 0) { Text(stringResource(Res.string.confirm)) }
        }
    }
    if (draft.frequency == 1) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            (1..7).forEach { day ->
                val selected = draft.days.isEmpty() || day in draft.days
                val label = DayOfWeek.of(day).getDisplayName(TextStyle.SHORT, Locale.getDefault())
                DeskOutline(onClick = {
                    val days = draft.days.ifEmpty { (1..7).toSet() }
                    val next = if (selected) days - day else days + day
                    update(draft.copy(days = if (next.size == 7) emptySet() else next))
                }, enabled = !selected || draft.days.size != 1) { Text(if (selected) "✓ $label" else label) }
            }
        }
    }
    EditorGrid {
        TaskDate(Res.string.taskx_start, draft.start, LocalTime.MIDNIGHT, old?.start == null, Modifier.weight(1f)) {
            update(draft.copy(start = it))
        }
        TaskDate(Res.string.task_deadline, draft.deadline, modifier = Modifier.weight(1f)) {
            update(draft.copy(deadline = it))
        }
        TaskDate(Res.string.taskx_reminder, draft.reminder, LocalTime.of(9, 0), old?.reminder == null, Modifier.weight(1f)) {
            update(draft.copy(reminder = it))
        }
        if (draft.canEnd && draft.end == null) {
            Field(Res.string.taskx_cycles, draft.cycles, Modifier.weight(1f)) { update(draft.copy(cycles = it)) }
        }
        if (draft.canEnd && draft.cycles.isEmpty()) {
            TaskDate(Res.string.taskx_end, draft.end, modifier = Modifier.weight(1f)) { update(draft.copy(end = it)) }
        }
    }
    if (draft.canEnd) {
        if (draft.hasEnd) Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(draft.freezeAtEnd, { update(draft.copy(freezeAtEnd = it)) })
            Text(stringResource(Res.string.taskx_freeze_end))
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun TaskDate(
    label: StringResource, value: Long?, defaultTime: LocalTime = LocalTime.of(23, 59),
    clear: Boolean = true, modifier: Modifier = Modifier, change: (Long?) -> Unit,
) {
    var show by remember { mutableStateOf(false) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        EditorLabel(label)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DeskOutline({ show = true }, Modifier.weight(1f)) {
                Glyph(Mark.Calendar, tint = LocalAppPalette.current.muted)
                Text(value?.let { formatTime(it) } ?: stringResource(Res.string.desk_reward_date), Modifier.weight(1f))
            }
            if (value != null && clear) DeskIconButton({ change(null) }) {
                Glyph(Mark.Close, stringResource(Res.string.taskx_clear))
            }
        }
    }
    if (show) {
        val date = rememberDatePickerState(initialSelectedDateMillis = value?.let { pickerDate(it) })
        var time by remember { mutableStateOf(value?.let { localDateTime(it).toLocalTime().toString().take(5) } ?: defaultTime.toString()) }
        val parsed = try { LocalTime.parse(time) } catch (_: DateTimeParseException) { null }
        val millis = parsed?.let { t -> date.selectedDateMillis?.let { selectedTime(it, t) } }
        DatePickerDialog(
            onDismissRequest = { show = false },
            confirmButton = {
                DeskTextButton({ change(millis); show = false }, enabled = millis != null) { Text(stringResource(Res.string.confirm)) }
            },
            dismissButton = { DeskTextButton({ show = false }) { Text(stringResource(Res.string.cancel)) } }
        ) {
            Field(Res.string.taskx_clock, time, Modifier.padding(horizontal = 16.dp)) { time = it }
            DatePicker(date, title = null, headline = null)
        }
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
    val skills = remember(catalog.skills) { catalog.skills.map { (id, skill) -> PickerOption(id, skill.name) } }
    val items = remember(catalog.items) { catalog.items.map { (id, item) -> PickerOption(id, item.name) } }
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
    val unknown = stringResource(Res.string.common_unknown)
    if (draft.skills.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        draft.skills.forEach { id ->
            val name = skills.find { it.id == id }?.name ?: unknown
            val remove = stringResource(Res.string.desk_reward_remove, name)
            DeskOutline({ update(draft.copy(skills = draft.skills - id)) },
                Modifier.semantics { contentDescription = remove }) {
                Text(name, Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.width(6.dp))
                Glyph(Mark.Close, modifier = Modifier.size(14.dp))
            }
        }
    }
    if (skills.isNotEmpty()) NamePicker(skills.filter { it.id !in draft.skills }, null, { id ->
        if (id != null) update(draft.copy(skills = draft.skills + id))
    }, allowClear = false)
    Field(Res.string.task_details_exp, draft.exp) { update(draft.copy(exp = it)) }
    if (draft.skills.isEmpty() && (draft.exp.toIntOrNull() ?: 0) > 0) Text(
        stringResource(Res.string.desk_reward_need_skill), style = MaterialTheme.typography.body2,
        color = LocalAppPalette.current.accentInk)
    if (draft.skills.size > 1) Text(stringResource(Res.string.desk_reward_hint),
        style = MaterialTheme.typography.caption, color = LocalAppPalette.current.muted)
    Divider(color = LocalAppPalette.current.border)
    Text(stringResource(Res.string.task_details_item_reward), style = MaterialTheme.typography.subtitle2)
    draft.rewards.forEachIndexed { index, reward ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(items.find { it.id == reward.id }?.name ?: unknown, Modifier.weight(1f))
            Field(Res.string.add_tasks_reward_shop_items_quantity, reward.amount, Modifier.weight(1f)) { value ->
                update(draft.copy(rewards = draft.rewards.toMutableList().apply { set(index, reward.copy(amount = value)) }))
            }
            DeskTextButton({ update(draft.copy(rewards = draft.rewards.filterIndexed { i, _ -> i != index })) }) {
                Text(stringResource(Res.string.taskx_remove))
            }
        }
    }
    if (items.isNotEmpty()) NamePicker(items.filter { option -> draft.rewards.none { it.id == option.id } }, null, { id ->
        if (id != null) update(draft.copy(rewards = draft.rewards + ItemAmount(id)))
    }, allowClear = false)
}


@Composable
private fun BackgroundEditor(draft: TaskDraft, update: (TaskDraft) -> Unit) {
    if (draft.localPicture && draft.picture.isEmpty()) Text(stringResource(Res.string.desk_photo_saved))
    Field(Res.string.desk_picture, draft.picture) { update(draft.copy(picture = it)) }
    if (draft.picture.isEmpty() && !draft.localPicture) return
    Text(stringResource(Res.string.desk_opacity, (draft.opacity * 100).toInt()))
    Slider(draft.opacity, { update(draft.copy(opacity = it)) })
    FlowRow {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(draft.outline, { update(draft.copy(outline = it)) })
            Text(stringResource(Res.string.desk_outline))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(draft.lightNotes, { update(draft.copy(lightNotes = it)) })
            Text(stringResource(Res.string.desk_light))
        }
    }
}
