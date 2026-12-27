@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package net.lifeupapp.app.ui.page.achievement

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import net.lifeupapp.app.ui.theme.LocalAppPalette
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.datasource.ApiServiceImpl
import net.lifeupapp.app.datasource.data.*
import net.lifeupapp.app.ui.AppStore
import net.lifeupapp.app.ui.component.*
import net.lifeupapp.app.ui.page.list.Dialog
import net.lifeupapp.app.ui.page.status.*
import net.lifeupapp.app.ui.theme.AppDimens
import net.lifeupapp.app.ui.view.PageState
import org.jetbrains.compose.resources.stringResource
import net.lifeupapp.app.ui.text.Localization

@Composable
fun AchievementScreen(modifier: Modifier = Modifier) {
    val global = AppStore.current
    val scope = rememberCoroutineScope()
    val store = remember { AchievementStore(scope, global) }
    val data = store.data
    val catalog = rememberRewardCatalog(needItems = data?.achievements?.any { it.rewards().items.isNotEmpty() } == true)
    var expanded by remember { mutableStateOf(false) }
    var manage by remember { mutableStateOf(false) }
    var editor by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Achievement?>(null) }
    fun open(item: Achievement?) {
        store.actions.clear()
        selected = item
        editor = true
    }
    Column(modifier) {
        Feedback(store.actions)
        AchievementContent(
            catalog = catalog,
            categoryExpanded = expanded,
            items = data?.achievements.orEmpty(),
            categories = data?.categories.orEmpty(),
            selectedCategory = data?.current,
            onItemClicked = { id -> data?.achievements?.find { it.id == id }?.let(::open) },
            onCategoryClicked = { expanded = false; store.select(it) },
            onCategoryExpended = { expanded = true },
            onCategoryDismissed = { expanded = false },
            onRefreshClick = { catalog.refresh(); store.reload() },
            onAddClicked = { open(null) },
            onAddCategoryClicked = { store.actions.clear(); manage = true },
            pageState = store.state
        )
    }
    if (manage) CategoryForm(store.actions, data?.current?.takeIf { it.type == AchievementCategory.AchievementType.USER.type }) { manage = false }
    if (editor && data != null) AchievementForm(selected, data, catalog, store.actions) { editor = false }
}

@Composable
private fun CategoryForm(actions: GrowthActions, current: AchievementCategory?, close: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var rename by remember { mutableStateOf(false) }
    GrowthForm(stringResource(Res.string.growthx_lists), actions, close) {
        if (current != null && (current.id ?: 0) > 0) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(rename, { rename = it; name = if (it) current.name else "" })
                Text(stringResource(Res.string.category_rename) + " — " + current.name)
            }
        }
        Field(name, Res.string.category_name) { name = it }
        FormActions {
            DeskButton({
                val params = mutableListOf("type" to "achievements", "name" to name.trim())
                if (rename) params += "edit_id" to current?.id.toString()
                actions.send("category", params, close)
            }, enabled = name.isNotBlank() && !actions.busy) {
                Text(stringResource(if (rename) Res.string.category_rename else Res.string.category_add))
            }
        }
    }
}

@Composable
private fun AchievementForm(
    item: Achievement?, data: AchievementStore.State, catalog: RewardCatalog, actions: GrowthActions, close: () -> Unit,
) {
    var editing by remember { mutableStateOf(item == null) }
    val title = item?.name ?: stringResource(Res.string.achievement_add)
    GrowthForm(title, actions, close) {
        var original by remember { mutableStateOf<List<AchievementCondition>?>(if (item == null) emptyList() else null) }
        var error by remember { mutableStateOf<String?>(null) }
        var retry by remember { mutableStateOf(0) }
        LaunchedEffect(retry) {
            item?.id?.let { id ->
                request { ApiServiceImpl.getAchievementConditions(id) }.onSuccess { original = it }
                    .onFailure { error = it.message.orEmpty() }
            }
        }
        LoadMessage(original == null && error == null, error) { error = null; retry++ }
        val relations = original.orEmpty().map { it.toRow().relation }
        val needsItems = editing || Relation.ITEM in relations || item?.rewards()?.items?.isNotEmpty() == true
        LaunchedEffect(catalog, needsItems) { catalog.request(false, needsItems) }
        val items = remember(catalog.items) { catalog.items.map { (id, item) -> PickerOption(id, item.name) } }
        if (needsItems) RewardRetry(catalog)
        val skills = if (editing || Relation.SKILL in relations) rememberOptions(Relation.SKILL) {
            ApiServiceImpl.getSkills().mapNotNull { skill -> skill.id?.let { PickerOption(it, skill.name) } }
        } else emptyList()
        val tasks = if (editing || Relation.TASK in relations) rememberOptions(Relation.TASK) {
            ApiServiceImpl.getAllTasks().mapNotNull { task -> task.id?.let { PickerOption(it, task.name) } }.distinctBy { it.id }
        } else emptyList()
        val options = mapOf(Relation.ITEM to items, Relation.SKILL to skills, Relation.TASK to tasks)
        if (item != null && !editing) {
            if (item.desc.isNotBlank()) Text(item.desc)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                LinearProgressIndicator((item.progress / 100f).coerceIn(0f, 1f), Modifier.weight(1f))
                Text("${item.progress}%", style = MaterialTheme.typography.subtitle1)
            }
            RewardStrip(item.rewards(), catalog)
            Text(stringResource(Res.string.growthx_conditions), style = MaterialTheme.typography.subtitle1)
            if (original?.isEmpty() == true) Text(stringResource(Res.string.growthx_no_conditions))
            original.orEmpty().forEach { ConditionSummary(it, options, actions, close) }
            val awaitingPhone = item.status == 0 && !original.isNullOrEmpty() && original.orEmpty().all { it.progress >= 100 }
            if (awaitingPhone) Text(stringResource(Res.string.desk_wait_unlock))
            AchievementActions(item, original?.isEmpty()?.takeUnless { awaitingPhone }, actions, close) { editing = true }
        } else {
            AchievementFields(item, data, original?.map { it.toRow() }, options, actions, close)
        }
    }
}

