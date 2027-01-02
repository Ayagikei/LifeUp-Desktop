@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package net.lifeupapp.app.ui.page.status

import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import net.lifeupapp.app.ui.theme.LocalAppPalette
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.datasource.ApiServiceImpl
import net.lifeupapp.app.datasource.data.*
import net.lifeupapp.app.ui.component.*
import net.lifeupapp.app.ui.page.list.add.EditorGrid
import org.jetbrains.compose.resources.stringResource
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

@Composable
internal fun AtmForm(data: StatusStore.State, actions: GrowthActions, close: () -> Unit) {
    var amount by remember { mutableStateOf("") }
    val number = amount.toLongOrNull()
    GrowthForm("ATM", actions, close) {
        Row(Modifier.fillMaxWidth().background(LocalAppPalette.current.field, MaterialTheme.shapes.small).padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            CoinAmount(data.coin?.toString() ?: "—")
            data.savings?.let { Text(stringResource(Res.string.atm_savings, it)) }
        }
        Field(amount, Res.string.atm_amount, valid = amount.isEmpty() || (number ?: 0) > 0) { amount = it }
        FormActions {
            fun allowed(balance: Long?) = number != null && number > 0 && (balance == null || number <= balance) && !actions.busy
            DeskButton({ actions.send("deposit", listOf("amount" to amount), close) }, enabled = allowed(data.coin)) {
                Text(stringResource(Res.string.atm_deposit))
            }
            DeskOutline({ actions.send("withdraw", listOf("amount" to amount), close) }, enabled = allowed(data.savings)) {
                Text(stringResource(Res.string.atm_withdraw))
            }
        }
    }
}

@Composable
internal fun SettingsForm(data: StatusStore.State, actions: GrowthActions, close: () -> Unit) {
    val labels = mapOf(
        "atm_interest" to Res.string.atm_interest,
        "credit_interest" to Res.string.credit_interest,
        "line_of_credit" to Res.string.line_of_credit,
        "discount_rate_for_returning" to Res.string.return_discount,
        "atm_balance" to Res.string.atm_balance,
    )
    var selected by remember { mutableStateOf(labels.keys.first()) }
    var value by remember(selected) { mutableStateOf(data.settings[selected].orEmpty()) }
    var confirm by remember { mutableStateOf(false) }
    fun save() {
        actions.send("shop_settings", listOf("key" to selected, "value" to value.trim(), "silent" to "true"), close)
    }
    GrowthForm(stringResource(Res.string.growthx_settings), actions, close) {
        val palette = LocalAppPalette.current
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            labels.forEach { (key, label) ->
                val active = selected == key
                Row(Modifier.fillMaxWidth().background(if (active) palette.accentSoft else palette.page,
                    MaterialTheme.shapes.small).selectable(active, role = Role.RadioButton) { selected = key }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(active, onClick = null)
                    Text(stringResource(label), Modifier.weight(1f))
                    Text(data.settings[key] ?: "—", color = if (active) palette.accentInk else palette.muted)
                }
            }
        }
        if (selected != "line_of_credit" && selected != "atm_balance") {
            Text(stringResource(Res.string.growthx_percent), style = MaterialTheme.typography.body2, color = palette.muted)
        }
        val valid = validSetting(selected, value.trim())
        Field(value, labels.getValue(selected), valid = valid) { value = it }
        FormActions {
            DeskButton({ if (selected == "atm_balance") confirm = true else save() },
                enabled = valid && value != data.settings[selected] && !actions.busy) { Text(stringResource(Res.string.growthx_save)) }
        }
        if (confirm) ConfirmDialog(stringResource(Res.string.atm_balance), stringResource(Res.string.growthx_save_balance, value),
            onConfirm = { confirm = false; save() }, onDismiss = { confirm = false })
    }
}

@Composable
internal fun StepsForm(actions: GrowthActions, close: () -> Unit) {
    var count by remember { mutableStateOf("") }
    GrowthForm(stringResource(Res.string.steps_set), actions, close) {
        val valid = (count.toLongOrNull() ?: -1) >= 0
        Field(count, Res.string.steps_today, valid = count.isEmpty() || valid) { count = it }
        FormActions {
            DeskButton({
                actions.send("step", listOf("count" to count, "time" to System.currentTimeMillis().toString()), close)
            }, enabled = valid && !actions.busy) { Text(stringResource(Res.string.steps_set)) }
        }
    }
}

