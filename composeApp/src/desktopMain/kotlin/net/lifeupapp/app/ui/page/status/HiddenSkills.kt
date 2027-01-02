package net.lifeupapp.app.ui.page.status

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.datasource.ApiServiceImpl
import net.lifeupapp.app.datasource.data.Skill
import net.lifeupapp.app.ui.Strings
import net.lifeupapp.app.ui.component.*
import net.lifeupapp.app.ui.theme.AppDimens
import net.lifeupapp.app.ui.theme.LocalAppPalette
import org.jetbrains.compose.resources.stringResource

internal fun skillDescriptionFields(previous: String?, text: String, canClear: Boolean): List<Pair<String, String>>? =
    when {
        text == previous -> emptyList()
        text.isNotBlank() -> listOf("desc" to text)
        previous.isNullOrBlank() -> emptyList()
        canClear -> listOf("clear_desc" to "true")
        else -> null
    }

internal fun Skill.restoreFields(): List<Pair<String, String>>? {
    val key = id?.takeIf { it > 0 && status == 1 } ?: return null
    return listOf("id" to key.toString(), "status" to "0")
}

internal fun Skill.hiddenForDisplay(): Skill? {
    if (restoreFields() == null) return null
    return if (icon.isBlank()) this else copy(icon = ApiServiceImpl.getIconUrl(icon))
}

@Composable
internal fun HiddenSkills(actions: GrowthActions, close: () -> Unit) {
    var hidden by remember { mutableStateOf<List<Skill>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableStateOf(0) }
    LaunchedEffect(retry) {
        error = null
        // 单独查询，不将隐藏项写入全局奖励选择列表。
        request { ApiServiceImpl.getSkills(includeHidden = true) }
            .onSuccess { list -> hidden = list.mapNotNull { it.hiddenForDisplay() } }
            .onFailure { error = it.message.orEmpty() }
    }
    GrowthForm(stringResource(Res.string.skill_hidden), actions, close, preferredHeight = 480.dp) {
        val skills = hidden
        when {
            skills == null -> LoadMessage(error == null, error) { retry++ }
            skills.isEmpty() -> Text(stringResource(Res.string.skill_hidden_empty))
            else -> LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                items(skills, key = { requireNotNull(it.id) }) { skill ->
                    HiddenSkillRow(skill, actions, close)
                }
            }
        }
        FormActions {
            DeskTextButton(close, enabled = !actions.busy) { Text(stringResource(Res.string.cancel)) }
        }
    }
}

@Composable
private fun HiddenSkillRow(skill: Skill, actions: GrowthActions, close: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = AppDimens.space8),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppDimens.space12)
    ) {
        SkillPicture(skill, 36.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(skill.name, style = MaterialTheme.typography.subtitle1)
            Text(stringResource(Res.string.skill_hidden_xp, skill.exp.toString()), style = MaterialTheme.typography.caption,
                color = LocalAppPalette.current.muted)
        }
        RewardPill(Strings.level_display.format(skill.level), MaterialTheme.colors.primary)
        DeskOutline({
            skill.restoreFields()?.let { actions.send("skill", it, close) }
        }, enabled = !actions.busy) {
            Text(stringResource(Res.string.skill_restore_visibility))
        }
    }
}
