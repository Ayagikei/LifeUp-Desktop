@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package net.lifeupapp.app.ui.page.achievement

import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import net.lifeupapp.app.ui.theme.LocalAppPalette
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.datasource.ApiServiceImpl
import net.lifeupapp.app.datasource.data.*
import net.lifeupapp.app.ui.AppStore
import net.lifeupapp.app.ui.CloudChange
import net.lifeupapp.app.ui.OnCloudChange
import net.lifeupapp.app.ui.component.*
import net.lifeupapp.app.ui.page.list.Dialog
import net.lifeupapp.app.ui.page.status.*
import org.jetbrains.compose.resources.stringResource
import net.lifeupapp.app.ui.text.Localization

@Composable
fun AchievementScreen(modifier: Modifier = Modifier) {
    val global = AppStore.current
    val scope = rememberCoroutineScope()
    val store = remember { AchievementStore(scope, global) }
    val data = store.data
    val claimOnly = "achievement.claim_only" in rememberApiCapabilities()
    val catalog = rememberRewardCatalog(
        needSkills = data?.achievements?.any { !it.skills.isNullOrEmpty() } == true,
        needItems = data?.achievements?.any { it.rewards().items.isNotEmpty() } == true
    )
    var manage by remember { mutableStateOf(false) }
    var editor by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Achievement?>(null) }
    OnCloudChange(CloudChange.Achievements, busy = editor || manage || store.writing ||
        store.claims.busy || store.state == net.lifeupapp.app.ui.view.PageState.Loading) { store.reload() }
    fun open(item: Achievement?) {
        if (store.claims.busy || store.writing || item?.secretMasked == true) return
        store.claims.clear()
        store.actions.clear()
        selected = item
        editor = true
    }
    Column(modifier) {
        Feedback(store.actions)
        AchievementContent(
            catalog = catalog,
            claims = store.claims,
            onClaim = { store.claim(claimOnly) },
            modes = data?.modes,
            onClaimOne = { store.claim(claimOnly, it) },
            onComplete = store::complete,
            writing = store.writing,
            items = data?.achievements.orEmpty(),
            categories = data?.categories.orEmpty(),
            selectedCategory = data?.current,
            onItemClicked = { id -> data?.achievements?.find { it.id == id }?.let(::open) },
            onCategoryClicked = { store.select(it) },
            onRefreshClick = { store.claims.clear(); catalog.refresh(); store.reload() },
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
            DeskCheckbox(stringResource(Res.string.category_rename) + " — " + current.name, rename) {
                rename = it
                name = if (it) current.name else ""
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
    item: Achievement?, data: AchievementStore.State, catalog: RewardCatalog, actions: GrowthActions,
    close: () -> Unit,
) {
    var editing by remember { mutableStateOf(item == null) }
    val title = when {
        item == null -> stringResource(Res.string.achievement_add)
        editing -> stringResource(Res.string.desk_ach_edit)
        else -> stringResource(Res.string.ach_details_title)
    }
    var original by remember(item?.id) { mutableStateOf<List<AchievementCondition>?>(if (item == null) emptyList() else null) }
    var error by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableStateOf(0) }
    LaunchedEffect(retry) {
        item?.id?.let { id ->
            val result = request { ApiServiceImpl.getAchievementConditions(id) }
            data.modes.record(id, result.getOrNull())
            result.onSuccess { original = it }.onFailure { error = it.message.orEmpty() }
        }
    }
    val relations = original.orEmpty().map { it.toRow().relation }
    val needsItems = editing || Relation.ITEM in relations || item?.rewards()?.items?.isNotEmpty() == true
    val needsSkills = editing || Relation.SKILL in relations
    LaunchedEffect(catalog, needsItems, needsSkills) { catalog.request(needsSkills, needsItems) }
    fun dismiss() { if (!actions.busy) { actions.clear(); close() } }
    Dialog(title, ::dismiss, scrollContent = false) {
        Column(Modifier.fillMaxSize()) {
            LoadMessage(original == null && error == null, error) { error = null; retry++ }
            if (needsItems || needsSkills) RewardRetry(catalog)
            val tasks = if (editing || Relation.TASK in relations) rememberOptions(Relation.TASK) {
                ApiServiceImpl.getAllTasks().mapNotNull { task -> task.id?.let { PickerOption(it, task.name) } }
                    .distinctBy { it.id }
            } else emptyList()
            val options = remember(catalog.items, catalog.skills, tasks) {
                mapOf(
                    Relation.ITEM to catalog.items.map { (id, value) -> PickerOption(id, value.name) },
                    Relation.SKILL to catalog.skills.map { (id, value) -> PickerOption(id, value.name) },
                    Relation.TASK to tasks
                )
            }
            if (item != null && !editing) {
                AchievementDetails(item, original, options, catalog, ::dismiss) { editing = true }
            } else {
                AchievementEditorContent(item, data, original?.map { it.toRow() }, options, catalog, actions,
                    cancel = ::dismiss, close = close)
            }
        }
    }
}

@Composable
internal fun AchievementDetails(
    item: Achievement, original: List<AchievementCondition>?, options: Map<Relation, List<PickerOption>>,
    catalog: RewardCatalog, dismiss: () -> Unit, edit: () -> Unit,
) {
    val palette = LocalAppPalette.current
    EditorPane(footer = {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End)) {
            DeskTextButton(dismiss) { Text(stringResource(Res.string.ach_close)) }
            DeskButton(edit) { Text(stringResource(Res.string.growthx_edit)) }
        }
    }) {
        DetailSection {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                AchievementIcon(item, Modifier.size(80.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(item.name, style = MaterialTheme.typography.h5, color = palette.ink)
                    if (item.desc.isNotBlank()) Text(item.desc, style = MaterialTheme.typography.body2, color = palette.muted)
                }
            }
            DetailFact(stringResource(Res.string.task_details_status), achievementStatus(item))
            item.unlockedTime?.takeIf { it > 0 }?.let {
                DetailFact(stringResource(Res.string.ach_unlock_time), Localization.dateTimeFormatter.format(it))
            }
            if (item.secret == true) Text(stringResource(Res.string.ach_hidden), style = MaterialTheme.typography.body2, color = palette.muted)
        }
        DetailSection(stringResource(Res.string.task_details_rewards)) {
            val rewards = item.rewards()
            if (rewards.empty) Text(stringResource(Res.string.ach_no_rewards), style = MaterialTheme.typography.body2, color = palette.muted)
            else RewardStrip(rewards, catalog)
            if (item.autoUseItem == true && rewards.items.isNotEmpty()) Text(stringResource(Res.string.ach_auto_use),
                style = MaterialTheme.typography.body2, color = palette.muted)
            if (item.writeFeeling == true) Text(stringResource(Res.string.ach_write_feeling),
                style = MaterialTheme.typography.body2, color = palette.muted)
        }
        if (original != null) DetailSection(stringResource(Res.string.growthx_conditions)) {
            if (original.isEmpty()) Text(stringResource(Res.string.ach_manual_mode), style = MaterialTheme.typography.body2)
            else {
                DetailFact(stringResource(Res.string.ach_progress), "${item.progress}%")
                LinearProgressIndicator((item.progress / 100f).coerceIn(0f, 1f), Modifier.fillMaxWidth(),
                    color = palette.accentInk, backgroundColor = palette.secondaryLine)
                original.forEach { ConditionSummary(it, options, catalog) }
                if (item.status == 0) Text(stringResource(if (original.all { it.progress >= 100 })
                    Res.string.desk_wait_unlock else Res.string.desk_automated),
                    style = MaterialTheme.typography.body2, color = palette.muted)
            }
        }
    }
}
