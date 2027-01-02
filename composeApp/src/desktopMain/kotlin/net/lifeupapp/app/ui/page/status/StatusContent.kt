package net.lifeupapp.app.ui.page.status

import SkillIcon
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.datasource.data.*
import net.lifeupapp.app.ui.Strings
import net.lifeupapp.app.ui.component.*
import net.lifeupapp.app.ui.theme.AppDimens
import net.lifeupapp.app.ui.theme.cardBorder
import net.lifeupapp.app.ui.theme.unimportantText
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

private enum class Form { ATM, SETTINGS, STEPS, ADJUST, DETAIL, SKILL, HIDDEN, GROUP, LEVELS }

@Composable
internal fun StatusContent(data: StatusStore.State, actions: GrowthActions, reload: () -> Unit) {
    var form by remember { mutableStateOf<Form?>(null) }
    var skill by remember { mutableStateOf<Skill?>(null) }
    var group by remember { mutableStateOf<SkillGroup?>(null) }
    var search by remember { mutableStateOf("") }
    if (form != null || search.isNotEmpty()) net.lifeupapp.app.ui.DeferCloudRefresh()
    fun open(next: Form, item: Skill? = null, section: SkillGroup? = null) {
        if (actions.busy) return
        actions.clear()
        skill = item
        group = section
        form = next
    }
    fun close() { form = null }
    val canRestore = "skill.include_hidden" in rememberApiCapabilities()
    val visible = data.skills.filter { it.name.contains(search.trim(), true) || it.desc.contains(search.trim(), true) }
    val grouped = visible.groupBy { it.groupId }
    val existing = data.groups.mapNotNull { it.id }.toSet()
    Column {
        Feedback(actions)
        LoadMessage(false, data.error, reload)
        PageSearch(search, { search = it }, stringResource(Res.string.desk_ui_find_skill))
        AdaptiveList { columns ->
            if (search.isBlank()) item { Wallet(data) { open(it) } }
            item {
                Row(Modifier.fillMaxWidth().padding(top = AppDimens.space8), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AppDimens.space8)) {
                    Text(stringResource(Res.string.task_details_skills), Modifier.weight(1f), style = MaterialTheme.typography.h6)
                    if (canRestore) DeskTextButton({ open(Form.HIDDEN) }) { Text(stringResource(Res.string.skill_hidden)) }
                    DeskTextButton({ open(Form.GROUP) }) { Text(stringResource(Res.string.skill_group_add)) }
                    DeskButton({ open(Form.SKILL) }) {
                        Icon(Icons.Default.Add, null, Modifier.size(AppDimens.iconSm))
                        Spacer(Modifier.width(AppDimens.space4))
                        Text(stringResource(Res.string.skill_add))
                    }
                }
            }
            if (visible.isEmpty()) item { Text(stringResource(if (search.isBlank()) Res.string.empty_skills else Res.string.growthx_no_match)) }
            data.groups.forEach { section ->
                val members = grouped[section.id].orEmpty()
                if (section.id != null && (members.isNotEmpty() || search.isBlank())) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                                Text(section.content, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.subtitle2)
                                Spacer(Modifier.width(AppDimens.space8))
                                Text(members.size.toString(), style = MaterialTheme.typography.caption, color = MaterialTheme.colors.unimportantText)
                            }
                            DeskIconButton({ open(Form.GROUP, section = section) }) {
                                Icon(Icons.Default.Edit, stringResource(Res.string.growthx_edit))
                            }
                            if (search.isBlank()) DeskIconButton({
                                actions.send("skill_group", listOf("id" to section.id.toString(), "collapsed" to (!section.collapsed).toString()))
                            }, enabled = !actions.busy) {
                                Icon(if (section.collapsed) Icons.Default.KeyboardArrowDown else Icons.Default.KeyboardArrowUp,
                                    stringResource(if (section.collapsed) Res.string.growthx_expand else Res.string.growthx_collapsed))
                            }
                        }
                    }
                    if (!section.collapsed || search.isNotBlank()) cardRows(members, columns) { item ->
                        AppCard(onClick = { open(Form.DETAIL, item) }) { SkillRow(item) }
                    }
                }
            }
            val ungrouped = visible.filter { it.groupId !in existing }
            if (ungrouped.isNotEmpty() && existing.isNotEmpty()) item { Text(stringResource(Res.string.growthx_ungrouped), Modifier.padding(vertical = AppDimens.space8), style = MaterialTheme.typography.subtitle2) }
            cardRows(ungrouped, columns) { item ->
                AppCard(onClick = { open(Form.DETAIL, item) }) { SkillRow(item) }
            }
        }
    }
    when (form) {
        Form.LEVELS -> LevelEditor(data, reload, ::close)
        Form.ATM -> AtmForm(data, actions, ::close)
        Form.SETTINGS -> SettingsForm(data, actions, ::close)
        Form.STEPS -> StepsForm(actions, ::close)
        Form.ADJUST -> AdjustForm(data, actions, ::close)
        Form.HIDDEN -> if (canRestore) HiddenSkills(actions, ::close)
        Form.DETAIL -> skill?.let { item ->
            net.lifeupapp.app.ui.page.list.Dialog(stringResource(Res.string.status_skill_details), ::close, preferredHeight = 520.dp) {
                SkillDetail(item, data.groups) { open(Form.SKILL, item) }
            }
        }
        Form.SKILL -> SkillForm(skill, data.groups, actions, ::close)
        Form.GROUP -> GroupForm(group, actions, ::close)
        null -> Unit
    }
}

