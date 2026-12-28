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
    var expanded by remember { mutableStateOf(false) }
    var manage by remember { mutableStateOf(false) }
    var editor by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Achievement?>(null) }
    OnCloudChange(CloudChange.Achievements, busy = editor || manage || store.actions.busy ||
        store.claims.busy || store.state == net.lifeupapp.app.ui.view.PageState.Loading) { store.reload() }
    fun open(item: Achievement?) {
        if (store.claims.busy) return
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
            onClaim = { store.claimAll(claimOnly) },
            categoryExpanded = expanded,
            items = data?.achievements.orEmpty(),
            categories = data?.categories.orEmpty(),
            selectedCategory = data?.current,
            onItemClicked = { id -> data?.achievements?.find { it.id == id }?.let(::open) },
            onCategoryClicked = { expanded = false; store.select(it) },
            onCategoryExpended = { expanded = true },
            onCategoryDismissed = { expanded = false },
            onRefreshClick = { store.claims.clear(); catalog.refresh(); store.reload() },
            onAddClicked = { open(null) },
            onAddCategoryClicked = { store.actions.clear(); manage = true },
            pageState = store.state
        )
    }
    if (manage) CategoryForm(store.actions, data?.current?.takeIf { it.type == AchievementCategory.AchievementType.USER.type }) { manage = false }
    if (editor && data != null) AchievementForm(selected, data, catalog, store.actions, store.claims, claimOnly) { editor = false }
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
    claims: AchievementClaims, claimOnly: Boolean, close: () -> Unit,
) {
    var editing by remember { mutableStateOf(item == null) }
    val title = when {
        item == null -> stringResource(Res.string.achievement_add)
        editing -> stringResource(Res.string.desk_ach_edit)
        else -> item.name
    }
    var original by remember(item?.id) { mutableStateOf<List<AchievementCondition>?>(if (item == null) emptyList() else null) }
    var error by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableStateOf(0) }
    LaunchedEffect(retry) {
        item?.id?.let { id ->
            request { ApiServiceImpl.getAchievementConditions(id) }.onSuccess { original = it }
                .onFailure { error = it.message.orEmpty() }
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
                AchievementDetails(item, original, options, catalog, actions, close, ::dismiss, claim = {
                    val category = data.current?.id ?: item.categoryId
                    claims.collect(category, listOf(item), claimOnly)
                    dismiss()
                }) { editing = true }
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
    catalog: RewardCatalog, actions: GrowthActions, close: () -> Unit, dismiss: () -> Unit, claim: () -> Unit, edit: () -> Unit
) {
    EditorPane(footer = {
        Feedback(actions)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            DeskOutline(dismiss, enabled = !actions.busy) { Text(stringResource(Res.string.cancel)) }
        }
    }) {
        AppCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                AchievementIcon(item, Modifier.size(64.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(item.name, style = MaterialTheme.typography.h6)
                    if (item.desc.isNotBlank()) Text(item.desc, style = MaterialTheme.typography.body2)
                    RewardStrip(item.rewards(), catalog)
                }
                Text("${item.progress}%", style = MaterialTheme.typography.subtitle1)
            }
            Spacer(Modifier.height(16.dp))
            LinearProgressIndicator((item.progress / 100f).coerceIn(0f, 1f), Modifier.fillMaxWidth())
        }
        AppCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(Res.string.growthx_conditions), style = MaterialTheme.typography.subtitle1)
                if (original?.isEmpty() == true) Text(stringResource(Res.string.growthx_no_conditions))
                original.orEmpty().forEach { ConditionSummary(it, options, catalog, actions, close) }
                val awaiting = item.status == 0 && !original.isNullOrEmpty() && original.all { it.progress >= 100 }
                if (awaiting) Text(stringResource(Res.string.desk_wait_unlock))
                AchievementActions(item, original?.isEmpty()?.takeUnless { awaiting }, actions, close, claim, edit)
            }
        }
    }
}

@Composable
private fun AchievementActions(item: Achievement, manual: Boolean?, actions: GrowthActions, close: () -> Unit, claim: () -> Unit, edit: () -> Unit) {
    var confirm by remember { mutableStateOf<String?>(null) }
    item.unlockedTime?.takeIf { it > 0 }?.let { Text(Localization.dateTimeFormatter.format(it)) }
    if (item.status == 0 && manual == false) Text(stringResource(Res.string.desk_automated))
    if (item.status == 2) Text(stringResource(Res.string.desk_claimed))
    if (item.status == 1 && (item.unclaimedCount ?: 0) > 1) {
        Text(stringResource(Res.string.ach_unclaimed_count, item.unclaimedCount ?: 0))
    }
    fun change(key: String, value: Boolean) {
        actions.send("achievement", listOf("edit_id" to item.id.toString(), key to value.toString()), close)
    }
    Divider(color = LocalAppPalette.current.border)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (item.status == 1 || (item.status == 0 && manual == true)) {
            DeskButton({
                if (item.status == 1) claim()
                else actions.send("complete_achievement", listOf("id" to item.id.toString()), close)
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
        if (item.secret != true) DeskTextButton({ change("secret", true) }, enabled = !actions.busy) {
            Text(stringResource(Res.string.achievement_secret))
        }
        if (item.secret != false) DeskTextButton({ change("secret", false) }, enabled = !actions.busy) {
            Text(stringResource(Res.string.achievement_unsecret))
        }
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