@Composable
private fun AchievementActions(item: Achievement, manual: Boolean?, actions: GrowthActions, close: () -> Unit, edit: () -> Unit) {
    var confirm by remember { mutableStateOf<String?>(null) }
    item.unlockedTime?.takeIf { it > 0 }?.let { Text(Localization.dateTimeFormatter.format(it)) }
    if (item.status == 0 && manual == false) Text(stringResource(Res.string.desk_automated))
    if (item.status == 2) Text(stringResource(Res.string.desk_claimed))
    fun change(key: String, value: Boolean) {
        actions.send("achievement", listOf("edit_id" to item.id.toString(), key to value.toString()), close)
    }
    Divider(color = LocalAppPalette.current.border)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (item.status == 1 || (item.status == 0 && manual == true)) {
            DeskButton({
                actions.send("complete_achievement", listOf("id" to item.id.toString()), close)
            }, enabled = !actions.busy) {
                Text(stringResource(if (item.status == 1) Res.string.desk_claim else Res.string.desk_manual))
            }
        }
        DeskOutline(edit, enabled = !actions.busy) { Text(stringResource(Res.string.growthx_edit)) }
        if (item.status != 0) {
            DeskTextButton({ confirm = "unlocked" }, enabled = !actions.busy) {
                Text(stringResource(Res.string.achievement_lock))
            }
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        DeskTextButton({ change("secret", true) }, enabled = !actions.busy) { Text(stringResource(Res.string.achievement_secret)) }
        DeskTextButton({ change("secret", false) }, enabled = !actions.busy) { Text(stringResource(Res.string.achievement_unsecret)) }
    }
    Divider(color = LocalAppPalette.current.border)
    DeskTextButton({ confirm = "delete" }, enabled = !actions.busy) {
        Text(stringResource(Res.string.achievement_delete), color = MaterialTheme.colors.error)
    }
    confirm?.let { key ->
        val deleting = key == "delete"
        ConfirmDialog(item.name,
            if (deleting) stringResource(Res.string.growthx_delete, item.name) else stringResource(Res.string.ach_reset_warning),
            onConfirm = { confirm = null; change(key, deleting) }, onDismiss = { confirm = null })
    }
}