@Composable
private fun Wallet(data: StatusStore.State, open: (Form) -> Unit) {
    AppCard {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (maxWidth < 580.dp) {
                Column(verticalArrangement = Arrangement.spacedBy(AppDimens.space12)) {
                    Balances(data, Modifier.fillMaxWidth())
                    Divider(color = MaterialTheme.colors.cardBorder)
                    WalletActions(open)
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space16)) {
                    Balances(data, Modifier.weight(1f))
                    WalletActions(open)
                }
            }
        }
    }
}

@Composable
private fun Balances(data: StatusStore.State, modifier: Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space16)) {
        Image(painterResource(Res.drawable.ic_coin), null, Modifier.size(AppDimens.iconMd))
        Column(Modifier.weight(1f)) {
            Text(stringResource(Res.string.growthx_wallet), style = MaterialTheme.typography.body2, color = MaterialTheme.colors.unimportantText)
            Text(data.coin?.toString() ?: "—", style = MaterialTheme.typography.h5, fontWeight = FontWeight.SemiBold)
        }
        data.savings?.let {
            Box(Modifier.width(1.dp).height(AppDimens.iconMd).background(MaterialTheme.colors.cardBorder))
            Column(Modifier.weight(1f)) {
                Text(stringResource(Res.string.recx_savings), style = MaterialTheme.typography.body2, color = MaterialTheme.colors.unimportantText)
                Text(it.toString(), style = MaterialTheme.typography.h5, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun WalletActions(open: (Form) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space8)) {
        DeskOutline({ open(Form.ATM) }) { Text("ATM") }
        DeskOutline({ open(Form.ADJUST) }) { Text(stringResource(Res.string.adjust_title)) }
        Box {
            DeskIconButton({ expanded = true }) { Icon(Icons.Default.MoreVert, stringResource(Res.string.desk_more)) }
            DropdownMenu(expanded, { expanded = false }) {
                listOf(Form.SETTINGS to Res.string.growthx_settings, Form.STEPS to Res.string.steps_set,
                    Form.LEVELS to Res.string.lvl_title).forEach { (form, label) ->
                    DropdownMenuItem({ expanded = false; open(form) }) { Text(stringResource(label)) }
                }
            }
        }
    }
}

@Composable
internal fun SkillPicture(item: Skill, size: Dp) {
    if (item.type == Skill.SkillType.USER.type && item.icon.isBlank() && item.name.isNotBlank()) {
        val color = if (item.color == 0) MaterialTheme.colors.primary else Color(item.color)
        Box(Modifier.size(size).background(color.copy(alpha = 0.12f), CircleShape), contentAlignment = Alignment.Center) {
            val name = item.name.trim()
            Text(name.substring(0, name.offsetByCodePoints(0, 1)),
                style = if (size >= 40.dp) MaterialTheme.typography.h6 else MaterialTheme.typography.body2)
        }
    } else {
        key(item.id, item.icon) { SkillIcon(skill = item, modifier = Modifier.size(size)) }
    }
}

// The phone reports XP earned since the level start and XP left to the next threshold.
// Lifetime EXP is separate. There is no next threshold to show at the level cap.
internal val Skill.levelSpan: Long?
    get() = if (untilNextLevelExp > 0) currentLevelExp.toLong() + untilNextLevelExp else null

@Composable
internal fun SkillDetail(item: Skill, groups: List<SkillGroup>, onEdit: () -> Unit) {
    val color = if (item.color == 0) MaterialTheme.colors.primary else Color(item.color)
    val groupName = if ((item.groupId ?: 0L) == 0L) stringResource(Res.string.growthx_ungrouped)
        else groups.firstOrNull { it.id == item.groupId }?.content ?: stringResource(Res.string.status_unknown_group)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AppDimens.space16)) {
        DetailSection {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space12)) {
                SkillPicture(item, AppDimens.iconLg)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppDimens.space4)) {
                    Text(item.name, style = MaterialTheme.typography.h6)
                    RewardPill(stringResource(Res.string.level_display, item.level), color)
                }
                if ((item.id ?: 0L) > 0L) DeskOutline(onEdit) { Text(stringResource(Res.string.growthx_edit)) }
            }
            DetailFact(stringResource(Res.string.growthx_group), groupName)
        }
        DetailSection(stringResource(Res.string.status_level_progress)) {
            SkillProgressBar(item, color)
            val span = item.levelSpan
            DetailFact(stringResource(Res.string.status_level_exp),
                if (span == null) item.currentLevelExp.toString() else "${item.currentLevelExp} / $span")
            DetailFact(stringResource(Res.string.status_remaining_exp),
                if (span == null) stringResource(Res.string.desk_level_max) else item.untilNextLevelExp.toString())
            DetailFact(stringResource(Res.string.lvl_exp), item.exp.toString())
        }
        if (item.desc.isNotBlank()) DetailSection(stringResource(Res.string.skill_desc)) {
            Text(item.desc, style = MaterialTheme.typography.body1)
        }
    }
}

