@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package net.lifeupapp.app.ui.page.achievement

import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.datasource.data.*
import net.lifeupapp.app.ui.component.*
import net.lifeupapp.app.ui.page.item.MarketSection
import net.lifeupapp.app.ui.page.status.*
import net.lifeupapp.app.ui.theme.LocalAppPalette
import org.jetbrains.compose.resources.stringResource

private enum class AchTab { BASIC, CONDITIONS, REWARDS }

@Composable
internal fun AchievementEditorContent(
    item: Achievement?, data: AchievementStore.State, original: List<ConditionRow>?,
    options: Map<Relation, List<PickerOption>>, catalog: RewardCatalog, actions: GrowthActions,
    cancel: () -> Unit, close: () -> Unit
) {
    var tab by remember { mutableStateOf(AchTab.BASIC) }
    val titles = listOf(Res.string.shopx_basic, Res.string.growthx_conditions, Res.string.task_details_rewards)
    var name by remember { mutableStateOf(item?.name.orEmpty()) }
    var desc by remember { mutableStateOf(item?.desc.orEmpty()) }
    var icon by remember { mutableStateOf<String?>(null) }
    var category by remember { mutableStateOf(item?.categoryId ?: data.current?.id) }
    var rows by remember(original) { mutableStateOf(original.orEmpty()) }
    var exp by remember { mutableStateOf((item?.exp ?: 0).toString()) }
    var coin by remember { mutableStateOf((item?.coin ?: 0).toString()) }
    var variable by remember { mutableStateOf((item?.coinVariable ?: 0).toString()) }
    val originalSkills = item?.skills?.toSet()
    val initialSkills = originalSkills ?: if (item == null || item.exp == 0) emptySet() else null
    var skills by remember { mutableStateOf(initialSkills) }
    val initialSecret = if (item == null) false else item.secret
    var secret by remember { mutableStateOf(initialSecret) }
    var autoUse by remember { mutableStateOf(item?.autoUseItem ?: false) }
    var writeFeeling by remember { mutableStateOf(item?.writeFeeling ?: false) }
    val byId = item != null && "achievement.condition_ids" in rememberApiCapabilities() &&
        original?.all { (it.id ?: 0) > 0 } == true
    val skillParams = exp.toIntOrNull()?.let { achievementSkillParams(it, skills, originalSkills, item?.exp) }
    val originalRewards = remember(item) { item?.rewardLines().orEmpty() }
    var rewards by remember { mutableStateOf(originalRewards) }
    val replacing = !original.isNullOrEmpty() && rows != original
    var confirming by remember { mutableStateOf(false) }
    val pristine = item != null && name == item.name && desc == item.desc && icon == null && category == item.categoryId &&
        exp == item.exp.toString() && coin == item.coin.toString() && variable == item.coinVariable.toString() &&
        skills == initialSkills && rewards == originalRewards && autoUse == (item.autoUseItem ?: false) &&
        writeFeeling == (item.writeFeeling ?: false) && secret == initialSecret && rows == original.orEmpty()
    val problem = when {
        name.isBlank() -> AchTab.BASIC to Res.string.desk_ach_need_name
        name != item?.name && name.trim().length > 500 -> AchTab.BASIC to Res.string.desk_ach_name_long
        desc != item?.desc && desc.length > 200_000 -> AchTab.BASIC to Res.string.desk_ach_desc_long
        category == null -> AchTab.BASIC to Res.string.desk_ach_need_list
        original != null && rows != original && rows.any { !it.valid } -> AchTab.CONDITIONS to Res.string.desk_ach_invalid
        exp.toIntOrNull() == null || coin.toLongOrNull() == null || variable.toLongOrNull() == null ||
            rewards != originalRewards && !rewards.validLines() -> AchTab.REWARDS to Res.string.desk_ach_invalid
        skillParams == null -> AchTab.REWARDS to Res.string.ach_skill_or_zero
        else -> null
    }
    fun save() {
        val params = buildList {
            item?.id?.let { add("edit_id" to it.toString()) }
            if (name != item?.name) add("name" to name.trim())
            if (desc != item?.desc) add("desc" to desc)
            icon?.let { add("icon_uri" to it) }
            if (category != item?.categoryId) add("category_id" to category.toString())
            if (exp.toInt() != item?.exp) add("exp" to exp)
            if (coin.toLong() != item?.coin) add("coin" to coin)
            if (variable.toLong() != item?.coinVariable) add("coin_var" to variable)
            addAll(requireNotNull(skillParams))
            if (autoUse != (item?.autoUseItem ?: false)) add("auto_use_item" to autoUse.toString())
            if (writeFeeling != (item?.writeFeeling ?: false)) add("write_feeling" to writeFeeling.toString())
            secret?.takeIf { it != initialSecret }?.let { add("secret" to it.toString()) }
            if (rewards != originalRewards) add("items" to rewards.toItemJson())
            if (original != null && rows != original) {
                if (byId) add("condition_ids" to "true")
                add("conditions_json" to rows.conditionJson(byId))
            }
        }
        actions.send("achievement", params, close)
    }
    if (confirming) ConfirmDialog(
        stringResource(Res.string.growthx_conditions),
        stringResource(if (byId) Res.string.ach_changed_conditions else Res.string.desk_conditions_reset),
        onDismiss = { confirming = false }, onConfirm = { confirming = false; save() }
    )
    EditorPane(page = tab.ordinal, header = {
        SegmentedChoice(titles.map { stringResource(it) }, tab.ordinal, { tab = AchTab.entries[it] })
    }, footer = {
        Feedback(actions)
        if (problem != null && tab != problem.first) DeskTextButton({ tab = problem.first }) {
            Text(stringResource(problem.second), Modifier.weight(1f, fill = false), color = MaterialTheme.colors.error)
            Text(stringResource(titles[problem.first.ordinal]))
            Glyph(Mark.Next)
        } else if (problem != null && name.isNotBlank()) Text(stringResource(problem.second),
            color = MaterialTheme.colors.error, style = MaterialTheme.typography.body2)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
            DeskTextButton(cancel, enabled = !actions.busy) { Text(stringResource(Res.string.cancel)) }
            DeskButton({ if (replacing) confirming = true else save() }, enabled = !pristine && problem == null && !actions.busy) {
                Text(stringResource(if (item == null) Res.string.achievement_add else Res.string.achievement_save))
            }
        }
    }) {
        when (tab) {
            AchTab.BASIC -> {
                MarketSection(stringResource(if (item == null) Res.string.achievement_add else Res.string.desk_ach_edit), Mark.Trophy) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        if (icon == null) AchievementIcon(item, Modifier.size(60.dp))
                        else Text(icon.orEmpty(), fontSize = 40.sp, fontFamily = FontFamily.Default)
                        Field(name, Res.string.achievement_name, Modifier.weight(1f)) { name = it }
                    }
                    Field(desc, Res.string.achievement_desc, multiline = true) { desc = it }
                    if (item == null || item.writeFeeling != null) {
                        DeskCheckbox(stringResource(Res.string.ach_write_feeling), writeFeeling) { writeFeeling = it }
                    }
                    if (initialSecret != null) {
                        DeskCheckbox(stringResource(Res.string.ach_hidden), secret == true) { secret = it }
                    } else {
                        FormLabel(Res.string.ach_hidden)
                        val choices = listOf(null, true, false)
                        SegmentedChoice(listOf(Res.string.growthx_unchanged, Res.string.achievement_secret,
                            Res.string.achievement_unsecret).map { stringResource(it) }, choices.indexOf(secret),
                            { secret = choices[it] })
                    }
                    FormLabel(Res.string.desk_ach_list)
                    NamePicker(data.categories.filter { it.type == AchievementCategory.AchievementType.USER.type }
                        .mapNotNull { cat -> cat.id?.let { PickerOption(it, cat.name) } },
                        category, { category = it }, allowClear = false)
                }
                IconChoices(icon, item != null) { icon = it }
                if (item?.id != null) AchievementMaintenance(item, actions, pristine, close)
            }
            AchTab.CONDITIONS -> MarketSection(stringResource(Res.string.growthx_conditions), Mark.Check) {
                when {
                    original == null -> Text(stringResource(Res.string.growthx_load))
                    original.any { it.type !in conditionLabels } -> Text(stringResource(Res.string.growthx_condition_unknown))
                    else -> {
                        Text(stringResource(if (rows.isEmpty()) Res.string.desk_ach_manual_help else Res.string.desk_ach_rule_help),
                            color = LocalAppPalette.current.muted, style = MaterialTheme.typography.body2)
                        val trigger: ((Long) -> Unit)? = if (!pristine || actions.busy) null else { id ->
                            actions.send("unlock_condition", listOf("id" to id.toString()), close)
                        }
                        ConditionEditor(rows, options, catalog, trigger) { rows = it }
                        if (replacing) Text(stringResource(if (byId) Res.string.ach_changed_conditions else Res.string.growthx_replace),
                            style = MaterialTheme.typography.body2, color = MaterialTheme.colors.error)
                    }
                }
            }
            AchTab.REWARDS -> {
                MarketSection(stringResource(Res.string.editor_amounts), Mark.Gift) {
                    val preview = Rewards((exp.toIntOrNull() ?: 0).coerceAtLeast(0), skills?.toList().orEmpty(),
                        coin.toLongOrNull() ?: 0L, variable.toLongOrNull() ?: 0L,
                        rewards.mapNotNull { row -> row.id?.let { id ->
                            row.count.toIntOrNull()?.takeIf { it > 0 }?.let { RewardItem(id, it) }
                        } })
                    if (!preview.empty && problem?.first != AchTab.REWARDS) RewardStrip(preview, catalog)
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        FlowRow(maxItemsInEachRow = if (maxWidth >= 465.dp) 3 else 1,
                            horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Field(exp, Res.string.growthx_xp, Modifier.weight(1f), exp.toIntOrNull() != null) { exp = it }
                            Field(coin, Res.string.achievement_coin, Modifier.weight(1f), coin.toLongOrNull() != null) { coin = it }
                            Field(variable, Res.string.growthx_variable, Modifier.weight(1f), variable.toLongOrNull() != null) { variable = it }
                        }
                    }
                    if ((exp.toIntOrNull() ?: 0) < 0) Text(stringResource(Res.string.ach_negative_exp))
                    else if ((exp.toIntOrNull() ?: 0) > 0) RewardSkills(catalog, skills, item != null && originalSkills == null) { skills = it }
                    else Text(stringResource(Res.string.desk_ach_enter_exp), style = MaterialTheme.typography.body2,
                        color = LocalAppPalette.current.muted)
                }
                MarketSection(stringResource(Res.string.growthx_rewards), Mark.Gift) {
                    ItemLines(rewards, catalog.items.values.toList()) { rewards = it }
                    if (item == null || item.autoUseItem != null) {
                        DeskCheckbox(stringResource(Res.string.ach_auto_use), autoUse) { autoUse = it }
                    }
                }
            }
        }
    }
}

