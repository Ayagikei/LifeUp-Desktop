@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package net.lifeupapp.app.ui.shell

import SkillIcon
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import lifeupdesktop.composeapp.generated.resources.*
import net.lifeupapp.app.datasource.data.Skill
import net.lifeupapp.app.ui.component.*
import net.lifeupapp.app.ui.theme.*
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun SidebarGrowth(balance: String, skills: List<Skill>, dense: Boolean, open: () -> Unit) {
    val colors = LocalAppPalette.current
    val source = remember { MutableInteractionSource() }
    val hover by source.collectIsHoveredAsState()
    val focused by source.collectIsFocusedAsState()
    val shape = RoundedCornerShape(AppDimens.radiusCard)
    val surface = if (hover) colors.hover else lerp(colors.page, colors.accent, .035f)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(surface)
            .border(1.dp, if (focused) colors.accentInk else colors.border, shape)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(source, indication = null, role = Role.Button,
                onClickLabel = stringResource(Res.string.desk_sidebar_open), onClick = open)
            .padding(horizontal = AppDimens.sidebarInset, vertical = if (dense) 8.dp else 12.dp),
        verticalArrangement = Arrangement.spacedBy(if (dense) 6.dp else 10.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            CoinAmount(balance, Modifier.weight(1f), iconSize = AppDimens.sidebarIcon)
            Glyph(Mark.Next, modifier = Modifier.size(15.dp), tint = if (hover) colors.accentInk else colors.muted)
        }
        if (skills.isNotEmpty()) {
            LevelHighlights(skills)
        }
    }
}

@Composable
private fun LevelHighlights(skills: List<Skill>) {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.caption.copy(fontWeight = FontWeight.Medium)
    val values = skills.map { stringResource(Res.string.desk_sidebar_level, it.level) }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val required = values.sumOf { measurer.measure(it, style).size.width } +
            with(androidx.compose.ui.platform.LocalDensity.current) {
                24.dp.roundToPx() * skills.size + 5.dp.roundToPx() * (skills.size - 1)
            }
        val stacked = required > constraints.maxWidth
        Row(Modifier.fillMaxWidth(), horizontalArrangement = if (skills.size == 3) Arrangement.SpaceBetween
            else Arrangement.spacedBy(12.dp)) {
            skills.forEachIndexed { index, skill ->
                key(skill.id, skill.icon) {
                    LevelBadge(skill, values[index], stacked, if (stacked) Modifier.weight(1f) else Modifier)
                }
            }
        }
    }
}

@Composable
private fun LevelBadge(skill: Skill, value: String, stacked: Boolean, modifier: Modifier) {
    val colors = LocalAppPalette.current
    val name = skill.name.trim().ifEmpty { stringResource(Res.string.desk_reward_unavailable) }
    val label = stringResource(Res.string.desk_sidebar_attribute, name, skill.level)
    TooltipArea(modifier = modifier, tooltip = {
        Surface(shape = MaterialTheme.shapes.small, color = colors.ink, contentColor = colors.page) {
            Text(label, Modifier.widthIn(max = 320.dp).padding(10.dp), style = MaterialTheme.typography.body2)
        }
    }, delayMillis = 350) {
        val semantics = Modifier.clearAndSetSemantics { contentDescription = label }
        val badge: @Composable () -> Unit = {
            val icon = Modifier.size(AppDimens.sidebarIcon).clip(CircleShape)
            if (skill.type == Skill.SkillType.USER.type && skill.icon.isBlank()) {
                val tone = if (skill.color == 0) colors.accentInk else Color(skill.color).copy(alpha = 1f)
                val fill = lerp(colors.page, tone, .12f)
                Box(icon.background(fill), contentAlignment = Alignment.Center) {
                    Text(name.substring(0, name.offsetByCodePoints(0, 1)), color = legible(tone, fill, colors.ink),
                        style = MaterialTheme.typography.caption, maxLines = 1)
                }
            } else SkillIcon(skill, icon)
            Text(value, color = colors.ink, style = MaterialTheme.typography.caption,
                fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (stacked) Column(semantics.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) { badge() }
        else Row(semantics, verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)) { badge() }
    }
}
