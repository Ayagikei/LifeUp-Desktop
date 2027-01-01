package net.lifeupapp.app.ui.page.achievement

import androidx.compose.foundation.layout.*
import SkillIcon
import androidx.compose.ui.semantics.clearAndSetSemantics
import net.lifeupapp.app.ui.page.item.MerchandiseArt
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import net.lifeupapp.app.ui.theme.LocalAppPalette
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.datasource.data.*
import net.lifeupapp.app.ui.component.*
import net.lifeupapp.app.ui.page.status.*
import org.jetbrains.compose.resources.stringResource

internal val conditionLabels = mapOf(
    0 to Res.string.growthx_c0,
    1 to Res.string.growthx_c1,
    3 to Res.string.growthx_c3,
    4 to Res.string.growthx_c4,
    5 to Res.string.growthx_c5,
    6 to Res.string.growthx_c6,
    7 to Res.string.growthx_c7,
    8 to Res.string.growthx_c8,
    9 to Res.string.growthx_c9,
    10 to Res.string.growthx_c10,
    11 to Res.string.growthx_c11,
    12 to Res.string.growthx_c12,
    13 to Res.string.growthx_c13,
    14 to Res.string.growthx_c14,
    15 to Res.string.growthx_c15,
    16 to Res.string.growthx_c16,
    17 to Res.string.growthx_c17,
    18 to Res.string.growthx_c18,
    19 to Res.string.growthx_c19,
    20 to Res.string.desk_calls,
    500 to Res.string.growthx_c500,
    501 to Res.string.growthx_c501,
    502 to Res.string.growthx_c502,
    503 to Res.string.growthx_c503,
    504 to Res.string.growthx_c504,
    505 to Res.string.growthx_c505,
    506 to Res.string.growthx_c506,
    507 to Res.string.growthx_c507,
    508 to Res.string.growthx_c508,
    509 to Res.string.growthx_c509,
    510 to Res.string.growthx_c510,
    511 to Res.string.growthx_c511,
    512 to Res.string.growthx_c512,
    513 to Res.string.desk_repeat_calls,
    514 to Res.string.growthx_c514,
    515 to Res.string.growthx_c515,
    516 to Res.string.growthx_c516,
    517 to Res.string.growthx_c517,
    518 to Res.string.growthx_c518,
    519 to Res.string.growthx_c519,
    520 to Res.string.growthx_c520,
    521 to Res.string.growthx_c521,
    522 to Res.string.growthx_c522,
    523 to Res.string.growthx_c523,
    524 to Res.string.growthx_c524,
)

// 仅当前条件可保留已隐藏的属性，换掉后不再提供该选项。
internal fun ConditionRow.conditionChoices(
    options: Map<Relation, List<PickerOption>>, skillLabels: Map<Long, Skill>,
): List<PickerOption> {
    val choices = options[relation].orEmpty()
    if (relation != Relation.SKILL || related == null) return choices
    val skill = skillLabels[related] ?: return choices
    return if (skill.status == 1) choices + PickerOption(related, skill.name) else choices
}

@Composable
internal fun ConditionEditor(
    rows: List<ConditionRow>,
    options: Map<Relation, List<PickerOption>>,
    catalog: RewardCatalog,
    onTrigger: ((Long) -> Unit)?,
    onChange: (List<ConditionRow>) -> Unit,
) {
    val types = conditionLabels.map { (type, label) -> PickerOption(type.toLong(), stringResource(label)) }
    rows.forEachIndexed { index, row ->
        fun update(next: ConditionRow) = onChange(rows.toMutableList().apply { set(index, next) })
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FormLabel(Res.string.editor_condition_type)
                NamePicker(types, row.type.toLong(), { type ->
                    if (type != null && type.toInt() != row.type) update(row.copy(type = type.toInt(), related = null))
                }, allowClear = false)
            }
            Field(row.target, Res.string.growthx_target, Modifier.weight(0.5f), row.validTarget) {
                update(row.copy(target = it))
            }
            DeskIconButton({ onChange(rows.toMutableList().apply { removeAt(index) }) }) {
                Icon(Icons.Default.Close, stringResource(Res.string.growthx_remove))
            }
        }
        if (!row.validTarget) {
            Text(stringResource(if (row.zeroAccumulateTarget) Res.string.ach_nonzero else Res.string.ach_integer),
                color = MaterialTheme.colors.error, style = MaterialTheme.typography.caption)
        }
        if (row.relation != Relation.NONE) {
            val choices = row.conditionChoices(options, catalog.skillLabels)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FormLabel(when (row.relation) {
                    Relation.TASK -> Res.string.editor_task
                    Relation.SKILL -> Res.string.editor_skill
                    else -> Res.string.growthx_item
                })
                NamePicker(choices, row.related, { update(row.copy(related = it)) }, allowClear = false,
                    leading = { ConditionIcon(row.relation, it, catalog) })
                if (row.related != null && choices.none { it.id == row.related }) {
                    Text(stringResource(Res.string.growthx_missing), color = MaterialTheme.colors.error)
                }
            }
        }
        if (onTrigger != null && row.canTrigger(rows)) {
            DeskOutline({ onTrigger(requireNotNull(row.id)) }) { Text(stringResource(Res.string.growthx_manual)) }
        }
        Divider(color = LocalAppPalette.current.border)
    }
    DeskOutline({ onChange(rows + ConditionRow()) }) {
        Icon(Icons.Default.Add, null, Modifier.size(16.dp))
        Text(stringResource(Res.string.growthx_add_condition))
    }
}

internal fun ConditionRow.canTrigger(saved: List<ConditionRow>) =
    (type == 20 || type == 513) && (id ?: 0) > 0 && saved.singleOrNull { it.id == id } == this
@Composable
internal fun ConditionSummary(
    condition: AchievementCondition,
    options: Map<Relation, List<PickerOption>>,
    catalog: RewardCatalog,
) {
    val label = stringResource(conditionLabels[condition.type] ?: Res.string.growthx_condition_unknown)
    val row = condition.toRow()
    val relation = row.relation
    val subject = if (relation == Relation.NONE) null else row.conditionChoices(options, catalog.skillLabels)
        .find { it.id == condition.relatedId }?.name ?: stringResource(Res.string.growthx_missing)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(label, style = MaterialTheme.typography.subtitle2)
            if (subject != null) Row(verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ConditionIcon(relation, condition.relatedId, catalog)
                Text(subject, style = MaterialTheme.typography.body2)
            }
            Text(stringResource(Res.string.growthx_progress, condition.current, condition.target, "${condition.progress}%"),
                style = MaterialTheme.typography.caption, color = LocalAppPalette.current.muted)
        }
        if (condition.type in listOf(20, 513) && (condition.id ?: 0) > 0) {
            val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
            DeskTextButton({
                clipboard.setText(androidx.compose.ui.text.AnnotatedString("lifeup://api/unlock_condition?id=${condition.id}"))
            }) { Text(stringResource(Res.string.desk_copy_link)) }
        }
    }
}

@Composable
private fun ConditionIcon(relation: Relation, id: Long, catalog: RewardCatalog) {
    val icon = Modifier.size(26.dp).clearAndSetSemantics {}
    when (relation) {
        Relation.ITEM -> catalog.items[id]?.let { MerchandiseArt(it.name, it.icon, 26.dp, icon) }
        Relation.SKILL -> catalog.skillLabels[id]?.let { key(id, it.icon) { SkillIcon(it, icon) } }
        else -> Unit
    }
}