@Composable
internal fun AdjustForm(data: StatusStore.State, actions: GrowthActions, close: () -> Unit) {
    var type by remember { mutableStateOf("coin") }
    var target by remember(type) { mutableStateOf<Long?>(null) }
    var number by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("") }
    GrowthForm(stringResource(Res.string.adjust_title), actions, close) {
        val types = listOf("coin" to Res.string.growthx_coin, "exp" to Res.string.growthx_xp,
            "item" to Res.string.growthx_item)
        SegmentedChoice(types.map { stringResource(it.second) }, types.indexOfFirst { it.first == type },
            { type = types[it].first })
        val catalog = rememberRewardCatalog(needItems = type == "item")
        when (type) {
            "item" -> {
                StatusItemPicker(catalog, target) { target = it }
                if (catalog.items[target] == null) return@GrowthForm
            }
            "exp" -> {
                val eligible = remember(data.skills) { data.skills.filter { (it.id ?: 0) > 0 } }
                val skill = StatusSkillPicker(eligible, target) { target = it } ?: return@GrowthForm
                Text(stringResource(Res.string.lvl_skill_now, skill.level, skill.exp),
                    style = MaterialTheme.typography.body2, color = LocalAppPalette.current.muted)
            }
        }
        val params = adjustmentParams(type, number, reason, target)
        val invalid = number.isNotEmpty() && adjustmentQuantity(type, number) == null
        EditorGrid {
            Field(number, Res.string.adjust_amount, Modifier.weight(1f), valid = !invalid) { number = it }
            Field(reason, Res.string.status_reason, Modifier.weight(2f), valid = reason.isEmpty() || reason.isNotBlank()) { reason = it }
        }
        if (invalid) Text(stringResource(Res.string.status_quantity,
            if (type == "coin") Long.MAX_VALUE.toString() else Int.MAX_VALUE.toString()), color = MaterialTheme.colors.error)
        FormActions {
            DeskOutline({ params?.let { actions.send("penalty", it, close) } }, enabled = params != null && !actions.busy) {
                Text(stringResource(Res.string.adjust_penalty),
                    color = if (params != null && !actions.busy) MaterialTheme.colors.error else LocalContentColor.current)
            }
            Spacer(Modifier.weight(1f))
            DeskButton({ params?.let { actions.send("reward", it, close) } }, enabled = params != null && !actions.busy) {
                Text(stringResource(Res.string.adjust_reward))
            }
        }
    }
}

@Composable
private fun LiveDetails(id: Long, groups: List<SkillGroup>?, actions: GrowthActions, close: () -> Unit, name: String) {
    val isSkill = groups != null
    val api = if (isSkill) "skill" else "skill_group"
    val params = listOf("id" to id.toString())
    val title = stringResource(if (isSkill) Res.string.skill_delete else Res.string.skill_group_delete)
    var confirm by remember { mutableStateOf(false) }
    var refresh by remember { mutableStateOf(0) }
    var values by remember { mutableStateOf<Map<String, String>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(refresh) {
        if (refresh > 0) {
            error = null
            values = null
            request { ApiServiceImpl.callApiWithResult("query_$api", params).rawData }.onSuccess { raw ->
                values = raw.mapValues { (_, value) -> (value as? JsonPrimitive)?.contentOrNull.orEmpty() }
            }.onFailure { error = it.message.orEmpty() }
        }
    }
    Divider(color = LocalAppPalette.current.border)
    val loading = refresh > 0 && values == null && error == null
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        DeskTextButton({ confirm = true }, enabled = !actions.busy) { Text(title, color = MaterialTheme.colors.error) }
        DeskTextButton({ refresh++ }, enabled = !loading && !actions.busy) {
            Text(stringResource(if (isSkill) Res.string.skill_query else Res.string.skill_group_query))
        }
    }
    LoadMessage(loading, error) { refresh++ }
    values?.let { result ->
        if (groups != null) {
            val group = groups.find { it.id == result["group_id"]?.toLongOrNull() }?.content
                ?: stringResource(Res.string.growthx_ungrouped)
            Text("${result["name"]}   Lv. ${result["level"]}   EXP ${result["total_exp"]}   $group")
        } else {
            Text(result["content"].orEmpty())
            Text(stringResource(if (result["collapsed"] == "true") Res.string.growthx_closed else Res.string.growthx_open))
        }
    }
    if (confirm) ConfirmDialog(title, stringResource(Res.string.growthx_delete, name),
        onConfirm = { confirm = false; actions.send(api, params + ("delete" to "true"), close) },
        onDismiss = { confirm = false })
}