@Composable
private fun AchievementMaintenance(item: Achievement, actions: GrowthActions, pristine: Boolean, close: () -> Unit) {
    var confirm by remember { mutableStateOf<String?>(null) }
    val enabled = pristine && !actions.busy
    DetailSection {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (item.status != 0) DeskOutline({ confirm = "unlocked" }, enabled = enabled) {
                Text(stringResource(Res.string.achievement_lock))
            }
            DeskTextButton({ confirm = "delete" }, enabled = enabled) {
                Text(stringResource(Res.string.achievement_delete), color = MaterialTheme.colors.error)
            }
        }
    }
    confirm?.let { key ->
        val deleting = key == "delete"
        ConfirmDialog(item.name,
            if (deleting) stringResource(Res.string.growthx_delete, item.name) else stringResource(Res.string.ach_reset_warning),
            onConfirm = {
                confirm = null
                if (enabled) actions.send("achievement", listOf("edit_id" to item.id.toString(), key to deleting.toString()), close)
            }, onDismiss = { confirm = null })
    }
}
@Composable
private fun RewardSkills(catalog: RewardCatalog, selected: Set<Long>?, editing: Boolean, change: (Set<Long>?) -> Unit) {
    FormLabel(Res.string.growthx_skill_reward)
    if (selected == null) {
        Text(stringResource(Res.string.ach_keep_skills), style = MaterialTheme.typography.body2)
        DeskOutline({ change(emptySet()) }) { Text(stringResource(Res.string.ach_replace_skills)) }
    } else {
        if (editing) {
            Text(stringResource(Res.string.ach_replace_hint), style = MaterialTheme.typography.body2)
            DeskTextButton({ change(null) }) { Text(stringResource(Res.string.growthx_unchanged)) }
        }
        SkillSelector(catalog.skills.values.filter { (it.id ?: 0) > 0 }, selected, onChange = change)
        if (selected.size > 1) Text(stringResource(Res.string.desk_reward_hint),
            style = MaterialTheme.typography.caption, color = LocalAppPalette.current.muted)
    }
}

@Composable
private fun IconChoices(icon: String?, editing: Boolean, select: (String?) -> Unit) {
    MarketSection(stringResource(Res.string.desk_ach_picture), Mark.Picture) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (symbol in listOf("🏆", "🎯", "📚", "🎨", "💪", "🏅", "🌱", "🔥", "🚀", "💎", "🌟", "🎁")) {
                val label = @Composable { Text(symbol, fontFamily = FontFamily.Default, fontSize = 20.sp) }
                if (icon == symbol) DeskButton({ select(null) }) { label() }
                else DeskOutline({ select(symbol) }) { label() }
            }
        }
        if (icon != null) DeskTextButton({ select(null) }) {
            Text(stringResource(if (editing) Res.string.growthx_unchanged else Res.string.desk_ach_default_icon))
        }
    }
}
