@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package net.lifeupapp.app.ui.page.status

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.datasource.data.Skill
import net.lifeupapp.app.ui.component.*
import net.lifeupapp.app.ui.page.item.MerchandiseArt
import net.lifeupapp.app.ui.theme.AccentPresets
import net.lifeupapp.app.ui.theme.LocalAppPalette
import net.lifeupapp.app.ui.theme.contrast
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun StatusSkillPicker(skills: List<Skill>, selected: Long?, change: (Long?) -> Unit): Skill? {
    val catalog = remember(skills) {
        skills.mapNotNull { skill -> skill.id?.let { it to skill } }.toMap()
    }
    if (catalog.isEmpty()) {
        Text(stringResource(Res.string.empty_skills), color = LocalAppPalette.current.muted)
        return null
    }
    val options = remember(catalog) {
        catalog.map { (id, skill) -> PickerOption(id, skill.name.ifBlank { "#$id" }) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FormLabel(Res.string.task_details_skills)
        NamePicker(options, selected, change, allowClear = false, leading = { id ->
            Box(Modifier.clearAndSetSemantics {}) { SkillPicture(catalog.getValue(id), 28.dp) }
        })
    }
    return catalog[selected]
}

@Composable
internal fun StatusItemPicker(catalog: RewardCatalog, selected: Long?, change: (Long?) -> Unit) {
    when {
        catalog.itemError -> RewardRetry(catalog)
        !catalog.itemsLoaded -> LinearProgressIndicator(Modifier.fillMaxWidth())
        else -> {
            val items = catalog.items
            val options = remember(items) {
                items.filterKeys { it > 0 }.map { (id, item) -> PickerOption(id, item.name.ifBlank { "#$id" }) }
            }
            if (options.isEmpty()) {
                Text(stringResource(Res.string.status_no_items), color = LocalAppPalette.current.muted)
                return
            }
            NamePicker(options, selected, change, allowClear = false, leading = { id ->
                val item = items.getValue(id)
                MerchandiseArt(item.name, item.icon, 28.dp, Modifier.size(28.dp).clearAndSetSemantics {})
            })
        }
    }
}

private fun Int.rgbLabel() = "#%06X".format(this and 0xFFFFFF)

@Composable
internal fun SkillColorInput(original: Int, value: String, valid: Boolean, change: (String) -> Unit) {
    val current = original.takeIf { it != 0 }?.rgbLabel()
    val preview = if (valid && value.isNotBlank()) Color(0xFF000000.toInt() or value.drop(1).toInt(16))
        else if (original != 0) Color(original) else MaterialTheme.colors.primary
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        DeskField(value, change, Modifier.fillMaxWidth(), singleLine = true, isError = !valid,
            label = { Text(stringResource(Res.string.skill_color)) },
            placeholder = { Text(current ?: stringResource(Res.string.growthx_unchanged)) },
            leadingIcon = { Box(Modifier.size(18.dp).background(preview, CircleShape)
                .border(1.dp, LocalAppPalette.current.secondaryLine, CircleShape)) },
            trailingIcon = {
                if (value.isNotEmpty()) DeskIconButton({ change("") }) {
                    Glyph(Mark.Close, stringResource(Res.string.desk_clear))
                }
            })
        FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            AccentPresets.forEach { color ->
                val hex = color.toArgb().rgbLabel()
                val active = hex.equals(value.ifBlank { current.orEmpty() }, ignoreCase = true)
                Box(Modifier.size(32.dp).clip(CircleShape).background(color)
                    .pointerHoverIcon(PointerIcon.Hand).semantics { contentDescription = hex }
                    .selectable(active, role = Role.RadioButton) { change(if (hex == current) "" else hex) },
                    contentAlignment = Alignment.Center) {
                    if (active) Glyph(Mark.Check, tint = if (contrast(Color.White, color) >= 4.5f) Color.White else Color.Black)
                }
            }
        }
    }
}