@Composable
internal fun SkillForm(item: Skill?, groups: List<SkillGroup>, actions: GrowthActions, close: () -> Unit) {
    var name by remember { mutableStateOf(item?.name.orEmpty()) }
    var desc by remember { mutableStateOf(item?.desc.orEmpty()) }
    var color by remember { mutableStateOf("") }
    var group by remember { mutableStateOf(item?.groupId ?: 0L) }
    var exp by remember { mutableStateOf((item?.exp ?: 0).toString()) }
    GrowthForm(item?.name ?: stringResource(Res.string.skill_add), actions, close) {
        val validColor = color.isBlank() || Regex("#[a-fA-F0-9]{6}").matches(color)
        val description = skillDescriptionFields(item?.desc, desc, "skill.clear_desc" in rememberApiCapabilities())
        val validDesc = description != null
        val validExp = (exp.toIntOrNull() ?: -1) >= 0
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (item != null) SkillPicture(item, 48.dp)
            Field(name, Res.string.skill_name, Modifier.weight(1f)) { name = it }
        }
        var showDescription by remember { mutableStateOf(desc.isNotEmpty()) }
        if (showDescription) Field(desc, Res.string.skill_desc, valid = validDesc, multiline = true) { desc = it }
        else DeskTextButton({ showDescription = true }) {
            Glyph(Mark.Plus)
            Text(stringResource(Res.string.status_add_description))
        }
        if (!validDesc) Text(stringResource(Res.string.growthx_skill_desc_required), color = MaterialTheme.colors.error)
        EditorGrid {
            Field(exp, Res.string.lvl_exp, Modifier.weight(1f), validExp) { exp = it }
            Column(Modifier.weight(1f)) {
                SkillColorInput(item?.color ?: 0, color, validColor) { color = it }
            }
        }
        if (!validExp) Text(stringResource(Res.string.status_bad_exp), color = MaterialTheme.colors.error)
        if (!validColor) Text(stringResource(Res.string.status_bad_color), color = MaterialTheme.colors.error)
        if (groups.isNotEmpty() || group != 0L) {
            val options = listOf(PickerOption(0, stringResource(Res.string.growthx_ungrouped))) +
                groups.mapNotNull { section -> section.id?.let { PickerOption(it, section.content) } }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FormLabel(Res.string.growthx_group)
                NamePicker(options, group, { group = it ?: 0L }, allowClear = false)
                if (options.none { it.id == group }) Text(stringResource(Res.string.status_missing_group),
                    color = LocalAppPalette.current.muted)
            }
        }
        FormActions {
            DeskButton({
                val params = buildList {
                    item?.id?.let { add("id" to it.toString()) }
                    if (name != item?.name) add("content" to name.trim())
                    addAll(description ?: return@DeskButton)
                    if (color.isNotBlank()) add("color" to color)
                    if (group != (item?.groupId ?: 0L)) add("group_id" to group.toString())
                    if (exp.toInt() != item?.exp) add("exp" to exp)
                }
                actions.send("skill", params, close)
            }, enabled = name.isNotBlank() && validExp && validColor && validDesc && !actions.busy &&
                (item == null || (item.id ?: 0) > 0)) { Text(stringResource(Res.string.skill_save)) }
        }
        item?.id?.takeIf { it > 0 }?.let { LiveDetails(it, groups, actions, close, item.name) }
    }
}

@Composable
internal fun GroupForm(group: SkillGroup?, actions: GrowthActions, close: () -> Unit) {
    var name by remember { mutableStateOf(group?.content.orEmpty()) }
    var collapsed by remember { mutableStateOf(group?.collapsed ?: false) }
    GrowthForm(group?.content ?: stringResource(Res.string.skill_group_add), actions, close) {
        Field(name, Res.string.skill_group_name) { name = it }
        DeskCheckbox(stringResource(Res.string.growthx_collapsed), collapsed) { collapsed = it }
        FormActions {
            DeskButton({
                val params = mutableListOf("content" to name.trim(), "collapsed" to collapsed.toString())
                group?.id?.let { params += "id" to it.toString() }
                actions.send("skill_group", params, close)
            }, enabled = name.isNotBlank() && !actions.busy) { Text(stringResource(Res.string.growthx_save)) }
        }
        group?.id?.takeIf { it > 0 }?.let { LiveDetails(it, null, actions, close, group.content) }
    }
}