@Composable
private fun AchievementFields(
    item: Achievement?, data: AchievementStore.State, original: List<ConditionRow>?,
    options: Map<Relation, List<PickerOption>>, actions: GrowthActions, close: () -> Unit,
) {
    var name by remember { mutableStateOf(item?.name.orEmpty()) }
    var desc by remember { mutableStateOf(item?.desc.orEmpty()) }
    var exp by remember { mutableStateOf((item?.exp ?: 0).toString()) }
    var coin by remember { mutableStateOf((item?.coin ?: 0).toString()) }
    var variable by remember { mutableStateOf((item?.coinVariable ?: 0).toString()) }
    var category by remember { mutableStateOf(item?.categoryId ?: data.current?.id) }
    var skills by remember { mutableStateOf<Set<Long>?>(if (item == null) emptySet() else null) }
    val skillParams = exp.toIntOrNull()?.let { achievementSkillParams(it, skills) }
    val originalRewards = item?.rewardLines().orEmpty()
    var rewards by remember { mutableStateOf(originalRewards) }
    var rows by remember(original) { mutableStateOf(original.orEmpty()) }
    val rewardOptions = options[Relation.ITEM].orEmpty()
    Field(name, Res.string.achievement_name) { name = it }
    Field(desc, Res.string.achievement_desc, multiline = true) { desc = it }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FormLabel(Res.string.category_name)
        NamePicker(data.categories.filter { it.type == AchievementCategory.AchievementType.USER.type }
            .mapNotNull { cat -> cat.id?.let { PickerOption(it, cat.name) } },
            category, { category = it }, allowClear = false)
    }
    Divider(color = LocalAppPalette.current.border)
    Text(stringResource(Res.string.editor_amounts), style = MaterialTheme.typography.subtitle1)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        FlowRow(Modifier.fillMaxWidth(), maxItemsInEachRow = if (maxWidth >= 470.dp) 3 else 1,
            horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Field(exp, Res.string.growthx_xp, Modifier.weight(1f), exp.toIntOrNull() != null) { exp = it }
            Field(coin, Res.string.achievement_coin, Modifier.weight(1f), coin.toLongOrNull() != null) { coin = it }
            Field(variable, Res.string.growthx_variable, Modifier.weight(1f), variable.toLongOrNull() != null) { variable = it }
        }
    }
    val amount = exp.toIntOrNull() ?: 0
    if (amount > 0) {
        RewardSkills(options[Relation.SKILL].orEmpty(), skills, item != null) { skills = it }
        if (skillParams == null) Text(stringResource(Res.string.ach_need_skill),
            color = MaterialTheme.colors.error, style = MaterialTheme.typography.caption)
    } else if (amount < 0) {
        Text(stringResource(Res.string.ach_negative_exp), style = MaterialTheme.typography.caption)
    }
    ItemLines(Res.string.growthx_rewards, rewards, rewardOptions) { rewards = it }
    if (original != null) {
        Divider(color = LocalAppPalette.current.border)
        Text(stringResource(Res.string.growthx_conditions), style = MaterialTheme.typography.subtitle1)
        if (original.any { it.type !in conditionLabels }) Text(stringResource(Res.string.growthx_condition_unknown))
        else ConditionEditor(rows, options) { rows = it }
        if (rows != original && original.isNotEmpty()) Text(stringResource(Res.string.growthx_replace))
    }
    val valid = name.isNotBlank() && category != null && skillParams != null &&
        coin.toLongOrNull() != null && variable.toLongOrNull() != null &&
        (rewards == originalRewards || rewards.validLines()) && (original == null || rows == original || rows.all { it.valid })
    var replacing by remember { mutableStateOf(false) }
    fun save() {
        val params = buildList {
            item?.id?.let { add("edit_id" to it.toString()) }
            add("name" to name.trim())
            add("desc" to desc)
            if (category != item?.categoryId) add("category_id" to category.toString())
            if (exp.toInt() != item?.exp) add("exp" to exp)
            if (coin.toLong() != item?.coin) add("coin" to coin)
            if (variable.toLong() != item?.coinVariable) add("coin_var" to variable)
            addAll(requireNotNull(skillParams))
            if (rewards != originalRewards) add("items" to rewards.toItemJson())
            if (original != null && rows != original) add("conditions_json" to rows.conditionJson())
        }
        actions.send("achievement", params, close)
    }
    if (replacing) ConfirmDialog(
        stringResource(Res.string.growthx_conditions),
        stringResource(Res.string.desk_conditions_reset),
        onDismiss = { replacing = false }, onConfirm = { replacing = false; save() }
    )
    FormActions {
        DeskButton({
            if (!original.isNullOrEmpty() && rows != original) replacing = true else save()
        }, enabled = valid && !actions.busy) { Text(stringResource(Res.string.achievement_save)) }
    }
}

@Composable
private fun RewardSkills(
    options: List<PickerOption>, selected: Set<Long>?, editing: Boolean, change: (Set<Long>?) -> Unit,
) {
    FormLabel(Res.string.growthx_skill_reward)
    if (selected == null) {
        Text(stringResource(Res.string.ach_keep_skills), style = MaterialTheme.typography.body2)
        DeskOutline({ change(emptySet()) }) { Text(stringResource(Res.string.ach_replace_skills)) }
        return
    }
    if (editing) {
        Text(stringResource(Res.string.ach_replace_hint), style = MaterialTheme.typography.body2)
        DeskTextButton({ change(null) }) { Text(stringResource(Res.string.growthx_unchanged)) }
    }
    if (selected.isNotEmpty()) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            selected.forEach { id ->
                val name = options.find { it.id == id }?.name ?: stringResource(Res.string.growthx_missing)
                DeskOutline({ change(selected - id) }) {
                    Text(name, Modifier.weight(1f, fill = false))
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.Default.Close, stringResource(Res.string.growthx_remove), Modifier.size(16.dp))
                }
            }
        }
    }
    val available = options.filter { it.id > 0 && it.id !in selected }
    if (available.isNotEmpty()) {
        NamePicker(available, null, { id -> if (id != null) change(selected + id) }, allowClear = false)
    }
}