@Composable
private fun SkillProgressBar(item: Skill, color: Color) {
    LinearProgressIndicator(
        progress = levelProgress(item.currentLevelExp, item.untilNextLevelExp),
        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(AppDimens.radiusChip)),
        color = color,
        backgroundColor = MaterialTheme.colors.cardBorder
    )
}

@Composable
private fun SkillRow(item: Skill) {
    val color = if (item.color == 0) MaterialTheme.colors.primary else Color(item.color)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppDimens.space16)) {
        SkillPicture(item, 48.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppDimens.space8)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(item.name, Modifier.weight(1f).padding(end = AppDimens.space8), maxLines = 1,
                    overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.subtitle1, fontWeight = FontWeight.SemiBold)
                RewardPill(Strings.level_display.format(item.level), color)
            }
            SkillProgressBar(item, color)
            Row(horizontalArrangement = Arrangement.spacedBy(AppDimens.space8)) {
                Text(Strings.total_exp_display.format(item.exp), Modifier.weight(1f),
                    style = MaterialTheme.typography.caption, color = MaterialTheme.colors.unimportantText)
                Text(if (item.untilNextLevelExp <= 0) stringResource(Res.string.desk_level_max)
                    else Strings.to_next_exp_display.format(item.untilNextLevelExp),
                    style = MaterialTheme.typography.caption, color = MaterialTheme.colors.unimportantText)
            }
        }
    }
}
